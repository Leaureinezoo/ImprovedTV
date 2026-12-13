# Phase 1b — Guide TV : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Objectif :** donner au cœur `core/` un **guide TV** (EPG) complet, sans interface :
- programme **en cours et suivant** pour une liste de chaînes ;
- grille d'une chaîne sur une plage horaire ;
- **rechargement sûr** du guide, au même modèle que le catalogue (rien n'est perdu en cas d'échec) ;
- rechargement automatique après **24 h** ;
- **EPG court Xtream** (`get_short_epg`) en complément.

**Architecture :**
- Le guide XMLTV (`xmltv.php`), qui peut dépasser 100 Mo, est **téléchargé en flux dans un fichier temporaire**, puis **lu en flux** par un analyseur XMLTV dédié. Jamais en entier en mémoire.
- Seuls les programmes des **chaînes montrées** (filtre des langues) et dans une **fenêtre de temps** (6 h avant, 48 h après) sont gardés. La spec le demande (« les catégories filtrées disparaissent aussi du guide »), et c'est indispensable vu la taille du catalogue (55 623 chaînes).
- Écriture par **générations** dans SQLite, comme `CatalogStore`. Les programmes sont reliés aux chaînes par `epg_channel_id`, normalisé (espaces retirés, minuscules).

**Pile technique :**
- celle du plan 1a ;
- `kotlinx-io` (`SystemFileSystem`, `Source`) pour le fichier temporaire et la lecture en flux ;
- `kotlin.io.encoding.Base64` pour l'EPG court.

**Spec :** `docs/superpowers/specs/2026-12-13-lecteur-iptv-design.md` (sections « Rechargement », « Filtre », « Phases »). **Plan précédent :** `docs/superpowers/plans/2026-12-13-phase-1a-socle-donnees.md` et son bilan `docs/phase-1a-bilan.md`.

**Choix de ce plan :** l'analyseur XML est **écrit dans le projet** et limité au sous-ensemble utile à XMLTV : éléments, attributs, texte, entités, CDATA, commentaires et prologue ignorés.
- **Pourquoi :** il faut une lecture en flux sur un `kotlinx.io.Source`, en code commun, qui compile et tourne sur Android, la JVM, iOS **et tvOS**. Aucune bibliothèque n'a été vérifiée sur ces quatre points.
- **Coût :** environ 200 lignes, entièrement couvertes par des tests qui tournent aussi sur les simulateurs iOS et tvOS (`commonTest`).

## Contraintes globales

- **Lecture en flux, partout.** Téléchargement par blocs de 64 Kio vers un fichier, analyse programme par programme, insertion par lots de 2 000. Tas d'Android : 256 Mo. Guide réel attendu : plus de 100 Mo.
- **Travail hors du fil principal** (`Dispatchers.IO` pour les fichiers et SQLite, cf. bilan 1a).
- **Rechargement sûr :**
  - un seul rechargement du guide à la fois ;
  - la génération en cours est effacée seulement **avant** la bascule ;
  - le nettoyage après la bascule n'est jamais bloquant ;
  - une liste vide ne remplace pas un guide qui avait du contenu ;
  - le fichier temporaire est **toujours** supprimé.
- **Guide filtré** : uniquement les chaînes du direct dans des catégories **montrées** (même règle SQL que la recherche : décision « montrer », ou pas de décision et langue gardée).
- **Fenêtre de temps** : de `now - 6 h` à `now + 48 h` (constantes `EpgSync.PAST_SECONDS` et `EpgSync.FUTURE_SECONDS`). Le rattrapage (phase 3) l'élargira vers le passé.
- **Identifiants de chaîne** : comparés après `EpgIds.normalize` (trim + minuscules), des deux côtés.
- **Heures** stockées en secondes UTC. Un horodatage XMLTV sans décalage est lu comme UTC.
- **Identifiants Xtream** jamais dans les messages ni les logs : toute erreur passe par `Redactor`.
- Tout reste compilable **et testé** pour tvOS (CI macOS, `commonTest` exécuté sur simulateurs).

