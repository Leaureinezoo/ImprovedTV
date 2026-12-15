# Écran Playlists, chargements bloquants, code de protection, tri des langues — plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal :** un écran central « Playlists », des chargements manuels bloquants à étapes cochées, un code de protection à
deux niveaux par playlist, et un tri des langues refait (quatre listes, réglage des catégories sans langue).

**Architecture :** le cœur KMP garde le modèle actuel (langue détectée = automatique, `CategoryDecision` = manuel) et
gagne : un état de chargement par étape, une règle de visibilité sans « à trier », la protection d'une playlist.
L'app Android (Compose, Compose for TV) réutilise `ReloadScreen` (chargement bloquant), `PlaylistsScreen` (écran
central) et refait `LanguagesScreen` en un écran et cinq sous-écrans.

**Tech Stack :** Kotlin Multiplatform (core), SQLDelight 2.4.1 (schéma 3 → 4), Android Compose / tv-material,
javax.crypto (PBKDF2) côté app, tests JVM (kotlin.test, runTest) et tests sur appareil (Pixel, compose-ui-test).

**Spec :** `docs/superpowers/specs/2026-12-15-playlists-code-langues-design.md` (et `2026-12-14-phase-1c-app-android-design.md` §12).
Maquettes validées : `.superpowers/brainstorm/langues/langues.html`.

**Branche :** `phase-1c2` (pas encore fusionnée ; l'utilisateur teste cette branche). Ledger : nouvel espace de ce plan.

## Global Constraints

- Les données existantes sont conservées à la mise à jour : playlists, favoris, reprises, choix Montrer/Cacher.
- Identifiants et code jamais en clair dans les journaux, les messages, la base ; le code n'est jamais stocké, seulement
  son empreinte PBKDF2 salée.
- Textes de l'interface en français, vouvoiement exclu (tutoiement comme le reste de l'app) ; aucun emoji ni symbole
  dans les textes (`ThemeTest.noEmojiInStrings`) : coche, cadenas, effacement = icônes.
