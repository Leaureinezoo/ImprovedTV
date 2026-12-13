# ImprovedTV — Lecteur IPTV multiplateforme — Document de conception

*13 décembre 2026 — statut : approuvé le 13/12/2026. Nom de l'app : **ImprovedTV** (identifiant technique `app.improvedtv`), vérification de marque à faire avant toute publication sur un store.*

## 1. Intention

L'utilisateur a un abonnement IPTV (fournisseur compatible **API Xtream Codes**) dont l'application officielle le déçoit. Développeur, il veut sa propre application :

- **à lui et transparente** : il sait exactement ce qu'elle fait et ce qu'elle envoie ;
- **open source**, publiable et partageable ;
- d'abord pour lui, puis pour **sa famille et ses amis** une fois le développement terminé.

Ses priorités, dans l'ordre :

1. **Performance** : démarrage, navigation dans de gros catalogues, zapping, et **qualité image et son** (aucune dégradation).
2. **Fonctionnalités riches et soignées**. L'exemple donné : une fiche film avec résumé, images et casting, où l'on peut cliquer sur un acteur. C'est un exemple du niveau attendu, pas une liste fermée.
3. **Filtre automatique des langues**. Il en a assez de cacher à la main, une par une, les catégories dans des langues qu'il ne comprend pas (allemand, etc.). Il veut voir uniquement le **français et l'anglais**, y compris quand le fournisseur ajoute de nouvelles catégories.

## 2. Objectifs

### Appareils cibles

| Appareil | Système |
|---|---|
| Google Pixel 10a et autres téléphones Android | Android |
| Xiaomi TV Box S (3e génération) | Google TV / Android TV |
| iPhone, iPad | iOS / iPadOS |
| Apple TV | tvOS |

