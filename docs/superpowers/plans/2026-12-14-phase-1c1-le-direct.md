# Phase 1c-1 — Le direct : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Objectif :** première version utilisable d'**ImprovedTV pour Android** (téléphone et Google TV), centrée sur le **direct** :
- premier lancement et gestion des playlists ;
- synchronisation avec progression ;
- liste des chaînes (téléphone : version B ; télé : trois colonnes avec aperçu et fiche) ;
- lecteur plein écran du direct ;
- réglages des langues (« À trier », « Masquées ») et du lecteur ;
- style « Nuit bleutée ».

**Architecture :**
- Nouveau module `app-android`, qui dépend de `core`. Injection manuelle via un `AppContainer`, un ViewModel par écran.
- Deux interfaces : Compose Material 3 sur téléphone, Compose for TV sur télé, choisies au démarrage.
- Un **seul lecteur partagé** (`PlayerController`) sert à l'aperçu et au plein écran.
- La logique sans Android va dans le cœur (`commonMain`), pour être réutilisable sur Apple : noms nettoyés, orchestration des synchronisations, formulaire de playlist, sélection de chaîne.

**Pile technique :**
- Kotlin, Jetpack Compose (Material 3), Compose for TV (`androidx.tv:tv-material`), Navigation Compose, Lifecycle ViewModel ;
- Paging 3 (`paging-compose`), Coil 3, Media3/ExoPlayer, icônes Material **Rounded** ;
- le cœur KMP existant.

**Spec :**
- conception de la phase : `docs/superpowers/specs/2026-12-14-phase-1c-app-android-design.md` (validée le 14/12/2026) ;
- spec générale : `docs/superpowers/specs/2026-12-13-lecteur-iptv-design.md`.

Ce plan couvre la partie **1c-1** du découpage (§10). Les plans 1c-2 (films, séries, recherche, guide) et 1c-3 (finitions, box) suivront.

## Contraintes globales

- `applicationId` : `app.improvedtv`. minSdk 26, targetSdk 36, compileSdk 37.2, comme la sonde. Une seule app pour téléphone et Google TV (`LAUNCHER` + `LEANBACK_LAUNCHER`, bannière TV).
- **Style « Nuit bleutée »** :

  | Rôle | Couleur |
  |---|---|
  | Fond | `#0F1115` |
  | Panneaux | `#151A23` |
  | Catégorie sélectionnée | `#22304A` |
  | Focus | `#2B3A57`, contour `#6FA0FF` |
  | Accent | `#4F8CFF` |
  | Texte | `#E8E8EA` |
  | Texte secondaire | `#9AA0AA` |

- **Icônes Material « Rounded » vectorielles uniquement, jamais d'emoji** (aucun caractère emoji dans les chaînes de l'interface).
- **Aucune vidéo ne démarre sans action explicite de l'utilisateur. Un seul flux ouvert à la fois** (`PlayerController` unique).
- **Calage de cadence :**
  - jamais pendant l'aperçu ;
  - bascule au passage en plein écran ;
  - conservé au retour à la liste ;
  - nouvelle bascule seulement en plein écran sur une autre cadence ;
  - retour au mode d'origine à la sortie de l'app ;
  - réglage désactivable.
- **Direct :** TS par défaut, un nouvel essai en M3U8 si le TS échoue au démarrage. Erreurs de lecture affichées par leur seul code.
- **Rechargement :**
  - au lancement seulement, selon `RefreshPolicy` (catalogue 12 h, guide 24 h) ;
  - ordre : **direct, guide, films, séries** ;
  - au premier lancement, l'app s'ouvre dès que le **direct** est chargé ;
  - un seul rechargement à la fois, verrou partagé avec la suppression d'une playlist.
- **Appels SQLite et réseau** sur `Dispatchers.IO` ; jamais sur le fil principal.
- **Identifiants :** jamais affichés en clair après saisie ni journalisés. Préférences `secrets` **exclues de la sauvegarde Android**.
- **Le cœur reste compilable et testé pour tvOS** (CI). Rien d'Android dans `commonMain`.
- Bases de test JVM limitées à 999 variables SQL (déjà en place).

## Points de vigilance (non couverts par les tests unitaires)

1. **Focus perdu à la télécommande** quand les données se rafraîchissent sous l'utilisateur (lignes « en ce moment » mises à jour, fin d'un rechargement). Le focus doit rester sur la même chaîne. → Test d'interface de la tâche 10.
2. **Abonnement à une seule connexion.** L'aperçu puis le plein écran ne doivent jamais ouvrir un second flux. → Test de la tâche 8 (`previewThenFullscreenUsesOneStream`).
3. **Catégorie énorme** (des milliers de chaînes) pendant un rechargement : pas de doublons ni de trous au défilement. → Test de la tâche 7 (génération figée).
4. **Suppression d'une playlist pendant un rechargement** : aucune donnée orpheline ne doit réapparaître. → Test de la tâche 5.
5. **App mise en arrière-plan** pendant l'aperçu ou le plein écran : plus de son, flux libéré, reprise propre au retour. → Test sur appareil de la tâche 8.

---

