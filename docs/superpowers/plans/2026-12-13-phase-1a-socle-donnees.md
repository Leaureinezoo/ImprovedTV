# Phase 1a — Socle de données du cœur : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Objectif :** donner au cœur `core/` tout ce dont l'app aura besoin côté données, sans aucune interface :
- un catalogue (direct, films, séries) **mis en cache dans SQLite**, par playlist ;
- les **favoris** et les **reprises de lecture**, par playlist ;
- un **rechargement sûr** : l'ancien contenu reste utilisable pendant le rechargement, et un échec ne fait rien perdre ;
- le **filtre automatique des langues** ;
- une **recherche indexée**, avec debounce ;
- la **politique de rechargement automatique** ;
- le **stockage sécurisé des mots de passe**.

**Architecture :**
- `XtreamClient` émet les listes **en flux** (`Flow`), sans jamais les garder entières en mémoire.
- `CatalogSync` les écrit par lots dans une **nouvelle génération** de lignes SQLite, puis bascule sur cette génération en une transaction. Les lecteurs voient l'ancienne génération jusqu'à la bascule, et un échec efface seulement la génération en cours.
- La langue de chaque catégorie est détectée **à l'écriture**, à partir de règles stockées en base (des données, pas du code).
- La recherche passe par un index plein texte **FTS4** sur des noms normalisés : minuscules, sans accents.

**Pile technique :**
- celle de la phase 0 (Kotlin Multiplatform, Ktor, kotlinx.serialization, `kotlinx-serialization-json-io`, coroutines, SQLDelight) ;
- `kotlinx-coroutines-test` pour le debounce ;
- Android Keystore et Keychain Apple pour les secrets.

**Spec :** `docs/superpowers/specs/2026-12-13-lecteur-iptv-design.md`. Ce plan couvre la partie **cœur** de la phase 1.

**Découpage de la phase 1** (un plan chacun, dans cet ordre) :
1. **1a — Socle de données du cœur** : ce plan.
2. **1b — Guide TV** : XMLTV en flux, programme actuel et suivant, EPG court Xtream.
3. **1c — App Android** : téléphone et Google TV, playlists, navigation, recherche, lecteur, favoris, réglages du filtre, section « à trier ».
4. **1d — Décodeur audio Dolby** : E-AC3/AC3 logiciel, construit à partir de FFmpeg en LGPL.

## Contraintes globales

- Identifiants : **jamais** dans les logs, les messages, les `toString()` ni la base. Le mot de passe vit uniquement dans `SecretStore`.
- Listes fournisseur **toujours lues en flux**, hors du fil principal. Le catalogue réel compte **55 623 chaînes et 202 238 films**. Le tas d'Android est limité à 256 Mo.
- Rechargement : l'ancien contenu reste lisible pendant le rechargement. En cas d'échec, rien n'est perdu.
- Rechargement automatique : catalogue de plus de **12 h**. Le guide TV (24 h) relève du plan 1b.
- Filtre : par défaut, on garde **`fr` et `en`**. Les règles sont des **données modifiables sans recompiler**. Une catégorie sans langue reconnue va dans **« à trier »**, sans être ni cachée ni montrée en silence. Une décision de l'utilisateur sur une catégorie l'emporte sur les règles. Les catégories non montrées disparaissent aussi de la recherche.
- Recherche : debounce de **200 ms**, annulation de la requête précédente (`mapLatest`), exécution hors du fil principal, index FTS.
- Données par playlist : catalogue, décisions, état, favoris et reprises restent isolés par `playlist_id`. Supprimer une playlist efface ses données et son secret.
- Le cœur doit **toujours compiler pour tvOS**, vérifié par la CI macOS. Aucune dépendance sans artefacts tvOS.
- On conserve `tmdb_id`, `epg_channel_id`, `has_archive` et `archive_days` pour les phases suivantes.

## Points de vigilance (non couverts par les tests unitaires)

1. **Vrais noms de catégories du fournisseur.** Les tests utilisent des noms représentatifs, mais seuls les vrais noms valident les règles de langue. → Le plan 1c affichera le classement réel, et l'utilisateur le vérifiera.
2. **SQLite du système.** FTS4 et le mode WAL sont attendus sur Android 8+ et tvOS. La JVM de test (sqlite-jdbc) ne prouve rien pour Android. → Test instrumenté de la tâche 7 à lancer sur le Pixel.
3. **Rechargement interrompu par la fermeture de l'app.** Une génération à moitié écrite doit être nettoyée au rechargement suivant. → Test de la tâche 5 (`beginGenerationClearsLeftovers`).
4. **Horloge de l'appareil qui recule.** Une date de synchronisation dans le futur ne doit pas bloquer le rechargement automatique. → Test de la tâche 8.
5. **Requêtes de recherche avec des caractères spéciaux** (`"`, `*`, `-`, `:`, emoji). Elles ne doivent jamais faire planter la recherche (syntaxe FTS). → Test de la tâche 7.

---

