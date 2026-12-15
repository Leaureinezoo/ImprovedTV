# Phase 1c-2 — Films, séries, recherche, guide : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Objectif :** compléter l'app Android (téléphone et Google TV) avec :
- les **films** et les **séries** (catégories, grille d'affiches, « Reprendre », « Ajoutés récemment ») ;
- les **saisons et épisodes**, l'**épisode suivant** automatique ;
- un **lecteur de films** (pause, ±10 s, reprise) ;
- la **recherche** ;
- le **programme TV d'une chaîne**.

**Architecture :**
- Même découpage qu'en 1c-1 : logique sans Android dans le cœur, un ViewModel par écran, écrans téléphone (Material 3) et télé (Compose for TV) séparés.
- Le lecteur reste **unique** : `PlayerController` gagne un mode « vidéo à la demande » (pause, déplacement, fin de lecture) à côté du direct.
- La base passe en **version 3** :
  - date d'ajout des films et séries ;
  - reprises d'épisodes avec leur série.

**Pile technique :** celle de 1c-1 (Compose, Compose for TV, Paging 3, Coil 3, Media3, SQLDelight) ; aucune nouvelle bibliothèque.

**Spec :**
- conception de la phase : `docs/superpowers/specs/2026-12-14-phase-1c-app-android-design.md` (§2, §9, §10.2) ;
- spec générale : `docs/superpowers/specs/2026-12-13-lecteur-iptv-design.md` ;
- bilan de 1c-1 : `docs/phase-1c1-bilan.md` (décisions et préférences apprises sur le Pixel).

## Contraintes globales

- Tout ce qui vaut en 1c-1 vaut ici :
  - style Nuit bleutée, icônes Rounded, **jamais d'emoji** ;
  - un seul flux à la fois ;
  - SQLite et réseau hors du fil principal ;
  - portées de coroutines d'interface sur `Dispatchers.Main.immediate` ;
  - mot de passe jamais affiché ni journalisé ;
  - barres de titre fixes avec flèche de retour ;
  - pas de fondu entre écrans ;
  - rotation libre sur téléphone.
- **Aucune vidéo ne démarre sans action**. Seule exception : l'épisode suivant, après un compte à rebours visible et annulable (spec : « épisode suivant proposé automatiquement »).
- **Films et séries (version A)** :
  - catégories à gauche (télé) ou dans un sélecteur (téléphone), dans l'ordre « Reprendre », « Ajoutés récemment », catégories montrées, « À trier (n) » ;
  - grille d'affiches à droite ou dessous.
- **Lecteur de films sur télé :**
  - OK = lecture / pause ;
  - gauche / droite = −10 s / +10 s, plus vite si l'on maintient la touche ;
  - barre de progression avec les icônes −10 s, lecture/pause, +10 s, audio, sous-titres, options ;
  - « Reprendre à … / Depuis le début » à l'ouverture d'un titre commencé.
- **Lecteur de films sur téléphone :**
  - un appui affiche les commandes : audio, sous-titres et options en haut à droite ; lecture et ±10 s au centre ;
  - double appui à gauche ou à droite = ±10 s.
- **Programme TV : pas de grille.** On voit les programmes d'**une** chaîne, ouverts depuis la fiche (télé) ou l'icône du lecteur.
- **Recherche** : résultats pendant la frappe, **regroupés** (chaînes, films, séries), sans doublons, seulement dans les catégories montrées.
- **Reprises :**
  - une lecture est « terminée » à 95 % ;
  - la position est enregistrée toutes les 10 s, à la pause, à l'arrêt, au passage en arrière-plan et à la fin.
- **Migration de la base 2 → 3** : sans perte pour la base de l'utilisateur (déjà en version 2 sur son Pixel).
- Les tests de bases JVM restent limités à 999 variables SQL.

## Points de vigilance (non couverts par les tests unitaires du plan, chacun épinglé par un test ajouté à sa tâche)

1. **Film coupé en plein milieu** (réseau, serveur) : il doit reprendre à la même position, pas au début. → Tâche 5, `vodErrorReopensAtSamePosition`.
2. **App tuée ou mise en arrière-plan pendant un film** : la position doit être retrouvée. → Tâche 5, `backgroundSavesPosition`.
3. **Fin du dernier épisode de la dernière saison** : rien ne doit démarrer tout seul. → Tâche 8, `noNextAfterLastEpisode`.
4. **Série mal décrite par le fournisseur** (épisodes sans numéro de saison, en tableau, doublons) : l'écran reste utilisable. → Tâche 8, `episodesWithoutSeasonAreGrouped`.
5. **Chaîne sans identifiant de guide, et guide court en échec** : message clair, aucun plantage. → Tâche 11, `noGuideShowsMessage`.

---

### Task 1: base en version 3 (date d'ajout, reprises d'épisodes)

**Fichiers :**
- Créer : `core/src/commonMain/sqldelight/migrations/2.sqm`
- Modifier :
  - `Catalog.sq` : colonne `added_at`, index `CatalogItem_byAdded`, requête `recentlyAdded` ;
  - `UserData.sq` : colonnes d'épisode dans `Progress` ;
  - `XtreamJson.kt` : `VodStreamDto.added`, `SeriesDto.lastModified` ;
  - `model/` : `VodItem.addedAtEpochSeconds`, `SeriesItem.addedAtEpochSeconds` ;
  - `CatalogStore.kt` : `ItemRow.addedAtEpochSeconds: Long? = null` (dernier paramètre, avec défaut), écriture et lecture ;
  - `CatalogSync.kt` : transmet la date.
- Test : `core/src/jvmTest/.../db/MigrationTest.kt`, `CatalogStoreTest` (cas ajoutés), `XtreamCatalogTest` (cas ajoutés)

**Interfaces :**
- Produit :
```kotlin
fun CatalogStore.recentlyAdded(playlistId: Long, kind: CatalogKind, keptLanguages: Set<String>, offset: Long, limit: Long, generation: Long): List<ItemRow>
// catégories montrées seulement (même règle que la recherche) ; plus récents d'abord ; sans date : à la fin
```
- `2.sqm` :
```sql
ALTER TABLE CatalogItem ADD COLUMN added_at INTEGER;
CREATE INDEX IF NOT EXISTS CatalogItem_byAdded ON CatalogItem(playlist_id, kind, generation, added_at);
ALTER TABLE Progress ADD COLUMN series_id INTEGER;
ALTER TABLE Progress ADD COLUMN season INTEGER;
ALTER TABLE Progress ADD COLUMN episode INTEGER;
ALTER TABLE Progress ADD COLUMN title TEXT;
ALTER TABLE Progress ADD COLUMN container_ext TEXT;
```
Les `CREATE TABLE` de `Catalog.sq` et `UserData.sq` décrivent le schéma final (mêmes colonnes, dans le même ordre).

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun migrationTwoToThreeKeepsDataAndAddsColumns() // base créée en v2 (schéma de 1.sqm appliqué à la main), une ligne Progress et un CatalogItem ; migrate(2, 3) → lignes intactes, colonnes added_at, series_id… présentes, index CatalogItem_byAdded présent
@Test fun vodAddedDateParsed()       // {"stream_id":1,"added":"1765000000",…} → VodItem.addedAtEpochSeconds == 1765000000 ; "added" absent ou "" → null
@Test fun seriesLastModifiedParsed() // {"series_id":3,"last_modified":"1765000100"} → 1765000100
@Test fun recentlyAddedNewestFirstInShownCategoriesOnly() // 3 films FR (dates 10, 30, 20) + 1 film DE (date 40) → ids dans l'ordre 30, 20, 10 ; le film DE absent
@Test fun recentlyAddedWithoutDateComesLast()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** `./gradlew :core:jvmTest --tests '*MigrationTest*' --tests '*CatalogStoreTest*' --tests '*XtreamCatalogTest*'`.
- [ ] **Étape 3 : implémenter.** Ordre SQL : `ORDER BY added_at IS NULL, added_at DESC, position`. Les dates à 0 ou négatives sont traitées comme absentes.
- [ ] **Étape 4 : suites cœur complètes** (`:core:jvmTest :core:testAndroidHostTest`) → PASS.
- [ ] **Étape 5 : commit** — `feat(core): base en version 3 (date d'ajout des films et séries, reprises d'épisodes)`

---

### Task 2: reprises (films et épisodes)

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/userdata/UserDataStore.kt`, `UserData.sq`
- Test : `core/src/jvmTest/.../userdata/UserDataStoreTest.kt` (anciens cas adaptés à la nouvelle API)

**Interfaces :**
- Produit (remplace `saveProgress` / `progress` / `continueWatching`, que l'app n'utilise pas encore) :
```kotlin
enum class ResumeKind { MOVIE, EPISODE }
data class EpisodeRef(val seriesId: Long, val season: Int, val number: Int, val title: String, val containerExtension: String?)
data class ResumePoint(val kind: ResumeKind, val itemId: Long, val positionMs: Long, val durationMs: Long, val updatedAtEpochSeconds: Long, val episode: EpisodeRef?) {
    val finished: Boolean get() = durationMs > 0 && positionMs * 100 >= durationMs * 95
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}
fun UserDataStore.saveMovieProgress(playlistId: Long, movieId: Long, positionMs: Long, durationMs: Long)
fun UserDataStore.saveEpisodeProgress(playlistId: Long, episodeId: Long, ref: EpisodeRef, positionMs: Long, durationMs: Long)
fun UserDataStore.resumePoint(playlistId: Long, kind: ResumeKind, itemId: Long): ResumePoint?
/** Non terminés, plus récents d'abord ; pour les épisodes, un seul par série (le plus récent). */
fun UserDataStore.continueWatching(playlistId: Long, kind: ResumeKind, limit: Int = 20): List<ResumePoint>
fun UserDataStore.episodeProgress(playlistId: Long, seriesId: Long): Map<Long, ResumePoint>   // clé : id d'épisode
```
Les lignes existantes (`kind = 'MOVIE'`) restent lisibles.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun movieResumeRoundTrip()
@Test fun finishedAtNinetyFivePercent()                  // 95 000 / 100 000 → finished, absent de continueWatching
@Test fun continueWatchingEpisodesOnePerSeries()         // 2 épisodes de la série 7 (S1E1 à t=10, S1E2 à t=20) + 1 de la série 8 → [S1E2 de 7, épisode de 8] selon updated_at
@Test fun episodeProgressBySeries()
@Test fun existingMovieRowsStillRead()                   // ligne insérée par l'ancienne requête (sans colonnes d'épisode) → ResumePoint(MOVIE, episode = null)
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** « Un par série » en SQL : `GROUP BY series_id` sur la ligne la plus récente. Requête `continueWatchingEpisodes` et `latestEpisodePerSeries`.
- [ ] **Étape 4 : suites cœur** → PASS.
- [ ] **Étape 5 : commit** — `feat(core): reprises des films et des épisodes`

---

### Task 3: recherche sans doublons et regroupée

**Fichiers :**
- Modifier : `Catalog.sq` (requête `search`), `CatalogSearch.kt`
- Test : `core/src/jvmTest/.../catalog/CatalogSearchTest.kt`

**Interfaces :**
- Produit :
```kotlin
data class GroupedSearch(val channels: List<SearchHit>, val movies: List<SearchHit>, val series: List<SearchHit>) { val isEmpty: Boolean }
fun CatalogSearch.searchGrouped(playlistId: Long, query: String, perKind: Int = 30): GroupedSearch
```
`search` renvoie un seul résultat par (sorte, élément) : `GROUP BY i.kind, i.item_id`, catégorie montrée la plus haute.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun sameItemInTwoShownCategoriesOnce()   // film 21 dans « FR | Films » et « FR | Action » → un seul résultat
@Test fun groupedByKindWithLimitPerKind()      // « lupin » → chaîne, film, série dans leurs groupes ; 40 films → 30 au plus
@Test fun emptyQueryGivesEmptyGroups()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** `searchGrouped` fait une requête par sorte, chacune limitée à `perKind`.
- [ ] **Étape 4 : suites cœur** → PASS.
- [ ] **Étape 5 : commit** — `feat(core): recherche dédoublonnée et regroupée par sorte`

---

### Task 4: guide plus juste (fin déduite, doublons, langue des titres)

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/epg/XmltvParser.kt`, `EpgSync.kt`
- Test : `core/src/commonTest/.../epg/XmltvParserTest.kt`, `core/src/jvmTest/.../epg/EpgSyncTest.kt`

**Interfaces :**
- `XmltvProgramme` gagne `stopDeclared: Boolean`.
- `EpgSync` :
  - **fin manquante** : un programme sans `stop` se termine au début du programme suivant de la même chaîne, à défaut 1 h après son début ;
  - **doublons** : un programme de même (chaîne, début) qu'un programme déjà gardé est ignoré ;
  - **langue des titres** : `XmltvParser(preferredLanguages)` reçoit les langues gardées, français et anglais d'abord, dans l'ordre de `LanguageRules.DEFAULT`.
- `EpgStore.nowNext` lit tous ses paquets d'identifiants dans **une seule transaction** : pas de mélange de deux générations si un rechargement bascule entre deux paquets.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun missingStopUsesNextProgrammeStart()  // A 20:00 sans stop, B 20:45 → A finit à 20:45
@Test fun missingStopOnLastProgrammeIsOneHour()
@Test fun duplicateProgrammeKeptOnce()         // deux fois tf1.fr 20:00 → 1 ligne
@Test fun titleFollowsKeptLanguages()          // langues gardées {de} : <title lang="de">Tagesschau</title><title lang="fr">Journal</title> → « Tagesschau »
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** Un programme en attente par chaîne (mémoire : une entrée par chaîne montrée), vidé à la fin du document. Un ensemble (chaîne, début) des programmes gardés.
- [ ] **Étape 4 : suites cœur** (dont les tests de mémoire XMLTV) → PASS.
- [ ] **Étape 5 : commit** — `feat(core): guide — fin déduite du programme suivant, doublons ignorés, titres dans les langues gardées`

---

### Task 5: lecteur — vidéo à la demande et reprises

**Fichiers :**
- Modifier :
  - `app-android/src/main/kotlin/app/improvedtv/player/PlaybackEngine.kt` ;
  - `ExoPlayerEngine.kt` ;
  - `PlayerController.kt` : `NowPlaying` gagne `kind`, `startPositionMs`, `episode`.
- Créer : `player/ProgressSaver.kt`, `player/SeekAccelerator.kt`
- Test : `PlayerControllerTest` (cas ajoutés), `ProgressSaverTest.kt`, `SeekAcceleratorTest.kt`

**Interfaces :**
- Produit :
```kotlin
enum class PlayKind { LIVE, MOVIE, EPISODE }
data class NowPlaying(val itemId: Long, val title: String, val url: String, val kind: PlayKind = PlayKind.LIVE,
                      val startPositionMs: Long = 0, val episode: EpisodeRef? = null)   // toString sans url
// PlaybackEngine : + fun seekTo(positionMs: Long); fun positionMs(): Long; fun durationMs(): Long; val playing: StateFlow<Boolean>
//                  Listener : + fun onEnded()   (STATE_ENDED n'est plus une erreur)
// PlayerController :
val playing: StateFlow<Boolean>
val ended: SharedFlow<NowPlaying>            // fin d'un film ou d'un épisode
fun togglePause(); fun seekBy(deltaMs: Long); fun positionMs(): Long; fun durationMs(): Long
object SeekAccelerator { fun stepMs(repeatCount: Int): Long }   // 0–2 : 10 s, 3–7 : 30 s, 8 et plus : 60 s
class ProgressSaver(scope: CoroutineScope, player: PlayerController, save: (NowPlaying, Long, Long) -> Unit, periodMs: Long = 10_000)
```
Règles :
- **Direct** : inchangé. Une fin de flux reste une coupure : reconnexion.
- **Film ou épisode :**
  - démarrage à `startPositionMs` ;
  - une erreur après la première image → réouverture **à la dernière position**, jusqu'à 3 fois espacées de 2 s ;
  - pas de secours M3U8 (l'extension vient du fournisseur).
- `ProgressSaver` enregistre :
  - toutes les 10 s pendant la lecture ;
  - à la pause ;
  - à `stop()` et à `onAppBackground()` ;
  - à la fin, avec position = durée, ce qui marque la lecture comme terminée.
- `AppContainer` crée le `ProgressSaver` de l'app. Il enregistre avec `saveMovieProgress` ou `saveEpisodeProgress` selon `NowPlaying.kind`, puis appelle `notifyResumeChanged()`, un compteur `resumeVersion: StateFlow<Long>` comme `catalogVersion`.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun movieStartsAtResumePosition()          // NowPlaying(kind = MOVIE, startPositionMs = 42_000) → seekTo(42_000) après load
@Test fun vodErrorReopensAtSamePosition()        // première image, position 600_000, erreur → après 2 s : load puis seekTo(600_000) ; aucun .m3u8
@Test fun endOfMovieIsNotAnError()               // onEnded → ended émet, error reste null, aucune réouverture
@Test fun liveEndStillReconnects()               // direct : onEnded → réouverture après 2 s (comportement 1c-1)
@Test fun seekByMovesAndClampsToZero()
@Test fun stepsGrowWhileKeyIsHeld()              // SeekAccelerator : 0 → 10 000, 3 → 30 000, 8 → 60 000
@Test fun savesEveryTenSecondsWhilePlaying()     // ProgressSaver, temps virtuel : 25 s de lecture → 2 enregistrements
@Test fun backgroundSavesPosition()              // onAppBackground → un enregistrement immédiat avec la position courante
@Test fun endSavesAsFinished()                   // fin → position == durée
@Test fun liveIsNeverSaved()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** `ExoPlayerEngine` : `seekTo`, position et durée lues sur le fil du lecteur (`player.currentPosition`) ; `playing` mis à jour par `onIsPlayingChanged`.
- [ ] **Étape 4 : suites app et cœur** → PASS.
- [ ] **Étape 5 : commit** — `feat(app): lecteur — films et épisodes (pause, déplacement, reprise, fin de lecture)`

---

### Task 6: données des films et des séries

**Fichiers :**
- Renommer et généraliser : `feature/live/ChannelPagingSource.kt` → `ui/PinnedPagingSource.kt` (`PinnedPagingSource<T : Any>`, mêmes règles : génération lue au premier chargement, clé de rafraîchissement = début de la page affichée, doublons d'id écartés) ; `ChannelPagingSourceTest` → `PinnedPagingSourceTest`
- Créer : `feature/vod/VodViewModel.kt`, `feature/vod/PosterRow.kt`
- Test : `app-android/src/test/.../feature/vod/VodViewModelTest.kt`

**Interfaces :**
- Consomme : `recentlyAdded` (tâche 1), reprises (tâche 2), `DisplayNames.clean`, `CategoryFilter`.
- Produit :
```kotlin
class PinnedPagingSource<T : Any>(currentGeneration: () -> Long?, idOf: (T) -> Long, fetch: (generation: Long, offset: Int, limit: Int) -> List<T>) : PagingSource<Int, T>()
sealed interface VodCategory { data object Resume : VodCategory; data object Recent : VodCategory; data class Normal(val view: CategoryView) : VodCategory; data class ToSort(val count: Int) : VodCategory }
data class PosterRow(val item: ItemRow, val name: DisplayName, val resume: ResumePoint?)   // pour une série : le dernier épisode non terminé
class VodViewModel(c: AppContainer, val kind: CatalogKind) : ViewModel() {   // kind = MOVIE ou SERIES
    val categories: StateFlow<List<VodCategory>>   // Reprendre (si non vide), Ajoutés récemment, montrées, À trier (si n > 0)
    val selected: StateFlow<VodCategory?>          // Setting « vod.lastCategory.<kind>.<playlist> », sinon Reprendre ou Ajoutés récemment
    val toSortCategories: StateFlow<List<CategoryView>>
    val posters: Flow<PagingData<PosterRow>>        // taille de page 60
    fun select(category: VodCategory); fun decide(categoryId: String, visible: Boolean)
    suspend fun nowPlayingMovie(row: PosterRow, fromStart: Boolean): NowPlaying?   // reprise sauf fromStart
}
```
La catégorie « Reprendre » se relit à chaque changement de `AppContainer.resumeVersion` (tâche 5).

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun categoriesInSpecOrder()                 // Reprendre, Ajoutés récemment, FR | Films, À trier (1)
@Test fun noResumeEntryWhenNothingStarted()
@Test fun recentShowsNewestFirst()
@Test fun resumeListsStartedMoviesWithProgress()  // film 21 à 50 % → PosterRow.resume.fraction == 0.5
@Test fun seriesResumeShowsSeriesOfLastEpisode()  // kind = SERIES, épisode de la série 30 entamé → poster de la série 30 avec S1 E2
@Test fun movieUrlAndResumePosition()             // nowPlayingMovie(row, fromStart = false) → url …/movie/moi/secret/21.mp4, startPositionMs = position enregistrée
@Test fun fromStartIgnoresResume()
@Test fun lastCategoryRestoredPerKind()
```
Plus `PinnedPagingSourceTest`, reprise des six tests de `ChannelPagingSourceTest`.
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** `LiveViewModel` passe à `PinnedPagingSource<ChannelRow>`, sans changement de comportement (ses tests restent verts).
- [ ] **Étape 4 : suites** → PASS.
- [ ] **Étape 5 : commit** — `feat(app): données des films et des séries (reprendre, ajoutés récemment, grille paginée)`

---

### Task 7: films et séries sur téléphone, lecteur de films téléphone

**Fichiers :**
- Créer :
  - `feature/home/PhoneHome.kt` : en-tête (titre, loupe, engrenage) et onglets Direct, Films, Séries, extrait de `LivePhoneScreen` ;
  - `feature/vod/phone/VodPhoneScreen.kt` : sélecteur de catégorie, grille d'affiches, « À trier » ;
  - `feature/vod/ResumeDialog.kt` ;
  - `ui/Poster.kt` : affiche, ou tuile titre si absente, barre de reprise, badge ;
  - `player/phone/VodPlayerPhoneScreen.kt`.
- Modifier : `feature/live/phone/LivePhoneScreen.kt` (garde la liste seulement), `ui/Root.kt` (routes `vodPlayer`)
- Test : appareil `feature/vod/phone/VodPhoneScreenTest.kt`

**Interfaces :**
- Consomme : `VodViewModel` (tâche 6), `PlayerController` et `ProgressSaver` (tâche 5).
- Grille :
  - `LazyVerticalGrid(GridCells.Adaptive(110.dp))` ;
  - affiches au format 2:3, chargées par Coil à la taille affichée.
- `ResumeDialog` : « Reprendre à 42:10 » ou « Depuis le début », quand une reprise non terminée existe.
- Lecteur film téléphone :
  - un appui affiche les commandes : audio, sous-titres et options en haut à droite ; −10 s, lecture/pause et +10 s au centre ; barre de progression avec les temps en bas ;
  - double appui à gauche ou à droite = ±10 s ;
  - masquage après 4 s ;
  - plein écran immersif, rotation libre.

- [ ] **Étape 1 : écrire les tests qui échouent** (appareil, conteneur de test 1c-1 avec films et séries simulés)
```kotlin
@Test fun filmsTabShowsResumeRecentAndGrid()
@Test fun startedMovieAsksResumeOrStart()          // « Reprendre à 0:42 » et « Depuis le début »
@Test fun doubleTapRightSeeksForward()             // moteur simulé : seekTo(position + 10 000)
@Test fun leavingPlayerSavesProgress()             // retour → reprise enregistrée
```
- [ ] **Étape 2 : vérifier qu'ils échouent sur le Pixel.** `./gradlew :app-android:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=…VodPhoneScreenTest"`.
- [ ] **Étape 3 : implémenter.** Les tests du direct (`LivePhoneScreenTest`) restent verts.
- [ ] **Étape 4 : vérifier.** Suites JVM et tous les tests sur appareil → PASS. **Test Pixel** (annoncé) : un vrai film, reprise après fermeture de l'app.
- [ ] **Étape 5 : commit** — `feat(app): films et séries sur téléphone, lecteur de films`

---

### Task 8: saisons, épisodes, épisode suivant

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/Episodes.kt`, `feature/series/SeriesViewModel.kt`, `feature/series/SeriesScreen.kt` (téléphone et télé), `player/NextEpisodeOverlay.kt`
- Modifier : `AppContainer.kt` (cache des fiches de série : 20 séries, 30 min), `ui/Root.kt` (route `series`)
- Test : `core/src/commonTest/.../catalog/EpisodesTest.kt`, `app-android/src/test/.../feature/series/SeriesViewModelTest.kt` ; appareil `SeriesScreenTest.kt`

**Interfaces :**
- Produit :
```kotlin
object Episodes {
    /** Épisode suivant (même saison, puis saison suivante), null après le dernier. */
    fun next(episodes: List<Episode>, currentId: Long): Episode?
    /** Saisons dans l'ordre ; les épisodes sans saison (0) forment un groupe « Épisodes », doublons d'id écartés. */
    fun bySeason(episodes: List<Episode>): List<Pair<Int, List<Episode>>>
}
sealed interface SeriesUi { data object Loading : SeriesUi; data class Failed(val message: String) : SeriesUi
    data class Loaded(val seasons: List<Pair<Int, List<Episode>>>, val selectedSeason: Int, val progress: Map<Long, ResumePoint>, val resume: ResumePoint?) : SeriesUi }
class SeriesViewModel(c: AppContainer, series: ItemRow) : ViewModel() {
    val ui: StateFlow<SeriesUi>
    fun selectSeason(season: Int); fun retry()
    suspend fun nowPlaying(episode: Episode, fromStart: Boolean): NowPlaying?   // url …/series/…/<id>.<ext>, EpisodeRef rempli
    fun nextAfter(episodeId: Long): Episode?
}
```
Écran :
- en-tête : affiche et titre ;
- bouton **« Reprendre S1 E3 »** si une reprise existe ;
- saisons en onglets ;
- liste des épisodes : numéro, titre, barre de reprise, coche si terminé ;
- OK ou appui → `ResumeDialog` si l'épisode est entamé, sinon lecture.

Épisode suivant :
- à la fin d'un épisode, s'il y en a un suivant, encadré « Épisode suivant : S1 E4 — Titre » avec un compte à rebours de **10 s** ;
- « Lire maintenant » ou « Annuler » (retour = annuler) ;
- à 0, lecture du suivant depuis le début.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun nextInSameSeason(); @Test fun nextCrossesSeason()
@Test fun noNextAfterLastEpisode()                 // point de vigilance n° 3
@Test fun episodesWithoutSeasonAreGrouped()        // point de vigilance n° 4 : « episodes » en tableau, saison absente, doublon d'id
@Test fun loadedShowsResumeOfThisSeries()          // SeriesViewModel, MockEngine get_series_info
@Test fun networkErrorGivesFailedThenRetry()
@Test fun episodeUrlAndRef()
// appareil
@Test fun resumeButtonPlaysTheStartedEpisode()
@Test fun nextEpisodeCountdownCanBeCancelled()      // fin simulée → encadré ; « Annuler » → aucun nouveau flux
@Test fun nextEpisodeStartsAfterCountdown()         // horloge de test avancée de 10 s → load de l'épisode suivant
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 : vérifier.** Suites et tests sur appareil → PASS. **Test Pixel** : une vraie série, fin d'épisode.
- [ ] **Étape 5 : commit** — `feat(app): saisons, épisodes et épisode suivant`

---

### Task 9: films et séries sur télé, lecteur de films télé

**Fichiers :**
- Créer :
  - `feature/home/TvHome.kt` : en-tête avec onglets Direct, Films, Séries, la loupe et l'engrenage, extrait de `LiveTvScreen` ;
  - `feature/vod/tv/VodTvScreen.kt` : catégories et grille d'affiches ;
  - `player/tv/VodPlayerTvScreen.kt`, `player/tv/VodPlayerTvKeys.kt`.
- Modifier : `feature/live/tv/LiveTvScreen.kt` (en-tête retiré ; perte du focus vers l'en-tête = `TvFocus.HEADER`), `ui/Root.kt`
- Test : `app-android/src/test/.../player/tv/VodPlayerTvKeysTest.kt` ; appareil `VodTvScreenTest.kt`, `VodPlayerTvScreenTest.kt`

**Interfaces :**
- Produit :
```kotlin
enum class VodOverlay { NONE, CONTROLS, OPTIONS }
sealed interface VodAction { data object TogglePause : VodAction; data class SeekBy(val deltaMs: Long) : VodAction; data object Close : VodAction; data object None : VodAction }
data class VodTransition(val overlay: VodOverlay, val action: VodAction = VodAction.None, val handled: Boolean = true)
object VodPlayerTvKeys { fun reduce(overlay: VodOverlay, key: TvKey, repeatCount: Int): VodTransition }
```
Règles du lecteur télé :
- **sans surimpression** :
  - OK = pause ou lecture, et affiche les commandes ;
  - gauche ou droite = `SeekBy(∓SeekAccelerator.stepMs(repeatCount))`, et affiche les commandes ;
  - bas ou Menu = commandes ;
- **dans les commandes** : les touches vont aux icônes (−10 s, lecture/pause, +10 s, audio, sous-titres, options) ;
- **retour** : ferme ce qui est ouvert, sinon quitte en enregistrant la position (via `BackHandler`, comme en 1c-1) ;
- **onglets** : de la grille ou des catégories, « haut » mène aux onglets ; « bas » depuis un onglet revient à son contenu.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun okTogglesPauseAndShowsControls()
@Test fun leftRightSeekAndAccelerate()        // repeatCount 0 → −10 000 ; repeatCount 5 → +30 000
@Test fun keysInsideControlsAreLeftToThem()
@Test fun backClosesThenLeaves()
// appareil (TvInputMode)
@Test fun tabsSwitchBetweenLiveFilmsSeries()
@Test fun okOnPosterAsksResumeThenPlays()
@Test fun holdingRightSeeksFaster()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** Le nombre de répétitions vient de `KeyEvent.repeatCount` (événement natif).
- [ ] **Étape 4 : vérifier.** Suites et tous les tests sur appareil (ceux du direct télé compris) → PASS.
- [ ] **Étape 5 : commit** — `feat(app): films et séries sur télé, lecteur de films télé`

---

### Task 10: recherche

**Fichiers :**
- Créer : `feature/search/SearchViewModel.kt`, `feature/search/SearchScreen.kt` (téléphone et télé)
- Modifier : `ui/Root.kt` (route `search` ; la loupe y mène au lieu du message de 1c-1), `feature/live/LiveViewModel.kt` (`openFromSearch`)
- Test : `app-android/src/test/.../feature/search/SearchViewModelTest.kt` ; appareil `SearchScreenTest.kt`

**Interfaces :**
- Consomme : `CatalogSearch.searchGrouped` (tâche 3), `SearchController` (1a).
- Produit :
```kotlin
data class SearchItem(val hit: SearchHit, val name: DisplayName, val imageUrl: String?)
data class SearchUi(val query: String, val channels: List<SearchItem>, val movies: List<SearchItem>, val series: List<SearchItem>, val searching: Boolean)
class SearchViewModel(c: AppContainer) : ViewModel() { val ui: StateFlow<SearchUi>; fun onQuery(text: String) }
fun LiveViewModel.openFromSearch(hit: SearchHit)   // sélectionne la catégorie de la chaîne (zapping dans sa catégorie)
```
Écran :
- champ de saisie en haut (clavier du système, ou de l'app Google TV sur la box) ;
- trois sections « Chaînes », « Films », « Séries », sans section vide ;
- « Aucun résultat » si les trois sont vides.

Ouverture d'un résultat :
- chaîne → plein écran du direct ;
- film → `ResumeDialog`, puis lecture ;
- série → écran de la série.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun typingGivesGroupedResults()      // « lupin » → 1 série, 0 film, 0 chaîne ; « tf1 » → 1 chaîne
@Test fun hiddenCategoriesNotSearched()    // chaîne allemande absente
@Test fun clearingQueryClearsResults()
@Test fun openingChannelSelectsItsCategory()
// appareil
@Test fun searchFromPhoneOpensSeries()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 : vérifier.** Suites et tests sur appareil → PASS.
- [ ] **Étape 5 : commit** — `feat(app): recherche regroupée (chaînes, films, séries)`

---

### Task 11: programme TV d'une chaîne

**Fichiers :**
- Créer : `feature/programme/ProgrammeViewModel.kt`, `feature/programme/ProgrammeScreen.kt` (téléphone et télé)
- Modifier : bouton « Programme TV » de `ChannelSheet` et icône Programme TV des lecteurs du direct (téléphone, télé), activés ; `ui/Root.kt` (route `programme`)
- Test : `app-android/src/test/.../feature/programme/ProgrammeViewModelTest.kt` ; appareil `ProgrammeScreenTest.kt`

**Interfaces :**
- Produit :
```kotlin
data class ProgrammeDay(val label: String, val programmes: List<ProgrammeRow>)   // « Aujourd'hui », « Demain », « mardi 16 décembre »
sealed interface ProgrammeUi { data object Loading : ProgrammeUi; data class Loaded(val days: List<ProgrammeDay>, val nowId: Pair<String, Long>?, val source: ProgrammeSource) : ProgrammeUi; data class Empty(val message: String) : ProgrammeUi }
enum class ProgrammeSource { GUIDE, SHORT_EPG }
class ProgrammeViewModel(c: AppContainer, channel: ChannelRow) : ViewModel() { val ui: StateFlow<ProgrammeUi> }
```
Règles :
- plage : de **2 h avant** maintenant à **24 h après**, programme en cours mis en évidence avec sa progression, liste placée sur lui ;
- guide vide pour cette chaîne → `XtreamClient.shortEpg(streamId, 10)` (guide court du fournisseur, `SHORT_EPG`) ;
- aucun des deux → `Empty("Pas de programme disponible pour cette chaîne.")` ;
- jours affichés en heure locale.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun programmesOfTheDayWithCurrentMarked()
@Test fun splitByDayInLocalTime()
@Test fun emptyGuideFallsBackToShortEpg()      // MockEngine get_short_epg → source SHORT_EPG
@Test fun noGuideShowsMessage()                // point de vigilance n° 5 : pas d'epg_channel_id, get_short_epg en erreur → Empty(…)
// appareil
@Test fun sheetButtonOpensProgramme()          // télé : bas depuis la vidéo, droite jusqu'à « Programme TV », OK
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 : vérifier.** Suites et tests sur appareil → PASS.
- [ ] **Étape 5 : commit** — `feat(app): programme TV d'une chaîne (guide, à défaut guide court du fournisseur)`

---

### Task 12: séance Pixel, CI et bilan

**Fichiers :**
- Créer : `docs/phase-1c2-bilan.md`
- Modifier : `app-android/build.gradle.kts` (version 0.2.0, code 6)

- [ ] **Étape 1 : suite locale complète** (JVM, hôte Android, sonde, release) et **tous les tests sur appareil** (cœur et app) sur le Pixel → PASS.
- [ ] **Étape 2 : pousser la branche, CI verte** (jobs `linux` et `apple`).
- [ ] **Étape 3 : séance Pixel avec l'utilisateur** (annoncée) :
  - un film commencé puis repris ;
  - une série jusqu'à l'épisode suivant ;
  - la recherche ;
  - le programme d'une chaîne ;
  - la migration de sa base 2 → 3, en mise à jour par-dessus la 0.1.4.

  Corriger ce qui en ressort, chaque fois avec un test qui échoue d'abord.
- [ ] **Étape 4 : bilan** : ce qui est livré, mesures, décisions prises en route, points reportés vers 1c-3 (dont les remarques mineures de 1c-1 et la séance Xiaomi Box).
- [ ] **Étape 5 : commit** — `docs: bilan de la phase 1c-2`