### Task 1: noms de chaîne nettoyés (cœur)

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/DisplayName.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/catalog/DisplayNameTest.kt`

**Interfaces :**
- Consomme : `LanguageRules`, `LanguageDetector`, `TextNormalizer` (1a).
- Produit :
```kotlin
data class DisplayName(val title: String, val quality: String?)   // quality : "FHD", "HD", "SD", "UHD", "4K", "HEVC"… en majuscules
object DisplayNames { fun clean(raw: String, rules: LanguageRules): DisplayName }
```
Règle :
1. Retirer le **premier segment** s'il est un marqueur de langue reconnu (même découpage que `LanguageDetector` : `| [ ] ( ) :`), ainsi qu'un emoji drapeau en tête.
2. Retirer en fin de nom les **jetons de qualité** (`FHD`, `HD`, `SD`, `UHD`, `4K`, `HEVC`, `H265`, `H.265`, `HDR`). Le premier rencontré en partant de la fin donne `quality`.
3. Le titre restant est nettoyé de ses espaces superflus. S'il est vide, on garde le nom brut.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
private fun c(raw: String) = DisplayNames.clean(raw, LanguageRules.DEFAULT)
@Test fun pipePrefixAndQuality() = assertEquals(DisplayName("TF1", "FHD"), c("FR| TF1 FHD"))
@Test fun leadingPipe() = assertEquals(DisplayName("France 2", "HD"), c("|FR| France 2 HD"))
@Test fun keepsPlusOne() = assertEquals(DisplayName("TF1 +1", "HD"), c("FR| TF1 +1 HD"))
@Test fun flagAndUhd() = assertEquals(DisplayName("Canal+", "UHD"), c("🇫🇷 FR | Canal+ UHD"))
@Test fun noMarkerNoQuality() = assertEquals(DisplayName("Arte", null), c("Arte"))
@Test fun englishMarker() = assertEquals(DisplayName("BBC One", "HD"), c("UK: BBC One HD"))
@Test fun qualityOnlyKeepsRaw() = assertEquals(DisplayName("4K", null), c("4K"))
@Test fun hevcAndFhd() = assertEquals(DisplayName("M6", "FHD"), c("FR| M6 FHD HEVC"))   // la qualité affichée est la résolution
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** `./gradlew :core:jvmTest --tests '*DisplayNameTest*'` → échec à la compilation.
- [ ] **Étape 3 : implémenter.** Ordre de priorité du badge : `4K`/`UHD` > `FHD` > `HD` > `SD`. `HEVC`, `H265` et `HDR` sont retirés sans devenir le badge s'il y a une résolution.
- [ ] **Étape 4 : vérifier qu'ils passent.** Toute la suite `:core:jvmTest :core:testAndroidHostTest` → PASS.
- [ ] **Étape 5 : commit** — `feat(core): noms de chaîne nettoyés et badge de qualité`

---

### Task 2: synchronisation qui continue et rend compte (cœur)

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/CatalogSync.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamClient.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/catalog/CatalogSyncTest.kt`