### Task 1: normalisation des textes

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/text/TextNormalizer.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/text/TextNormalizerTest.kt`

**Interfaces :**
- Produit :
```kotlin
object TextNormalizer {
    /** Minuscules, sans accents (é→e, ç→c, œ→oe, æ→ae, ß→ss), tout ce qui n'est ni lettre ni chiffre → espace, espaces fusionnés. */
    fun normalize(text: String): String
    fun tokens(text: String): List<String>   // normalize(text) découpé sur les espaces, sans vides
}
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun lowercasesAndStripsAccents() = assertEquals("ete francaise", TextNormalizer.normalize("Été Française"))
@Test fun ligaturesAndEszett() = assertEquals("oeuvre aeon strasse", TextNormalizer.normalize("Œuvre Æon Straße"))
@Test fun punctuationAndEmojiBecomeSpaces() = assertEquals("fr tf1 fhd", TextNormalizer.normalize("🇫🇷 FR| TF1+ FHD"))
@Test fun digitsKept() = assertEquals("4k uhd 2024", TextNormalizer.normalize("4K-UHD (2024)"))
@Test fun blankGivesEmpty() = assertEquals("", TextNormalizer.normalize("  ★ | "))
@Test fun tokensSplit() = assertEquals(listOf("vod", "fr", "action"), TextNormalizer.tokens("VOD - FR - Action"))
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*TextNormalizerTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** Code commun uniquement : `java.text.Normalizer` n'existe pas sous tvOS, donc table de correspondance explicite pour les lettres latines accentuées (Latin-1 et Latin étendu-A).
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): normalisation des textes pour la recherche et le filtre`

---

### Task 2: règles de langue, détection et visibilité des catégories

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/language/LanguageRules.kt`, `LanguageDetector.kt`, `CategoryVisibility.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/language/LanguageDetectorTest.kt`, `CategoryVisibilityTest.kt`

**Interfaces :**
- Consomme : `TextNormalizer` (tâche 1).
- Produit :
```kotlin
data class Language(val code: String, val label: String, val aliases: Set<String>)   // alias normalisés
data class LanguageRules(val languages: List<Language>) {
    fun languageOf(alias: String): String?          // alias normalisé → code
    companion object { val DEFAULT: LanguageRules }
}
object LanguageDetector { fun detect(categoryName: String, rules: LanguageRules): String? }   // code ou null
enum class Visibility { SHOWN, HIDDEN, TO_SORT }
object CategoryVisibility {
    fun resolve(language: String?, keptLanguages: Set<String>, userDecision: Boolean?): Visibility
}
```

**`LanguageRules.DEFAULT`** (point de départ, modifiable par l'utilisateur via la tâche 6) :
- `fr` : fr, fra, fre, france, francais, french, vf, vff, vfq, vostfr, quebec, qc
- `en` : en, eng, english, uk, gb, us, usa, ie, au, nz
- autres langues (cachées par défaut) : `de` (de, ger, deu, germany, deutsch, allemagne), `it` (it, ita, italia, italy), `es` (es, esp, spa, spain, espana, latino), `pt` (pt, por, portugal, br, brazil, brasil), `ar` (ar, ara, arab, arabic), `tr` (tr, tur, turkey, turkiye), `nl` (nl, ned, dutch), `pl` (pl, pol, polska), `ru` (ru, rus, russia), `in` (india, hindi), `gr` (gr, greece), `ro` (ro, romania), `al` (al, alb, albania), `exyu` (exyu, balkan), `se` (se, swe, sweden), `no` (no, nor, norway), `dk` (dk, den, denmark), `fi` (fi, fin, finland)
- **Volontairement absents**, donc « à trier » : `ca` (Canada : français ou anglais), `be`, `ch`, `af`/`africa`, `multi`.

**Règle de détection**, appliquée dans l'ordre. Le nom brut est découpé en segments sur `| [ ] ( ) : - ★ • / ,` :
1. Dans le premier segment non vide, le **premier mot** est un alias → sa langue.
2. Dans ce même segment, s'il a au moins 2 mots, le **dernier mot** est un alias → sa langue.
3. Un segment entier qui est **un seul mot alias** → sa langue.
4. Un mot quelconque du nom qui est un **alias d'au moins 4 lettres** → sa langue.
5. Sinon `null`.

**Règle de visibilité :**
- `userDecision` vaut `true` → `SHOWN`, `false` → `HIDDEN` ;
- sinon, langue `null` → `TO_SORT` ;
- langue dans `keptLanguages` → `SHOWN` ;
- autre langue → `HIDDEN`.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
private fun d(name: String) = LanguageDetector.detect(name, LanguageRules.DEFAULT)
@Test fun pipePrefix() = assertEquals("fr", d("FR | Généraliste"))
@Test fun leadingPipe() = assertEquals("fr", d("|FR| NEWS"))
@Test fun englishAliases() { assertEquals("en", d("UK| SPORTS")); assertEquals("en", d("US: ENTERTAINMENT")); assertEquals("en", d("[EN] KIDS")) }
@Test fun otherLanguage() = assertEquals("de", d("DE ★ SPORT"))
@Test fun middleSegment() = assertEquals("fr", d("VOD - FR - Action"))
@Test fun trailingCode() = assertEquals("fr", d("NETFLIX FR"))
@Test fun longAliasAnywhere() = assertEquals("fr", d("Made in France"))
@Test fun vostfrIsFrench() = assertEquals("fr", d("VOSTFR | Séries"))
@Test fun quebecIsFrench() = assertEquals("fr", d("Québec | TVA"))
@Test fun ambiguousCanadaIsUnknown() = assertNull(d("CA | Sports"))
@Test fun noLanguageIsUnknown() = assertNull(d("4K UHD"))
@Test fun shortWordInsideTitleIgnored() = assertNull(d("Live in Concert"))   // « in » n'est pas un alias de 4 lettres
```
`CategoryVisibilityTest` :
```kotlin
private val kept = setOf("fr", "en")
@Test fun keptLanguageShown() = assertEquals(Visibility.SHOWN, CategoryVisibility.resolve("fr", kept, null))
@Test fun otherLanguageHidden() = assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve("de", kept, null))
@Test fun unknownToSort() = assertEquals(Visibility.TO_SORT, CategoryVisibility.resolve(null, kept, null))
@Test fun userShowWins() = assertEquals(Visibility.SHOWN, CategoryVisibility.resolve("de", kept, true))
@Test fun userHideWins() = assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve("fr", kept, false))
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*LanguageDetectorTest*' --tests '*CategoryVisibilityTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** Les alias de `DEFAULT` sont déjà normalisés (minuscules, sans accents). `languageOf` passe par une `Map` construite une seule fois.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): détection de la langue des catégories et visibilité`

---

### Task 3: Xtream en flux et séries

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamClient.kt`, `XtreamJson.kt`, `StreamUrls.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/model/Catalog.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/xtream/XtreamFlowTest.kt`, `XtreamSeriesTest.kt`, et `StreamUrlsTest.kt` (cas `episode` ajouté)

