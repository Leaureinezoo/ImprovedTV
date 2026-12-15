# ImprovedTV — Phase 1c : l'app Android — Document de conception

*14 décembre 2026 — brouillon à valider. Complète la spec générale `2026-12-13-lecteur-iptv-design.md`.*

## 1. Intention

Le cœur partagé est prêt (phases 0, 1a, 1b). Il fournit le catalogue en cache, le filtre des langues, la recherche, le guide TV, les playlists et les mots de passe sécurisés. La phase 1c construit **la vraie app ImprovedTV pour Android** : la première que l'utilisateur utilisera au quotidien, sur son **Pixel 10a** et sa **Xiaomi TV Box S (Google TV)**, puis que sa famille et ses amis utiliseront.

L'utilisateur l'a voulue **rapide**, avec une **qualité d'image et de son irréprochable**, **épurée** (pas de grille de programmes imposée, pas de langues incomprises) et **belle** (de vraies icônes, pas d'emojis).

## 2. Décisions de l'utilisateur (14/12/2026, maquettes validées)

### Accueil
L'app s'ouvre sur **le direct**, dans la dernière catégorie utilisée, **favoris en tête**. Des onglets donnent accès aux **Films** et aux **Séries**.

### Liste des chaînes sur téléphone (version B)
Chaque ligne affiche :
- le logo, le **nom nettoyé** (« FR| TF1 FHD » → « TF1 ») et un petit badge de qualité (FHD, HD, 4K…) ;
- une **ligne discrète « en ce moment »** avec le titre du programme en cours et une **fine barre de progression**.

Un appui sur une chaîne lance directement le plein écran.

### Direct sur télé (version C, trois colonnes)
```
 Catégories      Chaînes                 Fiche de la chaîne
┌──────────────┬────────────────────────┬──────────────────────┐
│ ★ Favoris    │ TF1    Le JT de 20h    │ ┏━━━━━━━━━━━━━━━━━━┓ │
│ FR|Généralist│ France 2 Journal 20h ✓ │ ┃  aperçu vidéo    ┃ │
│ FR | Info    │ France 3 Plus belle…   │ ┗━━━━━━━━━━━━━━━━━━┛ │
│ FR | Sport   │ Canal+ Ligue 1 PSG–OM  │ France 2 · Journal 20h│
│ À trier (12) │ M6     Le 19.45        │ [☆ Favori] [▦ Programme TV] │
└──────────────┴────────────────────────┴──────────────────────┘
```
- **Naviguer** dans la liste ne lance **jamais** de vidéo. La fiche affiche le programme de la chaîne sélectionnée (en cours et suivant).
- **Premier OK** sur une chaîne : l'**aperçu vidéo** démarre dans la fiche, et le **focus passe sur la vidéo**.
- **OK sur la vidéo** : **plein écran instantané**, puisque le même flux continue.
- **Bas** depuis la vidéo : les boutons de la fiche (*Favori*, *Programme TV*). La fiche est conçue pour accueillir les futures fonctions.
- **Retour** ou **gauche** depuis la fiche : retour à la liste des chaînes. L'aperçu continue jusqu'au choix d'une autre chaîne ou à la sortie de l'écran.
- **Un seul flux à la fois.**

### Programme TV
**Pas de grille par défaut.** Il se consulte à part : le bouton *Programme TV* de la fiche ou l'icône du lecteur affiche les programmes de la chaîne.

### Films et séries (version A)
- À gauche, les catégories, avec **« Reprendre »** et **« Ajoutés récemment »** en tête.
- À droite, une **grille d'affiches**.
- Les séries suivent le même modèle.

L'utilisateur a des idées de fonctionnalités pour plus tard (phase 3).