**Interfaces :**
- Produit :
```kotlin
sealed interface SyncProgress {
    data class Started(val kind: CatalogKind) : SyncProgress
    data class Done(val report: SyncReport) : SyncProgress
    data class Failed(val kind: CatalogKind, val reason: String) : SyncProgress   // reason déjà masquée
}
class CatalogSyncException(val reports: List<SyncReport>, val failures: Map<CatalogKind, String>) : Exception(…)
// CatalogSync.refresh : nouveau paramètre `onProgress: (SyncProgress) -> Unit = {}` ; continue avec les sortes suivantes
// après un échec, puis lève CatalogSyncException si au moins une sorte a échoué (les autres sont validées).
```
- Travail sur `Dispatchers.IO` au lieu de `Dispatchers.Default`.
- `XtreamClient.download` et `downloadXmltv` laissent remonter les `Error` (`OutOfMemoryError`…) au lieu de les convertir.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun failureOfOneKindDoesNotStopTheOthers() = runTest {
    sync.refresh(p, xtreamResponding(OK_CATALOG))
    val e = assertFailsWith<CatalogSyncException> { sync.refresh(p, xtreamResponding(OK_CATALOG + ("get_vod_streams" to "<html/>") + ("get_series" to """[{"series_id":31,"name":"Nouvelle","category_id":"4"}]"""))) }
    assertEquals(setOf(CatalogKind.LIVE, CatalogKind.SERIES), e.reports.map { it.kind }.toSet())
    assertEquals(setOf(CatalogKind.MOVIE), e.failures.keys)
    assertEquals(listOf(31L), store.items(p, CatalogKind.SERIES, "4", 0, 10).map { it.id })   // séries rechargées malgré l'échec des films
}
@Test fun progressEventsInOrder() = runTest {
    val events = mutableListOf<SyncProgress>()
    sync.refresh(p, xtreamResponding(OK_CATALOG), setOf(CatalogKind.LIVE, CatalogKind.MOVIE)) { events += it }
    assertEquals(listOf("Started LIVE", "Done LIVE", "Started MOVIE", "Done MOVIE"), events.map { e -> when (e) { is SyncProgress.Started -> "Started ${e.kind}"; is SyncProgress.Done -> "Done ${e.report.kind}"; is SyncProgress.Failed -> "Failed ${e.kind}" } })
}
// adapter failedRefreshKeepsPreviousCatalog : attend désormais CatalogSyncException
```
Plus `XtreamEpgTest.outOfMemoryIsNotConverted` : un `MockEngine` qui lève `OutOfMemoryError` → `assertFailsWith<OutOfMemoryError>`.
- [ ] **Étape 2 : vérifier qu'ils échouent.** `./gradlew :core:jvmTest --tests '*CatalogSyncTest*' --tests '*XtreamEpgTest*'`.
- [ ] **Étape 3 : implémenter.** Dans les `catch` : `is Error -> throw e` avant la conversion.
- [ ] **Étape 4 : toute la suite cœur** → PASS.
- [ ] **Étape 5 : commit** — `feat(core): synchronisation qui continue après un échec et publie sa progression`

---

### Task 3: playlists robustes et nettoyage (cœur)

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/playlist/PlaylistService.kt`, `core/src/androidMain/kotlin/app/improvedtv/core/secret/AndroidKeystoreSecretStore.kt`, `Catalog.sq`, `Epg.sq`, `UserData.sq` (requêtes « orphelins »)
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/playlist/Maintenance.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/playlist/PlaylistServiceTest.kt`, `MaintenanceTest.kt` ; test sur appareil `AndroidKeystoreSecretStoreTest.concurrentFirstUseKeepsSecretsReadable`

**Interfaces :**
- Produit :
```kotlin
// PlaylistService.add : si secrets.put lève, la playlist est supprimée puis l'exception relevée
object Maintenance {
    /** Supprime catalogue, guide, favoris, reprises et décisions des playlists qui n'existent plus, et les xmltv-*.xml de cacheDir. */
    fun cleanOrphans(db: ImprovedTVDatabase, cacheDir: Path, fileSystem: FileSystem = SystemFileSystem): Int
}
```
`AndroidKeystoreSecretStore.secretKey()` devient `@Synchronized`.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun addRollsBackWhenSecretFails() {
    val failing = object : SecretStore { override fun put(key: String, value: String) = throw IllegalStateException("trousseau"); override fun get(key: String) = null; override fun remove(key: String) {} }
    val s = PlaylistService(PlaylistRepository(t.db), failing, store, userData, epg)
    assertFailsWith<IllegalStateException> { s.add("A", srv, "u", "p") }
    assertTrue(PlaylistRepository(t.db).all().isEmpty())
}
// MaintenanceTest
@Test fun removesDataOfDeletedPlaylistsOnly()   // catalogue + programmes + favoris de P (supprimée à la main) effacés, Q intacte
@Test fun removesLeftoverGuideFiles()           // xmltv-7.xml dans cacheDir supprimé ; autre.txt conservé
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** Requêtes `DELETE … WHERE playlist_id NOT IN (SELECT id FROM Playlist)`, par lots pour `CatalogItem`, `CatalogSearch` et `Programme`, comme en 1a et 1b.
- [ ] **Étape 4 : suites cœur + test sur appareil** (`./gradlew :core:connectedAndroidDeviceTest` si le Pixel est branché) → PASS.
- [ ] **Étape 5 : commit** — `fix(core): ajout de playlist annulé si le secret échoue, nettoyage des orphelins, clé Keystore synchronisée`

---

### Task 4: coordinateur de synchronisation (cœur)

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/sync/SyncCoordinator.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/sync/SyncCoordinatorTest.kt`

**Interfaces :**
- Consomme : `CatalogSync` (+ `onProgress`, tâche 2), `EpgSync`, `PlaylistService`, `CatalogStore`, `EpgStore`, `RefreshPolicy`.
- Produit :
```kotlin
sealed interface SyncState {
    data object Idle : SyncState
    data class Running(val step: SyncStep, val liveReady: Boolean) : SyncState
    data class Failed(val reason: String) : SyncState   // masquée
}
enum class SyncStep { LIVE, GUIDE, MOVIES, SERIES }
class SyncCoordinator(
    private val playlists: PlaylistService, private val catalogSync: CatalogSync, private val epgSync: EpgSync,
    private val catalogStore: CatalogStore, private val epgStore: EpgStore,
    private val clientFor: (XtreamCredentials) -> XtreamClient, private val nowEpochSeconds: () -> Long,
) {
    val state: StateFlow<SyncState>
    suspend fun refreshIfNeeded(playlistId: Long)          // selon RefreshPolicy, par sorte
    suspend fun refreshAll(playlistId: Long)               // « Recharger maintenant »
    suspend fun refreshGuide(playlistId: Long)             // après un changement du filtre de langues
    suspend fun deletePlaylist(playlistId: Long)           // attend la fin d'un rechargement en cours (même verrou)
}
```
Ordre : LIVE, guide, MOVIE, SERIES. `liveReady` passe à `true` dès que le direct est validé.