**Interfaces :**
- Consomme : `fetchList` actuel. Il est remplacé par un `fetchFlow` générique sur la même logique de décodage en flux.
- Produit :
```kotlin
// model/Catalog.kt
data class SeriesItem(val seriesId: Long, val name: String, val categoryId: String?, val coverUrl: String?, val tmdbId: Long?)
data class Episode(val id: Long, val season: Int, val number: Int, val title: String, val containerExtension: String?)
data class SeriesInfo(val seasons: List<Int>, val episodes: List<Episode>)   // triés saison puis numéro
// XtreamClient — les fonctions « liste » existantes restent (= flux.toList()) pour la sonde
fun liveStreamsFlow(): Flow<LiveChannel>
fun vodStreamsFlow(): Flow<VodItem>
fun seriesFlow(): Flow<SeriesItem>                    // action=get_series
suspend fun seriesCategories(): List<Category>        // action=get_series_categories
suspend fun seriesInfo(seriesId: Long): SeriesInfo    // action=get_series_info&series_id=…
// StreamUrls
fun episode(c: XtreamCredentials, episodeId: Long, containerExtension: String?): String   // {base}/series/{u}/{p}/{id}.{ext}, défaut mp4
```
Le décodage des flux a lieu sur `Dispatchers.Default` (`flowOn`). Les erreurs sont levées en `XtreamException` masquée **au moment de la collecte**.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
// XtreamFlowTest
@Test fun liveFlowMatchesList() = runTest { assertEquals(clientReturning(LIVE_MIXED).liveStreams(), clientReturning(LIVE_MIXED).liveStreamsFlow().toList()) }
@Test fun flowErrorIsRedactedXtreamException() = runTest {
    val e = assertFailsWith<XtreamException> { clientReturning("<html/>").vodStreamsFlow().toList() }
    assertFalse("secret" in e.reason)
}
// XtreamSeriesTest — SERIES_LIST : series_id "7" et 8, tmdb "" ; SERIES_INFO_OBJECT : "episodes":{"1":[…],"2":[…]} ;
// SERIES_INFO_ARRAY : "episodes":[[…saison 1…],[…saison 2…]] ; ids d'épisodes en chaîne
@Test fun seriesListTolerant() = runTest {
    val s = clientReturning(SERIES_LIST).seriesFlow().toList()
    assertEquals(listOf(7L, 8L), s.map { it.seriesId }); assertNull(s[0].tmdbId)
}
@Test fun seriesInfoEpisodesKeyedBySeason() = runTest {
    val info = clientReturning(SERIES_INFO_OBJECT).seriesInfo(7)
    assertEquals(listOf(1, 2), info.seasons)
    assertEquals(Episode(1001, 1, 1, "Pilote", "mkv"), info.episodes.first())
}
@Test fun seriesInfoEpisodesAsArray() = runTest { assertEquals(listOf(1, 2), clientReturning(SERIES_INFO_ARRAY).seriesInfo(7).seasons) }
// StreamUrlsTest
@Test fun episodeUrl() = assertEquals("http://d.tld/series/u%40x/p%2Fq/1001.mkv", StreamUrls.episode(c, 1001, "mkv"))
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XtreamFlowTest*' --tests '*XtreamSeriesTest*' --tests '*StreamUrlsTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.**
  - `fetchFlow` repose sur `flow { statement.execute { … decodeSourceToSequence … emit } }.flowOn(Dispatchers.Default)`.
  - `seriesInfo` décode un objet. `episodes` est lu en `JsonElement`, puis traité selon sa forme (objet ou tableau). La réponse est petite, l'arbre JSON y est donc acceptable.
  - `LargeCatalogMemoryTest` doit rester vert.
- [ ] **Étape 4 : vérifier qu'ils passent**, ainsi que toute la suite : `./gradlew :core:jvmTest`. Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): listes Xtream en flux et séries`

---

### Task 4: schéma du catalogue