## Points de vigilance (non couverts par les tests unitaires)

1. **XMLTV réel du fournisseur.** Ids de chaîne avec une casse ou des espaces différents, décalages horaires absents ou exotiques, titres en plusieurs langues. → Tests des tâches 1, 2 et 4 avec ces cas. La validation finale se fera sur le vrai guide en 1c.
2. **Téléchargement interrompu** (réseau, app tuée) qui laisse un fichier partiel ou tronqué. → Tests des tâches 2 (document tronqué) et 6 (guide précédent conservé, fichier temporaire supprimé).
3. **Programmes sans heure de fin, qui se chevauchent ou dans le désordre.** → Règle : une heure de fin absente vaut début + 1 h ; « en cours et suivant » se calcule par requête triée. Tests des tâches 2 et 4.
4. **Changement d'heure** (+0100 / +0200). → Le décalage écrit dans chaque horodatage fait foi. Tests de la tâche 1.
5. **Volume sur la Xiaomi Box** : durée d'insertion et taille de la base pour quelques milliers de chaînes sur 54 h. → Test mémoire de la tâche 6 ; mesure réelle sur la box en 1c (à reporter dans le bilan).

---

### Task 1: horodatages XMLTV

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/epg/XmltvTime.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/epg/XmltvTimeTest.kt`

**Interfaces :**
- Produit :
```kotlin
object XmltvTime {
    /**
     * « yyyyMMddHHmmss ±HHMM », sans espace, sans secondes (« yyyyMMddHHmm ») ou sans décalage (= UTC).
     * Renvoie des secondes UTC, ou null si illisible.
     */
    fun parse(value: String): Long?
}
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun winterOffset() = assertEquals(1797188400L, XmltvTime.parse("20261213200000 +0100"))
@Test fun summerOffset() = assertEquals(1784138400L, XmltvTime.parse("20260715200000 +0200"))
@Test fun noOffsetIsUtc() = assertEquals(1797188400L, XmltvTime.parse("20261213190000"))
@Test fun noSecondsNegativeOffsetNoSpace() = assertEquals(1797211800L, XmltvTime.parse("202612132030-0500"))
@Test fun leapDay() = assertEquals(1709251199L, XmltvTime.parse("20240229235959 +0000"))
@Test fun garbageIsNull() { assertNull(XmltvTime.parse("")); assertNull(XmltvTime.parse("2026-12-13 20:00")); assertNull(XmltvTime.parse("20261332250000 +0100")) }
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XmltvTimeTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter**, en code commun : nombre de jours depuis 1970 par l'algorithme `days_from_civil`, pas de dépendance de dates. Un mois, un jour, une heure ou une minute hors plage → `null`.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): lecture des horodatages XMLTV`

---

