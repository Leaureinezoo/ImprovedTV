# App Apple TV — conception

*16 décembre 2026. Validée par l'utilisateur : option A (SwiftUI + deux lecteurs), en trois étapes.*

## 1. Intention

L'utilisateur veut ImprovedTV sur son Apple TV, **aussi complète que l'app Android** : direct, films, séries, recherche,
programme TV, playlists, code de protection, langues. Il n'a pas de Mac et ne veut pas payer le compte développeur
Apple pour l'instant : l'app est construite par GitHub (machines macOS gratuites pour un dépôt public) et installée
avec **atvloadly**, qui la signe avec un compte Apple gratuit et la renouvelle chaque semaine.

## 2. Objectifs

- Une app tvOS native qui reprend les écrans, les règles et les choix validés pour Android TV (conception 1c, révisions
  du 15/12, maquettes) : trois colonnes du direct, aperçu puis plein écran, onglets Direct / Films / Séries, fiches,
  écran Playlists, chargements bloquants, code à deux niveaux, écran Langues, thème qui suit le système.
- Toute la logique vient du **cœur commun** (catalogue, guide, langues, reprises, playlists, protection) : rien n'est
  réécrit en Swift, hors interface et lecteur.
- La meilleure qualité possible : décodage matériel, cadence et plage dynamique calées sur la source, son Dolby transmis.
- Chaque étape s'installe et s'essaie sur l'Apple TV de l'utilisateur.

## 3. Non-objectifs

- iPhone et iPad (plus tard, dans la même app).
- TestFlight, App Store, compte payant.
- Fonctionnalités absentes d'Android (TMDB, pause du direct, éditeur de règles de langue).

## 4. Anti-objectifs

- Une app qui perd en silence les playlists, favoris ou reprises (voir § 6.3).
- Une dépendance GPL côté Apple (licence permissive du projet).
- Des identifiants dans les journaux, les artefacts de GitHub ou le dépôt.

## 5. Contraintes

- **Pas de Mac** : compilation et tests Swift uniquement sur les machines macOS de GitHub. Chaque aller-retour prend
  une dizaine de minutes ; aucun simulateur côté utilisateur.
- **atvloadly** : tvOS 17.4 ou plus ; compte Apple gratuit (3 apps actives, renouvellement automatique) ; l'identifiant
  de l'app (bundle id) peut être modifié à la signature ; pas d'entitlement iCloud.
- **Stockage tvOS** : environ 500 Ko de réglages permanents (UserDefaults) ; le reste va dans `Caches`, que le système
  peut vider quand l'Apple TV manque de place ; le trousseau (Keychain) est permanent.
- **AVPlayer** ne lit ni le TS ni le MKV/AVI : le direct passe en M3U8 (proposé par le fournisseur) ; MKV/AVI par un
  second lecteur.
- Kotlin 2.5 : SKIE (passerelle Kotlin → Swift) ne suit pas les dernières versions de Kotlin ; on s'en passe.

## 6. Décisions

### 6.1 Projet et construction
- Dossier `app-apple/` : app SwiftUI, cible tvOS 17, projet Xcode décrit en texte (**XcodeGen**, `project.yml`) pour
  ne jamais éditer un `.pbxproj` sans Mac.
- Le cœur est livré en **XCFramework** (`ImprovedTVCore`, déjà construit en CI).
- **Règles encore propres à l'app Android déplacées dans le cœur** *(choix du constructeur, relecture)* : protection par
  code (empreinte PBKDF2 en expect/actual : `javax.crypto` sur Android, CommonCrypto sur Apple, même format
  d'empreinte), reverrouillage parental, chargement manuel bloquant (étapes, « Réessayer », activation une fois tout
  chargé), suppression et playlist suivante, enregistrement des reprises, réglages du lecteur, règle de calage de
  cadence. L'app Android les consomme depuis le cœur ; ses tests (JVM et Pixel) doivent rester verts. Les modèles
  d'écran restent propres à chaque plateforme.
- Une **façade Swift-friendly** dans `core/src/appleMain` : fonctions suspendues (exposées en `async` à Swift),
  observation des flux par rappel avec annulation, types simples. Pas de SKIE.
- Nouveau travail GitHub (macOS) : XCFramework → XcodeGen → `xcodebuild` tvOS sans signature → `ImprovedTV.ipa`
  (dossier `Payload/`). Tests XCTest des modèles d'écran sur le simulateur tvOS. L'`.ipa` est publié en **pré-version
  GitHub** (« apple-tv-NN ») pour que l'utilisateur la télécharge d'un clic et la dépose dans atvloadly.