**Fichiers :**
- Créer : `core/src/commonMain/sqldelight/app/improvedtv/core/db/Catalog.sq`, `core/src/commonMain/sqldelight/app/improvedtv/core/db/Language.sq`
- Modifier : `core/build.gradle.kts` (dialecte SQLDelight `sqlite-3-38-dialect` si FTS4 l'exige)
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/db/SchemaTest.kt`

**Schéma** (une seule table d'éléments pour les trois sortes, colonnes facultatives selon la sorte) :
```sql
CREATE TABLE CatalogState (playlist_id INTEGER NOT NULL, kind TEXT NOT NULL, current_generation INTEGER NOT NULL DEFAULT 0,
  synced_at INTEGER, item_count INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (playlist_id, kind));
CREATE TABLE Category (playlist_id INTEGER NOT NULL, kind TEXT NOT NULL, generation INTEGER NOT NULL,
  category_id TEXT NOT NULL, name TEXT NOT NULL, position INTEGER NOT NULL, language TEXT);
CREATE INDEX Category_lookup ON Category(playlist_id, kind, generation, position);
CREATE TABLE CategoryDecision (playlist_id INTEGER NOT NULL, kind TEXT NOT NULL, category_id TEXT NOT NULL,
  visible INTEGER NOT NULL, PRIMARY KEY (playlist_id, kind, category_id));
CREATE TABLE CatalogItem (playlist_id INTEGER NOT NULL, kind TEXT NOT NULL, generation INTEGER NOT NULL,
  item_id INTEGER NOT NULL, name TEXT NOT NULL, category_id TEXT, image_url TEXT, epg_channel_id TEXT,
  has_archive INTEGER NOT NULL DEFAULT 0, archive_days INTEGER, container_ext TEXT, tmdb_id INTEGER, position INTEGER NOT NULL);
CREATE INDEX CatalogItem_byCategory ON CatalogItem(playlist_id, kind, generation, category_id, position);
CREATE VIRTUAL TABLE CatalogSearch USING fts4(name_norm, item_rowid, notindexed=item_rowid);
-- Language.sq
CREATE TABLE LanguageAlias (code TEXT NOT NULL, label TEXT NOT NULL, alias TEXT NOT NULL, PRIMARY KEY (code, alias));
CREATE TABLE KeptLanguage (code TEXT NOT NULL PRIMARY KEY);
```
`item_id` n'est **pas unique** : un même flux peut figurer dans plusieurs catégories. `CatalogSearch.item_rowid` pointe vers `CatalogItem.rowid`.

- [ ] **Étape 1 : écrire le test qui échoue**
```kotlin
@Test fun schemaCreatesAndFtsMatches() {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ImprovedTVDatabase.Schema.create(it) }
    driver.execute(null, "INSERT INTO CatalogSearch(name_norm, item_rowid) VALUES ('fr tf1 fhd', 1)", 0)
    val hits = driver.executeQuery(null, "SELECT item_rowid FROM CatalogSearch WHERE CatalogSearch MATCH 'tf*'",
        { c -> QueryResult.Value(buildList { while (c.next().value) add(c.getLong(0)) }) }, 0).value
    assertEquals(listOf(1L), hits)
}
```
- [ ] **Étape 2 : vérifier qu'il échoue.** Lancer : `./gradlew :core:jvmTest --tests '*SchemaTest*'`. Attendu : la table `CatalogSearch` n'existe pas.
- [ ] **Étape 3 : écrire les deux fichiers `.sq`**, avec les requêtes nommées dont les tâches 5 à 7 ont besoin. Si SQLDelight refuse `USING fts4`, passer au dialecte `sqlite-3-38` ; à défaut, créer la table virtuelle dans `DriverFactory`, juste après `Schema.create`. Consigner le choix dans le journal.
- [ ] **Étape 4 : vérifier qu'il passe**, ainsi que toute la suite. Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): schéma du catalogue, des langues et index de recherche`

---

### Task 5: magasin du catalogue par générations

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/CatalogStore.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/catalog/CatalogStoreTest.kt`

**Interfaces :**
- Produit :
```kotlin
enum class CatalogKind { LIVE, MOVIE, SERIES }
data class CategoryRow(val id: String, val name: String, val position: Int, val language: String?)
data class ItemRow(val id: Long, val name: String, val categoryId: String?, val imageUrl: String?, val epgChannelId: String?,
                   val hasArchive: Boolean, val archiveDays: Int?, val containerExtension: String?, val tmdbId: Long?, val position: Int)
