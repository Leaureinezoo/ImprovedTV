# App Apple TV — étape 1 (chaîne et direct) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Une app tvOS installable par atvloadly qui ajoute une playlist, la charge (écran bloquant), et lit le direct en trois colonnes, aperçu puis plein écran.

**Architecture:** Les règles de session (playlists, chargements manuels) et de lecteur passent de l'app Android au cœur KMP ; une façade `appleMain` les expose à Swift (fonctions `async`, observation par rappel) ; l'app SwiftUI (`app-apple/`, projet XcodeGen) est construite par GitHub Actions en `.ipa` non signé, publié en pré-version et installé par atvloadly sur le PC Linux de l'utilisateur.

**Tech Stack:** Kotlin 2.5 / KMP (XCFramework `ImprovedTVCore`), SQLDelight (pilote natif), Swift 6 / SwiftUI tvOS 17, AVKit (`AVPlayerViewController`, `AVPlayerLayer`), XcodeGen, xcbeautify, GitHub Actions `macos-latest`, atvloadly (Docker).

**Spec:** `docs/superpowers/specs/2026-12-16-app-apple-tv-design.md` et `docs/superpowers/specs/2026-12-16-gestion-a-distance-design.md` (gestion à distance, intégrée à cette étape le 16/12) (et pour les écrans : `2026-12-14-phase-1c-app-android-design.md`, `2026-12-15-playlists-code-langues-design.md`).

## Global Constraints