- Tout est utilisable à la télécommande (Compose for TV, `TvInputMode` dans les tests).
- Tests d'abord : chaque test est vu en échec avant l'implémentation. Tests sur appareil : `./gradlew :app-android:connectedDebugAndroidTest` sur le Pixel (app de test `app.improvedtv.debug`).
- Base de test JVM : 999 variables SQL au plus par requête.
- Commits : auteur noreply GitHub, message terminé par `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. **App tuée en plein chargement manuel** : au lancement suivant, la playlist active est incomplète → chargement
   bloquant, jamais une app à moitié vide. → Tâche 3, `startupWithIncompleteActivePlaylistRunsManualLoad`.
2. **Fournisseur sans guide (xmltv.php en 404) ou aucune chaîne avec identifiant de guide** : étape « Guide TV »
   « indisponible », la playlist s'ouvre. → Tâche 1, `missingGuideIsUnavailableNotFailure`, `noGuideChannelIsUnavailable`.
3. **Contrôle parental et retour dans l'app après plus d'1 minute** : le code est redemandé. → Tâche 5,
   `parentalPlaylistLocksAfterOneMinuteInBackground`.
4. **Codes faux puis redémarrage de l'app** : l'attente de 30 s tient malgré le redémarrage. → Tâche 4,
   `lockoutSurvivesRestart`.
5. **Recherche, « Ajoutés récemment » et guide** suivent la même visibilité que les listes (catégories sans langue
   cachées par défaut, choix manuels). → Tâche 6, `searchAndGuideFollowNoLanguageSetting`.

---

### Task 1 : état de chargement par étape, guide « indisponible », playlist complète (cœur)

**Files :**
- Modify : `core/src/commonMain/kotlin/app/improvedtv/core/sync/SyncCoordinator.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/epg/EpgSync.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/sync/SyncCoordinatorTest.kt` (existant), `core/src/jvmTest/kotlin/app/improvedtv/core/epg/EpgSyncTest.kt` (existant)

**Interfaces :**
- Produces :
```kotlin
enum class StepStatus { PENDING, RUNNING, DONE, UNAVAILABLE, FAILED }
data class StepProgress(val status: StepStatus, val reason: String? = null)
sealed interface SyncState {
    data object Idle : SyncState
    data class Running(val step: SyncStep, val liveReady: Boolean, val steps: Map<SyncStep, StepProgress> = emptyMap()) : SyncState
    data class Failed(val reason: String, val steps: Map<SyncStep, StepProgress> = emptyMap()) : SyncState {
        val failedSteps: Set<SyncStep> get() = steps.filterValues { it.status == StepStatus.FAILED }.keys
    }
}
data class EpgSyncReport(val programmeCount: Int, val skippedCount: Int, val durationMs: Long, val unavailable: Boolean = false)
fun SyncCoordinator.isComplete(playlistId: Long): Boolean   // méthode de la classe
fun SyncCoordinator.lastLoadedAt(playlistId: Long): Long?    // plus ancien syncedAt des quatre parties, null si incomplète
```
Règles :
- `steps` ne contient que les étapes demandées ; un échec n'arrête pas les suivantes (inchangé).
- Guide **indisponible** (pas une erreur) : réponse HTTP 404 ou 410 de `xmltv.php`, ou aucune chaîne montrée avec un
  identifiant de guide. `EpgSync` enregistre alors un état de guide à 0 programme (`commitGeneration(…, 0)`) et
  renvoie `unavailable = true`. Toute autre erreur reste un échec.
- **Complète** : les trois états du catalogue (LIVE, MOVIE, SERIES) et l'état du guide existent.

- [ ] **Étape 1 : tests qui échouent**
```kotlin
@Test fun stepsReportedOneByOne()                 // Running.steps : LIVE DONE avant que GUIDE passe RUNNING
@Test fun failureMarksTheStepAndOthersContinue()  // films en erreur → Failed.failedSteps == setOf(MOVIES), SERIES DONE
@Test fun missingGuideIsUnavailableNotFailure()   // xmltv 404 → Idle, guide UNAVAILABLE, epgStore.state != null
@Test fun noGuideChannelIsUnavailable()           // aucune chaîne avec epg_channel_id → UNAVAILABLE, état écrit
@Test fun completeOnlyWhenEveryStepSucceededOnce()// après LIVE seul : false ; après les quatre : true ; lastLoadedAt = min des syncedAt
```
- [ ] **Étape 2 :** `./gradlew :core:jvmTest` → les nouveaux tests échouent (compilation puis assertions).
- [ ] **Étape 3 : implémenter** dans `SyncCoordinator.run` (carte des étapes mise à jour à chaque transition) et `EpgSync.refreshLocked`.
- [ ] **Étape 4 :** `./gradlew :core:jvmTest :core:testAndroidHostTest` → PASS.
- [ ] **Étape 5 : commit** — `feat(core): état de chargement par étape, guide indisponible, playlist complète`

---

### Task 2 : chargements manuels bloquants

**Files :**
- Modify : `app-android/src/main/kotlin/app/improvedtv/AppContainer.kt`, `app-android/src/main/kotlin/app/improvedtv/ui/ReloadScreen.kt`, `app-android/src/main/kotlin/app/improvedtv/ui/Root.kt`, `app-android/src/main/kotlin/app/improvedtv/feature/playlist/AddPlaylistViewModel.kt`, `app-android/src/main/kotlin/app/improvedtv/feature/playlist/AddPlaylistScreen.kt`
- Delete si inutilisé : `feature/playlist/SyncProgressScreen.kt`
- Test : `app-android/src/test/kotlin/app/improvedtv/ManualLoadTest.kt` ; appareil `app-android/src/androidTest/kotlin/app/improvedtv/ui/ManualLoadScreenTest.kt`

**Interfaces :**
- Consumes : `SyncState`, `StepProgress`, `SyncCoordinator.refresh(id, steps)` (tâche 1).
- Produces (AppContainer) :
```kotlin
data class ManualLoad(val playlistId: Long, val title: String, val steps: Set<SyncStep>, val state: SyncState)
val manualLoad: StateFlow<ManualLoad?>          // non nul : l'écran bloquant couvre l'app
fun startManualLoad(playlistId: Long, steps: Set<SyncStep> = SyncStep.entries.toSet()): Job?
fun retryManualLoad(): Job?                       // relance seulement Failed.failedSteps
fun leaveManualLoadToPlaylists()                  // efface manualLoad, montre l'écran Playlists (tâche 3)
```
Remplacent `manualReload`, `reloadNow()`, `continueReloadInBackground()`. `manualLoad` reste non nul après un échec
(jusqu'à « Réessayer » ou « Playlists ») et devient nul quand toutes les étapes demandées sont DONE ou UNAVAILABLE.
`ReloadScreen(load: ManualLoad, onRetry, onPlaylists)` : titre « Chargement de « {title} » », une ligne par étape
demandée (en attente, en cours, cochée, « indisponible », en échec avec la raison) ; retour sans effet
(`BackHandler` qui consomme) ; boutons « Réessayer » et « Playlists » seulement en échec ; plus de « Continuer en
arrière-plan ». Ajout d'une playlist : après l'authentification et l'enregistrement, `startManualLoad(id)` (les
quatre étapes) ; l'ancien enchaînement « direct puis le reste en arrière-plan » disparaît. Réglages > « Recharger
maintenant » appelle `startManualLoad(activeId)`.

- [ ] **Étape 1 : tests qui échouent**
```kotlin
// ManualLoadTest (JVM, TestApp)
@Test fun manualLoadBlocksUntilAllStepsDone()        // manualLoad non nul pendant, nul après ; tous les DONE
@Test fun failedManualLoadStaysUntilRetry()          // films en erreur → manualLoad.state is Failed, toujours non nul
@Test fun retryRerunsOnlyFailedSteps()               // après correction du fournisseur : seule l'action films est rappelée
@Test fun leavingToPlaylistsClearsTheLoad()          // leaveManualLoadToPlaylists → manualLoad nul, showPlaylists vrai
@Test fun addingAPlaylistRunsAManualLoadOfAllSteps() // AddPlaylistViewModel → startManualLoad avec les quatre étapes
// ManualLoadScreenTest (Pixel)
@Test fun backDoesNothingDuringALoad()               // fournisseur ralenti : retour → l'écran reste
@Test fun failureShowsRetryAndPlaylistsOnly()        // pas de « Continuer en arrière-plan »
```
- [ ] **Étape 2 :** JVM puis appareil → échecs attendus.
- [ ] **Étape 3 : implémenter.**
- [ ] **Étape 4 :** suites JVM et tests sur appareil → PASS (mettre à jour `SettingsScreensTest.reloadNowShowsALoadingScreen`, qui attendait « Continuer en arrière-plan »).
- [ ] **Étape 5 : commit** — `feat(app): chargements manuels bloquants, étapes cochées`

---

### Task 3 : écran Playlists (central)

**Files :**
- Modify : `feature/playlist/PlaylistsScreen.kt`, `feature/playlist/PlaylistsViewModel.kt`, `ui/Root.kt`, `AppContainer.kt` (`startup`)
- Test : `app-android/src/test/kotlin/app/improvedtv/feature/playlist/PlaylistsViewModelTest.kt` (existant) ; appareil `feature/playlist/PlaylistsScreenTest.kt`

**Interfaces :**
- Consumes : `isComplete`, `lastLoadedAt` (tâche 1) ; `startManualLoad`, `leaveManualLoadToPlaylists` (tâche 2).
- Produces :
```kotlin
data class PlaylistRow(val id: Long, val name: String, val active: Boolean, val status: String)   // la tâche 5 ajoute `protection`
// status : « Active · chargée il y a 2 h », « Chargée il y a 3 j », « Chargement incomplet : … », « Jamais chargée »
class PlaylistsViewModel { val rows: StateFlow<List<PlaylistRow>>; fun open(id: Long); fun retry(id: Long) /* + existants */ }
val AppContainer.showPlaylists: StateFlow<Boolean>; fun AppContainer.closePlaylists()
```
Règles (spec 7.1) : `open` = complète et < 12 h → active, accueil ; complète et plus ancienne → active, accueil,
`refreshIfNeeded` en arrière-plan ; incomplète → active + `startManualLoad`. Écran affiché quand : aucune playlist
(vide + « Ajouter une playlist »), `showPlaylists`, Réglages > Playlists. Retour : accueil si une playlist est
ouverte, sinon sortie de l'app. `startup()` : playlist active incomplète → `startManualLoad` (bloquant) au lieu de
`refreshIfNeeded`.

- [ ] **Étape 1 : tests qui échouent**
```kotlin
@Test fun emptyHubOffersAdd()                                  // aucune playlist → rows vide ; Root montre Playlists (appareil)
@Test fun openCompleteFreshPlaylistOpensAtOnce()               // aucun startManualLoad
@Test fun openIncompletePlaylistRunsManualLoad()
@Test fun startupWithIncompleteActivePlaylistRunsManualLoad()  // Review Focus 1
@Test fun statusLineSaysWhatHappened()                         // « Chargement incomplet : … » après un échec
// appareil
@Test fun firstLaunchShowsPlaylistsWithAdd()
@Test fun failedLoadLeadsToPlaylists()                         // bouton « Playlists » de l'écran de chargement
```
- [ ] **Étape 2 → 4 :** échec, implémentation, PASS (JVM et appareil).
- [ ] **Étape 5 : commit** — `feat(app): écran Playlists central`

---

### Task 4 : protection d'une playlist (données, empreinte du code, essais)

**Files :**
- Create : `core/src/commonMain/sqldelight/migrations/3.sqm` (schéma 4), `app-android/src/main/kotlin/app/improvedtv/security/PinHasher.kt`, `app-android/src/main/kotlin/app/improvedtv/security/PlaylistProtection.kt`
- Modify : `core/src/commonMain/sqldelight/app/improvedtv/core/db/Playlist.sq`, `core/.../playlist/PlaylistRepository.kt` (`SavedPlaylist.protection`)
- Test : `core/src/jvmTest/.../db/MigrationTest.kt` (existant), `app-android/src/test/kotlin/app/improvedtv/security/PinHasherTest.kt`, `PlaylistProtectionTest.kt`

**Interfaces :**
- Produces :
```kotlin
enum class ProtectionLevel { NONE, PROTECTED, PARENTAL }          // core, colonne Playlist.protection TEXT NOT NULL DEFAULT 'NONE'
data class SavedPlaylist(…, val protection: ProtectionLevel = ProtectionLevel.NONE)
fun PlaylistRepository.setProtection(id: Long, level: ProtectionLevel)
object PinHasher { fun hash(pin: String): String; fun verify(pin: String, stored: String): Boolean }
// format « pbkdf2$120000$<sel base64>$<empreinte base64> », PBKDF2WithHmacSHA256, sel aléatoire 16 octets
sealed interface PinCheck { data object Ok : PinCheck; data class Wrong(val attemptsLeft: Int) : PinCheck; data class Locked(val secondsLeft: Long) : PinCheck }
class PlaylistProtection(repo: PlaylistRepository, secrets: SecretStore, nowEpochSeconds: () -> Long) {
    fun protect(id: Long, level: ProtectionLevel, pin: String)    // NONE interdit ici ; écrit l'empreinte (clé « playlist.<id>.pin »)
    fun check(id: Long, pin: String): PinCheck                     // 5 essais faux → Locked(30) ; compteur et fin d'attente gardés (« playlist.<id>.pinAttempts »)
    fun unprotect(id: Long, pin: String): PinCheck                 // Ok → niveau NONE, empreinte effacée
}
```
Suppression d'une playlist : efface aussi ses clés de code (dans `PlaylistService.delete`), sans demander le code.

- [ ] **Étape 1 : tests qui échouent**
```kotlin
@Test fun migration3to4AddsProtectionNone()        // base v3 avec une playlist → protection NONE, données intactes
@Test fun hashNeverContainsThePin()                // "1234" absent de hash("1234") ; deux hash du même code diffèrent
@Test fun verifyAcceptsRightRejectsWrong()
@Test fun fiveWrongCodesLockFor30Seconds()         // 5 × Wrong puis Locked(30) ; à +30 s Ok possible
@Test fun lockoutSurvivesRestart()                 // nouvelle instance PlaylistProtection : toujours Locked (Review Focus 4)
@Test fun unprotectNeedsTheCode()
@Test fun deletingAPlaylistNeedsNoCodeAndForgetsIt()
```
- [ ] **Étape 2 → 4 :** échec, implémentation, `./gradlew :core:jvmTest :core:testAndroidHostTest :app-android:testDebugUnitTest` → PASS.
- [ ] **Étape 5 : commit** — `feat: protection d'une playlist par un code (empreinte, essais limités)`