data class CategoryView(val id: String, val name: String, val language: String?, val userDecision: Boolean?)
data class CatalogStateView(val generation: Long, val syncedAtEpochSeconds: Long?, val itemCount: Int)
class CatalogStore(db: ImprovedTVDatabase) {
    fun beginGeneration(playlistId: Long, kind: CatalogKind): Long          // efface les restes d'une génération avortée
    fun insertCategories(playlistId: Long, kind: CatalogKind, generation: Long, rows: List<CategoryRow>)
    fun insertItems(playlistId: Long, kind: CatalogKind, generation: Long, rows: List<ItemRow>)   // + index FTS, 1 transaction par lot
    fun commitGeneration(playlistId: Long, kind: CatalogKind, generation: Long, syncedAtEpochSeconds: Long, itemCount: Int)
    fun discardGeneration(playlistId: Long, kind: CatalogKind, generation: Long)
    fun pruneOldGenerations(playlistId: Long, kind: CatalogKind)
    fun state(playlistId: Long, kind: CatalogKind): CatalogStateView?
    fun categories(playlistId: Long, kind: CatalogKind): List<CategoryView>                // génération courante, ordre `position`
    fun items(playlistId: Long, kind: CatalogKind, categoryId: String, offset: Long, limit: Long): List<ItemRow>
    fun setDecision(playlistId: Long, kind: CatalogKind, categoryId: String, visible: Boolean?)   // null = retirer la décision
    fun updateCategoryLanguages(playlistId: Long, kind: CatalogKind, languageOf: (String) -> String?)   // re-classement, génération courante
    fun deletePlaylistData(playlistId: Long)
}
```

- [ ] **Étape 1 : écrire les tests qui échouent** (base JDBC en mémoire, helpers `item(id, cat, pos)` et `fill(gen, n)`)
```kotlin
@Test fun readersSeeOldGenerationUntilCommit() {
    commitWith(gen1 = 3 items)
    val g2 = store.beginGeneration(P, CatalogKind.LIVE); store.insertItems(P, CatalogKind.LIVE, g2, items(5))
    assertEquals(3, store.items(P, CatalogKind.LIVE, "c", 0, 100).size)
    store.commitGeneration(P, CatalogKind.LIVE, g2, 2000, 5)
    assertEquals(5, store.items(P, CatalogKind.LIVE, "c", 0, 100).size)
}
@Test fun discardKeepsPreviousContent() { /* gen1 commitée, gen2 insérée puis discard → 3 éléments, state.generation == gen1 */ }
@Test fun beginGenerationClearsLeftovers() { /* gen2 insérée sans commit ni discard (app tuée) → beginGeneration renvoie gen2 de nouveau, vide */ }
@Test fun pruneRemovesOldRowsAndSearchEntries() { /* après commit gen2 + prune : COUNT(*) gen1 == 0 dans CatalogItem et CatalogSearch */ }
@Test fun itemsArePagedInPositionOrder() = assertEquals(listOf(10L, 11L), store.items(P, CatalogKind.MOVIE, "c", offset = 10, limit = 2).map { it.id })
@Test fun duplicateStreamInTwoCategoriesKept() { /* même id dans « a » et « b » → présent dans les deux */ }
@Test fun decisionsSurviveRefresh() { /* setDecision("c", false) puis nouvelle génération commitée → categories()[c].userDecision == false */ }
@Test fun playlistsAreIsolatedAndDeletable() { /* P et Q remplies ; deletePlaylistData(P) → P vide, Q intacte, décisions de P effacées */ }
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*CatalogStoreTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.**
  - La génération suivante vaut `current_generation + 1`.
  - `beginGeneration` supprime d'abord toute ligne de cette génération.
  - `insertItems` écrit dans `CatalogItem`, puis insère `TextNormalizer.normalize(name)` dans `CatalogSearch`, avec le `rowid` retourné.
  - `pruneOldGenerations` supprime les entrées FTS **avant** les lignes qu'elles référencent.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): catalogue SQLite par générations (rechargement sans perte)`

---

### Task 6: réglages de langues et filtre des catégories

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/language/LanguageSettings.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/catalog/CategoryFilter.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/language/LanguageSettingsTest.kt`, `core/src/jvmTest/kotlin/app/improvedtv/core/catalog/CategoryFilterTest.kt`

**Interfaces :**
- Consomme : `LanguageRules`, `LanguageDetector`, `CategoryVisibility` (tâche 2) ; `CatalogStore` (tâche 5).
- Produit :
```kotlin
class LanguageSettings(db: ImprovedTVDatabase) {
    fun rules(): LanguageRules                       // initialisé depuis LanguageRules.DEFAULT au premier appel
    fun keptLanguages(): Set<String>                 // défaut {"fr", "en"}
    fun setKeptLanguages(codes: Set<String>)
    fun addAlias(code: String, alias: String)        // alias normalisé avant stockage ; crée la langue si besoin (label = code)
    fun removeAlias(code: String, alias: String)
}
data class FilteredCategory(val category: CategoryView, val visibility: Visibility)
class CategoryFilter(private val store: CatalogStore, private val settings: LanguageSettings) {
    fun shown(playlistId: Long, kind: CatalogKind): List<CategoryView>
    fun toSort(playlistId: Long, kind: CatalogKind): List<CategoryView>
    fun all(playlistId: Long, kind: CatalogKind): List<FilteredCategory>
    fun decide(playlistId: Long, kind: CatalogKind, categoryId: String, visible: Boolean?)
    fun reclassify(playlistId: Long)   // après une modification des alias : recalcule `language` pour les 3 sortes
}
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun defaultsSeededOnce() { assertEquals(setOf("fr", "en"), settings.keptLanguages()); assertEquals("fr", settings.rules().languageOf("vostfr")) }
@Test fun aliasIsNormalized() { settings.addAlias("fr", "Belgique FR"); assertEquals("fr", settings.rules().languageOf("belgique fr")) }
@Test fun shownExcludesOtherLanguagesAndUnknown() {
    // catégories : « FR | Infos » (fr), « DE | Sport » (de), « 4K UHD » (null)
    assertEquals(listOf("FR | Infos"), filter.shown(P, CatalogKind.LIVE).map { it.name })
    assertEquals(listOf("4K UHD"), filter.toSort(P, CatalogKind.LIVE).map { it.name })
}
@Test fun userDecisionMovesCategory() { filter.decide(P, CatalogKind.LIVE, "4k", true); assertTrue("4K UHD" in filter.shown(P, CatalogKind.LIVE).map { it.name }) }
@Test fun keepingGermanShowsIt() { settings.setKeptLanguages(setOf("fr", "en", "de")); assertTrue("DE | Sport" in filter.shown(P, CatalogKind.LIVE).map { it.name }) }
@Test fun newAliasReclassifies() {
    settings.addAlias("fr", "uhd"); filter.reclassify(P)
    assertEquals(emptyList(), filter.toSort(P, CatalogKind.LIVE))
}
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*LanguageSettingsTest*' --tests '*CategoryFilterTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** `shown` et `toSort` appliquent `CategoryVisibility.resolve` à `CatalogStore.categories`.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): réglages de langues et filtre automatique des catégories`

---

### Task 7: synchronisation du catalogue et recherche

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/CatalogSync.kt`, `CatalogSearch.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/catalog/CatalogSyncTest.kt`, `CatalogSearchTest.kt`, `LargeSyncMemoryTest.kt`
- Test instrumenté : `core/src/androidDeviceTest/kotlin/app/improvedtv/core/catalog/AndroidSqliteFtsTest.kt` (activer `withDeviceTestBuilder {}`)