- [ ] **Étape 1 : écrire les tests qui échouent** (MockEngine, base JDBC)
```kotlin
@Test fun ordersLiveGuideMoviesSeries()           // ordre observé des requêtes : get_live_*, xmltv.php, get_vod_*, get_series*
@Test fun liveReadyBeforeTheRest()                // un collecteur voit Running(LIVE, false) puis Running(GUIDE, true)
@Test fun refreshIfNeededSkipsFreshData()         // catalogue synchronisé il y a 1 h et guide il y a 2 h → aucune requête
@Test fun deleteWaitsForRunningRefresh()          // refreshAll lent (délai MockEngine) + deletePlaylist lancé pendant → après les deux, aucune ligne de P en base
@Test fun failureEndsInFailedWithRedactedReason() // films en « <html/> » → Failed(reason) sans « secret »
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.** Un `Mutex` unique protège rechargements et suppressions. Les échecs partiels (`CatalogSyncException`) finissent en `Failed`, et les sortes réussies restent validées.
- [ ] **Étape 4 : suites cœur** → PASS.
- [ ] **Étape 5 : commit** — `feat(core): coordinateur de synchronisation (ordre, progression, verrou de suppression)`

---

### Task 5: module app, conteneur, thème et premier écran

**Fichiers :**
- Créer : `app-android/build.gradle.kts`, `app-android/src/main/AndroidManifest.xml`, `res/xml/network_security_config.xml`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, la bannière TV et l'icône du lanceur
- Créer, dans `app-android/src/main/kotlin/app/improvedtv/` :
  - `ImprovedTvApp.kt` (Application), `AppContainer.kt`, `MainActivity.kt` ;
  - `ui/theme/Theme.kt`, `ui/theme/Icons.kt` ;
  - `ui/DeviceUi.kt` : `isTelevision(context)` ;
  - `ui/Root.kt` : navigation, onboarding ou direct.
- Modifier : `settings.gradle.kts` (inclure `:app-android`), `gradle/libs.versions.toml` (tv-material, navigation-compose, paging-compose, coil3, material-icons-extended), `.github/workflows/core.yml` (`:app-android:testDebugUnitTest :app-android:assembleDebug`)
- Test : `app-android/src/test/kotlin/app/improvedtv/ui/theme/ThemeTest.kt` ; test sur appareil `app-android/src/androidTest/kotlin/app/improvedtv/LaunchTest.kt`

**Interfaces :**
- Produit :
```kotlin
class AppContainer(context: Context) {
    val db: ImprovedTVDatabase                       // DriverFactory(context) en WAL
    val playlists: PlaylistService; val catalogStore: CatalogStore; val epgStore: EpgStore
    val filter: CategoryFilter; val languages: LanguageSettings; val userData: UserDataStore
    val sync: SyncCoordinator; val player: PlayerController   // (tâche 8)
    val appScope: CoroutineScope                     // SupervisorJob + Dispatchers.IO
}
object NuitBleutee { val Background = Color(0xFF0F1115); val Panel = Color(0xFF151A23); val Selected = Color(0xFF22304A)
                     val Focus = Color(0xFF2B3A57); val FocusOutline = Color(0xFF6FA0FF); val Accent = Color(0xFF4F8CFF)
                     val Text = Color(0xFFE8E8EA); val TextSecondary = Color(0xFF9AA0AA) }
object AppIcons { val Search; val Settings; val List; val Guide; val Audio; val Subtitles; val Star; val StarBorder; val Play; val Pause; val Replay10; val Forward10; val Refresh }   // Icons.Rounded.*
```
Au démarrage : `Maintenance.cleanOrphans(…)` sur `appScope`, puis `sync.refreshIfNeeded(active)` s'il y a une playlist active.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
// ThemeTest (JVM)
@Test fun paletteMatchesSpec() = assertEquals(0xFF4F8CFF.toInt(), NuitBleutee.Accent.toArgb())
@Test fun noEmojiInStrings()   // parcourt res/values/strings.xml : aucun caractère hors du plan multilingue de base ni dans les plages emoji
// LaunchTest (appareil) : base vide → l'écran « Ajouter une playlist » est affiché (onNodeWithText("Ajouter une playlist"))
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** `./gradlew :app-android:testDebugUnitTest`.
- [ ] **Étape 3 : implémenter.** Manifeste :
  - `android:fullBackupContent` et `android:dataExtractionRules` excluent `sharedpref/secrets.xml` ;
  - HTTP en clair autorisé, comme la sonde ;
  - `LEANBACK_LAUNCHER` et bannière.

  Le thème Material 3 sombre est construit sur `NuitBleutee` ; le thème TV utilise `androidx.tv.material3`.
- [ ] **Étape 4 : vérifier.** `./gradlew :app-android:testDebugUnitTest :app-android:assembleDebug` → PASS. Si le Pixel est branché : `./gradlew :app-android:connectedDebugAndroidTest` → PASS.
- [ ] **Étape 5 : commit** — `feat(app): module Android, conteneur, thème Nuit bleutée et lancement`

---

### Task 6: premier lancement et playlists

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/playlist/PlaylistForm.kt` (validation commune)
- Créer, dans `app-android/src/main/kotlin/app/improvedtv/feature/playlist/` :
  - `AddPlaylistViewModel.kt`, `AddPlaylistScreen.kt` ;
  - `PlaylistsViewModel.kt`, `PlaylistsScreen.kt` ;
  - `SyncProgressScreen.kt`.
- Test : `core/src/commonTest/.../playlist/PlaylistFormTest.kt`, `app-android/src/test/.../feature/playlist/AddPlaylistViewModelTest.kt`, `PlaylistsViewModelTest.kt`

**Interfaces :**
- Produit :
```kotlin
// cœur
data class PlaylistFormState(val name: String, val address: String, val username: String, val password: String)
object PlaylistForm {
    fun onAddressPasted(state: PlaylistFormState, pasted: String): PlaylistFormState   // remplit serveur/identifiant/mot de passe
    fun problem(state: PlaylistFormState): String?                                       // messages champ par champ (cf. sonde)
}
// app
class AddPlaylistViewModel(container: AppContainer) : ViewModel() {
    val form: StateFlow<PlaylistFormState>; val status: StateFlow<AddStatus>   // Editing, Checking, Rejected(msg), Loading(SyncState), Ready
    fun onAddress(v: String); fun onName(v: String); fun onUsername(v: String); fun onPassword(v: String); fun submit()
}
class PlaylistsViewModel(container: AppContainer) : ViewModel() {
    val playlists: StateFlow<List<SavedPlaylist>>; fun select(id: Long); fun requestDelete(id: Long); fun confirmDelete(); fun cancelDelete()
}
```
`submit` enchaîne :
1. `XtreamClient.authenticate` ;
2. `Success` → `PlaylistService.add`, la playlist devient active, puis `sync.refreshAll` ;
3. passage à `Ready` dès que `liveReady` est vrai : l'app ouvre le direct, le reste continue en arrière-plan.