---

### Task 5 : code à l'écran (saisie, modification, contrôle parental)

**Files :**
- Create : `app-android/src/main/kotlin/app/improvedtv/security/PinPad.kt`, `security/PinScreen.kt`
- Modify : `feature/playlist/PlaylistsScreen.kt` (+ écran ou panneau « Modifier »), `PlaylistsViewModel.kt`, `ui/Root.kt`, `MainActivity.kt`, `AppContainer.kt`
- Test : appareil `app-android/src/androidTest/kotlin/app/improvedtv/security/PlaylistProtectionScreensTest.kt` ; JVM `security/ParentalLockTest.kt`

**Interfaces :**
- Consumes : `PlaylistProtection`, `ProtectionLevel`, `PinCheck` (tâche 4) ; `showPlaylists` (tâche 3).
- Produces :
```kotlin
class ParentalLock(nowMillis: () -> Long) {                   // dans AppContainer
    fun isUnlocked(id: Long): Boolean; fun unlock(id: Long); fun onAppBackground(); fun onAppForeground()
}   // retour au premier plan après plus de 60 000 ms → toutes les playlists PARENTAL reverrouillées
@Composable fun PinScreen(title: String, subtitle: String, onSubmit: (String) -> PinCheck, onSuccess: () -> Unit, onCancel: () -> Unit)
```
`PlaylistRow` gagne `val protection: ProtectionLevel`. Règles (spec 7.3) : Playlists montre le nom et une icône cadenas pour PROTECTED et PARENTAL, ni adresse ni
identifiant ; « Modifier » d'une playlist protégée demande le code ; « Modifier » propose « Aucune / Protégée /
Contrôle parental » et la saisie du code deux fois ; changer ou retirer demande le code actuel ; « Supprimer » sans
code. PARENTAL : code au lancement si active, à l'ouverture depuis Playlists, au retour après plus d'1 minute ;
annuler → Playlists. Tant qu'une playlist PARENTAL est ouverte : `FLAG_SECURE` sur la fenêtre. Télé : touches
chiffres de la télécommande acceptées, pavé à l'écran sinon ; touche effacer = icône.