### 6.2 Lecteurs
- **AVPlayer** pour le direct (M3U8) et les films MP4/MOV : critères d'affichage (`AVDisplayCriteria`) au passage en
  plein écran, comme sur Android ; pistes audio et sous-titres ; reprise.
- Son des MKV par MPVKit : décodé en PCM multicanal (5.1/7.1) si la transmission Dolby n'est pas possible — accepté
  *(choix du constructeur)* ; seul l'Atmos serait perdu sur ces fichiers.
- **MPVKit** (build LGPL, sans samba) pour MKV/AVI et pour un direct qu'AVPlayer n'ouvre pas ; à défaut (tvOS non pris en
  charge ou trop instable), **TVVLCKit** (LGPL). Choix confirmé au début de l'étape 2 par un essai sur l'Apple TV.
- Une interface `PlaybackEngine` côté Swift, comme sur Android, pour que les écrans ignorent le moteur.

### 6.3 Stockage
- **Catalogue et guide** (dizaines de Mo) : base SQLite du cœur dans `Caches`. S'ils disparaissent, la playlist est
  « incomplète » : chargement bloquant au lancement, la règle déjà en place.
- **Données de l'utilisateur** (playlists sans mot de passe, favoris, reprises, choix de langues et décisions,
  réglages, protection) : dans la même base, **et** recopiées dans UserDefaults sous une forme compacte, plafonnée à
  ~400 Ko (les reprises les plus anciennes sont abandonnées au-delà). Au lancement, une base vidée est reconstruite à
  partir de cette copie.
- **Mots de passe et empreintes des codes** : trousseau (`KeychainSecretStore`, déjà dans le cœur).

### 6.4 Interface tvOS
- Mêmes écrans et mêmes textes qu'Android TV, avec les conventions tvOS : focus et effet de parallaxe natifs,
  télécommande Siri (pavé tactile, bouton Menu/retour), `TabView` en haut pour Direct / Films / Séries.
- Thème « Nuit bleutée », clair et sombre selon le réglage du système ; icônes SF Symbols arrondies, aucun emoji.
- Pavé du code au focus (la télécommande n'a pas de chiffres).

### 6.5 Étapes
1. **Chaîne et direct** : d'abord une **app d'essai minimale** (une chaîne du fournisseur en M3U8 lue par AVPlayer),
   construite par GitHub et installée par atvloadly, pour valider toute la chaîne avant le reste — si AVPlayer
   n'ouvre pas le direct du fournisseur, MPVKit avance à l'étape 1 ; puis déplacement des règles dans le cœur, façade, projet XcodeGen, travail GitHub et pré-version `.ipa`, mode d'emploi
   atvloadly ; écran Playlists, ajout, chargements bloquants ; direct en trois colonnes, aperçu, plein écran, zapping,
   bandeau, audio et sous-titres ; réglages (Lecteur, Apparence, version) ; stockage § 6.3.
2. **Films, séries, recherche, programme TV** : second lecteur, onglets, grilles, fiches, saisons, reprises, épisode
   suivant, recherche, programme d'une chaîne.
3. **Code, langues, finitions** : protection à deux niveaux et contrôle parental, écran Langues, modification d'une
   playlist, réglages des sous-titres, mesures (mémoire, fluidité) et corrections.

Chaque étape finit par une séance sur l'Apple TV de l'utilisateur, une relecture par Opus et un bilan.

- Dépôt GitHub **public** : machines macOS gratuites, pré-versions publiques possibles.
- **atvloadly sur le PC Linux de l'utilisateur**, avec Docker (décision de l'utilisateur). Le PC doit être allumé au
  moins une fois par semaine pour le renouvellement ; l'étape 1 fournit le mode d'emploi (Docker, avahi, appairage,
  compte Apple dédié saisi par l'utilisateur lui-même).

## 7. Laissé au constructeur

- Exception de sécurité HTTP (ATS) pour les flux du fournisseur ; base dans `Caches` ; identifiants de playlists
  stables lors d'une reconstruction (les clés du trousseau en dépendent) ; textes repris d'Android ; maquettes dans
  `.superpowers/brainstorm/` ; numérotation des versions.

- Découpage précis de la façade Kotlin → Swift et des modèles d'écran (Observation / `@Observable`).
- Version exacte de MPVKit (dépôt amont ou fourche maintenue), format de la copie dans UserDefaults.
- Stratégie de tests Swift (XCTest sur simulateur en CI ; tests d'interface si raisonnables).
- Icône et nom sur l'écran d'accueil de l'Apple TV (provisoires).