### Sources
- **API Xtream Codes** : la source principale. Son fournisseur la propose, avec les formats de sortie `m3u8`, `ts` et `rtmp`. Son URL n'a pas de port explicite (80 ou 443 par défaut).
- **Playlist M3U + guide XMLTV** : source secondaire, pour d'autres fournisseurs.
- **Dispatcharr** : compatible de fait, puisqu'il ré-expose une API Xtream. Aucun travail spécifique.
- **Plusieurs playlists enregistrées, une seule active à la fois** *(demande de l'utilisateur)*. Son fournisseur lui donne plusieurs adresses de playlist.
  - L'utilisateur peut en **ajouter plusieurs** (nom, adresse, identifiants), les modifier et les supprimer.
  - Il **sélectionne celle qu'il utilise**. L'app affiche alors uniquement son contenu : pas de fusion entre playlists.
  - *Décision de conception :* chaque playlist garde son propre cache, ses favoris, ses reprises de lecture et ses décisions de filtre. Changer de playlist est donc instantané et ne fait rien perdre. Supprimer une playlist efface ses données.

### Contenus
- **TV en direct** avec guide des programmes (EPG).
- **Films (VOD)** et **séries** (saisons, épisodes).
- **Rattrapage (catch-up)** sur les chaînes où le fournisseur le propose (`tv_archive`).

### Guide TV : présentation *(demande de l'utilisateur, 13/12/2026)*
- **Pas de grille de programmes (chaînes × heures) par défaut.** L'utilisateur la trouve peu ergonomique.
- L'écran principal du direct est **la liste des chaînes**, simple et rapide : on choisit, on lance.
- **Le programme TV est consultable à part, à la demande** : un écran ou un bouton « Guide », et le programme d'une chaîne depuis sa fiche ou le lecteur.
- Les données du guide (programme en cours et suivant, programmes d'une chaîne sur une plage horaire) sont fournies par le cœur (plan 1b) ; leur présentation est décidée dans le plan 1c.

### Rechargement *(demande de l'utilisateur)*
- **Recharger la playlist** : un bouton relance le téléchargement complet du catalogue (chaînes, films, séries, catégories) et du guide TV de la playlist active.
  - Sur téléphone, il s'ajoute au geste « tirer pour rafraîchir ».
  - Sur TV, il est accessible depuis le menu.
  - Une progression est visible. L'ancien contenu reste utilisable pendant le rechargement et n'est remplacé qu'une fois le nouveau prêt. En cas d'échec, rien n'est perdu.
- **Rechargement automatique** *(décision de conception)* : au lancement, en arrière-plan, si les données sont trop anciennes. Seuils par défaut à affiner : catalogue de plus de 12 h, guide TV de plus de 24 h.
- **Relancer le flux** pendant la lecture : une action reconnecte la chaîne ou le film en cours quand l'image gèle. L'app tente aussi une reconnexion automatique quand le flux coupe.
- Le filtre de langues est réappliqué après chaque rechargement, y compris aux nouvelles catégories.

### Fiches riches (via TMDB) — *après le socle, voir phase 3*
- Résumé, affiche, image de fond, note, durée, genres, année.
- Casting et réalisateur **avec photos**, cliquables.
- **Page acteur** : biographie courte et filmographie, avec un badge **« dispo dans ton abonnement »** sur les titres présents dans le catalogue du fournisseur. Un clic sur un titre disponible ouvre sa fiche dans l'app.
- La correspondance avec TMDB se fait par l'identifiant TMDB fourni par Xtream (`get_vod_info`, `get_series_info`) quand il existe, sinon par une recherche titre + année.
- **Badge « dispo dans ton abonnement »** *(décision de conception)* : la filmographie TMDB d'un acteur est comparée **localement** au catalogue en cache. La comparaison se fait d'abord par identifiant TMDB (souvent présent dans les listes Xtream), sinon par titre normalisé + année, sans appel réseau supplémentaire. Le badge vise l'exhaustivité sans tâche de fond massive. Une correspondance incertaine n'affiche pas de badge plutôt qu'un faux positif.

### Filtre automatique des langues
- Par défaut, l'app ne montre que les catégories **françaises et anglaises**, en TV en direct, films et séries.
- La langue d'une catégorie est déduite de son nom (préfixes et marqueurs du fournisseur). L'anglais est souvent marqué `EN`, `UK`, `US`, etc. : il faut gérer ces équivalents.
- La règle s'applique **automatiquement aux catégories nouvelles ou renommées**, sans action de l'utilisateur.
- Une catégorie dont la langue n'est pas reconnaissable n'est ni cachée ni affichée en silence. Elle va dans une section **« à trier »**, où l'utilisateur décide une fois pour toutes.
- L'utilisateur peut changer les langues gardées.
- **Les règles exactes de reconnaissance ne sont pas encore fixées.** L'utilisateur veut les affiner plus tard.
- *Décisions de conception :*
  - les règles sont des **données**, pas du code : une table de langues avec leurs équivalents (`EN` ↔ `UK`, `US`…), livrée par défaut et modifiable dans les réglages sans recompiler l'app ;
  - en v1, la détection porte sur les **noms de catégories**, ce qui couvre le problème décrit par l'utilisateur ;
  - la détection par titre individuel (ex. « DE - Titre » dans une catégorie mixte) est repoussée à plus tard si le besoin apparaît ;
  - les catégories filtrées disparaissent aussi de la recherche et du guide TV.

### Qualité image et son
- Toujours la meilleure qualité disponible du flux (variante HLS de plus haut débit).
- HDR10 et Dolby Vision transmis tels quels à l'écran quand l'appareil et la télé les prennent en charge.
- Son Dolby (AC3, E-AC3, Atmos) **transmis tel quel** à l'ampli ou à la barre de son quand c'est possible. Décodage logiciel seulement si l'appareil n'a pas de décodeur, comme sur certains téléphones Android.
- **Cadence d'image calée sur la source** sur Apple TV et Google TV : beaucoup de chaînes françaises sont en 50 images/s.
- Désentrelacement correct des chaînes en direct entrelacées.
- Le calage de cadence provoque un bref écran noir (1 à 2 s) au changement. Il est donc désactivable dans les réglages. Sur Apple TV, il demande aussi l'option « Ajuster le contenu → Fréquence d'images » dans les réglages du système.

### Fonctionnalités « confort » proposées
*Ce sont des propositions, à prioriser avec l'utilisateur. Elles ne sont pas validées.*
- Favoris, historique et « reprendre la lecture ».
- Recherche instantanée globale : chaînes, films, séries, acteurs.
- Zapping rapide : chaîne précédente et suivante, retour à la dernière chaîne.
- Picture-in-Picture sur téléphone et tablette.

## 3. Non-objectifs (v1)

- **Aucun serveur** à héberger : tout tourne sur l'appareil, qui parle directement au fournisseur et à TMDB.
- Aucun contenu, playlist ou fournisseur intégré à l'app. L'utilisateur saisit ses propres identifiants.
- Pas de synchronisation entre appareils, pas de compte utilisateur.
- Pas d'enregistrement (DVR).
- Pas de version web ni bureau.
- Pas de portails Stalker/MAG, pas de RTMP.

## 4. Anti-objectifs (échec même si « ça marche »)

- L'app rame sur la Xiaomi Box (peu de RAM) avec un gros catalogue (dizaines de milliers d'entrées, guide TV de plus de 100 Mo).
- L'image ou le son sont dégradés : HDR écrasé en SDR, son Dolby forcé en stéréo alors qu'un ampli le gère, saccades dues à une mauvaise cadence.
- L'utilisateur doit encore cacher des catégories de langue à la main.
- La lecture dépend de TMDB : si TMDB est indisponible, on perd les fiches enrichies mais la lecture marche toujours.
- Des identifiants du fournisseur apparaissent dans les logs, le dépôt ou les rapports de plantage. Une clé TMDB est commitée dans le dépôt.

## 5. Contraintes

- **Machine de développement : Linux.** Un Mac est accessible ponctuellement, mais pas en permanence. L'utilisateur a un iPhone, un iPad et une Apple TV pour tester.
- **La compilation Apple exige macOS et Xcode.** Prévoir une compilation en CI sur des runners macOS (GitHub Actions, gratuits pour un dépôt public), puis une distribution via **TestFlight**, pour installer sur les appareils Apple sans Mac.
- **Programme développeur Apple (99 $/an)** : indispensable pour TestFlight et pour que l'app ne s'arrête pas au bout de 7 jours. Sur Android, aucune contrainte.
- **Licence** : le code GPL est incompatible avec les conditions de l'App Store, et l'app doit passer par TestFlight puis l'App Store. Donc licence permissive pour le projet, et aucune dépendance GPL côté Apple.
- **TMDB** : une clé API est nécessaire, et l'attribution TMDB est obligatoire dans l'app. Le dépôt ne contient jamais la clé : elle est injectée au build (secret CI) ou saisie par l'utilisateur.
- **API Xtream** : identifiant et mot de passe passent en clair dans les URL, parfois en HTTP. Ils sont stockés dans le trousseau du système (Keystore sur Android, Keychain sur Apple) et masqués partout ailleurs.

## 6. Approches envisagées

| Approche | Avantages | Inconvénients |
|---|---|---|
| **A. Cœur commun Kotlin Multiplatform + interfaces natives (SwiftUI / Compose)** — **retenue** | Lecteurs natifs (performance, Dolby, HDR, cadence), navigation télécommande native sur les deux TV, logique écrite et testée une seule fois | Deux interfaces à écrire ; KMP moins courant sur tvOS |
| B. Deux apps 100 % natives séparées | Outillage le plus simple | Toute la logique (sources, filtre, TMDB, cache) écrite et maintenue deux fois |
| C. React Native (variante tvOS) | Un seul code, interface comprise | Moins fluide sur de très grandes listes, navigation télécommande capricieuse, moins de contrôle sur la sortie audio et vidéo : contraire à la priorité n°1 |

Écartées d'emblée :
- **Flutter** : pas de prise en charge officielle de tvOS.
- **Forker une app existante** (AerioTV, M3UAndroid, OwnTV…) : contraire à « savoir ce que j'utilise » et à l'objectif de performance. Ces projets restent des références à lire.

**Langage du cœur : Kotlin plutôt que Rust (UniFFI).** L'utilisateur a demandé « ce qui marche le mieux ». Kotlin a été retenu pour trois raisons :
- Android, qui compte le plus d'appareils et le plus faible (la Xiaomi Box), exécute le cœur sans pont.
- La chaîne de build a moins de pièces.
- tvOS est une cible officielle de Kotlin/Native, alors que le statut stable de la cible tvOS de Rust n'est pas confirmé.

Rust aurait été plus efficace pour le traitement brut, mais la fluidité ressentie dépend surtout de l'architecture.

## 7. Architecture décidée

```
┌──────────────────────── core (Kotlin Multiplatform) ────────────────────────┐
│ Sources : client Xtream · parseur M3U (en flux) · parseur XMLTV (en flux)   │
│ Modèle commun : Chaîne, Catégorie, Programme, Film, Série, Saison, Épisode   │
│ Cache local SQLite (index + recherche plein texte)                          │
│ Synchronisation en arrière-plan · moteur de filtre de langues               │
│ Enrichissement TMDB (avec cache) · données utilisateur (favoris, reprise…)  │
│ Construction des URL de lecture · stockage sécurisé des identifiants        │
└──────────────┬──────────────────────────────────────────┬──────────────────┘
               ▼                                          ▼
  App Android (Kotlin, Compose)              App Apple (Swift, SwiftUI)
  · téléphone : Compose Material 3           · iPhone / iPad / Apple TV
  · Google TV : Compose for TV               · lecteur : AVPlayer (HLS m3u8)
  · lecteur : Media3 / ExoPlayer
```

- **Cibles KMP** : Android, `iosArm64`, `iosSimulatorArm64`, `tvosArm64`, `tvosSimulatorArm64`.
- **Une seule app Android** pour téléphone et Google TV : interface tactile ou interface TV selon l'appareil.
- **Une seule app Apple** multiplateforme : iOS, iPadOS et tvOS.
- **Lecture sur Apple : deux moteurs** *(décision de conception)*.
  - **AVPlayer** (natif) en priorité : TV en direct en `m3u8`, et films ou épisodes en MP4/MOV. C'est le meilleur chemin pour la qualité : décodage matériel, Dolby transmis, HDR et Dolby Vision, cadence et plage dynamique calées via les critères d'affichage de tvOS.
  - **Moteur de secours basé sur FFmpeg** (MPVKit en build LGPL, ou VLCKit) : pour ce qu'AVPlayer ne sait pas ouvrir. Les films Xtream sont souvent en `.mkv` ou `.avi`, selon le champ `container_extension`. Il sert aussi pour un `m3u8` direct qu'AVPlayer lirait mal.
  - Le choix du moteur est automatique, par élément.
  - Sous LGPL, la licence du projet reste permissive. VLC pour iOS et tvOS est distribué sur l'App Store avec libVLC sous LGPL.
- **Lecture sur Android** : Media3/ExoPlayer, qui lit nativement MKV, MP4, TS et HLS. L'extension FFmpeg sert uniquement à décoder l'audio Dolby quand l'appareil n'a pas de décodeur. Cadence calée sur la source. Le choix `ts` ou `m3u8` pour le direct dépendra des mesures de la phase 0.
- **Principes de performance** :
  - le catalogue vit dans SQLite, et l'interface lit des pages de résultats, jamais tout en mémoire ;
  - M3U et XMLTV sont lus en flux ;
  - au démarrage, l'app affiche immédiatement les données en cache, puis rafraîchit en arrière-plan ;
  - les images sont mises en cache et redimensionnées à leur taille d'affichage ;
  - **recherche et filtre** (demande de l'utilisateur, après la phase 0) : un debounce d'environ 200 ms sur la saisie, l'annulation de la recherche précédente à chaque nouvelle lettre (`debounce` + `mapLatest`), une exécution hors du fil principal et un index plein texte SQLite (FTS). Dans la sonde, filtrer plus de 100 000 entrées à chaque lettre sur le fil principal causait un délai visible ;
  - **listes du fournisseur lues en flux** (constat de la phase 0) : un catalogue de films d'environ 40 Mo dépassait la mémoire accordée à l'app sur Android lorsqu'il était chargé d'un bloc. Le cœur le décode désormais entrée par entrée, hors du fil principal.
- **Appareils de référence pour la performance** : la Xiaomi Box côté Android, l'Apple TV côté Apple.

## 8. Phases

0. **Vérifications de faisabilité.**
   - Le cœur KMP et ses bibliothèques compilent pour tvOS en CI macOS.
   - Les flux du fournisseur sont lus correctement (image, son Dolby, cadence) sur la Xiaomi Box avec ExoPlayer et sur l'Apple TV avec AVPlayer (via TestFlight).
   - Des **films réels du fournisseur en `.mkv`** sont testés avec AVPlayer et avec le moteur de secours. Cela valide le choix entre MPVKit et VLCKit, la transmission Dolby et HDR, et le poids ajouté à l'app.
1. **Cœur + app Android** (téléphone et Google TV) : gestion de plusieurs playlists avec sélection de l'active, connexion Xtream, rechargement manuel et automatique, catalogue direct, films et séries, filtre de langues, lecture, guide TV (XMLTV via `xmltv.php` et EPG court de l'API Xtream), favoris. Le modèle de données enregistre déjà l'information de rattrapage (`tv_archive`).
2. **App Apple** (iPhone, iPad, Apple TV) sur le même cœur, avec ses deux moteurs de lecture, la compilation CI et TestFlight.
3. **Fonctionnalités**, à prioriser avec l'utilisateur le moment venu : fiches riches TMDB (fiche film ou série, casting cliquable, page acteur avec badge « dispo dans ton abonnement »), rattrapage (catch-up), source M3U + XMLTV, fonctionnalités confort.
4. **Distribution** à la famille et aux amis.

*Décision de l'utilisateur : les fiches riches et les autres fonctionnalités viennent après le socle (lecture, catalogue, filtre, guide TV) sur toutes les plateformes. Le socle ne doit cependant rien empêcher : il conserve les identifiants TMDB et les métadonnées renvoyées par Xtream.*

## 9. Laissé au constructeur ou à décider plus tard

- **Mes décisions** (modifiables par l'utilisateur) :
  - licence **Apache-2.0**, pour la compatibilité avec l'App Store ;
  - un seul dépôt (monorepo) avec `core/`, `android/` et `apple/` ;
  - phase 0 en premier, pour lever les risques tvOS et lecture avant tout investissement.
- **Au constructeur** :
  - choix des bibliothèques (client HTTP, SQLite, sérialisation, cache d'images, pont Kotlin vers Swift), à condition que chacune prenne en charge tvOS ;
  - schéma de base de données ;
  - stratégie de rafraîchissement.
- **Plus tard, avec l'utilisateur** :
  - règles exactes du filtre de langues ;
  - priorisation des fonctionnalités confort ;
  - design visuel des écrans (maquettes à faire valider) ;
  - ~~nom de l'app~~ → **ImprovedTV**, choisi le 13/12/2026 ;
  - **mode de distribution à la famille et aux amis**, à trancher avant la phase 4. Côté Apple : TestFlight en testeurs internes (jusqu'à 100 personnes ajoutées au compte développeur, sans relecture par Apple), TestFlight externe (relecture bêta) ou App Store (relecture complète, souvent stricte pour les apps IPTV). Côté Android : Play Store en test interne ou APK hors store avec mise à jour intégrée. Cela ne change rien aux phases 0 à 3.