- [ ] **Étape 1 : tests qui échouent**
```kotlin
// JVM
@Test fun parentalPlaylistLocksAfterOneMinuteInBackground()   // 59 s → déverrouillée ; 61 s → verrouillée (Review Focus 3)
// appareil
@Test fun parentalPlaylistAsksCodeAtLaunch()                  // bon code → accueil ; annuler → Playlists
@Test fun wrongCodeShowsAttemptsLeft()
@Test fun protectedPlaylistShowsOnlyItsName()                 // ni « d.tld » ni l'identifiant à l'écran
@Test fun editingAProtectedPlaylistAsksTheCode()
@Test fun deletingAProtectedPlaylistNeedsNoCode()
@Test fun secureFlagOnlyWhileParentalPlaylistOpen()
@Test fun tvRemoteDigitsEnterTheCode()                        // TvInputMode, touches 1 2 3 4
```
- [ ] **Étape 2 → 4 :** échec, implémentation, PASS.
- [ ] **Étape 5 : commit** — `feat(app): saisie du code, playlist protégée et contrôle parental`

---

### Task 6 : nouvelle règle de visibilité des catégories (cœur)

**Files :**
- Modify : `core/.../language/CategoryVisibility.kt`, `language/CountryCodes.kt`, `language/LanguageSettings.kt`, `catalog/CategoryFilter.kt`, `catalog/CatalogSearch.kt`, `catalog/CatalogStore.kt`, `epg/EpgSync.kt`, `sqldelight/.../Catalog.sq`
- Test : `CategoryVisibilityTest.kt`, `LanguageDetectorTest.kt`, `LanguageSettingsTest.kt`, `CategoryFilterTest.kt`, `CatalogStoreTest.kt` (existants)

