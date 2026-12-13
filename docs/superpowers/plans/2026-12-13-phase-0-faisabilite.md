# Phase 0 — Vérifications de faisabilité : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Objectif :** prouver, avant tout investissement, trois choses :
1. le cœur Kotlin Multiplatform (KMP) et ses bibliothèques tournent sur tvOS ;
2. les flux du fournisseur sont lus en pleine qualité sur la Xiaomi Box (ExoPlayer) et sur l'Apple TV (AVPlayer, avec un moteur de secours pour les `.mkv`) ;
3. on sait livrer sur les appareils Apple sans Mac, via la CI et TestFlight.

**Architecture :**
- un monorepo `improvedtv/` (nom de l'app : **ImprovedTV**) ;
- `core/` : module KMP. Il contient les premières briques définitives : lecture de l'adresse d'un serveur, client Xtream, construction des URL de lecture, masquage des identifiants, playlists enregistrées en SQLite ;
- deux **apps-sondes** jetables, `probe-android/` et `probe-apple/`. Elles utilisent ce cœur pour lister et lire des flux, et affichent un panneau technique : codec, cadence, HDR, son transmis ou décodé, images perdues, temps jusqu'à la première image ;
- la phase se termine par une campagne de mesures sur les vrais appareils et un rapport de décisions.

**Pile technique :**
- Kotlin Multiplatform, Ktor client (moteurs OkHttp et Darwin), kotlinx.serialization, kotlinx.coroutines, SQLDelight ;
- Android : Jetpack Compose et Media3/ExoPlayer ;
- Apple : SwiftUI, AVKit/AVFoundation, MPVKit (build LGPL) ;
- outillage : XcodeGen et GitHub Actions (runners Ubuntu et macOS).

**Spec :** `docs/superpowers/specs/2026-12-13-lecteur-iptv-design.md` (approuvée le 13/12/2026). Ce plan couvre sa **phase 0**. Les phases 1 et suivantes feront l'objet de plans séparés, écrits à partir des résultats de celle-ci.

## Contraintes globales

- Licence du projet : **Apache-2.0**. **Aucune dépendance GPL côté Apple.** MPVKit en build LGPL uniquement.
- Cibles KMP du cœur : Android, `iosArm64`, `iosSimulatorArm64`, `tvosArm64`, `tvosSimulatorArm64`, plus `jvm()` pour tester vite sous Linux (ajout de ce plan).
- **Toute bibliothèque du cœur doit publier des artefacts tvOS** (`tvosarm64` et `tvossimulatorarm64` sur Maven Central).
- Identifiants Xtream : **jamais** dans les logs, les messages d'erreur, les `toString()` ni le dépôt. Le mot de passe n'est **jamais** stocké en base.
- URL fournisseur sans port explicite : port par défaut du protocole (80 ou 443). Formats autorisés chez le fournisseur : `m3u8`, `ts`, `rtmp`. Le RTMP est ignoré.
- Lecture Apple : **AVPlayer en priorité** (direct en `m3u8`, MP4/MOV/M4V). Moteur FFmpeg de secours (MPVKit LGPL) pour le reste, notamment `.mkv` et `.avi`.
- Lecture Android : **Media3/ExoPlayer**. Le décodage audio logiciel (extension FFmpeg) ne sert que si l'appareil n'a pas de décodeur.
- Appareils de référence : **Xiaomi TV Box S (3e gén.)** et **Apple TV**. Appareils secondaires : Pixel 10a, iPhone, iPad.
- Calage de la cadence d'image **désactivable**.
- Identifiants d'application : `app.improvedtv.probe` (sondes) et `app.improvedtv.core` (package Kotlin du cœur).

## Points de vigilance (non couverts par les tests unitaires)

1. **Adresse collée dans tous ses états.** Le fournisseur donne des adresses de playlist (`…/get.php?username=…&password=…&type=m3u_plus&output=ts`). Coller cette adresse doit remplir serveur, identifiant et mot de passe. Il faut aussi accepter un domaine nu, une majuscule, un slash final ou des caractères encodés. → tests de la tâche 2.
2. **JSON Xtream incohérent.** Selon les serveurs, un même champ vaut `1`, `"1"`, `""` ou `null`. Un compte expiré répond 200 avec `auth: 1` et `status: "Expired"`, un mauvais mot de passe répond `auth: 0` ou `[]`. Une page HTML peut arriver à la place du JSON. Tous ces cas doivent donner un résultat clair, jamais un plantage. → tests des tâches 3 et 4.
3. **Fuite d'identifiants par les exceptions réseau.** Les exceptions Ktor contiennent l'URL complète, donc le mot de passe. → test de la tâche 3.
4. **HTTP en clair bloqué par défaut.** Android (cleartext) et Apple (ATS) refusent le `http://` du fournisseur sans configuration : la sonde « ne lit rien » sans message. → vérifications explicites aux tâches 7 et 9.
5. **Changement de cadence inutile.** Basculer la télé alors qu'elle est déjà à la bonne fréquence provoque un écran noir pour rien. Si aucun mode ne convient, l'app ne bascule pas. → tests de la tâche 8.

---

### Tâche 1 : outillage et squelette du dépôt

**Fichiers :**
- Créer : `improvedtv/settings.gradle.kts`, `improvedtv/build.gradle.kts`, `improvedtv/gradle/libs.versions.toml`, le wrapper Gradle, `improvedtv/.gitignore`, `improvedtv/LICENSE` (Apache-2.0), `improvedtv/README.md`
- Créer : `improvedtv/core/build.gradle.kts`, `improvedtv/core/src/commonMain/kotlin/app/improvedtv/core/ImprovedTV.kt`
- Test : `improvedtv/core/src/commonTest/kotlin/app/improvedtv/core/SmokeTest.kt`

**Interfaces :**
- Produit : `object ImprovedTV { const val CORE_VERSION: String = "0.0.1" }`. Il sert à vérifier l'interop depuis Swift à la tâche 9.
- Produit : le framework Apple du cœur, nommé **`ImprovedTVCore`**, exporté en XCFramework par `./gradlew :core:assembleImprovedTVCoreXCFramework`.

- [ ] **Étape 1 : installer l'outillage sous Linux, sans sudo**
  - JDK 21 (Temurin, archive dans `~/.local/jdk`) ;
  - Android command-line tools dans `~/Android/Sdk`, puis `sdkmanager "platform-tools" "platforms;android-<compileSdk>" "build-tools;<version>"` ;
  - exporter `JAVA_HOME` et `ANDROID_HOME`.
  - Vérifier : `java -version` affiche 21 et `adb version` répond.
- [ ] **Étape 2 : écrire le catalogue de versions**
  - Prendre la dernière version **stable** de chaque outil : Kotlin, AGP, Ktor, kotlinx.serialization, kotlinx.coroutines, SQLDelight, Media3, Compose BOM.
  - Pour Ktor, SQLDelight (`native-driver`), coroutines et serialization, **vérifier sur Maven Central** qu'il existe un artefact `-tvosarm64`. Sinon, s'arrêter et le signaler : c'est un critère d'échec de la phase 0.
- [ ] **Étape 3 : écrire le test de fumée**
```kotlin
class SmokeTest {
    @Test fun coreVersionIsSet() = assertEquals("0.0.1", ImprovedTV.CORE_VERSION)
}
```
- [ ] **Étape 4 : configurer `core/build.gradle.kts`**
  - Les cibles des contraintes globales.
  - Le framework `baseName = "ImprovedTVCore"`, avec la tâche XCFramework.
  - Le plugin Android-KMP recommandé par la version d'AGP retenue.
- [ ] **Étape 5 : lancer les tests**
  - Lancer : `./gradlew :core:jvmTest`. Attendu : `BUILD SUCCESSFUL`, 1 test passé.
- [ ] **Étape 6 : commit** — `chore: squelette du monorepo et module core KMP`

---

### Tâche 2 : lecture de l'adresse du serveur Xtream

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamAddress.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/xtream/XtreamAddressTest.kt`

**Interfaces :**
- Produit :
```kotlin
data class XtreamServer(val baseUrl: String)            // "scheme://host[:port]", minuscules, sans slash final
data class XtreamCredentials(val server: XtreamServer, val username: String, val password: String)
    // toString() masque username et password par "***"
data class ParsedAddress(val server: XtreamServer, val username: String?, val password: String?)
object XtreamAddressParser { fun parse(input: String): ParsedAddress? }  // null si inexploitable
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun bareDomainDefaultsToHttp() = assertEquals("http://domaine.tld", parse("domaine.tld")!!.server.baseUrl)
@Test fun trimsLowercasesAndDropsTrailingSlash() = assertEquals("https://domaine.tld", parse("  HTTPS://Domaine.TLD/ ")!!.server.baseUrl)
@Test fun keepsExplicitPort() = assertEquals("http://domaine.tld:8080", parse("http://domaine.tld:8080")!!.server.baseUrl)
@Test fun extractsCredentialsFromPlaylistUrl() {
    val p = parse("http://domaine.tld/get.php?username=u&password=p&type=m3u_plus&output=ts")!!
    assertEquals(ParsedAddress(XtreamServer("http://domaine.tld"), "u", "p"), p)
}
@Test fun decodesEncodedCredentials() {
    val p = parse("http://domaine.tld/player_api.php?username=u%40x&password=p%26q")!!
    assertEquals("u@x", p.username); assertEquals("p&q", p.password)
}
@Test fun plainServerHasNoCredentials() = assertNull(parse("http://domaine.tld")!!.username)
@Test fun rejectsGarbage() { assertNull(parse("")); assertNull(parse("   ")); assertNull(parse("ht!tp://::")) }
@Test fun credentialsToStringIsRedacted() {
    val s = XtreamCredentials(XtreamServer("http://d"), "moi", "secret").toString()
    assertFalse("moi" in s); assertFalse("secret" in s)
}
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XtreamAddressTest*'`. Attendu : échec à la compilation (`XtreamAddressParser` inconnu).
- [ ] **Étape 3 : implémenter `XtreamAddressParser.parse`**
  - Utiliser `io.ktor.http.Url` / `URLBuilder` (Ktor est déjà une dépendance) plutôt que du parsing manuel.
  - Les identifiants se lisent dans les paramètres `username` et `password`, quel que soit le chemin (`get.php`, `player_api.php`, `xmltv.php`).
- [ ] **Étape 4 : vérifier qu'ils passent.** Même commande. Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): lecture des adresses de serveur et de playlist Xtream`

---

### Tâche 3 : authentification Xtream, JSON tolérant et masquage

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamJson.kt` (sérialiseurs tolérants + DTO)
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamClient.kt`
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/Redactor.kt`
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/HttpClientFactory.kt` (`expect`) + `actual` dans `androidMain` (OkHttp), `appleMain` (Darwin) et `jvmMain` (OkHttp)
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/xtream/XtreamAuthTest.kt`, `RedactorTest.kt`, `XtreamFixtures.kt` (JSON en chaînes)

**Interfaces :**
- Consomme : `XtreamCredentials` (tâche 2).
- Produit :
```kotlin
enum class OutputFormat { M3U8, TS, RTMP }
enum class AccountStatus { ACTIVE, EXPIRED, BANNED, DISABLED, UNKNOWN }
data class AccountInfo(
    val status: AccountStatus, val expiresAtEpochSeconds: Long?, val maxConnections: Int?,
    val activeConnections: Int?, val allowedOutputFormats: Set<OutputFormat>,
)
sealed interface AuthResult {
    data class Success(val account: AccountInfo) : AuthResult
    data object InvalidCredentials : AuthResult
    data class AccountUnavailable(val status: AccountStatus) : AuthResult
    data class Unreachable(val reason: String) : AuthResult      // reason déjà masquée
    data class UnexpectedResponse(val reason: String) : AuthResult
}
class XtreamClient(credentials: XtreamCredentials, http: HttpClient = createHttpClient()) {
    suspend fun authenticate(): AuthResult
}
expect fun createHttpClient(): HttpClient
object Redactor { fun redact(text: String, credentials: XtreamCredentials): String }
```

- [ ] **Étape 1 : écrire les tests qui échouent** (avec le `MockEngine` de Ktor qui renvoie les fixtures)
```kotlin
@Test fun activeAccountWithStringNumbers() = runTest {
    // user_info: auth "1", status "Active", exp_date "1767225600", max_connections "2",
    // active_cons 0, allowed_output_formats ["m3u8","ts","rtmp"]
    val r = clientReturning(ACTIVE_STRINGS).authenticate() as AuthResult.Success
    assertEquals(AccountInfo(AccountStatus.ACTIVE, 1767225600, 2, 0,
        setOf(OutputFormat.M3U8, OutputFormat.TS, OutputFormat.RTMP)), r.account)
}
@Test fun activeAccountWithIntNumbersAndNullExpiry() = runTest {
    val r = clientReturning(ACTIVE_INTS_NULL_EXP).authenticate() as AuthResult.Success
    assertNull(r.account.expiresAtEpochSeconds)
}
@Test fun authZeroIsInvalidCredentials() = runTest { assertEquals(AuthResult.InvalidCredentials, clientReturning(AUTH_ZERO).authenticate()) }
@Test fun emptyArrayIsInvalidCredentials() = runTest { assertEquals(AuthResult.InvalidCredentials, clientReturning("[]").authenticate()) }
@Test fun expiredAccount() = runTest { assertEquals(AuthResult.AccountUnavailable(AccountStatus.EXPIRED), clientReturning(EXPIRED).authenticate()) }
@Test fun htmlIsUnexpected() = runTest { assertIs<AuthResult.UnexpectedResponse>(clientReturning("<html>…</html>").authenticate()) }
@Test fun networkErrorIsUnreachableAndRedacted() = runTest {
    val r = clientThrowing(IOException("failed http://d/player_api.php?username=moi&password=secret")).authenticate()
    val u = assertIs<AuthResult.Unreachable>(r)
    assertFalse("secret" in u.reason); assertFalse("moi" in u.reason)
}
```
`RedactorTest` :
```kotlin
@Test fun redactsQueryAndPathAndEncodedForms() {
    val c = XtreamCredentials(XtreamServer("http://d"), "u@x", "p&q")
    val out = Redactor.redact("http://d/live/u%40x/p%26q/1.ts ?username=u@x&password=p&q", c)
    assertFalse("u@x" in out); assertFalse("p&q" in out); assertFalse("u%40x" in out); assertFalse("p%26q" in out)
}
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XtreamAuthTest*' --tests '*RedactorTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter**
  - Requête : `GET {baseUrl}/player_api.php?username=…&password=…`.
  - Sérialiseurs tolérants `FlexibleInt` et `FlexibleLong` : acceptent nombre, chaîne numérique, `""` et `null` (→ `null`).
  - JSON avec `ignoreUnknownKeys = true`, `isLenient = true`.
  - Statut inconnu → `UNKNOWN`, traité comme `Success` (on ne bloque pas sur un libellé exotique).
  - Toute exception passe par `Redactor` avant d'entrer dans `reason`.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): authentification Xtream tolérante et masquage des identifiants`

---

### Tâche 4 : catalogue Xtream et URL de lecture

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamClient.kt`, `XtreamJson.kt`
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/StreamUrls.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/model/Catalog.kt`
- Test : `XtreamCatalogTest.kt`, `StreamUrlsTest.kt`

**Interfaces :**
- Produit :
```kotlin
data class Category(val id: String, val name: String)
data class LiveChannel(val streamId: Long, val name: String, val categoryId: String?, val logoUrl: String?,
                       val epgChannelId: String?, val hasArchive: Boolean, val archiveDays: Int?)
data class VodItem(val streamId: Long, val name: String, val categoryId: String?, val posterUrl: String?,
                   val containerExtension: String?, val tmdbId: Long?)
class XtreamException(val reason: String) : Exception(reason)    // reason déjà masquée
// dans XtreamClient (lèvent XtreamException) :
suspend fun liveCategories(): List<Category>     // action=get_live_categories
suspend fun liveStreams(): List<LiveChannel>     // action=get_live_streams
suspend fun vodCategories(): List<Category>      // action=get_vod_categories
suspend fun vodStreams(): List<VodItem>          // action=get_vod_streams
object StreamUrls {
    fun live(c: XtreamCredentials, streamId: Long, format: OutputFormat): String  // {base}/live/{u}/{p}/{id}.ts|.m3u8
    fun vod(c: XtreamCredentials, streamId: Long, containerExtension: String?): String // {base}/movie/{u}/{p}/{id}.{ext}
}
```
On conserve `tmdbId`, `epgChannelId` et les infos d'archive dès maintenant, pour que les phases suivantes (fiches, guide TV, rattrapage) n'aient rien à refaire.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun liveStreamsToleratesMixedTypes() = runTest {
    // fixture : stream_id "12" et 13 ; tv_archive "1" et 0 ; tv_archive_duration "7" et null ;
    // stream_icon "" ; category_id null ; nom avec emoji "🇫🇷 FR | TF1 FHD"
    val list = clientReturning(LIVE_MIXED).liveStreams()
    assertEquals(LiveChannel(12, "🇫🇷 FR | TF1 FHD", "5", null, "tf1.fr", true, 7), list[0])
    assertEquals(13L, list[1].streamId); assertFalse(list[1].hasArchive); assertNull(list[1].categoryId)
}
@Test fun vodKeepsExtensionAndTmdb() = runTest {
    val v = clientReturning(VOD_TWO).vodStreams()
    assertEquals("mkv", v[0].containerExtension); assertEquals(693134L, v[0].tmdbId)
    assertNull(v[1].tmdbId)  // tmdb "" chez certains serveurs
}
@Test fun skipsEntriesWithoutStreamId() = runTest { assertEquals(1, clientReturning(LIVE_ONE_BROKEN).liveStreams().size) }
@Test fun htmlThrowsRedactedXtreamException() = runTest {
    val e = assertFailsWith<XtreamException> { clientReturning("<html/>").liveCategories() }
    assertFalse("secret" in e.reason)
}
```
`StreamUrlsTest` :
```kotlin
private val c = XtreamCredentials(XtreamServer("http://d.tld"), "u@x", "p/q")
@Test fun liveTs() = assertEquals("http://d.tld/live/u%40x/p%2Fq/12.ts", StreamUrls.live(c, 12, OutputFormat.TS))
@Test fun liveHls() = assertEquals("http://d.tld/live/u%40x/p%2Fq/12.m3u8", StreamUrls.live(c, 12, OutputFormat.M3U8))
@Test fun rtmpRejected() { assertFailsWith<IllegalArgumentException> { StreamUrls.live(c, 12, OutputFormat.RTMP) } }
@Test fun vodUsesExtension() = assertEquals("http://d.tld/movie/u%40x/p%2Fq/9.mkv", StreamUrls.vod(c, 9, "mkv"))
@Test fun vodDefaultsToMp4() = assertEquals("http://d.tld/movie/u%40x/p%2Fq/9.mp4", StreamUrls.vod(c, 9, null))
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XtreamCatalogTest*' --tests '*StreamUrlsTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** Une entrée sans `stream_id` exploitable est ignorée, pas fatale. Les identifiants sont encodés comme segments de chemin.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): catalogue Xtream et URL de lecture`

---

### Tâche 5 : playlists enregistrées (SQLDelight)

But double : poser la fondation des **playlists multiples avec une active** (spec, phase 1), et **prouver que SQLDelight fonctionne sur tvOS**.

**Fichiers :**
- Créer : `core/src/commonMain/sqldelight/app/improvedtv/core/db/Playlist.sq`
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/playlist/PlaylistRepository.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/db/DriverFactory.kt` (`expect`) + `actual` Android, Apple (`NativeSqliteDriver`) et JVM (`JdbcSqliteDriver`)
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/playlist/PlaylistRepositoryTest.kt`

**Interfaces :**
- Consomme : `XtreamServer` (tâche 2).
- Produit :
```kotlin
data class SavedPlaylist(val id: Long, val name: String, val server: XtreamServer, val username: String, val isActive: Boolean)
class PlaylistRepository(db: ImprovedTVDatabase) {
    fun add(name: String, server: XtreamServer, username: String): Long
    fun all(): List<SavedPlaylist>              // ordre d'ajout
    fun active(): SavedPlaylist?
    fun setActive(id: Long)
    fun delete(id: Long)
}
```
Schéma `Playlist` : `id INTEGER PRIMARY KEY, name TEXT NOT NULL, server_url TEXT NOT NULL, username TEXT NOT NULL, is_active INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL`. **Pas de colonne mot de passe.** Le stockage sécurisé (Keystore/Keychain) arrive en phase 1.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun firstPlaylistBecomesActive() { val id = repo.add("Principale", srv, "u"); assertEquals(id, repo.active()!!.id) }
@Test fun secondPlaylistIsNotActive() { repo.add("A", srv, "u"); val b = repo.add("B", srv, "u"); assertFalse(repo.all().first { it.id == b }.isActive) }
@Test fun setActiveKeepsExactlyOneActive() {
    val a = repo.add("A", srv, "u"); val b = repo.add("B", srv, "u")
    repo.setActive(b)
    assertEquals(listOf(b), repo.all().filter { it.isActive }.map { it.id })
}
@Test fun deletingActiveLeavesNoneActive() { val a = repo.add("A", srv, "u"); repo.add("B", srv, "u"); repo.delete(a); assertNull(repo.active()) }
@Test fun setActiveOnUnknownIdChangesNothing() { val a = repo.add("A", srv, "u"); repo.setActive(999); assertEquals(a, repo.active()!!.id) }
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*PlaylistRepositoryTest*'`. Attendu : échec.
- [ ] **Étape 3 : implémenter.** `setActive` fait deux `UPDATE` dans une **transaction**, et ne fait rien si l'id n'existe pas.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): playlists enregistrées avec une seule active`

---

### Tâche 6 : intégration continue (Linux + macOS)

**Fichiers :**
- Créer : `.github/workflows/core.yml`

**Prérequis utilisateur :** un dépôt GitHub (public, pour les runners macOS gratuits) poussé depuis `improvedtv/`.

- [ ] **Étape 1 : écrire le workflow `core.yml`** (sur push et pull request)
  - Job `linux` (`ubuntu-latest`) : `./gradlew :core:jvmTest :core:testDebugUnitTest` (ou l'équivalent des tests hôte Android selon le plugin choisi).
  - Job `apple` (`macos-latest`) : `./gradlew :core:iosSimulatorArm64Test :core:tvosSimulatorArm64Test :core:assembleImprovedTVCoreXCFramework`. Le XCFramework est publié comme artefact.
- [ ] **Étape 2 : pousser et vérifier.** Les deux jobs sont verts. **Le job `apple` est le premier verdict de faisabilité tvOS** : un échec lié à une bibliothèque se reporte dans le rapport (tâche 12).
- [ ] **Étape 3 : commit** — `ci: tests du cœur sous Linux, iOS et tvOS`

---

### Tâche 7 : sonde Android — saisie, listes, installation

**Fichiers :**
- Créer : module `probe-android/` (`build.gradle.kts`, `AndroidManifest.xml`, `res/xml/network_security_config.xml`, `res/drawable/banner.png`), `src/main/kotlin/app/improvedtv/probe/{MainActivity.kt, AddressScreen.kt, CatalogScreen.kt, ProbeViewModel.kt}`
- Modifier : `improvedtv/settings.gradle.kts` (inclure le module), `.github/workflows/core.yml` (ajouter `:probe-android:assembleDebug` au job `linux`)

**Interfaces :**
- Consomme : `XtreamAddressParser`, `XtreamClient`, `StreamUrls`, `OutputFormat`, `LiveChannel`, `VodItem`.
- Produit : un écran de lecture ouvert avec `PlayerActivity.start(context, url: String, title: String, isLive: Boolean)`, défini à la tâche 8.

- [ ] **Étape 1 : écrire le manifeste**
  - `applicationId app.improvedtv.probe`, minSdk 26.
  - Lanceurs `LAUNCHER` **et** `LEANBACK_LAUNCHER` avec bannière.
  - `uses-feature` `android.hardware.touchscreen` et `android.software.leanback` en `required="false"`.
  - `network_security_config` qui **autorise le HTTP en clair**.
- [ ] **Étape 2 : écrire l'écran d'adresse**
  - Champs : adresse, identifiant, mot de passe. Coller une adresse de playlist remplit les trois via `XtreamAddressParser`.
  - Il accepte aussi un extra d'intent `address`, pour éviter de taper sur la télécommande : `adb shell am start -n app.improvedtv.probe/.MainActivity --es address '<url>'`.
  - Bouton « Connexion » → `authenticate()`. Le résultat s'affiche en clair (compte actif et formats autorisés, ou motif d'échec). Rien n'est enregistré sur l'appareil.
- [ ] **Étape 3 : écrire l'écran de catalogue**
  - Onglets Direct et Films, champ de filtre par nom, liste paresseuse navigable au D-pad.
  - Pour le direct, un choix de format `TS` / `M3U8`.
  - Afficher le **nombre d'entrées** et le **temps de chargement et de décodage** de la liste, mesuré pendant la campagne.
- [ ] **Étape 4 : compiler.** Lancer : `./gradlew :probe-android:assembleDebug`. Attendu : `BUILD SUCCESSFUL`.
- [ ] **Étape 5 : vérifier sur l'appareil**
  - `adb install -r` sur la Xiaomi Box (débogage ADB activé dans ses options développeur) et sur le Pixel.
  - La sonde apparaît dans le lanceur Google TV, la connexion réussit avec une adresse en `http://`, la liste du direct s'affiche et défile au D-pad.