**Interfaces :**
- Consomme : `XtreamClient` (flux et catégories, tâche 3) ; `CatalogStore` (tâche 5) ; `LanguageSettings`, `CategoryFilter` (tâche 6).
- Produit :
```kotlin
data class SyncReport(val kind: CatalogKind, val categoryCount: Int, val itemCount: Int, val durationMs: Long)
class CatalogSync(private val store: CatalogStore, private val settings: LanguageSettings, private val nowEpochSeconds: () -> Long) {
    /** Recharge les sortes demandées. En cas d'échec d'une sorte, sa génération en cours est effacée, l'ancienne reste, et l'erreur est relevée. */
    suspend fun refresh(playlistId: Long, client: XtreamClient, kinds: Set<CatalogKind> = CatalogKind.entries.toSet()): List<SyncReport>
}
data class SearchHit(val kind: CatalogKind, val itemId: Long, val name: String, val categoryId: String?)
class CatalogSearch(private val db: ImprovedTVDatabase, private val filter: CategoryFilter) {
    /** Jetons normalisés en préfixe (« tf1* fhd* »), génération courante, catégories SHOWN uniquement. Requête vide → liste vide. */
    fun search(playlistId: Long, query: String, kinds: Set<CatalogKind>, limit: Int = 50): List<SearchHit>
}
```
- L'écriture se fait par **lots de 2 000** éléments, sur `Dispatchers.Default`.
- La langue de chaque catégorie est détectée avec `settings.rules()` au moment de l'insertion.
- Après chaque sorte réussie : `commitGeneration` puis `pruneOldGenerations`.

- [ ] **Étape 1 : écrire les tests qui échouent** (MockEngine qui répond selon le paramètre `action`)
```kotlin
// CatalogSyncTest
@Test fun refreshFillsAllKinds() = runTest {
    val reports = sync.refresh(P, client(ok = true))
    assertEquals(setOf(CatalogKind.LIVE, CatalogKind.MOVIE, CatalogKind.SERIES), reports.map { it.kind }.toSet())
    assertEquals("fr", store.categories(P, CatalogKind.LIVE).first { it.name == "FR | Généraliste" }.language)
}
@Test fun failedRefreshKeepsPreviousCatalog() = runTest {
    sync.refresh(P, client(ok = true))
    assertFailsWith<XtreamException> { sync.refresh(P, client(vodBody = "<html/>")) }
    assertEquals(2, store.state(P, CatalogKind.MOVIE)!!.itemCount)   // ancien catalogue intact
}
@Test fun syncedAtRecorded() = runTest { sync.refresh(P, client(ok = true)); assertEquals(NOW, store.state(P, CatalogKind.LIVE)!!.syncedAtEpochSeconds) }
// LargeSyncMemoryTest (tas de test 320 Mo) : 202 238 films générés → refresh(MOVIE) réussit, itemCount == 202 238
// CatalogSearchTest
@Test fun accentInsensitivePrefix() = assertEquals(listOf("Les Misérables"), search("miser").map { it.name })
@Test fun multiTokenPrefix() = assertEquals(listOf("FR| TF1 FHD"), search("tf1 fh").map { it.name })
@Test fun hiddenAndUnsortedExcluded() = assertTrue(search("sport").none { it.categoryId == "de-sport" || it.categoryId == "4k" })
@Test fun otherPlaylistExcluded() = assertTrue(search("tf1", playlist = Q).isEmpty())
@Test fun specialCharactersNeverThrow() { for (q in listOf("\"", "*", "-", "a:b", "🇫🇷", "NEAR", "tf1 OR")) search(q) }
@Test fun blankQueryEmpty() = assertTrue(search("   ").isEmpty())
// AndroidSqliteFtsTest (instrumenté, sur appareil) : la même requête MATCH 'tf*' fonctionne avec AndroidSqliteDriver
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*CatalogSyncTest*' --tests '*CatalogSearchTest*' --tests '*LargeSyncMemoryTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.**
  - La requête FTS est construite **uniquement** à partir de `TextNormalizer.tokens`, chaque jeton suffixé par `*` : aucune syntaxe FTS ne passe.
  - La jointure se fait sur `CatalogItem.rowid = item_rowid`, filtrée par génération courante et par catégories `SHOWN`.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : test sur appareil.** Si le Pixel est branché (`adb devices`), lancer `./gradlew :core:connectedAndroidDeviceTest`. Attendu : PASS. Sinon, le noter au journal comme « à faire ».
- [ ] **Étape 6 : commit** — `feat(core): synchronisation du catalogue en flux et recherche indexée`

---

### Task 8: politique de rechargement et recherche avec debounce

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/RefreshPolicy.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/catalog/SearchController.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/catalog/RefreshPolicyTest.kt`, `SearchControllerTest.kt`