### Task 2: analyseur XMLTV en flux

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/epg/XmlPullReader.kt` (lexer interne), `core/src/commonMain/kotlin/app/improvedtv/core/epg/XmltvParser.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/epg/XmltvParserTest.kt`, `core/src/jvmTest/kotlin/app/improvedtv/core/epg/LargeXmltvMemoryTest.kt`

**Interfaces :**
- Consomme : `XmltvTime` (tâche 1).
- Produit :
```kotlin
data class XmltvProgramme(
    val channelId: String,            // brut, tel que dans le fichier
    val startEpochSeconds: Long,
    val stopEpochSeconds: Long,       // début + 3600 si absent ou illisible
    val title: String,
    val subTitle: String?,
    val description: String?,
    val category: String?,
)
class XmltvException(message: String) : Exception(message)
class XmltvParser(private val preferredLanguages: List<String> = listOf("fr", "en")) {
    /**
     * Lit le document en flux et appelle [onProgramme] pour chaque programme valide (canal, début et titre présents).
     * Renvoie le nombre de programmes ignorés. Lève XmltvException si le document est illisible ou tronqué.
     */
    fun parse(source: Source, onProgramme: (XmltvProgramme) -> Unit): Int
}
```
- Titre, sous-titre et description : on prend la langue de `preferredLanguages` la mieux classée, à défaut la première occurrence.
- Les éléments inconnus (`credits`, `rating`, `icon`…) sont ignorés, même imbriqués.

- [ ] **Étape 1 : écrire les tests qui échouent** (document en chaîne → `Buffer().apply { writeString(xml) }`)
```kotlin
@Test fun parsesBasicProgramme() {
    val p = parseAll("""<tv><programme start="20261213200000 +0100" stop="20261213210000 +0100" channel="tf1.fr">
        <title>Le JT</title><desc>Infos</desc><category>News</category></programme></tv>""").single()
    assertEquals(XmltvProgramme("tf1.fr", 1797188400, 1797192000, "Le JT", null, "Infos", "News"), p)
}
@Test fun prefersFrenchThenEnglish() = assertEquals("Titre FR", parseAll(prog("""<title lang="de">DE</title><title lang="en">EN</title><title lang="fr">Titre FR</title>""")).single().title)
@Test fun decodesEntitiesAndCdata() = assertEquals("Tom & Jerry é 😀 <3", parseAll(prog("<title>Tom &amp; Jerry &#233; &#x1F600; <![CDATA[<3]]></title>")).single().title)
@Test fun skipsUnknownNestedElements() = assertEquals("T", parseAll(prog("""<credits><actor role="x">A</actor></credits><icon src="i"/><title>T</title><rating><value>12</value></rating>""")).single().title)
@Test fun missingStopDefaultsToOneHour() = assertEquals(1797188400L + 3600, parseAll("""<tv><programme start="20261213200000 +0100" channel="c"><title>T</title></programme></tv>""").single().stopEpochSeconds)
@Test fun invalidProgrammeSkippedAndCounted() {
    var count = 0
    val skipped = XmltvParser().parse(buffer("""<tv><programme start="nope" channel="c"><title>T</title></programme>${prog("<title>OK</title>").removePrefix("<tv>").removeSuffix("</tv>")}</tv>""")) { count++ }
    assertEquals(1, count); assertEquals(1, skipped)
}
@Test fun toleratesBomDoctypeCommentsAndSingleQuotes() = assertEquals("T", parseAll("﻿<?xml version='1.0' encoding='UTF-8'?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><!-- c --><tv><programme start='20261213200000 +0100' channel='c'><title>T</title></programme></tv>").single().title)
@Test fun channelElementsIgnored() = assertEquals(1, parseAll("""<tv><channel id="c"><display-name>C</display-name></channel>${prog("<title>T</title>").removePrefix("<tv>").removeSuffix("</tv>")}</tv>""").size)
@Test fun truncatedDocumentThrows() { assertFailsWith<XmltvException> { parseAll("""<tv><programme start="20261213200000 +0100" channel="c"><title>T""") } }
```
`LargeXmltvMemoryTest` (tas de test 320 Mo) : générer 500 000 programmes dans un fichier temporaire (`SystemTemporaryDirectory`), les lire depuis le fichier. Le compte doit valoir 500 000, et le fichier est supprimé à la fin.
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XmltvParserTest*' --tests '*LargeXmltvMemoryTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.**
  - `XmlPullReader` lit le `Source` en UTF-8 point de code par point de code (`readCodePointValue`). Il produit des évènements début d'élément (nom et attributs), fin d'élément, texte, ou fin de document.
  - Il ignore `<?…?>`, `<!--…-->` et `<!DOCTYPE …>`, et décode les cinq entités nommées, les entités numériques et les CDATA.
  - Une fin de document atteinte alors que des éléments sont encore ouverts lève une `XmltvException`.
  - `XmltvParser` ne retient en mémoire que le programme en cours.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS. Les tests de `commonTest` tourneront aussi sur iOS et tvOS en CI.
- [ ] **Étape 5 : commit** — `feat(core): analyseur XMLTV en flux`

---

### Task 3: schéma du guide

**Fichiers :**
- Créer : `core/src/commonMain/sqldelight/app/improvedtv/core/db/Epg.sq`
- Modifier : `core/src/commonMain/sqldelight/app/improvedtv/core/db/Catalog.sq` (requête `shownEpgChannelIds`)
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/db/EpgSchemaTest.kt`