- [ ] **Étape 6 : commit** — `feat(probe-android): saisie d'adresse et catalogue`

---

### Tâche 8 : sonde Android — lecteur, panneau technique et calage de cadence

**Fichiers :**
- Créer : `probe-android/src/main/kotlin/app/improvedtv/probe/{PlayerActivity.kt, TechOverlay.kt, DisplayModeSelector.kt}`
- Test : `probe-android/src/test/kotlin/app/improvedtv/probe/DisplayModeSelectorTest.kt`

**Interfaces :**
- Produit :
```kotlin
data class DisplayModeInfo(val modeId: Int, val width: Int, val height: Int, val refreshRate: Float)
object DisplayModeSelector {
    /** Mode vers lequel basculer, ou null s'il ne faut pas basculer (déjà adapté, inconnu ou aucun mode convenable). */
    fun choose(modes: List<DisplayModeInfo>, current: DisplayModeInfo, contentFps: Float): DisplayModeInfo?
}
```
Règle de choix :
- on ne considère que les modes de **même résolution** que le mode courant ;
- `contentFps <= 0` → `null` ;
- si le mode courant convient déjà → `null` (pas d'écran noir inutile) ;
- **correspondance exacte** : un mode convient si `refreshRate / contentFps` vaut 1 ou 2 à 0,05 % près, la multiplicité 1 étant préférée ;
- **repli** : sans correspondance exacte, un mode convient si `refreshRate / round(contentFps)` vaut 1 ou 2 à 0,05 % près. Par exemple 24 Hz pour du 23,976, ou 60 Hz pour du 29,97.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
private val m60 = DisplayModeInfo(1, 3840, 2160, 60f); private val m50 = DisplayModeInfo(2, 3840, 2160, 50f)
private val m24 = DisplayModeInfo(3, 3840, 2160, 24f); private val m2398 = DisplayModeInfo(4, 3840, 2160, 23.976f)
private val m5994 = DisplayModeInfo(5, 3840, 2160, 59.94f); private val hd50 = DisplayModeInfo(6, 1920, 1080, 50f)
@Test fun fps25PicksFifty() = assertEquals(m50, choose(listOf(m60, m50, m24, hd50), m60, 25f))
@Test fun fps50PicksFifty() = assertEquals(m50, choose(listOf(m60, m50), m60, 50f))
@Test fun exactFilmRatePreferred() = assertEquals(m2398, choose(listOf(m60, m24, m2398), m60, 23.976f))
@Test fun filmFallsBackToTwentyFour() = assertEquals(m24, choose(listOf(m60, m24), m60, 23.976f))
@Test fun alreadyMatchingMeansNoSwitch() = assertNull(choose(listOf(m60, m5994), m5994, 29.97f))
@Test fun noSuitableModeMeansNoSwitch() = assertNull(choose(listOf(m60), m60, 25f))
@Test fun unknownFpsMeansNoSwitch() = assertNull(choose(listOf(m60, m50), m60, -1f))
@Test fun neverChangesResolution() = assertNull(choose(listOf(m60, hd50), m60, 50f))
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :probe-android:testDebugUnitTest`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter `DisplayModeSelector.choose`.** Vérifier : la même commande passe (PASS).
- [ ] **Étape 4 : écrire `PlayerActivity`**
  - ExoPlayer avec un `DefaultRenderersFactory` en `EXTENSION_RENDERER_MODE_ON` (le décodeur FFmpeg ne sert que si aucun décodeur matériel ne convient). Dépendance : `org.jellyfin.media3:media3-ffmpeg-decoder` en version alignée sur Media3. **Noter sa licence** pour le rapport.
  - Rendu sur `SurfaceView`, nécessaire pour le HDR et le mode tunnel.
  - Au premier `onVideoSizeChanged` ou format vidéo connu, si le calage est activé, appliquer `DisplayModeSelector.choose` via `window.attributes.preferredDisplayModeId`.
  - Bouton « Relancer » : `stop()` puis `prepare()` sur la même URL. Bascules : calage on/off, et format TS/M3U8 pour le direct.
- [ ] **Étape 5 : écrire `TechOverlay`**, alimenté par un `AnalyticsListener` :
  - vidéo : MIME, `codecs`, résolution, fps, transfert de couleur (SDR, PQ/HDR10, HLG ; Dolby Vision via le MIME) et nom du décodeur ;
  - audio : MIME, canaux, nom du décodeur, et **sortie** via `onAudioTrackInitialized` (encodage AC3/E-AC3 = **transmis**, PCM = **décodé**) ;
  - affichage : mode d'écran courant (résolution et Hz) ;
  - mesures : images perdues cumulées, débit estimé, et **temps jusqu'à la première image** (de `prepare()` à `onRenderedFirstFrame`, en ms).
- [ ] **Étape 6 : vérifier sur la Xiaomi Box.** Une chaîne en direct se lit, le panneau se remplit, le calage fait passer la télé à 50 Hz sur une chaîne à 25 ou 50 images/s, et « Relancer » reprend la lecture.
- [ ] **Étape 7 : commit** — `feat(probe-android): lecteur Media3, panneau technique et calage de cadence`

---

### Tâche 9 : sonde Apple — projet, interop avec le cœur et AVPlayer

**Fichiers :**
- Créer : `probe-apple/project.yml` (XcodeGen), `probe-apple/Sources/{ProbeApp.swift, AddressView.swift, CatalogView.swift, PlayerView.swift, TechOverlay.swift}`, `probe-apple/Info.plist`, `probe-apple/Tests/CoreInteropTests.swift`
- Créer : `.github/workflows/apple-probe.yml`

**Interfaces :**
- Consomme : le framework `ImprovedTVCore` (tâche 1), qui expose `XtreamAddressParser`, `XtreamClient`, `StreamUrls`. Les fonctions `suspend` sont appelées depuis Swift en `async`.

**Prérequis :** pour compiler et lancer sur simulateur, la CI suffit. Le Mac ponctuel sert à mettre au point l'interface.

- [ ] **Étape 1 : écrire `project.yml`**
  - Deux cibles d'app, `ImprovedTVProbe-tvOS` (tvOS 17) et `ImprovedTVProbe-iOS` (iOS 17, iPhone et iPad), avec les mêmes `Sources/`.
  - `PRODUCT_BUNDLE_IDENTIFIER app.improvedtv.probe`. Liaison du XCFramework produit par Gradle.
  - Une cible de tests `ImprovedTVProbeTests-tvOS`.
- [ ] **Étape 2 : écrire `Info.plist`.** `NSAppTransportSecurity` → `NSAllowsArbitraryLoads = YES`, pour le HTTP du fournisseur. Cette exception devra être justifiée auprès d'Apple au moment de la distribution, à noter dans le rapport.
- [ ] **Étape 3 : écrire le test d'interop**
```swift
func testParsesPlaylistUrlThroughKotlin() {
    let p = XtreamAddressParser.shared.parse(input: "http://d.tld/get.php?username=u&password=p")
    XCTAssertEqual(p?.server.baseUrl, "http://d.tld"); XCTAssertEqual(p?.username, "u")
}
```
- [ ] **Étape 4 : écrire les vues**
  - Mêmes écrans que sur Android : adresse avec connexion, catalogue Direct/Films avec filtre (le direct est lu en **`M3U8`**).
  - Le lecteur est un `AVPlayerViewController` encapsulé, avec `appliesPreferredDisplayCriteriaAutomatically = true` sur tvOS pour caler cadence et plage dynamique.
  - Le panneau technique affiche :
    - les infos des pistes (`AVPlayerItem.tracks`, `presentationSize`, `nominalFrameRate` quand ils sont disponibles) ;
    - le journal d'accès (`indicatedBitrate`, `observedBitrate`, `numberOfDroppedVideoFrames`, `startupTime`) ;
    - la sortie audio (`AVAudioSession.currentRoute`, `outputNumberOfChannels`).
- [ ] **Étape 5 : écrire `apple-probe.yml`** (`macos-latest`)
  - Construire le XCFramework, puis `brew install xcodegen && xcodegen`.
  - `xcodebuild test` pour la cible de tests tvOS sur simulateur Apple TV, puis `xcodebuild build` pour la cible iOS sur simulateur.
- [ ] **Étape 6 : vérifier.** Le workflow est vert : le test d'interop passe sur simulateur tvOS, et les deux apps compilent.
- [ ] **Étape 7 : commit** — `feat(probe-apple): sonde tvOS/iOS avec AVPlayer et interop du cœur`

---

### Tâche 10 : sonde Apple — moteur de secours MPVKit

**Fichiers :**
- Créer : `probe-apple/Sources/{PlaybackEngine.swift, MPVPlayerView.swift}`
- Modifier : `probe-apple/project.yml` (paquet Swift `https://github.com/mpvkit/MPVKit`, **produit LGPL**), `probe-apple/Sources/PlayerView.swift`
- Test : `probe-apple/Tests/PlaybackEngineTests.swift`

**Interfaces :**
- Produit :
```swift
enum PlaybackEngine { case avPlayer, mpv }
enum PlaybackEngineSelector { static func engine(containerExtension: String?, isLive: Bool) -> PlaybackEngine }
```
Règle : direct → `.avPlayer` ; films en `mp4`, `m4v`, `mov` ou `m3u8` → `.avPlayer` ; extension absente → `.avPlayer` (l'URL par défaut est en `.mp4`, tâche 4) ; tout le reste (`mkv`, `avi`, `ts`…) → `.mpv`.

- [ ] **Étape 1 : écrire les tests qui échouent**
```swift
func testLiveUsesAVPlayer() { XCTAssertEqual(PlaybackEngineSelector.engine(containerExtension: nil, isLive: true), .avPlayer) }
func testMp4UsesAVPlayer() { XCTAssertEqual(PlaybackEngineSelector.engine(containerExtension: "MP4", isLive: false), .avPlayer) }
func testMkvUsesMpv() { XCTAssertEqual(PlaybackEngineSelector.engine(containerExtension: "mkv", isLive: false), .mpv) }
func testAviUsesMpv() { XCTAssertEqual(PlaybackEngineSelector.engine(containerExtension: "avi", isLive: false), .mpv) }
func testMissingExtensionUsesAVPlayer() { XCTAssertEqual(PlaybackEngineSelector.engine(containerExtension: nil, isLive: false), .avPlayer) }
```
- [ ] **Étape 2 : vérifier qu'ils échouent, puis implémenter `PlaybackEngineSelector`.** Vérifier : les tests passent en CI.
- [ ] **Étape 3 : écrire `MPVPlayerView`**
  - Rendu Metal selon l'exemple fourni par MPVKit.
  - Décodage matériel `hwdec=videotoolbox`.
  - Sur tvOS, calage de cadence manuel via `AVDisplayManager.preferredDisplayCriteria`, construit à partir de `container-fps`.
  - Bascule manuelle AVPlayer ↔ mpv dans la sonde.
- [ ] **Étape 4 : compléter le panneau technique pour mpv.** Propriétés `video-codec`, `width`, `height`, `container-fps`, `audio-codec-name`, `audio-params/channel-count`, `hwdec-current`, `frame-drop-count`.
- [ ] **Étape 5 : vérifier.** Le workflow `apple-probe.yml` est vert, et la taille de l'app avant et après MPVKit est notée.
- [ ] **Étape 6 : commit** — `feat(probe-apple): moteur de secours MPVKit (LGPL) pour mkv et avi`

---

### Tâche 11 : livraison TestFlight depuis la CI

**Prérequis utilisateur :**
- adhésion au programme développeur Apple ;
- fiche d'app créée dans App Store Connect pour `app.improvedtv.probe` (tvOS et iOS) ;
- clé API App Store Connect ;
- secrets GitHub : `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8_BASE64`, `APPLE_TEAM_ID`.

**Fichiers :**
- Créer : `.github/workflows/apple-testflight.yml` (déclenchement manuel `workflow_dispatch` uniquement)

- [ ] **Étape 1 : écrire le workflow**
  - Construire le XCFramework et lancer `xcodegen`.
  - `xcodebuild archive` pour tvOS puis iOS, en signature automatique via la clé API (`-allowProvisioningUpdates -authenticationKeyPath … -authenticationKeyID … -authenticationKeyIssuerID …`).
  - `-exportArchive` avec la méthode `app-store-connect`.
  - Envoi avec `xcrun altool --upload-app` et la clé API. Si Apple l'a retiré, utiliser `fastlane pilot upload`.
  - Numéro de build = `github.run_number`.
  - La clé `.p8` est écrite dans un fichier temporaire et supprimée en fin de job.
- [ ] **Étape 2 : vérifier.** Après un lancement manuel, les builds tvOS et iOS apparaissent dans TestFlight et s'installent sur l'Apple TV, l'iPhone et l'iPad du compte.
- [ ] **Étape 3 : commit** — `ci: livraison TestFlight manuelle des sondes Apple`

---

### Tâche 12 : campagne de mesures et rapport de décisions

**Fichiers :**
- Créer : `docs/phase0-resultats.md`
- Modifier : `docs/superpowers/specs/2026-12-13-lecteur-iptv-design.md` (reporter les décisions)

- [ ] **Étape 1 : choisir les contenus de test chez le fournisseur**
  - une chaîne française du direct en 25 ou 50 images/s, entrelacée si possible ;
  - une chaîne 4K ou HDR si elle existe ;
  - un film `.mp4` ;
  - un film `.mkv` avec son AC3 ou E-AC3 ;
  - un épisode de série.
- [ ] **Étape 2 : mesurer et remplir la matrice.**
  - Appareils : Xiaomi Box (TS et M3U8), Apple TV (AVPlayer et mpv), Pixel, iPhone/iPad.
  - Colonnes :
    - lu oui ou non ;
    - codec, résolution et fps ;
    - HDR transmis ;
    - son transmis ou décodé, avec le nombre de canaux ;
    - bascule de cadence effective ;
    - désentrelacement correct, à l'œil ;
    - images perdues sur 2 minutes ;
    - temps jusqu'à la première image ;
    - temps de zapping entre deux chaînes.
  - Ajouter le temps de chargement et de décodage du catalogue complet sur la Xiaomi Box (tâche 7).
- [ ] **Étape 3 : écrire les décisions dans `phase0-resultats.md`**, chacune justifiée par la matrice :
  1. viabilité de KMP sur tvOS (tâches 6 et 9) ;
  2. `TS` ou `M3U8` pour le direct sur Android ;
  3. MPVKit retenu, ou passage à VLCKit, avec le poids ajouté ;
  4. licence de l'extension FFmpeg Android et alternative si elle pose problème ;
  5. calage de cadence activé ou non par défaut, par plateforme ;
  6. risques à porter en phase 1, par exemple la taille du catalogue sur la Xiaomi Box.
- [ ] **Étape 4 : reporter ces décisions dans la spec.** Remplacer les « à mesurer en phase 0 » par les choix retenus.
- [ ] **Étape 5 : commit** — `docs: résultats et décisions de la phase 0`