**Interfaces :**
- Consomme : `CatalogStateView` (tâche 5), `SearchHit` (tâche 7).
- Produit :
```kotlin
object RefreshPolicy {
    const val CATALOG_MAX_AGE_SECONDS: Long = 12 * 3600
    fun catalogNeedsRefresh(state: CatalogStateView?, nowEpochSeconds: Long): Boolean
}
class SearchController(scope: CoroutineScope, private val search: suspend (String) -> List<SearchHit>, debounceMs: Long = 200) {
    val results: StateFlow<List<SearchHit>>
    fun onQueryChanged(query: String)
}
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun neverSyncedNeedsRefresh() = assertTrue(RefreshPolicy.catalogNeedsRefresh(null, NOW))
@Test fun elevenHoursIsFresh() = assertFalse(RefreshPolicy.catalogNeedsRefresh(state(syncedAt = NOW - 11 * 3600), NOW))
@Test fun thirteenHoursIsStale() = assertTrue(RefreshPolicy.catalogNeedsRefresh(state(syncedAt = NOW - 13 * 3600), NOW))
@Test fun futureTimestampNeedsRefresh() = assertTrue(RefreshPolicy.catalogNeedsRefresh(state(syncedAt = NOW + 3600), NOW))
// SearchControllerTest (runTest, temps virtuel)
@Test fun typingQuicklySearchesOnce() = runTest {
    val calls = mutableListOf<String>(); val c = controller(backgroundScope) { calls += it; emptyList() }
    c.onQueryChanged("t"); advanceTimeBy(50); c.onQueryChanged("tf"); advanceTimeBy(50); c.onQueryChanged("tf1"); advanceTimeBy(250)
    assertEquals(listOf("tf1"), calls)
}
@Test fun newQueryCancelsSlowSearch() = runTest {
    val c = controller(backgroundScope) { q -> if (q == "a") delay(10_000); listOf(hit(q)) }
    c.onQueryChanged("a"); advanceTimeBy(300); c.onQueryChanged("b"); advanceTimeBy(300)
    assertEquals(listOf("b"), c.results.value.map { it.name })
}
@Test fun blankQueryClearsWithoutSearching() = runTest {
    var called = false; val c = controller(backgroundScope) { called = true; emptyList() }
    c.onQueryChanged("  "); advanceTimeBy(300); assertFalse(called); assertTrue(c.results.value.isEmpty())
}
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*RefreshPolicyTest*' --tests '*SearchControllerTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** `MutableStateFlow` → `debounce(debounceMs)` → `distinctUntilChanged` → `mapLatest`, avec la requête vide court-circuitée en `emptyList()` → `stateIn(scope, SharingStarted.Eagerly, emptyList())`.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): rechargement automatique et recherche avec debounce`

---

### Task 9: favoris et reprises de lecture

**Fichiers :**
- Créer : `core/src/commonMain/sqldelight/app/improvedtv/core/db/UserData.sq`, `core/src/commonMain/kotlin/app/improvedtv/core/userdata/UserDataStore.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/userdata/UserDataStoreTest.kt`