**Schéma :**
```sql
CREATE TABLE EpgState (playlist_id INTEGER NOT NULL PRIMARY KEY, current_generation INTEGER NOT NULL DEFAULT 0,
  synced_at INTEGER, programme_count INTEGER NOT NULL DEFAULT 0);
CREATE TABLE Programme (id INTEGER PRIMARY KEY, playlist_id INTEGER NOT NULL, generation INTEGER NOT NULL,
  channel_id TEXT NOT NULL, start_at INTEGER NOT NULL, stop_at INTEGER NOT NULL, title TEXT NOT NULL,
  sub_title TEXT, description TEXT, category TEXT);
CREATE INDEX Programme_byChannel ON Programme(playlist_id, generation, channel_id, start_at);
```
Requêtes nommées pour la tâche 4 : insertion, état, plage d'une chaîne, programmes non terminés pour une liste de chaînes, identifiants par lots (`SELECT id … LIMIT ?`) et `DELETE … WHERE id IN ?`.

Dans `Catalog.sq`, `shownEpgChannelIds(:playlistId, :keptLanguages)` renvoie les `epg_channel_id` non vides et distincts des chaînes LIVE de la génération courante, dans les catégories montrées. C'est la même condition que la requête `search`.

- [ ] **Étape 1 : écrire le test qui échoue.** `shownEpgChannelIdsOnlyFromShownCategories` : catalogue LIVE avec une catégorie FR et une DE, chacune avec une chaîne ayant un `epg_channel_id`. La requête ne renvoie que l'id de la chaîne FR. Une chaîne FR sans `epg_channel_id` est absente.
- [ ] **Étape 2 : vérifier qu'il échoue.** Lancer : `./gradlew :core:jvmTest --tests '*EpgSchemaTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : écrire `Epg.sq` et la requête.**
- [ ] **Étape 4 : vérifier qu'il passe**, ainsi que toute la suite. Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): schéma du guide TV`

---

### Task 4: magasin du guide par générations

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/epg/EpgStore.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/epg/EpgStoreTest.kt`

**Interfaces :**
- Produit :
```kotlin
object EpgIds { fun normalize(id: String): String }                       // trim + minuscules
data class ProgrammeRow(val channelId: String, val startEpochSeconds: Long, val stopEpochSeconds: Long,
                        val title: String, val subTitle: String?, val description: String?, val category: String?)