### Lecteur en plein écran
**Direct sur télé :**
- **haut / bas** : chaîne précédente ou suivante, avec un **bandeau** de 3 s (logo, en cours avec progression, suivant) ;
- **OK** : la **liste des chaînes par-dessus l'image** (gauche / droite pour changer de catégorie) ;
- **droite** ou touche **Menu** : le bandeau avec une **rangée de boutons à icônes** (liste des chaînes, programme TV, audio, sous-titres, favori, options). Le nom de l'icône sélectionnée s'affiche au-dessus ;
- **Options** : un panneau latéral (format d'image, calage de cadence, relancer le flux, infos techniques) ;
- **retour** : les trois colonnes, aperçu en cours.

**Films et séries sur télé :**
- OK = lecture / pause, gauche / droite = −10 s / +10 s (plus vite si on maintient la touche) ;
- barre de progression avec icônes : −10 s, lecture/pause et +10 s ; audio, sous-titres et options ;
- « **Reprendre à …** / Depuis le début » à l'ouverture d'un titre commencé ;
- **épisode suivant** proposé automatiquement.

**Téléphone (films et séries) :**
- un appui affiche les commandes (icônes audio, sous-titres et options en haut à droite ; lecture et ±10 s au centre) ;
- double appui à gauche ou à droite = ±10 s.

**Téléphone (direct)** *(validé par l'utilisateur après relecture)* :
- un appui affiche les commandes : chaîne précédente ou suivante, liste des chaînes, et les mêmes icônes que sur la télé (programme TV, audio, sous-titres, favori, options) ;
- un **glissement vertical** change de chaîne ;
- **pas de pause ni de retour en arrière sur le direct** en 1c : il faudrait que l'app enregistre elle-même les dernières minutes du flux, un chantier reporté.

**Calage de cadence et aperçu** *(validé par l'utilisateur après relecture)* :
- la fréquence de la télé **ne change jamais pendant l'aperçu**, pour que les trois colonnes ne clignotent pas ;
- elle bascule **au passage en plein écran**. La cadence est déjà mesurée pendant l'aperçu, donc la bascule est immédiate, mais elle coûte un bref écran noir (1 à 2 s) ;
- elle **reste** à cette fréquence au retour à la liste, et ne rechange qu'en plein écran sur une chaîne d'une autre cadence, ou à la sortie de l'app (retour au mode d'origine) ;
- réglage « Calage de cadence » désactivé : jamais de bascule, plein écran toujours instantané.

### Autres écrans
- **Premier lancement** : écran « Ajouter une playlist ».
  - Coller l'adresse de playlist remplit serveur, identifiant et mot de passe. Bitwarden est compatible.
  - Ensuite : vérification du compte et chargement avec **progression**. *Décision de conception :* l'écran de progression ne bloque que jusqu'à la fin du chargement du **direct**. L'app s'ouvre alors sur la liste des chaînes, et le reste se charge en arrière-plan (indicateur discret), dans l'ordre : **guide TV, films, séries**. Les lignes « en ce moment » se remplissent quand le guide arrive.
  - Sur la télé, la saisie passe par le clavier de l'app Google TV du téléphone.
- **Réglages** (engrenage) :
  - **Playlists** : ajouter, modifier, supprimer (avec confirmation), choisir l'active. Le changement est instantané.
  - **Langues** : langues gardées, **« À trier »** (Montrer / Cacher), **« Masquées »** consultables pour rattraper une catégorie cachée à tort.
- **Entrée « À trier (n) »** en bas de la colonne des catégories (direct, films, séries). *Décision de conception :*
  - la sélectionner affiche, dans la colonne du milieu, **les catégories non reconnues** ;
  - OK sur l'une d'elles ouvre ses chaînes ou ses titres, **regardables avant toute décision** ;
  - chaque catégorie a deux actions rapides, **Montrer** (elle rejoint les catégories normales) et **Cacher** (elle passe dans « Masquées ») ;
  - les décisions se prennent **catégorie par catégorie**, comme le cœur le permet déjà ;
  - sur téléphone, même logique dans le sélecteur de catégorie.
  - **Lecteur** : aperçu vidéo, calage de cadence, format du direct (TS par défaut).
  - **Recharger maintenant**.
- **Recherche** (loupe) : résultats pendant la frappe, **regroupés** (chaînes, films, séries).
- **Rechargement automatique** : un indicateur discret, sans jamais bloquer l'écran. Sur téléphone, on peut aussi tirer la liste vers le bas.

### Style « Nuit bleutée » (version A)

| Rôle | Couleur |
|---|---|
| Fond | `#0F1115` |
| Panneaux | `#151A23` |
| Catégorie sélectionnée | `#22304A` |
| Élément sous le focus | `#2B3A57`, contour `#6FA0FF` |
| Accent | `#4F8CFF` |
| Texte | `#E8E8EA` |
| Texte secondaire | `#9AA0AA` |

**Icônes vectorielles arrondies** (Material Symbols « Rounded »). **Jamais d'emoji.**

## 3. Objectifs

1. L'app décrite au §2, **téléphone et Google TV**, sur le cœur existant.
2. Conserver toute la qualité de lecture apprise avec la sonde :
   - décodage matériel ;
   - HDR transmis ;
   - son Dolby transmis à l'ampli quand c'est possible ;
   - **calage de cadence** avec la cadence mesurée (`FrameRateEstimator`, `DisplayModeSelector`) ;
   - désentrelacement ;
   - pause en arrière-plan ;
   - reconnexion.
3. **Rapidité** : démarrage sur des données en cache, listes paginées, recherche indexée, zapping et passage au plein écran sans rechargement.
4. Intégrer les **points reportés** des bilans 1a et 1b (§9).

## 4. Non-objectifs (1c)

- Fiches riches TMDB, rattrapage, multi-écran, recherche vocale, image dans l'image : plus tard.
- Décodeur Dolby logiciel pour les téléphones : **phase 1d**.
- Grille de programmes : refusée par l'utilisateur.
- Apple : reporté.
- Synchronisation entre appareils, enregistrement : hors v1.
- Source M3U + XMLTV : phase 3.

## 5. Anti-objectifs

- L'app **rame** sur la Xiaomi Box : listes saccadées, focus qui traîne, démarrage lent.
- Une **vidéo démarre sans que l'utilisateur l'ait demandé**, ou **deux flux** sont ouverts en même temps.
- La navigation à la télécommande **perd le focus** ou mène à des impasses.
- Des **emojis** ou des icônes approximatives.
- Une grille de programmes imposée.
- Un mot de passe qui apparaît quelque part (journaux, écran, sauvegarde Android), ou une playlist qui « perd » son mot de passe sans le dire clairement.
- Un rechargement qui **bloque** l'écran ou **vide** le catalogue.

## 6. Contraintes

### Appareils
- Android 8 minimum (minSdk 26), cible 36 et compilation 37.2.
- La Xiaomi Box a **peu de RAM** (environ 2 Go) : c'est l'appareil de référence pour la fluidité.

### Fournisseur
- 55 623 chaînes, 202 238 films, guide de plus de 100 Mo.
- Connexions simultanées limitées : `AccountInfo.maxConnections`, souvent 1 ou 2.
- Films 4K en E-AC3 : muets sur le Pixel tant que la phase 1d n'est pas livrée.

### Ce qu'il faut conserver
- Le cœur existant : `PlaylistService`, `CatalogSync`, `EpgSync`, `CatalogStore`, `CategoryFilter`, `CatalogSearch`, `SearchController`, `EpgStore`, `UserDataStore`, `LanguageSettings`, `RefreshPolicy`, `AndroidKeystoreSecretStore`, `DriverFactory` en WAL.
- Les apprentissages de la sonde : TS plus rapide au démarrage (2,06 s contre 2,45 s en M3U8), `SurfaceView`, cadence mesurée, `PlaybackException` affichée par son seul code.

### Tests
- Le Pixel est branché en adb.
- La Xiaomi Box est à tester par l'utilisateur à un moment annoncé à l'avance.

## 7. Approches envisagées

| Approche | Avantages | Inconvénients |
|---|---|---|
| **A. Une app, deux interfaces** — **retenue** | Une seule app, conforme à la spec. Interface vraiment adaptée à chaque appareil. Logique partagée. | Deux jeux d'écrans. |
| B. Deux apps séparées | Séparation nette pour les stores. | Deux installations, deux publications. |
| C. Une interface adaptative unique | Moins de code. | Les composants « doigt » gèrent mal la télécommande. |

Détail de l'approche A :
- logique d'écran commune (ViewModels, état) ;
- interface **téléphone** en Compose Material 3 ;
- interface **télé** en **Compose for TV** ;
- l'interface est choisie au démarrage selon l'appareil (`UI_MODE_TYPE_TELEVISION` ou leanback).

## 8. Architecture retenue

### Module et dépendances
- Nouveau module **`app-android`** (`app.improvedtv`), qui dépend de `core`. La sonde `probe-android` reste en l'état, comme outil de diagnostic.
- *Décision de conception :* **injection de dépendances manuelle**. Un conteneur d'application crée une fois la base, les services du cœur et le lecteur. Pas de Hilt : moins de magie et de dépendances, l'app est de taille moyenne.

### Lecteur partagé `PlayerController`
- Une seule instance d'ExoPlayer pour toute l'app, rattachée tour à tour à la surface de l'aperçu et à celle du plein écran (`SurfaceView`).
- Garantit le **plein écran instantané** et le **flux unique**.
- Porte les réglages : cadence, format TS/M3U8, pistes.
- *Décision de conception :* si le TS échoue au démarrage, il retente une fois en M3U8.

### Calage de cadence
`FrameRateEstimator` et `DisplayModeSelector` passent de la sonde à l'app, avec leurs tests.

### Données
- Chaque écran a un ViewModel qui expose son état en `StateFlow`, lu depuis le cœur.
- Tous les appels SQLite et réseau passent sur `Dispatchers.IO`.
- **Listes paginées** (Paging 3) sur `CatalogStore.items`, **génération figée** pendant un défilement (point reporté du 1a).
- *Décision de conception :* images (logos, affiches) avec **Coil**, cache mémoire et disque, redimensionnées à la taille affichée.

### Rechargement
- *Décision de conception :* **au lancement seulement**, en arrière-plan dans une coroutine d'application, selon `RefreshPolicy`. Pas de tâche planifiée quand l'app est fermée.
- Ordre, au premier lancement comme au rechargement automatique : **direct, guide TV, films, séries**. Le direct d'abord pour pouvoir regarder tout de suite, le guide ensuite pour remplir les lignes « en ce moment ».
- Le **verrou de rechargement** est partagé avec la suppression d'une playlist (point reporté).

### Nettoyage des noms
*Décision de conception :* règle, à tester sur de vrais noms.
- Retirer le marqueur de langue de tête : le premier segment reconnu par le détecteur de langue (`FR|`, `|FR|`, `UK:`, `[EN]`…).
- Retirer les jetons de qualité de fin (`FHD`, `HD`, `SD`, `UHD`, `4K`, `HEVC`, `H265`…) et les afficher en **badge**.
- Garder le reste tel quel : « TF1 +1 HD » → « TF1 +1 » + badge HD.

Le nom brut reste visible dans les infos techniques.

### Logos absents
Tuile de couleur avec les initiales.

### Son non pris en charge
*Décision de conception :* si aucune piste audio n'est décodable (E-AC3 sur téléphone), un message discret le signale (« son Dolby pas encore pris en charge sur cet appareil »), au lieu d'un silence inexpliqué.

## 9. Points reportés des phases 1a et 1b à intégrer

### Données
- Sorte `EPISODE` dans les reprises, avec la série parente.
- Requête qui transforme favoris et reprises en lignes du catalogue.
- Suppression d'une playlist qui attend un rechargement en cours (catalogue **et** guide).
- Nettoyage au démarrage des données orphelines : catalogue, guide, fichiers `xmltv-*.xml`.
- Dédoublonnage de la recherche.
- Reclassement de **toutes** les playlists quand les règles changent.
- Guide rechargé après un changement de filtre.
- Rapports des sortes réussies conservés.
- `Dispatchers.IO`.
- `download()` laisse remonter les `Error`.

### Sécurité
- Préférences « secrets » exclues de la sauvegarde Android.
- Création de la clé Keystore synchronisée.
- Ajout de playlist annulé si le secret échoue.

### Guide
- `shortEpg` pour une chaîne absente du XMLTV.
- Heure de fin déduite du programme suivant.
- Doublons supprimés.
- `nowNext` dans une transaction.
- Langue des titres selon les langues gardées.

### Réglages des langues
- **Section « Masquées »** (risque « AL PACINO »).
- *Décision de conception :* **pas d'écran d'édition des règles** (alias comme « UK », « VOSTFR ») en 1c. L'utilisateur voulait affiner les règles « plus tard », et les décisions par catégorie (« À trier », « Masquées ») couvrent les besoins immédiats. Sont donc reportés avec cet écran : le refus des alias multi-mots ou en conflit, et le reclassement de toutes les playlists après une modification des règles. Changer les **langues gardées** ne demande aucun reclassement, la visibilité étant calculée à la lecture.

### Mesures sur la Xiaomi Box
- Synchronisation complète : durée, mémoire, taille de la base.
- Vitesse de l'analyseur XMLTV.
- Fluidité des listes.
- Bascule en 50 Hz, son transmis, désentrelacement.
- Passage du lecteur de l'aperçu au plein écran sans coupure ni réinitialisation du décodeur.

*Disponibilité inconnue (l'utilisateur ne sait pas quand il aura la box sous la main).* Le développement ne l'attend donc pas : tout est d'abord vérifié sur le Pixel. Une **séance de test sur la box** (sonde puis app, environ 15 min, liste ci-dessus) sera proposée dès qu'elle est disponible. *Décision de conception :* si l'aperçu et le plein écran ne peuvent pas partager le décodeur sans coupure sur la box, le plein écran rouvre le flux (passage plus lent, flux toujours unique), sans rien changer d'autre à la conception.

## 10. Découpage en plans

La 1c est volumineuse. Elle sera exécutée en **trois plans**, chacun livrant une app utilisable et testée sur appareil :

1. **1c-1 — Le direct** :
   - module app, conteneur, style et icônes ;
   - premier lancement et playlists ;
   - synchronisation avec progression ;
   - direct téléphone (liste B) et télé (trois colonnes C, aperçu, fiche) ;
   - lecteur plein écran du direct (zapping, bandeau, liste par-dessus, icônes, options) ;
   - réglages des langues (« à trier », « masquées ») ;
   - points reportés côté données et sécurité.
2. **1c-2 — Films, séries, recherche, guide** :
   - grilles d'affiches, saisons et épisodes ;
   - reprises, épisode suivant ;
   - lecteur de films ;
   - recherche ;
   - programme TV d'une chaîne ;
   - points reportés côté guide.
3. **1c-3 — Finitions** :
   - mesures et optimisations sur la Xiaomi Box ;
   - accessibilité du focus ;
   - derniers réglages.

## 11. Laissé au constructeur / à décider plus tard

- **Au constructeur :**
  - composants Compose précis ;
  - schéma de navigation ;
  - noms des écrans et ViewModels ;
  - stratégie de tests d'interface (tests Compose sur JVM, tests sur appareil) ;
  - usage d'un émulateur Android TV si le poste le permet.
- **Plus tard, avec l'utilisateur :**
  - écran des saisons et épisodes (maquette en 1c-2) ;
  - fonctionnalités de la phase 3 ;
  - nom et icône définitifs de l'app sur le lanceur.

## 12. Révisions après la séance Pixel du 15/12/2026 (phase 1c-2)

Retours de l'utilisateur sur la 0.2.0, puis choix faits sur maquettes (`.superpowers/brainstorm/fiche/fiche-et-theme.html`).
Ils remplacent ce qui précède quand ils le contredisent.

### Fiche film et fiche série (mise en page B, « compacte »)
- Un appui (ou OK) sur l'affiche d'un film **ouvre sa fiche** au lieu de lancer la lecture ; idem depuis « Reprendre » et la recherche. Une série ouvre sa fiche, qui contient ses saisons et ses épisodes.
- Téléphone, télé : l'**affiche à gauche**, à droite le titre, l'année, la durée (ou le nombre de saisons), le genre, la note et le badge de qualité ; pas de grande image de fond.
- Boutons : principal « Lecture », ou « Reprendre à 42:10 » avec « Depuis le début » à côté si le film est entamé (barre d'avancement et « Il reste 1 h 10 ») ; pour une série « Reprendre S1 E3 », « Épisode suivant S1 E4 » ou « Regarder S1 E1 ». Bouton **favori** (☆) : les favoris forment une catégorie « Favoris » en tête de Films et de Séries, comme pour le direct.
- Ensuite le résumé (replié, « Plus »), « Avec … », « Réalisation … ». Une donnée absente chez le fournisseur fait simplement disparaître sa ligne ; un échec de chargement des infos n'empêche jamais de lancer la lecture.
- Série : saisons en pastilles, puis les épisodes avec leur image, leur durée ou « Il reste 27 min », et ✓ si vu.
- Télé : à l'ouverture, le focus est sur le bouton principal (OK lance ou reprend) ; retour revient à la grille.
- Données : `get_vod_info` (film) et la partie `info` de `get_series_info` (série, épisodes), lues à l'ouverture, avec un petit cache.

### Thème clair et thème sombre
- Les deux thèmes, **partout, télé comprise**. Par défaut le thème suit celui du système ; Réglages > Apparence : Système, Clair, Sombre.
- Le thème clair garde la disposition ; le bleu y est plus foncé (lisibilité sur fond blanc). Le lecteur plein écran reste noir.

### Autres changements
- **Plus de « tirer pour recharger »** dans la liste des chaînes : le rechargement se demande dans Réglages.
- **Plus de zapping par glissement** sur téléphone : les boutons chaîne précédente / suivante suffisent.
- **Bords de l'écran (téléphone)** : le haut commence sous l'heure, le bas reste libre ; les listes défilent jusqu'au bord sous la barre de gestes, leur dernière ligne reste atteignable.
- **Version** affichée dans Réglages. **Clé de signature définitive** gardée hors du dépôt ; la recherche et l'installation des mises à jour depuis l'app viennent dans une étape suivante (publication des versions sur GitHub).