**Interfaces :**
- Consomme : `CatalogKind` (tâche 5).
- Produit :
```kotlin
data class PlaybackProgress(val kind: CatalogKind, val itemId: Long, val positionMs: Long, val durationMs: Long, val updatedAtEpochSeconds: Long)
class UserDataStore(db: ImprovedTVDatabase, private val nowEpochSeconds: () -> Long) {
    fun setFavorite(playlistId: Long, kind: CatalogKind, itemId: Long, favorite: Boolean)
    fun favorites(playlistId: Long, kind: CatalogKind): List<Long>          // du plus récent au plus ancien
    fun saveProgress(playlistId: Long, kind: CatalogKind, itemId: Long, positionMs: Long, durationMs: Long)
    fun progress(playlistId: Long, kind: CatalogKind, itemId: Long): PlaybackProgress?
    fun continueWatching(playlistId: Long, limit: Int = 20): List<PlaybackProgress>   // entamés et < 95 %, plus récents d'abord
    fun deletePlaylistData(playlistId: Long)
}
```
Schéma : `Favorite(playlist_id, kind, item_id, added_at, PRIMARY KEY(playlist_id, kind, item_id))` et `Progress(playlist_id, kind, item_id, position_ms, duration_ms, updated_at, PRIMARY KEY(playlist_id, kind, item_id))`. La clé est l'**identifiant fournisseur**, stable d'un rechargement à l'autre : favoris et reprises survivent donc aux rechargements.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun favoritesNewestFirst() { store.setFavorite(P, LIVE, 1, true); clock += 1; store.setFavorite(P, LIVE, 2, true); assertEquals(listOf(2L, 1L), store.favorites(P, LIVE)) }
@Test fun unfavorite() { store.setFavorite(P, LIVE, 1, true); store.setFavorite(P, LIVE, 1, false); assertTrue(store.favorites(P, LIVE).isEmpty()) }
@Test fun progressOverwritten() { store.saveProgress(P, MOVIE, 9, 1_000, 10_000); store.saveProgress(P, MOVIE, 9, 5_000, 10_000); assertEquals(5_000, store.progress(P, MOVIE, 9)!!.positionMs) }
@Test fun continueWatchingSkipsFinishedAndUnstarted() {
    store.saveProgress(P, MOVIE, 1, 9_600, 10_000)   // ≥ 95 % : terminé
    store.saveProgress(P, MOVIE, 2, 0, 10_000)       // pas entamé
    store.saveProgress(P, MOVIE, 3, 4_000, 10_000)
    assertEquals(listOf(3L), store.continueWatching(P).map { it.itemId })
}
@Test fun playlistsIsolated() { store.setFavorite(P, LIVE, 1, true); assertTrue(store.favorites(Q, LIVE).isEmpty()); store.deletePlaylistData(P); assertTrue(store.favorites(P, LIVE).isEmpty()) }
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*UserDataStoreTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** `setFavorite(true)` sur un favori existant conserve sa date d'ajout (`INSERT OR IGNORE`).
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): favoris et reprises de lecture par playlist`

---

### Task 10: secrets et service des playlists

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/secret/SecretStore.kt`, avec `InMemorySecretStore` en `commonMain`, `AndroidKeystoreSecretStore` en `androidMain` et `KeychainSecretStore` en `appleMain`
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/playlist/PlaylistService.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/playlist/PlaylistServiceTest.kt` ; test instrumenté `core/src/androidDeviceTest/kotlin/app/improvedtv/core/secret/AndroidKeystoreSecretStoreTest.kt`

**Interfaces :**
- Consomme : `PlaylistRepository` (phase 0), `CatalogStore` (tâche 5), `UserDataStore` (tâche 9), `XtreamServer` et `XtreamCredentials` (phase 0).
- Produit :
```kotlin
interface SecretStore { fun put(key: String, value: String); fun get(key: String): String?; fun remove(key: String) }
class InMemorySecretStore : SecretStore
class AndroidKeystoreSecretStore(context: Context) : SecretStore   // clé AES-GCM « improvedtv.secrets » dans AndroidKeyStore, chiffré base64 dans SharedPreferences « secrets »
class KeychainSecretStore : SecretStore                           // kSecClassGenericPassword, service « app.improvedtv »
class PlaylistService(private val repo: PlaylistRepository, private val secrets: SecretStore, private val store: CatalogStore, private val userData: UserDataStore) {
    fun add(name: String, server: XtreamServer, username: String, password: String): Long
    fun credentials(playlistId: Long): XtreamCredentials?          // null si playlist ou secret absent
    fun updatePassword(playlistId: Long, password: String)
    fun delete(playlistId: Long)                                   // playlist + secret + catalogue + favoris et reprises
}
```
La clé du secret vaut `"playlist.<id>.password"`.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun credentialsRoundTrip() { val id = service.add("A", srv, "u", "secret"); assertEquals(XtreamCredentials(srv, "u", "secret"), service.credentials(id)) }
@Test fun passwordNeverInDatabase() { service.add("A", srv, "u", "s3cr3t-unique"); assertFalse(dumpAllTables(db).contains("s3cr3t-unique")) }
@Test fun deleteRemovesSecretCatalogAndUserData() {
    val id = service.add("A", srv, "u", "p"); fillCatalog(id); userData.setFavorite(id, CatalogKind.LIVE, 1, true); service.delete(id)
    assertNull(secrets.get("playlist.$id.password")); assertNull(store.state(id, CatalogKind.LIVE)); assertTrue(userData.favorites(id, CatalogKind.LIVE).isEmpty())
}
@Test fun missingSecretGivesNullCredentials() { val id = service.add("A", srv, "u", "p"); secrets.remove("playlist.$id.password"); assertNull(service.credentials(id)) }
// AndroidKeystoreSecretStoreTest (sur appareil) : put/get/remove ; la valeur stockée dans les SharedPreferences ≠ valeur en clair
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*PlaylistServiceTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** `KeychainSecretStore` utilise `platform.Security` (`SecItemAdd`, `SecItemCopyMatching`, `SecItemDelete`). Sa compilation est vérifiée par la CI macOS (`tvosSimulatorArm64Test`).
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS. Lancer le test instrumenté sur le Pixel s'il est branché.
- [ ] **Étape 5 : commit** — `feat(core): mots de passe dans le trousseau du système et service des playlists`

---

### Task 11: CI verte et bilan

**Fichiers :**
- Modifier : `.github/workflows/core.yml` si besoin (rien n'est prévu)

- [ ] **Étape 1 : lancer toute la suite locale.** `./gradlew :core:jvmTest :core:testAndroidHostTest :probe-android:testDebugUnitTest :probe-android:assembleDebug`. Attendu : PASS. La sonde doit continuer de compiler, car les fonctions « liste » sont conservées.
- [ ] **Étape 2 : pousser et vérifier la CI.** Les jobs `linux` et `apple` sont verts. Le job `apple` prouve que le schéma FTS, les flux et `KeychainSecretStore` compilent et passent sur tvOS et iOS.
- [ ] **Étape 3 : commit éventuel** — `ci: …` (seulement si le workflow a dû changer)