**Interfaces :**
- Produces :
```kotlin
enum class Visibility { SHOWN, HIDDEN }                                     // TO_SORT disparaît
enum class VisibilitySource { AUTO, MANUAL }
object CategoryVisibility { fun resolve(language: String?, kept: Set<String>, noLanguageShown: Boolean, userDecision: Boolean?): Visibility }
data class FilteredCategory(val category: CategoryView, val visibility: Visibility, val source: VisibilitySource)
// CategoryFilter
fun list(playlistId: Long, kind: CatalogKind, visibility: Visibility, source: VisibilitySource): List<CategoryView>
fun counts(playlistId: Long): Map<Pair<Visibility, VisibilitySource>, Int>   // toutes sortes confondues
fun resetDecisions(playlistId: Long)                                         // existant
// LanguageSettings
fun noLanguageShown(): Boolean; fun setNoLanguageShown(shown: Boolean)       // défaut false (« Cachées »), clé « language.noLanguageShown »
fun setAllKept(all: Boolean)                                                 // toutes les langues des règles, ou aucune
fun resetToDefaults()                                                        // langues gardées par défaut (fr, en, us) + sans langue cachées
```
SQL (`recentlyAdded`, `search`, `shownEpgChannelIds`) : la condition devient
`(d.visible = 1 OR (d.visible IS NULL AND (c.language IN :keptLanguages OR (c.language IS NULL AND :noLanguageShown))))`.
`CountryCodes` : plus d'exception (`AMBIGUOUS` vide) — BE, CH, CA, LU, AF sont des pays reconnus (décision de
l'utilisateur). Version de détection 3 → reclassement une fois au lancement (mécanisme `consumeReclassifyPending`).
Écran « À trier » (direct, films, séries) et ses entrées retirés de `LiveViewModel` / `VodViewModel` (plus de
`LiveCategory.ToSort` / `VodCategory.ToSort`).