- tvOS **17.0** minimum (atvloadly : tvOS 17.4+ sur l'appareil de l'utilisateur). Cible unique tvOS dans cette étape.
- Aucune dépendance GPL côté Apple ; aucun identifiant dans le dépôt, les journaux, les annotations ou les artefacts de GitHub.
- Pas de Mac : Swift et Kotlin/Native ne se compilent qu'en CI (`macos-latest`). **Toute erreur de compilation ou de test Swift doit apparaître en annotation GitHub** (xcbeautify `--renderer github-actions`) : les journaux complets ne sont pas lisibles sans compte GitHub connecté, les annotations si (`GET /repos/Leaureinezoo/ImprovedTV/check-runs/{id}/annotations`).
- Travail sur la branche `apple-tv-1`, poussée à chaque tâche Swift pour déclencher la CI (accord de l'utilisateur donné avec le plan). `main` n'est touché qu'à la fin, sur sa demande.
- Le direct sur Apple TV est lu en **M3U8** (AVPlayer ne lit pas le TS). Si le fournisseur ne le propose pas (`allowedOutputFormats` sans M3U8) : message « Ce fournisseur ne propose pas de flux lisible par l'Apple TV pour l'instant. » (lecteur de secours à l'étape 2).
- Textes en français, repris de l'app Android à l'identique quand l'écran existe sur Android ; icônes SF Symbols, aucun emoji ; thème « Nuit bleutée » clair et sombre (couleurs de `app-android/.../ui/theme`).
- L'app Android et ses tests (JVM et Pixel) restent verts après chaque déplacement dans le cœur.
- Règles déplacées dans le cœur **au fur et à mesure du besoin** : session des playlists et réglages du lecteur ici ; reprises à l'étape 2 ; code de protection et contrôle parental à l'étape 3 (écart d'ordre par rapport au § 6.1 de la conception, pas de contenu).
- Stockage tvOS : base dans `Caches` ; copie compacte des données de l'utilisateur dans `UserDefaults` (**≤ 400 000 octets**) ; mots de passe dans le trousseau.

- **Ordre d'exécution** : 1, 2, 3, R1, R2, R3, 4, 5, R4, 6, 7, 8, A1, 9 (les tâches R* et A1 sont en fin de document).
- Gestion à distance : PBKDF2-SHA256 200 000 itérations → 32 octets → HKDF-SHA256 (infos `improvedtv-enc` et `improvedtv-auth`) ; AES-256-GCM, nonce de 12 octets au hasard, joint au chiffré ; identifiant `XX:XX:XX:XX:XX:XX` (6 octets au hasard) ; code de 10 caractères dans `23456789ABCDEFGHJKMNPQRSTUVWXYZ`, affiché `XXXXX-XXXXX` ; vérification toutes les 10 min ; 10 échecs/h par identifiant, 30/h par IP ; marques de suppression 30 jours.
- Le compte Cloudflare, son jeton (`CLOUDFLARE_API_TOKEN`) et l'identifiant de compte (`CLOUDFLARE_ACCOUNT_ID`) sont créés et saisis par l'utilisateur lui-même (secrets du dépôt GitHub) ; aucune valeur dans le dépôt ni les journaux.

## Review Focus

1. **Cache vidé par tvOS entre deux lancements** : playlists, langues, décisions et favoris reviennent de la copie, avec les **mêmes identifiants** (les clés du trousseau en dépendent) ; chargement bloquant ensuite. → Tâche 5, `restoreKeepsIdsAndSecretsMatch`.
2. **Copie qui dépasserait 400 Ko** (milliers de reprises ou de décisions) : les reprises les plus anciennes sont abandonnées, jamais d'échec ni de dépassement. → Tâche 5, `backupStaysUnderLimitDroppingOldestResumes`.
3. **Fournisseur sans M3U8** : message clair, aucune tentative de lecture TS. → Tâche 2, `appleLiveFormatNeedsM3u8`.
4. **Flux en `http://`** bloqués par la sécurité réseau d'Apple (ATS) : le direct doit jouer. → Tâche 1, `Info.plist` vérifié par `ci/check-plist.sh` ; vérifié en séance.
6. **Même chiffrement partout** : un contenu chiffré par la page (WebCrypto) se déchiffre dans le cœur (JVM et tvOS) et inversement. → Tâche R1, vecteurs fixes produits par Node (WebCrypto) et vérifiés par `RemoteCryptoTest` (JVM) et `RemoteCryptoAppleTest` (tvOS).
7. **Quelqu'un qui connaît l'identifiant mais pas le code** ne peut ni lire, ni écrire, ni bloquer l'appareil (une bonne clé passe toujours). → Tâche R3, `wrongKeyNeverBlocksRightKey`.
5. **Chargement manuel en échec puis « Réessayer »** sur Apple : mêmes règles qu'Android (étapes réussies acquises, activation une fois tout chargé). → Tâche 3, tests déplacés `ManualLoadTest` / `PlaylistSessionTest` dans le cœur.

---

### Task 1: app d'essai, construction par GitHub et mode d'emploi atvloadly

**Files:**
- Create: `app-apple/project.yml`, `app-apple/ImprovedTV/App/ImprovedTVApp.swift`, `app-apple/ImprovedTV/Probe/ProbeView.swift`, `app-apple/ImprovedTV/Info.plist`, `app-apple/ImprovedTVTests/SmokeTests.swift`
- Create: `.github/workflows/apple-tv.yml`, `app-apple/ci/check-plist.sh`, `app-apple/ci/package-ipa.sh`
- Create: `docs/apple-tv-atvloadly.md`
- Modify: `core/src/appleMain/kotlin/app/improvedtv/core/apple/Probe.kt` (create)

**Interfaces:**
- Produces: `object AppleProbe { suspend fun firstLiveUrl(address: String): ProbeResult }` (appleMain) avec `sealed interface ProbeResult { data class Playable(val url: String, val channelName: String); data class Failed(val reason: String) }` — utilise `XtreamAddressParser`, `XtreamClient.authenticate()`, `liveCategories`/`liveStreams`, `StreamUrls.live(…, OutputFormat.M3U8)`. `reason` sans identifiants (`Redactor`).
- Produces: workflow `apple-tv.yml` : jobs `build` (XCFramework → `brew install xcodegen xcbeautify` → `xcodegen` → `xcodebuild build -sdk appletvos CODE_SIGNING_ALLOWED=NO | xcbeautify --renderer github-actions` → `package-ipa.sh` → artefact) et `test` (`xcodebuild test -destination 'platform=tvOS Simulator,name=Apple TV'`, même rendu) ; sur `apple-tv-*` et `main`, pré-version GitHub `apple-tv-<run_number>` avec `ImprovedTV.ipa` (`gh release create --prerelease`, `permissions: contents: write`).

- [ ] **Step 1 : test** `SmokeTests.testProbeRejectsEmptyAddress` : `AppleProbe.firstLiveUrl("")` → `Failed`. `check-plist.sh` échoue si `NSAppTransportSecurity.NSAllowsArbitraryLoads` (ou `NSAllowsArbitraryLoadsForMedia` + `NSAllowsArbitraryLoads`) manque.
- [ ] **Step 2 : pousser la branche, CI rouge attendue** (test absent / projet absent). Lire les annotations.
- [ ] **Step 3 : implémenter** : `ProbeView` = champ « Adresse de la playlist » (clavier tvOS ou iPhone), bouton « Essayer », nom de la chaîne trouvée et `VideoPlayer(player: AVPlayer(url:))` plein écran ; bundle id `app.improvedtv.tv`, nom affiché « ImprovedTV ».
- [ ] **Step 4 : CI verte**, pré-version `apple-tv-N` publiée avec `ImprovedTV.ipa` (taille > 1 Mo, `Payload/ImprovedTV.app/Info.plist` présent).
- [ ] **Step 5 : mode d'emploi** `docs/apple-tv-atvloadly.md` : Docker + `avahi-daemon` sur le PC, commande `docker run` du README d'atvloadly (port 5533, `seccomp:unconfined`, volumes dbus et avahi), appairage (Réglages > Télécommandes et appareils > App Télécommande et appareils), compte Apple **dédié** saisi par l'utilisateur lui-même, dépôt de l'`.ipa`, renouvellement hebdomadaire (PC allumé au moins une fois par semaine).
- [ ] **Step 6 : commit** `feat(apple): app d'essai tvOS, construction par GitHub, mode d'emploi atvloadly`.
- [ ] **Step 7 : séance d'essai (porte)** : l'utilisateur installe atvloadly (je l'aide, chaque commande sur sa machine avec son accord), installe l'`.ipa`, colle son adresse. Résultat noté au journal. **Si AVPlayer ne lit pas le M3U8 du fournisseur : arrêter et revoir le plan** (MPVKit en étape 1).

### Task 2: réglages du lecteur et calage de cadence dans le cœur

**Files:**
- Move: `app-android/.../player/PlayerSettings.kt` → `core/src/commonMain/.../settings/PlayerSettings.kt` (types `PlayerPrefs`, `SubtitleStyle` compris) ; `FrameRatePolicy.kt`, `DisplayModeSelector.kt` → `core/.../player/`
- Create: `core/src/commonMain/.../xtream/AppleLiveFormat.kt`
- Test: tests JVM correspondants déplacés de `app-android/src/test` vers `core/src/jvmTest` ; `AppleLiveFormatTest`

**Interfaces:**
- Produces: `class PlayerSettings(db: ImprovedTVDatabase, scope: CoroutineScope)` (même API qu'aujourd'hui), `FrameRatePolicy.target(...)`, `DisplayModeSelector.choose(...)`, `DisplayModeInfo` — paquets `app.improvedtv.core.settings` et `app.improvedtv.core.player` ; l'app Android importe ces paquets.
- Produces: `fun appleLiveFormat(allowed: Set<OutputFormat>): OutputFormat?` → `M3U8` si permis **ou si `allowed` est vide** (fournisseurs qui ne renseignent pas le champ), sinon `null`.

- [ ] **Step 1 : test** `appleLiveFormatNeedsM3u8` : `{M3U8, TS}` → M3U8 ; `{TS}` → null ; `{}` → M3U8.
- [ ] **Step 2 : RED** `./gradlew :core:jvmTest` (fonction absente).
- [ ] **Step 3 : déplacer et implémenter** ; mettre à jour les imports Android.
- [ ] **Step 4 : GREEN** `./gradlew :core:jvmTest :core:testAndroidHostTest :app-android:testDebugUnitTest :app-android:assembleDebug :app-android:assembleDebugAndroidTest`.
- [ ] **Step 5 : commit** `refactor(core): réglages du lecteur et calage de cadence partagés`.

### Task 3: session des playlists dans le cœur

**Files:**
- Create: `core/src/commonMain/.../session/PlaylistSession.kt`, `core/.../session/ManualLoad.kt` (déplacé de `app-android/.../ManualLoad.kt`)
- Modify: `app-android/.../AppContainer.kt` (délègue), écrans Android qui lisent `manualLoad`, `showPlaylists`, `playlistsState`
- Test: `ManualLoadTest`, partie session de `PlaylistsViewModelTest` et de `AddPlaylistViewModelTest` → `core/src/jvmTest/.../session/PlaylistSessionTest.kt`

**Interfaces:**
- Consumes: `SyncCoordinator`, `PlaylistRepository`, `PlaylistService`, `CatalogStore`, `EpgStore`.
- Produces: `class PlaylistSession(sync, playlistRepo, playlists, catalogStore, epgStore, scope: CoroutineScope, nowEpochSeconds)` avec, à l'identique de l'actuel `AppContainer` : `playlistsState: StateFlow<List<SavedPlaylist>?>`, `manualLoad: StateFlow<ManualLoad?>`, `showPlaylists: StateFlow<Boolean>`, `deleting: StateFlow<Set<Long>>`, `suspend fun reloadPlaylists()`, `fun startManualLoad(id, steps = all, activate = false): Job?`, `retryManualLoad()`, `leaveManualLoadToPlaylists()`, `reloadNow()`, `openPlaylist(id): Job`, `deletePlaylist(p): Job`, `startup(): Job`, `missingSteps(id)`, `closePlaylists()`, `openPlaylistsScreen()`, `forgetCredentials(id)`, `credentials(id)`. `AppContainer` expose `val session` et garde ses anciens noms en délégation pour ne pas toucher tous les écrans d'un coup.

- [ ] **Step 1 : tests déplacés** dans le cœur, adaptés au constructeur (base de test du cœur, `MockEngine`) ; **RED** par compilation.
- [ ] **Step 2 : déplacer le code** (règles inchangées : garde atomique, activation à la fin, publication de l'échec en dernier, suivante seulement si complète).
- [ ] **Step 3 : GREEN** suites JVM cœur + app, puis **appareil** `:core:connectedAndroidDeviceTest :app-android:connectedDebugAndroidTest` sur le Pixel (s'il est branché ; sinon noté et fait avant la fusion).
- [ ] **Step 4 : commit** `refactor(core): session des playlists partagée (chargements manuels)`.

### Task 4: façade Swift et base dans `Caches`

**Files:**
- Create: `core/src/appleMain/.../apple/AppleCore.kt`, `core/src/appleMain/.../apple/Watch.kt`
- Modify: `core/src/appleMain/.../db/DriverFactory.apple.kt` (dossier de la base)
- Test: `core/src/appleTest/.../apple/AppleCoreTest.kt` (lancé en CI par `:core:tvosSimulatorArm64Test`)

**Interfaces:**
- Produces: `class AppleCore(databaseDirectory: String)` créant base, `KeychainSecretStore`, `SyncCoordinator`, `PlaylistSession`, `PlayerSettings`, `LanguageSettings`, `CategoryFilter`, `CatalogStore`, `EpgStore`, `UserDataStore` ; méthodes pour l'interface :
  - `suspend fun addPlaylist(name: String, address: String, username: String, password: String): AddResult` (`Added(id)` / `Rejected(message)` ; message de `describeAuth` déplacé dans le cœur) — lance `startManualLoad(id, activate = true)` ;
  - `fun liveCategories(playlistId: Long): List<LiveCategoryItem>` (Favoris en tête, catégories montrées) ;
  - `fun channels(playlistId: Long, categoryId: String, offset: Int, limit: Int): List<ChannelItem>` (`ChannelItem(id, name: DisplayName, logoUrl, epgChannelId, isFavorite, now: NowNext?)`) ;
  - `fun liveUrl(playlistId: Long, streamId: Long): String?` (via `appleLiveFormat`) ;
  - `fun setFavorite(...)`, `fun guideFor(playlistId, epgChannelId): NowNext?`.
- Produces: `fun <T> StateFlow<T>.watch(onChange: (T) -> Unit): Cancellable` (`interface Cancellable { fun cancel() }`), rappel sur le fil principal.
- `DriverFactory` (apple) : base créée dans `NSCachesDirectory/ImprovedTV/`.

- [ ] **Step 1 : tests** `AppleCoreTest.databaseLivesInCaches` (chemin sous `Caches`), `watchDeliversCurrentThenChanges`, `channelsPaginate` (base de test remplie à la main).
- [ ] **Step 2 : RED** en CI (`:core:tvosSimulatorArm64Test`, annotations).
- [ ] **Step 3 : implémenter** ; `describeAuth` passe de l'app Android au cœur (`xtream/AuthMessages.kt`), Android l'importe.
- [ ] **Step 4 : GREEN** CI + suites JVM locales.
- [ ] **Step 5 : commit** `feat(core): façade Apple et base dans Caches`.

### Task 5: copie des données de l'utilisateur (UserDefaults)

**Files:**
- Create: `core/src/commonMain/.../backup/UserDataBackup.kt`, `core/src/commonMain/sqldelight/.../Playlist.sq` (requête `insertWithId`)
- Modify: `AppleCore` (sauvegarde après chaque changement, au plus une fois toutes les 5 s, et au passage en arrière-plan ; restauration au démarrage si la base est vide)
- Test: `core/src/jvmTest/.../backup/UserDataBackupTest.kt`

**Interfaces:**
- Produces: `object UserDataBackup { fun export(db: ImprovedTVDatabase, maxBytes: Int = 400_000): String ; fun restore(db: ImprovedTVDatabase, json: String) }` — JSON compact versionné (`{"v":1,…}`) : playlists (id, nom, serveur, identifiant, active, protection), langues gardées, réglage « sans langue », décisions, favoris, reprises (les plus récentes d'abord), réglages du lecteur. Jamais de mot de passe.
- `AppleCore` lit et écrit la clé `UserDefaults` `improvedtv.backup.v1` (côté Swift, la façade fournit `exportBackup(): String` et `restoreBackupIfEmpty(json: String?)`).

- [ ] **Step 1 : tests** `restoreKeepsIdsAndSecretsMatch` (ids 3 et 7 restaurés à l'identique ; `PlaylistSecrets.pinKey(7)` désigne toujours la bonne playlist), `backupStaysUnderLimitDroppingOldestResumes` (10 000 reprises → taille ≤ 400 000 octets, les plus récentes gardées), `backupNeverContainsPasswords`, `restoreIgnoresUnknownVersion`.
- [ ] **Step 2 : RED** `./gradlew :core:jvmTest`.
- [ ] **Step 3 : implémenter.**
- [ ] **Step 4 : GREEN** + CI.
- [ ] **Step 5 : commit** `feat(core): copie des données de l'utilisateur pour tvOS`.

### Task 6: app — démarrage, écran Playlists, ajout, chargement bloquant

**Files:**
- Create: `app-apple/ImprovedTV/App/AppModel.swift` (`@Observable`, possède `AppleCore`, observe `session`), `App/RootView.swift`, `Playlists/PlaylistsView.swift`, `Playlists/AddPlaylistView.swift`, `Loading/ReloadView.swift`, `Theme/Theme.swift`
- Remove: `Probe/` (l'app d'essai)
- Test: `ImprovedTVTests/RootRoutingTests.swift`

**Interfaces:**
- Produces: `enum Route { case loading(ManualLoad), playlists(canGoBack: Bool), addPlaylist, live }` et `func route(playlists:manualLoad:showPlaylists:addingFromPlaylists:activeComplete:) -> Route` (fonction pure, même ordre que `Root.kt` Android : chargement → ajout → Playlists si demandé ou aucune active → direct).

- [ ] **Step 1 : tests** `RootRoutingTests` : aucune playlist → `.playlists(canGoBack: false)` ; chargement en cours → `.loading` même si l'ajout est ouvert ; active incomplète et Playlists demandé → `canGoBack == false` ; active complète → `.live`.
- [ ] **Step 2 : RED** en CI.
- [ ] **Step 3 : implémenter** les écrans (mêmes textes qu'Android : « Playlists », « Ajouter une playlist », « Aucune playlist pour l'instant. », « Chargement de « nom » », étapes Direct / Guide TV / Films / Séries, « Réessayer », « Playlists », « Se connecter ») ; retour (bouton Menu) inactif pendant un chargement ; `AppModel` restaure la copie au démarrage puis appelle `session.startup()`.
- [ ] **Step 4 : GREEN** CI, pré-version publiée.
- [ ] **Step 5 : commit** `feat(apple): démarrage, Playlists, ajout et chargement bloquant`.

### Task 7: app — direct en trois colonnes, aperçu, plein écran

**Files:**
- Create: `app-apple/ImprovedTV/Live/LiveView.swift` (catégories | chaînes | fiche), `Live/ChannelRowView.swift`, `Live/LiveModel.swift`, `Player/PlaybackEngine.swift` (protocole), `Player/AVPlaybackEngine.swift`, `Player/FullScreenPlayer.swift` (`AVPlayerViewController` via `UIViewControllerRepresentable`)
- Test: `ImprovedTVTests/LiveModelTests.swift`

**Interfaces:**
- Consumes: `AppleCore.liveCategories/channels/liveUrl/setFavorite/guideFor`.
- Produces: `protocol PlaybackEngine { func load(url: URL, autoplay: Bool); func stop(); var player: AVPlayer { get } }` ; `LiveModel` : `select(category:)`, `preview(channel:)`, `zap(forward:) -> ChannelItem?`, pagination par 60.
- Comportement (Android TV, conception 1c) : premier « sélection » sur une chaîne = aperçu dans la fiche (`AVPlayerLayer`, **sans** calage de cadence) ; seconde sélection = plein écran sans rouvrir le flux (`AVPlayerViewController` avec le même `AVPlayer`, `appliesPreferredDisplayCriteriaAutomatically` = réglage « calage » de `PlayerSettings`) ; en plein écran, haut / bas (pavé ou flèches, barre de lecture masquée) = chaîne précédente / suivante avec un bandeau 3 s ; pistes audio et sous-titres par les menus natifs ; Menu = retour à la liste (la télé garde sa fréquence) ; l'app en arrière-plan arrête le flux, le rouvre au retour. Ligne de chaîne : nom nettoyé + badge, programme en cours et barre de progression, logo ou initiales ; Favoris par appui long.

- [ ] **Step 1 : tests** `LiveModelTests` : `zapWrapsAround`, `previewThenSelectKeepsSamePlayer` (moteur simulé : un seul `load`), `favoritesCategoryFirst`, `noM3u8ShowsMessage`.
- [ ] **Step 2 : RED** en CI.
- [ ] **Step 3 : implémenter.**
- [ ] **Step 4 : GREEN** CI, pré-version.
- [ ] **Step 5 : commit** `feat(apple): direct en trois colonnes, aperçu et plein écran`.

### Task 8: app — réglages

**Files:**
- Create: `app-apple/ImprovedTV/Settings/SettingsView.swift`, `Settings/PlayerSettingsView.swift`, `Settings/AppearanceView.swift`
- Test: `ImprovedTVTests/SettingsTests.swift`

**Interfaces:**
- Consumes: `PlayerSettings` (calage oui/non ; format du direct affiché « M3U8 (Apple TV) », non modifiable à cette étape), apparence (Système / Clair / Sombre, gardée dans `UserDefaults` clé `improvedtv.appearance`), `session.reloadNow()`, `session.openPlaylistsScreen()`.
- Entrées : Playlists, Lecteur, Apparence, « Recharger maintenant », version (`CFBundleShortVersionString` + numéro de construction).

- [ ] **Step 1 : tests** `appearanceIsPersisted`, `versionLabelShowsBuild`.
- [ ] **Step 2 : RED** en CI. **Step 3 : implémenter.** **Step 4 : GREEN.**
- [ ] **Step 5 : commit** `feat(apple): réglages`.

### Task 9: vérification, séance Apple TV, relecture, bilan

- [ ] **Step 1 :** suites JVM et Android (`:core:jvmTest :core:testAndroidHostTest :probe-android:testDebugUnitTest :app-android:testDebugUnitTest :app-android:assembleRelease`), appareil Pixel (cœur et app), CI Apple verte, pré-version finale `apple-tv-N`.
- [ ] **Step 2 : séance Apple TV** avec l'utilisateur : installation par atvloadly ; ajout de la playlist ; écran bloquant ; direct (catégories, aperçu, plein écran, cadence 50 Hz, zapping, audio, sous-titres) ; arrière-plan puis retour ; réglages ; après un renouvellement par atvloadly, playlists et mot de passe toujours là (le vidage du cache par tvOS ne se provoque pas à la demande : il est couvert par les tests de la tâche 5). Corriger ce qui en ressort, test d'abord.
- [ ] **Step 3 :** relecture finale (Opus) puis passe de corrections.
- [ ] **Step 4 :** bilan `docs/apple-tv-etape-1-bilan.md` ; commit `docs: bilan de l'étape 1 Apple TV`.

---

## Gestion à distance (ajoutée le 16/12)

### Task R1: identité de l'appareil et chiffrement (cœur)

**Files:**
- Create: `core/src/commonMain/.../remote/DeviceIdentity.kt`, `remote/RemoteCrypto.kt` ; `gradle/libs.versions.toml` (`dev.whyoleg.cryptography` 0.6.0 : `cryptography-core`, `cryptography-provider-jdk` pour JVM/Android, `cryptography-provider-apple` + `cryptography-provider-cryptokit` pour Apple) — vérifier d'abord la compatibilité Kotlin 2.5 ; à défaut, expect/actual (`javax.crypto` ; CommonCrypto + CryptoKit via une petite façade Swift).
- Create: `remote/test-vectors/make-vectors.mjs` (Node, WebCrypto) → `core/src/commonTest/resources/remote-vectors.json` (commité)
- Test: `core/src/commonTest/.../remote/RemoteCryptoTest.kt` (lancé en JVM et en tvOS)

**Interfaces:**
- Produces: `data class DeviceIdentity(val id: String, val code: String)` ; `object DeviceIdentities { fun new(random: Random = SecureRandom): DeviceIdentity; fun isValidCode(code: String): Boolean; fun format(code): String }` ; `interface DeviceIdentityStore { fun load(): DeviceIdentity?; fun save(identity: DeviceIdentity?) }` (Android : préférences chiffrées/Keystore ; Apple : trousseau).
- Produces: `class RemoteKeys(val encryption: ByteArray, val auth: ByteArray) { val authHash: String /* SHA-256 hexa */ }` ; `object RemoteCrypto { suspend fun derive(code: String, deviceId: String): RemoteKeys ; suspend fun seal(key: ByteArray, plaintext: String): String /* base64(nonce‖chiffré) */ ; suspend fun open(key: ByteArray, sealed: String): String ; suspend fun derivePinKey(pin: String, salt: String): ByteArray }`.

- [ ] Step 1 : vecteurs Node (code, identifiant → clés ; clé + nonce fixe → chiffré) ; tests `vectorsMatchWebCrypto`, `sealThenOpenRoundTrips`, `wrongKeyFailsToOpen`, `codesUseTheAlphabetAndLength` — RED.
- [ ] Step 2 : implémenter ; GREEN JVM puis CI tvOS (`:core:tvosSimulatorArm64Test` ajouté à `apple-tv.yml`).
- [ ] Step 3 : commit `feat(core): identité d'appareil et chiffrement de la gestion à distance`.

### Task R2: contenu et fusion (cœur)

**Files:** Create `core/.../remote/RemotePayload.kt`, `remote/RemoteMerge.kt` ; Test `core/src/jvmTest/.../remote/RemoteMergeTest.kt`

**Interfaces:**
- Produces: `@Serializable data class RemotePlaylist(uid, name, address, username, password?, protected: Boolean, sealedDetails: String?, version: Long, deleted: Boolean, deletedAt: Long?)` (une playlist protégée : `name` en clair dans le contenu chiffré, `address/username/password` dans `sealedDetails`, chiffré par la clé des playlists protégées) ; `RemotePayload(v = 1, playlists, protectedKeyByPin: Map<uid, String>)`.
- Produces: `object RemoteMerge { fun merge(local: List<RemotePlaylist>, remote: List<RemotePlaylist>, now: Long): MergeResult }` — par `uid`, la plus haute `version` gagne (versions attribuées par le service), marques de suppression purgées après 30 jours ; `MergeResult(toApplyLocally, toPublish, changed)`.

- [ ] Step 1 : tests `remoteAddAppearsLocally`, `higherVersionWins`, `deleteBeatsOlderEdit`, `tombstonesPurgedAfter30Days`, `firstActivationMergesByUid`, `protectedDetailsNeverInClear` — RED.
- [ ] Step 2 : implémenter ; GREEN ; commit `feat(core): fusion des playlists gérées à distance`.

### Task R3: service Cloudflare et page de gestion

**Files:**
- Create: `remote/worker/src/index.ts`, `remote/worker/src/page.html` (page, JS WebCrypto, français), `remote/worker/schema.sql` (D1), `remote/worker/wrangler.toml` (nom `improvedtv-remote`, liaison D1 `DB`, limiteur de débit `FAILURES`), `remote/worker/test/*.test.ts` (Vitest + `@cloudflare/vitest-pool-workers`), `remote/worker/package.json`
- Create: `.github/workflows/remote.yml` (tests à chaque envoi touchant `remote/` ; `wrangler deploy` sur `main` et `apple-tv-*` si les secrets existent, sinon étape sautée avec un avertissement)
- Create: `docs/gestion-a-distance-cloudflare.md` (créer le compte gratuit, le jeton « Edit Cloudflare Workers » + D1, les deux secrets du dépôt — saisis par l'utilisateur)

**Interfaces:**
- API : `POST /api/devices/{id}` `{authHash}` (création ; si l'appareil existe avec une autre empreinte → 403) ; `GET /api/devices/{id}` et `PUT /api/devices/{id}` `{payload, baseVersion}` avec `Authorization: Bearer <auth hexa>` (le service compare SHA-256(auth) à l'empreinte) ; `PUT` conditionnel (409 + version courante) ; `DELETE /api/devices/{id}` (désactivation). Le service attribue les versions des playlists modifiées. Échecs comptés par le limiteur de débit (pas d'écriture en base) ; une bonne clé n'est jamais refusée par la limite. Appareils inactifs depuis 365 jours supprimés (tâche planifiée quotidienne).
- Page : `GET /` ; `#id=…&code=…` dans l'adresse (jamais envoyé au service) ; liste, ajout (adresse complète `get.php?…` qui remplit identifiant et mot de passe), modification, suppression, cadenas et code à 4 chiffres pour une playlist protégée.

- [ ] Step 1 : tests Vitest `createThenReadWithRightKey`, `wrongKeyIsRefused`, `wrongKeyNeverBlocksRightKey`, `conflictReturns409`, `deleteRemovesTheRecord`, `serverNeverSeesClearText` (le corps stocké ne contient pas le mot de passe de test) — RED (`npm test`).
- [ ] Step 2 : implémenter ; GREEN localement.
- [ ] Step 3 : l'utilisateur crée le compte et les secrets (mode d'emploi) ; déploiement par GitHub ; essai de la page sur son téléphone.
- [ ] Step 4 : commit `feat(remote): service Cloudflare et page de gestion`.

### Task R4: synchronisation dans l'app (cœur)

**Files:** Create `core/.../remote/RemoteSync.kt`, `remote/RemoteApi.kt` (Ktor) ; Modify `session/PlaylistSession.kt` (appliquer les changements) ; Test `core/src/jvmTest/.../remote/RemoteSyncTest.kt` (MockEngine)

**Interfaces:**
- Produces: `class RemoteSync(api: RemoteApi, store: DeviceIdentityStore, session: PlaylistSession, playlists: PlaylistService, scope, nowEpochSeconds) { val state: StateFlow<RemoteState> ; suspend fun enable(): DeviceIdentity ; suspend fun disable() ; suspend fun resetIdentity(): DeviceIdentity ; suspend fun syncNow() ; fun start() /* au lancement puis toutes les 10 min */ }` ; `RemoteState(enabled, identity, lastSync, error)`. `RemoteApi(baseUrl)` ; adresse du service dans `RemoteConfig.BASE_URL` (réglable dans les réglages avancés).
- Règles : pas d'application pendant un chargement bloquant ni pendant une modification ouverte (marqueur `session.editing`) ; suppression de l'active = règle de suppression locale ; adresse/identifiant de l'active changés → chargement bloquant ; mots de passe écrits dans le trousseau.

- [ ] Step 1 : tests `enableRegistersAndPublishesLocalPlaylists`, `remoteAddCreatesPlaylistAndSecret`, `remoteDeleteOfActiveFollowsLocalRule`, `notAppliedDuringManualLoad`, `offlineChangesNothing`, `disableDeletesRemoteRecord` — RED.
- [ ] Step 2 : implémenter ; GREEN ; commit `feat(core): synchronisation des playlists gérées à distance`.

### Task A1: Android — gestion à distance

**Files:** Create `app-android/.../feature/remote/RemoteScreen.kt` (identifiant, code, QR, activer/désactiver, changer le code), `feature/remote/QrCode.kt` (bibliothèque `io.nayuki:qrcodegen`, MIT) ; Modify `PlaylistsScreen.kt` (bouton « Ajouter à distance » quand il n'y a aucune playlist), `SettingsScreen.kt` (entrée « Gestion à distance »), `AppContainer.kt` (`RemoteSync.start()` au lancement) ; Test : `RemoteScreenTest` (appareil), `RemoteViewModelTest` (JVM)

- [ ] Step 1 : tests `firstScreenOffersRemoteAdd`, `enablingShowsIdCodeAndQr`, `changingCodeShowsANewOne`, `tvRemoteReachesTheButtons` — RED.
- [ ] Step 2 : implémenter ; GREEN (JVM et Pixel) ; commit `feat(app): gestion à distance sur Android`.

Les tâches 6 et 8 (Apple TV) gagnent : sur l'écran Playlists vide, « Ajouter à distance » (QR par `CIQRCodeGenerator`) ; dans Réglages, « Gestion à distance » ; `AppModel` lance `RemoteSync.start()`. Tests Swift `firstScreenOffersRemoteAdd`, `remoteScreenShowsIdAndCode`.