Les champs portent `ContentType.Username` et `ContentType.Password` (Bitwarden). Le nom par défaut est l'hôte du serveur.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun pastingPlaylistUrlFillsFields() { val s = PlaylistForm.onAddressPasted(empty, "http://d.tld/get.php?username=u&password=p&type=m3u_plus"); assertEquals("u", s.username); assertEquals("p", s.password); assertEquals("d.tld", s.name) }
@Test fun problemPerField() = assertEquals("Identifiant manquant. Mot de passe manquant.", PlaylistForm.problem(PlaylistFormState("A", "http://d.tld", "", "")))
// AddPlaylistViewModelTest (Dispatchers.setMain, MockEngine, base JDBC)
@Test fun rejectedCredentialsShowMessageAndSaveNothing()   // auth 0 → Rejected("Identifiant ou mot de passe refusé."), aucune playlist
@Test fun successSavesPlaylistAndBecomesReadyWhenLiveLoaded()
// PlaylistsViewModelTest
@Test fun deleteNeedsConfirmation()                       // requestDelete puis cancelDelete → playlist toujours là
@Test fun selectSwitchesActivePlaylist()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter les ViewModels, puis les écrans** (téléphone et télé : mêmes champs, boutons focusables, clavier système).
- [ ] **Étape 4 : vérifier.** Tests JVM → PASS. **Test Pixel** (annoncé à l'utilisateur) : ajout d'une vraie playlist, avec Bitwarden. On vérifie que l'app s'ouvre sur le direct pendant que films et séries chargent.
- [ ] **Étape 5 : commit** — `feat(app): premier lancement, playlists et progression du chargement`

---

### Task 7: données du direct (catégories, chaînes paginées, en cours, favoris)

**Fichiers :**
- Modifier : `Catalog.sq` (`itemsByIds`), `CatalogStore.kt` (`itemsByIds`, pagination à génération figée), `CategoryFilter.kt` (`hidden(…)`)
- Créer : `app-android/src/main/kotlin/app/improvedtv/feature/live/LiveViewModel.kt`, `ChannelPagingSource.kt`
- Test : `core/src/jvmTest/.../catalog/CatalogStoreTest.kt` (cas ajoutés), `app-android/src/test/.../feature/live/LiveViewModelTest.kt`, `ChannelPagingSourceTest.kt`

**Interfaces :**
- Produit :
```kotlin
// cœur
fun CatalogStore.items(playlistId: Long, kind: CatalogKind, categoryId: String, offset: Long, limit: Long, generation: Long): List<ItemRow>  // génération imposée
fun CatalogStore.itemsByIds(playlistId: Long, kind: CatalogKind, ids: List<Long>): List<ItemRow>                                           // ordre de ids, par paquets de 500
fun CategoryFilter.hidden(playlistId: Long, kind: CatalogKind): List<CategoryView>
// app
sealed interface LiveCategory { data object Favorites : LiveCategory; data class Normal(val view: CategoryView) : LiveCategory; data object ToSort : LiveCategory }
data class ChannelRow(val item: ItemRow, val name: DisplayName, val now: ProgrammeRow?, val isFavorite: Boolean)
class LiveViewModel(container: AppContainer) : ViewModel() {
    val categories: StateFlow<List<LiveCategory>>          // Favoris (si non vide), catégories montrées, « À trier (n) » (si n > 0)
    val selected: StateFlow<LiveCategory>                  // restauré depuis Setting « live.lastCategory.<playlist> »
    val channels: Flow<PagingData<ChannelRow>>             // « en cours » rempli par lots (EpgStore.nowNext)
    fun select(category: LiveCategory); fun toggleFavorite(itemId: Long)
}
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun pagesKeepTheirGenerationDuringRefresh()   // page 1 lue en génération 1 ; commit d'une génération 2 ; page 2 demandée avec la génération 1 → suite cohérente, sans doublon ni trou
@Test fun itemsByIdsKeepsRequestedOrder()
@Test fun hiddenListsLanguageHiddenAndUserHidden()
// LiveViewModelTest
@Test fun favoritesFirstThenShownThenToSort()
@Test fun lastCategoryRestored()                    // select(FR | Info) ; nouveau ViewModel → selected == FR | Info
@Test fun rowsHaveCleanNameAndNowProgramme()        // « FR| TF1 FHD » → DisplayName("TF1","FHD") ; now.title == "Le JT"
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
  - `ChannelPagingSource` fige la génération courante à sa création. Un nouveau rechargement crée une nouvelle source (`invalidate`) quand le coordinateur passe à `Idle`.
  - Taille de page : 50. Les lignes « en cours » sont obtenues en un seul appel `nowNext` par page.
- [ ] **Étape 4 : suites** → PASS.
- [ ] **Étape 5 : commit** — `feat(app): données du direct (catégories, pagination stable, en cours, favoris)`

---

### Task 8: lecteur partagé et calage de cadence

**Fichiers :**
- Déplacer de la sonde vers `app-android/src/main/kotlin/app/improvedtv/player/` : `FrameRateEstimator.kt`, `DisplayModeSelector.kt` (et leurs tests), `TechInfo` (extrait de `TechOverlay.kt`). La sonde garde ses copies.
- Créer : `player/PlayerController.kt`, `player/FrameRatePolicy.kt`, `player/PlayerSettings.kt`
- Test : `app-android/src/test/.../player/FrameRatePolicyTest.kt`, `PlayerControllerTest.kt` (fausse usine de lecteurs) ; test sur appareil `player/PlayerControllerDeviceTest.kt`

**Interfaces :**
- Produit :
```kotlin
enum class ViewMode { PREVIEW, FULLSCREEN }
data class NowPlaying(val itemId: Long, val title: String, val url: String)
class PlayerController(context: Context, settings: PlayerSettings, private val playerFactory: (Context) -> Player = …) {
    val nowPlaying: StateFlow<NowPlaying?>; val techInfo: StateFlow<TechInfo>; val error: StateFlow<String?>   // code d'erreur seulement
    fun play(item: NowPlaying)          // même item déjà en cours → ne rouvre rien
    fun attach(surface: SurfaceView, mode: ViewMode); fun stop()
    fun onAppBackground(); fun onAppForeground()
}
object FrameRatePolicy {
    /** Mode d'affichage à demander, ou null pour ne rien changer. */
    fun target(mode: ViewMode, enabled: Boolean, fps: Float?, current: DisplayModeInfo, modes: List<DisplayModeInfo>, original: DisplayModeInfo): DisplayModeInfo?
}
class PlayerSettings(db: ImprovedTVDatabase) { var previewEnabled: Boolean; var frameRateMatching: Boolean; var liveFormat: OutputFormat }
// stockés dans la table Setting (requêtes getSetting/putSetting de Language.sq) ; défauts : true, true, TS
```
Règles :
- **TS puis M3U8** : en cas d'erreur avant la première image, on retente une seule fois en `M3U8`.
- **Reconnexion** : en cas d'arrêt du flux du direct en cours de lecture, jusqu'à 3 nouvelles tentatives, espacées de 2 s.
- **Son non pris en charge** : si aucune piste audio n'est sélectionnable, `error` vaut `"AUDIO_UNSUPPORTED"`, et l'interface affiche le message de la spec.
- **Mode d'origine** : à la sortie de l'app (`onStop` de l'activité), le mode d'affichage d'origine est redemandé (`preferredDisplayModeId = 0`).

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun neverSwitchesInPreview() = assertNull(FrameRatePolicy.target(ViewMode.PREVIEW, true, 25f, m60, modes, m60))
@Test fun switchesInFullscreen() = assertEquals(m50, FrameRatePolicy.target(ViewMode.FULLSCREEN, true, 25f, m60, modes, m60))
@Test fun keepsModeBackInPreview() = assertNull(FrameRatePolicy.target(ViewMode.PREVIEW, true, 30f, m50, modes, m60))
@Test fun disabledRestoresOriginal() = assertEquals(m60, FrameRatePolicy.target(ViewMode.FULLSCREEN, false, 25f, m50, modes, m60))
// PlayerControllerTest (fausse usine qui compte les préparations)
@Test fun previewThenFullscreenUsesOneStream()      // play(x) ; attach(preview) ; attach(fullscreen) → 1 seule préparation
@Test fun tsFailureRetriesOnceInM3u8()              // erreur avant 1re image → 2e préparation en .m3u8, pas de 3e
@Test fun backgroundStopsAudio()                    // onAppBackground → lecteur en pause
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
  - Le contrôleur garde une instance de lecteur et change seulement la surface vidéo (`setVideoSurfaceView`).
  - La bascule d'affichage est demandée par l'activité via `preferredDisplayModeId` : le contrôleur expose le mode cible, l'activité l'applique.
- [ ] **Étape 4 : vérifier.** Tests JVM → PASS. **Test Pixel** : aperçu puis plein écran sans coupure, app mise en arrière-plan (son coupé), retour.
- [ ] **Étape 5 : commit** — `feat(app): lecteur partagé, nouvel essai en M3U8, reconnexion et calage de cadence`

---

### Task 9: direct sur téléphone (version B) et lecteur plein écran téléphone

**Fichiers :**
- Créer :
  - `feature/live/phone/LivePhoneScreen.kt`, `ChannelRowPhone.kt`, `CategorySelector.kt` ;
  - `player/phone/LivePlayerPhoneScreen.kt` ;
  - `core/src/commonMain/kotlin/app/improvedtv/core/catalog/Zapper.kt`.
- Test : `core/src/commonTest/.../catalog/ZapperTest.kt` ; test sur appareil `feature/live/phone/LivePhoneScreenTest.kt`

**Interfaces :**
- Consomme : `LiveViewModel` (tâche 7), `PlayerController` (tâche 8), `AppIcons` et `NuitBleutee` (tâche 5).
- Produit :
```kotlin
object Zapper { fun next(ids: List<Long>, current: Long): Long; fun previous(ids: List<Long>, current: Long): Long }   // boucle aux extrémités
```
- Écran du direct : en-tête (titre, loupe désactivée jusqu'au plan 1c-2, engrenage) et onglets Direct, Films, Séries. Les deux derniers affichent « Bientôt » jusqu'au 1c-2.
- Sélecteur de catégorie, liste B (logo ou tuile d'initiales, nom nettoyé, badge, « en ce moment » et barre de progression), tirer pour recharger.
- Un appui sur une chaîne ouvre le plein écran.
- Plein écran téléphone :
  - un appui affiche les commandes : chaîne précédente et suivante, icônes liste, programme TV (désactivée jusqu'au 1c-2), audio, sous-titres, favori, options ;
  - un glissement vertical change de chaîne ;
  - pas de pause sur le direct.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun nextWrapsAround() = assertEquals(1L, Zapper.next(listOf(1, 2, 3), 3))
@Test fun previousWrapsAround() = assertEquals(3L, Zapper.previous(listOf(1, 2, 3), 1))
@Test fun unknownCurrentStartsAtFirst() = assertEquals(1L, Zapper.next(listOf(1, 2, 3), 99))
// LivePhoneScreenTest (appareil, base préremplie, faux lecteur)
@Test fun rowShowsCleanNameBadgeAndNow()       // « TF1 », « FHD », « Le JT de 20h »
@Test fun tapOpensFullscreenOnThatChannel()
@Test fun swipeUpZapsToNextChannel()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 : vérifier.** Tests → PASS. **Test Pixel** avec la vraie playlist : lisibilité, fluidité du défilement, zapping, absence d'emoji.
- [ ] **Étape 5 : commit** — `feat(app): direct sur téléphone et lecteur plein écran`

---

### Task 10: direct sur télé (trois colonnes, aperçu, fiche)

**Fichiers :**
- Créer : `feature/live/tv/LiveTvScreen.kt`, `CategoryColumn.kt`, `ChannelColumn.kt`, `ChannelSheet.kt`, `LiveTvState.kt`
- Test : `app-android/src/test/.../feature/live/tv/LiveTvStateTest.kt` ; test sur appareil `feature/live/tv/LiveTvScreenTest.kt` (rendu TV forcé, touches D-pad simulées)

**Interfaces :**
- Produit :
```kotlin
enum class TvKey { UP, DOWN, LEFT, RIGHT, CENTER, BACK, MENU }   // traduit depuis les KeyEvent Android
enum class TvFocus { CATEGORIES, CHANNELS, SHEET_VIDEO, SHEET_BUTTONS }
sealed interface TvAction { data class StartPreview(val itemId: Long) : TvAction; data object OpenFullscreen : TvAction; data object None : TvAction }
data class LiveTvTransition(val state: LiveTvState, val action: TvAction)
data class LiveTvState(val focus: TvFocus, val highlighted: Long?, val previewing: Long?)
object LiveTvKeys {
    /** Transition d'état pour une touche (CENTER, BACK, LEFT, RIGHT, UP, DOWN), sans effet de bord. */
    fun reduce(state: LiveTvState, key: TvKey): LiveTvTransition   // nouvel état + action (StartPreview(id) | OpenFullscreen | None)
}
```
Règles (spec §2) :
- naviguer ne lance rien ;
- **OK** sur une chaîne → `StartPreview(id)`, focus `SHEET_VIDEO` ;
- **OK** sur la vidéo → `OpenFullscreen` ;
- **bas** depuis la vidéo → `SHEET_BUTTONS` (Favori ; Programme TV désactivé jusqu'au 1c-2) ;
- **retour** ou **gauche** depuis la fiche → `CHANNELS`, l'aperçu continue ;
- **OK** sur une autre chaîne → nouvel aperçu ;
- réglage « aperçu désactivé » : **OK** sur une chaîne → `OpenFullscreen` directement.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun navigatingStartsNothing() = assertEquals(None, reduce(onChannels(1), TvKey.DOWN).action)
@Test fun firstOkStartsPreviewAndFocusesVideo() { val t = reduce(onChannels(1), TvKey.CENTER); assertEquals(StartPreview(1), t.action); assertEquals(TvFocus.SHEET_VIDEO, t.state.focus) }
@Test fun okOnVideoOpensFullscreen() = assertEquals(OpenFullscreen, reduce(onVideo(previewing = 1), TvKey.CENTER).action)
@Test fun downFromVideoGoesToButtons()
@Test fun backFromSheetKeepsPreview() { val t = reduce(onVideo(previewing = 1), TvKey.BACK); assertEquals(TvFocus.CHANNELS, t.state.focus); assertEquals(1L, t.state.previewing) }
@Test fun previewDisabledOkGoesFullscreen()
// LiveTvScreenTest (appareil)
@Test fun focusStaysOnSameChannelWhenNowLinesUpdate()   // point de vigilance n° 1
@Test fun toSortEntryListsUnsortedCategoriesWithShowHide()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter** avec `androidx.tv.material3`. Focus explicite (`FocusRequester`) par colonne ; la fiche affiche le programme en cours et le suivant de la chaîne surlignée ; `SurfaceView` de l'aperçu rattachée au `PlayerController`.
- [ ] **Étape 4 : vérifier.** Tests → PASS. Le test sur appareil tourne sur le Pixel (rendu TV forcé). **Séance Xiaomi Box à proposer** si elle est disponible (spec §9).
- [ ] **Étape 5 : commit** — `feat(app): direct sur télé — trois colonnes, aperçu au premier OK, fiche de la chaîne`

---

### Task 11: lecteur plein écran du direct sur télé

**Fichiers :**
- Créer : `player/tv/LivePlayerTvScreen.kt`, `player/tv/ZapBanner.kt`, `player/tv/ChannelOverlay.kt`, `player/tv/ActionRow.kt`, `player/OptionsPanel.kt`, `player/tv/LivePlayerTvKeys.kt`
- Test : `app-android/src/test/.../player/tv/LivePlayerTvKeysTest.kt` ; test sur appareil `player/tv/LivePlayerTvScreenTest.kt`

**Interfaces :**
- Produit :
```kotlin
enum class LiveOverlay { NONE, BANNER, CHANNEL_LIST, ACTIONS, OPTIONS }
sealed interface PlayerAction { data object ZapNext : PlayerAction; data object ZapPrevious : PlayerAction; data object Close : PlayerAction; data object None : PlayerAction }
data class LivePlayerTransition(val overlay: LiveOverlay, val action: PlayerAction)
object LivePlayerTvKeys { fun reduce(overlay: LiveOverlay, key: TvKey): LivePlayerTransition }   // TvKey : tâche 10
```
Règles :
- **haut / bas** sans surimpression → `ZapPrevious` / `ZapNext` et `BANNER` pendant 3 s ;
- **OK** → `CHANNEL_LIST` ;
- **droite** ou **Menu** → `ACTIONS` : rangée d'icônes (liste, programme TV désactivé jusqu'au 1c-2, audio, sous-titres, favori, options), **libellé de l'icône sélectionnée affiché au-dessus** ;
- *Options* → `OPTIONS` : format d'image (Ajusté / Remplir / 16:9 / 4:3), calage de cadence, relancer le flux, infos techniques ;
- **retour** : ferme la surimpression ouverte, sinon revient aux trois colonnes (aperçu conservé).

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun upDownZapWithBanner() { val t = reduce(LiveOverlay.NONE, TvKey.DOWN); assertEquals(ZapNext, t.action); assertEquals(LiveOverlay.BANNER, t.overlay) }
@Test fun okOpensChannelList()
@Test fun rightOpensActions()
@Test fun backClosesOverlayThenLeaves() { assertEquals(LiveOverlay.NONE, reduce(LiveOverlay.ACTIONS, TvKey.BACK).overlay); assertEquals(Close, reduce(LiveOverlay.NONE, TvKey.BACK).action) }
// LivePlayerTvScreenTest (appareil)
@Test fun selectedIconShowsItsLabel()
@Test fun audioTrackSwitchesFromActions()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 : vérifier.** Tests → PASS.
- [ ] **Étape 5 : commit** — `feat(app): lecteur du direct sur télé — zapping, bandeau, liste par-dessus, icônes, options`

---

### Task 12: réglages (langues, lecteur, rechargement)

**Fichiers :**
- Créer : `feature/settings/SettingsScreen.kt`, `LanguagesViewModel.kt`, `LanguagesScreen.kt`, `PlayerSettingsScreen.kt`
- Test : `app-android/src/test/.../feature/settings/LanguagesViewModelTest.kt`

**Interfaces :**
- Produit :
```kotlin
class LanguagesViewModel(container: AppContainer) : ViewModel() {
    val kept: StateFlow<Set<String>>; val available: StateFlow<List<Language>>
    val toSort: StateFlow<List<CategoryView>>; val hidden: StateFlow<List<CategoryView>>   // toutes sortes confondues, avec la sorte
    fun setKept(codes: Set<String>)                         // puis sync.refreshGuide(active)
    fun show(kind: CatalogKind, categoryId: String); fun hide(kind: CatalogKind, categoryId: String); fun reset(kind: CatalogKind, categoryId: String)
}
```
Réglages : *Playlists* (tâche 6), *Langues*, *Lecteur* (aperçu, calage de cadence, format du direct), *Recharger maintenant* (`sync.refreshAll`, indicateur discret).

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun showingAToSortCategoryMovesIt()        // show → absente de toSort, présente dans les catégories montrées
@Test fun hiddenIncludesWronglyHiddenUppercaseNames()   // « AL PACINO » (détecté albanais) apparaît dans hidden et peut être montrée
@Test fun changingKeptLanguagesReloadsGuide()   // setKept → sync.refreshGuide appelé (faux coordinateur)
```
- [ ] **Étape 2 : vérifier qu'ils échouent.**
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 : vérifier.** Tests → PASS. **Test Pixel** : la section « Masquées » sur les vrais noms du fournisseur (point de vigilance de la phase 1a).
- [ ] **Étape 5 : commit** — `feat(app): réglages des langues (à trier, masquées), du lecteur et rechargement`

---

### Task 13: CI, séance de test et bilan

**Fichiers :**
- Créer : `docs/phase-1c1-bilan.md`

- [ ] **Étape 1 : suite locale complète.** `./gradlew :core:jvmTest :core:testAndroidHostTest :app-android:testDebugUnitTest :app-android:assembleDebug :probe-android:assembleDebug` → PASS ; tests sur appareil (`:core:connectedAndroidDeviceTest :app-android:connectedDebugAndroidTest`) sur le Pixel → PASS.
- [ ] **Étape 2 : pousser, CI verte** (jobs `linux` et `apple`).
- [ ] **Étape 3 : séance de test Pixel complète avec l'utilisateur** (annoncée) : premier lancement réel, direct, zapping, réglages. Noter les retours.
- [ ] **Étape 4 : bilan** : ce qui est livré, les mesures, les décisions prises en route, les points reportés (plan 1c-2 et séance Xiaomi Box).
- [ ] **Étape 5 : commit** — `docs: bilan de la phase 1c-1`