- [ ] **Étape 1 : tests qui échouent**
```kotlin
@Test fun noLanguageFollowsTheSetting()                 // resolve(null, …, noLanguageShown = false, null) == HIDDEN ; true → SHOWN
@Test fun manualChoiceWins()                            // decision true sur langue non gardée → SHOWN, source MANUAL
@Test fun ambiguousCountriesAreCountriesNow()           // « BE | RTBF » → "pays:be" ; « CA | Sports » → "pays:ca" ; « AF | Nollywood » → "pays:af"
@Test fun fourListsAndCounts()                          // catégories FR, DE, « Événements », une décision manuelle → comptes attendus
@Test fun setAllKeptChecksAndUnchecksEverything()
@Test fun resetToDefaultsRestoresFrEnUsAndHidesNoLanguage()
@Test fun searchAndGuideFollowNoLanguageSetting()       // « Événements » absent de la recherche et du guide, présent une fois montré (Review Focus 5)
@Test fun detectorVersion3ReclassifiesOnce()
```
- [ ] **Étape 2 → 4 :** échec, implémentation (mettre à jour les tests existants qui attendaient TO_SORT ou BE/CH/CA ambigus), `./gradlew :core:jvmTest :core:testAndroidHostTest :app-android:testDebugUnitTest` → PASS.
- [ ] **Étape 5 : commit** — `feat(core): visibilité des catégories sans « à trier », réglage des catégories sans langue`

---

### Task 7 : écran Langues refait

**Files :**
- Modify : `feature/settings/LanguagesScreen.kt`, `feature/settings/LanguagesViewModel.kt`, `ui/Root.kt` (routes des sous-écrans), `core/.../epg/EpgStore.kt` (`markStale`)
- Create : `feature/settings/LanguageListScreen.kt` (sélection des langues), `feature/settings/CategoryListScreen.kt` (les quatre listes)
- Test : `app-android/src/test/.../feature/settings/LanguagesViewModelTest.kt` (existant) ; appareil `feature/settings/LanguagesScreensTest.kt`