data class NowNext(val now: ProgrammeRow?, val next: ProgrammeRow?)
data class EpgStateView(val generation: Long, val syncedAtEpochSeconds: Long?, val programmeCount: Int)
class EpgStore(db: ImprovedTVDatabase) {
    fun beginGeneration(playlistId: Long): Long                  // efface les restes d'une génération avortée
    fun insertProgrammes(playlistId: Long, generation: Long, rows: List<ProgrammeRow>)   // channelId normalisé à l'écriture
    fun commitGeneration(playlistId: Long, generation: Long, syncedAtEpochSeconds: Long, programmeCount: Int)
    fun discardGeneration(playlistId: Long, generation: Long)
    fun pruneOldGenerations(playlistId: Long)                    // par lots de 500
    fun state(playlistId: Long): EpgStateView?
    /** Clés = ids normalisés demandés. `now` : programme tel que start ≤ t < stop ; `next` : le premier qui commence après. */
    fun nowNext(playlistId: Long, epgChannelIds: Collection<String>, nowEpochSeconds: Long): Map<String, NowNext>
    fun programmes(playlistId: Long, epgChannelId: String, fromEpochSeconds: Long, toEpochSeconds: Long): List<ProgrammeRow>  // chevauchant la plage, triés
    fun deletePlaylistData(playlistId: Long)                     // état d'abord, puis lots
}
```
`nowNext` découpe en interne les listes d'ids par paquets de 500, sous la limite de 999 variables d'Android 8.

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
@Test fun readersSeeOldGenerationUntilCommit()           // comme CatalogStoreTest
@Test fun discardAndLeftoversKeepPreviousGuide()          // discard + beginGeneration après une génération avortée
@Test fun nowAndNext() {                                  // 19:00-20:00, 20:00-21:00, 21:00-22:00 ; t = 20:30
    val nn = store.nowNext(p, listOf("tf1.fr"), t).getValue("tf1.fr")
    assertEquals("20h", nn.now!!.title); assertEquals("21h", nn.next!!.title)
}
@Test fun gapGivesNoCurrentButNext()                      // t entre deux programmes → now null, next présent
@Test fun idsAreNormalized() = assertNotNull(store.nowNext(p, listOf(" TF1.fr "), t)[EpgIds.normalize(" TF1.fr ")]!!.now)
@Test fun manyIdsDoNotHitVariableLimit() { store.nowNext(p, (1..1_500).map { "c$it" }, t) }
@Test fun rangeReturnsOverlappingProgrammesInOrder()      // plage 20:30-21:30 → « 20h », « 21h »
@Test fun playlistsIsolatedAndDeletable()
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*EpgStoreTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter**, sur le modèle de `CatalogStore` (mêmes garanties de générations, suppressions par lots).
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): guide TV par générations (programme en cours et suivant, grille)`

---

### Task 5: Xtream — téléchargement du guide et EPG court

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/xtream/XtreamClient.kt`, `XtreamJson.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/xtream/XtreamEpgTest.kt` (fichiers : JVM), `core/src/commonTest/kotlin/app/improvedtv/core/xtream/XtreamShortEpgTest.kt`

**Interfaces :**
- Consomme : `ProgrammeRow`, `EpgIds` (tâche 4).
- Produit :
```kotlin
/** Télécharge `xmltv.php` en flux vers [target] (blocs de 64 Kio). Renvoie le nombre d'octets. En cas d'échec, le fichier partiel est supprimé et une XtreamException masquée est levée. */
suspend fun downloadXmltv(target: Path, fileSystem: FileSystem = SystemFileSystem): Long
/** `get_short_epg&stream_id=…&limit=…` ; titres et descriptions décodés du base64 (laissés tels quels s'ils ne le sont pas). */
suspend fun shortEpg(streamId: Long, limit: Int = 4): List<ProgrammeRow>
```

- [ ] **Étape 1 : écrire les tests qui échouent**
```kotlin
// XtreamEpgTest (JVM, fichier temporaire)
@Test fun downloadWritesWholeBody()                       // corps de 3 Mo → fichier identique, valeur renvoyée = taille
@Test fun httpErrorRemovesPartialFileAndThrows()          // HTTP 500 → XtreamException, fichier absent
@Test fun networkErrorIsRedacted()                        // exception contenant password=secret → reason sans « secret » ni « moi »
// XtreamShortEpgTest — {"epg_listings":[{"epg_id":"TF1.fr","title":"<base64 de « Le JT »>","description":"<base64>",
//   "start_timestamp":"1797188400","stop_timestamp":1797192000}, {"title":"pas du base64 !", …}]}
@Test fun decodesBase64AndTimestamps() { val p = clientReturning(SHORT_EPG).shortEpg(1).first(); assertEquals("Le JT", p.title); assertEquals("tf1.fr", p.channelId); assertEquals(1797188400L, p.startEpochSeconds) }
@Test fun nonBase64TitleKeptAsIs() = runTest { assertEquals("pas du base64 !", clientReturning(SHORT_EPG).shortEpg(1)[1].title) }
@Test fun emptyListings() = runTest { assertTrue(clientReturning("""{"epg_listings":[]}""").shortEpg(1).isEmpty()) }
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*XtreamEpgTest*' --tests '*XtreamShortEpgTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** `downloadXmltv` utilise `prepareGet(...).execute { … }` et lit le canal par `readBuffer(64 * 1024)` jusqu'à épuisement, écrit vers `fileSystem.sink(target).buffered()`. Aucune mise en mémoire du corps entier.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): téléchargement du guide XMLTV en flux et EPG court Xtream`