**Interfaces :**
- Consumes : `CategoryFilter.list`, `counts`, `LanguageSettings.setAllKept`, `resetToDefaults`, `noLanguageShown` (tâche 6) ; `startManualLoad` (tâche 2).
- Produces :
```kotlin
enum class CategoryList(val visibility: Visibility, val source: VisibilitySource, val title: String) {
    AUTO_SHOWN(SHOWN, AUTO, "Montrées automatiquement"), AUTO_HIDDEN(HIDDEN, AUTO, "Cachées automatiquement"),
    MANUAL_SHOWN(SHOWN, MANUAL, "Montrées manuellement"), MANUAL_HIDDEN(HIDDEN, MANUAL, "Cachées manuellement"),
}
class LanguagesViewModel {
    val summary: StateFlow<LanguagesSummary>          // langues sélectionnées (libellés), noLanguageShown, comptes des quatre listes
    fun categories(list: CategoryList, kind: CatalogKind, query: String): Flow<List<CategoryEntry>>
    fun toggle(entry: CategoryEntry)                  // liste AUTO → décision contraire (passe en MANUAL)
    fun cancel(entry: CategoryEntry)                  // liste MANUAL → décision effacée
    fun setKept(codes: Set<String>); fun setAllKept(all: Boolean); fun setNoLanguageShown(shown: Boolean)
    fun clearManualChoices(); fun resetToDefaults()
    fun onLeave()                                     // si la visibilité des catégories du direct a changé depuis l'ouverture : startManualLoad(active, setOf(GUIDE))
}                                                     // et guide des autres playlists marqué périmé
fun EpgStore.markStale(playlistId: Long)              // core : syncedAt du guide remis à 0 (rechargé à la prochaine ouverture, en arrière-plan)
```
Écrans (maquette validée) : principal (langues sélectionnées, réglage sans langue en deux boutons, quatre entrées
avec leur nombre, « Réinitialiser… ») ; langues sélectionnées (« Tout cocher », « Tout décocher », cochées d'abord) ;
liste de catégories (recherche, onglets Direct / Films / Séries avec leur nombre, langue ou « sans langue » sous le
nom, bouton « Montrer » / « Cacher » ou « Annuler » ; dans une liste manuelle, « serait montrée / cachée » sous le
nom) ; « Réinitialiser » : dialogue à deux choix, chacun confirmé. Les noms des pays reconnus s'affichent en clair
(« Afghanistan », pas « pays:afg ») : *choix laissé au constructeur*, via `Locale` côté Android.

- [ ] **Étape 1 : tests qui échouent**
```kotlin
@Test fun summaryCountsTheFourLists()
@Test fun hidingAnAutoShownCategoryMovesItToManualHidden()
@Test fun cancelReturnsToAutomatic()
@Test fun searchFiltersTheList()
@Test fun leavingAfterALiveChangeRunsAGuideLoad()       // startManualLoad(…, setOf(GUIDE)) ; sans changement du direct : rien
@Test fun leavingMarksOtherPlaylistsGuideStale()        // deuxième playlist : guide périmé, rechargé à son ouverture
// appareil
@Test fun mainScreenShowsTheFourListsWithCounts()
@Test fun checkAllThenUncheckAll()
@Test fun resetAsksConfirmation()
```
- [ ] **Étape 2 → 4 :** échec, implémentation, PASS (JVM et appareil ; retirer les tests « À trier » devenus sans objet).
- [ ] **Étape 5 : commit** — `feat(app): écran Langues refait (quatre listes, sans langue, réinitialisation)`

---

### Task 8 : vérification complète, séance Pixel, bilan

- [ ] **Étape 1 :** `./gradlew :core:jvmTest :core:testAndroidHostTest :probe-android:testDebugUnitTest :app-android:testDebugUnitTest :app-android:assembleRelease` puis tous les tests sur appareil (cœur et app) → PASS.
- [ ] **Étape 2 :** version **0.3.0** (code 9) ; version optimisée signée avec la clé définitive ; installation par-dessus la 0.2.2 sur le Pixel (migration 3 → 4, données conservées) ; pousser la branche ; CI verte.
- [ ] **Étape 3 : séance Pixel annoncée** : ajout d'une playlist (écran bloquant jusqu'aux quatre étapes), échec simulé si possible, écran Playlists, code (protégée puis contrôle parental, retour après 1 minute), écran Langues (FR + US, sans langue cachées, une correction manuelle, réinitialisation). Corriger ce qui en ressort, test d'abord.
- [ ] **Étape 4 :** relecture finale (Opus) puis passe de corrections, comme pour la phase 1c-2.
- [ ] **Étape 5 :** bilan `docs/phase-1c2-bilan.md` couvrant la phase 1c-2 et ces révisions ; commit `docs: bilan de la phase 1c-2`.