---

### Task 6: synchronisation du guide

**Fichiers :**
- Créer : `core/src/commonMain/kotlin/app/improvedtv/core/epg/EpgSync.kt`
- Test : `core/src/jvmTest/kotlin/app/improvedtv/core/epg/EpgSyncTest.kt`, `core/src/jvmTest/kotlin/app/improvedtv/core/epg/LargeEpgSyncMemoryTest.kt`

**Interfaces :**
- Consomme : `XtreamClient.downloadXmltv` (tâche 5), `XmltvParser` (tâche 2), `EpgStore` et `EpgIds` (tâche 4), requête `shownEpgChannelIds` (tâche 3), `LanguageSettings` (1a).
- Produit :
```kotlin
data class EpgSyncReport(val programmeCount: Int, val skippedCount: Int, val durationMs: Long)
class EpgSync(
    private val db: ImprovedTVDatabase,
    private val store: EpgStore,
    private val settings: LanguageSettings,
    private val cacheDir: Path,
    private val nowEpochSeconds: () -> Long,
    private val fileSystem: FileSystem = SystemFileSystem,
) {
    suspend fun refresh(playlistId: Long, client: XtreamClient): EpgSyncReport
    companion object { const val PAST_SECONDS = 6 * 3600L; const val FUTURE_SECONDS = 48 * 3600L }
}
```
Déroulé :
1. Verrou (`Mutex`), puis `Dispatchers.IO`.
2. Ensemble des ids montrés (`shownEpgChannelIds`, normalisés).
3. Téléchargement vers `cacheDir/xmltv-<playlistId>.xml`.
4. Analyse : garder un programme si son canal normalisé est dans l'ensemble, si `stop > now - PAST` et si `start < now + FUTURE`.
5. Lots de 2 000.
6. Garde « vide » : 0 programme alors que le guide précédent en avait → `XtreamException`.
7. Bascule, puis nettoyage non bloquant.
8. Le fichier temporaire est supprimé dans un `finally`.

- [ ] **Étape 1 : écrire les tests qui échouent** (catalogue préparé avec `CatalogSync` + `OK_CATALOG` de 1a ; MockEngine qui sert un XMLTV selon le chemin `xmltv.php`)
```kotlin
@Test fun storesOnlyShownChannelsWithinWindow() = runTest {
    // XMLTV : tf1.fr (catégorie FR), zdf.de (catégorie DE), un programme tf1 terminé depuis 7 h, un autre dans 3 jours
    val report = sync.refresh(p, client)
    assertEquals(setOf("tf1.fr"), programmesChannels()); assertEquals(1, report.programmeCount)
}
@Test fun channelIdCaseAndSpacesMatch()                    // XMLTV channel=" TF1.FR " ↔ epg_channel_id "tf1.fr"
@Test fun truncatedGuideKeepsPreviousGuide()               // 2e rechargement avec XML tronqué → XmltvException, état et programmes inchangés
@Test fun emptyGuideKeepsPreviousGuide()                   // 2e rechargement sans programme montré → XtreamException, guide précédent conservé
@Test fun temporaryFileAlwaysDeleted()                     // après succès ET après échec : cacheDir ne contient plus xmltv-*.xml
@Test fun concurrentRefreshesDoNotDuplicate()              // deux refresh simultanés (MockEngine avec délai) → pas de doublon
// LargeEpgSyncMemoryTest (tas 320 Mo) : XMLTV de ~1 000 000 programmes sur 2 000 chaînes, dont 300 montrées → réussit,
//   programmeCount = nombre attendu dans la fenêtre
```
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*EpgSyncTest*' --tests '*LargeEpgSyncMemoryTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter**, sur le modèle corrigé de `CatalogSync` (bilan 1a, corrections n° 1 à 3).
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS. Noter la durée et le nombre de programmes du test mémoire dans le journal.
- [ ] **Étape 5 : commit** — `feat(core): synchronisation du guide TV en flux, filtrée et sans perte`

---

### Task 7: rechargement automatique du guide et suppression d'une playlist

**Fichiers :**
- Modifier : `core/src/commonMain/kotlin/app/improvedtv/core/catalog/RefreshPolicy.kt`, `core/src/commonMain/kotlin/app/improvedtv/core/playlist/PlaylistService.kt`
- Test : `core/src/commonTest/kotlin/app/improvedtv/core/catalog/RefreshPolicyTest.kt`, `core/src/jvmTest/kotlin/app/improvedtv/core/playlist/PlaylistServiceTest.kt`

**Interfaces :**
- Produit :
```kotlin
// RefreshPolicy
const val GUIDE_MAX_AGE_SECONDS: Long = 24 * 3600
fun guideNeedsRefresh(state: EpgStateView?, nowEpochSeconds: Long): Boolean   // mêmes règles que le catalogue (jamais, ancien, futur → true)
// PlaylistService : nouveau paramètre de constructeur `epgStore: EpgStore` ; delete() efface aussi le guide
```

- [ ] **Étape 1 : écrire les tests qui échouent**
  - `RefreshPolicyTest` : `guideNeverSyncedNeedsRefresh`, `guideTwentyThreeHoursIsFresh`, `guideTwentyFiveHoursIsStale`, `guideFutureTimestampNeedsRefresh`.
  - `PlaylistServiceTest.deleteRemovesGuideToo`.
- [ ] **Étape 2 : vérifier qu'ils échouent.** Lancer : `./gradlew :core:jvmTest --tests '*RefreshPolicyTest*' --tests '*PlaylistServiceTest*'`. Attendu : échec à la compilation.
- [ ] **Étape 3 : implémenter.** `catalogNeedsRefresh` et `guideNeedsRefresh` partagent un même calcul privé.
- [ ] **Étape 4 : vérifier qu'ils passent.** Attendu : PASS.
- [ ] **Étape 5 : commit** — `feat(core): rechargement automatique du guide et suppression complète d'une playlist`

---

### Task 8: CI verte et bilan

**Fichiers :**
- Créer : `docs/phase-1b-bilan.md`

- [ ] **Étape 1 : lancer toute la suite locale.** `./gradlew :core:jvmTest :core:testAndroidHostTest :probe-android:testDebugUnitTest :probe-android:assembleDebug`. Attendu : PASS.
- [ ] **Étape 2 : pousser et vérifier la CI.** Les jobs `linux` et `apple` sont verts. Les tests XMLTV et EPG de `commonTest` sont **exécutés** sur les simulateurs iOS et tvOS.
- [ ] **Étape 3 : écrire `docs/phase-1b-bilan.md`.** Ce qui est livré, les mesures (durée et mémoire des tests volumineux), les décisions prises en route, et les points à reprendre en 1c : mesure réelle sur la Xiaomi Box, recharger le guide après un changement du filtre, guide d'une chaîne absente du XMLTV via `shortEpg`.
- [ ] **Étape 4 : commit** — `docs: bilan de la phase 1b`
