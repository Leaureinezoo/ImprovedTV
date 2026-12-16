# Gestion des playlists à distance — conception

*16 décembre 2026. Demandée par l'utilisateur pour toutes les versions de l'app (Android téléphone, tablette, box ;
Apple TV, puis iPhone et iPad). Approche choisie : A, service gratuit sur Cloudflare.*

## 1. Intention

Pouvoir gérer les playlists d'un appareil **depuis n'importe où**, sans la télécommande : ajouter, modifier ou retirer
une playlist depuis un téléphone ou un ordinateur, pour son propre appareil ou celui d'un proche. C'est le modèle
d'apps IPTV connues : l'appareil affiche un identifiant (« adresse MAC ») et une clé ; sur une page web, on les saisit
et on gère ses playlists.

## 2. Objectifs

- Chaque appareil a un **identifiant d'appareil** (forme `A1:B2:C3:D4:E5:F6`, tiré au hasard : les vraies adresses MAC
  ne sont plus accessibles aux apps) et un **code d'accès**. Toute personne qui connaît les deux gère ses playlists.
- Une **page de gestion** web (français), utilisable sur téléphone et ordinateur.
- Les mêmes règles partout : même format, même service, mêmes écrans dans les apps.
- **Le service ne lit jamais les playlists** : elles sont chiffrées avec une clé tirée du code d'accès, dans
  l'appareil et dans la page ; le service ne garde que des données chiffrées.

## 3. Non-objectifs

- Comptes utilisateurs, mot de passe de site, liste « tous mes appareils » (chaque appareil se gère avec son
  identifiant et son code ; une liste mémorisée dans le navigateur est possible plus tard).
- Gérer à distance autre chose que les playlists (langues, favoris, réglages).
- Modification instantanée : l'appareil vérifie au lancement de l'app puis toutes les 10 minutes quand elle est ouverte.

## 4. Anti-objectifs

- Un service qui stocke des identifiants de fournisseur en clair, ou qui peut les déchiffrer.
- Un appareil gérable à distance sans que son propriétaire l'ait voulu.
- Une page qui permette de deviner les codes à la chaîne.

## 5. Contraintes

- **Cloudflare, offre gratuite** : Workers (programme du service et page), D1 (base SQLite gérée). Le compte Cloudflare
  et le jeton de déploiement sont créés par l'utilisateur lui-même ; le jeton est un secret du dépôt GitHub, jamais dans
  le code.
- Déploiement par GitHub Actions (`wrangler deploy`) à chaque changement du dossier `remote/`.
- Chiffrement disponible à l'identique sur Android (JVM), Apple (Kotlin/Native) et dans le navigateur (WebCrypto) :
  **PBKDF2-SHA256** pour tirer la clé du code, **AES-256-GCM** pour chiffrer.
- Dépôt public : l'adresse du service est publique ; sa sécurité ne repose que sur le code de chaque appareil.

## 6. Décisions

### 6.1 Identité de l'appareil
- Identifiant de 6 octets au hasard, affiché `XX:XX:XX:XX:XX:XX`, créé au premier lancement et gardé de façon
  permanente (préférences Android ; trousseau Apple, qui survit au vidage du cache tvOS).
- Code d'accès : **10 caractères** (alphabet sans caractères ambigus, environ 50 bits), affiché par groupes de cinq.
  « Changer le code » en crée un nouveau : l'ancien ne permet plus rien.
- **Désactivée par défaut, mais proposée dès le premier écran** (décision de l'utilisateur) : sur l'écran Playlists
  sans aucune playlist, « Ajouter à distance » l'active et affiche identifiant, code et code QR — sur télé, c'est le
  chemin principal (saisir une adresse à la télécommande est pénible). Ensuite : Réglages > Gestion à distance. L'écran montre l'identifiant, le code, un **code
  QR** qui ouvre la page de gestion déjà déverrouillée (le code est dans la partie de l'adresse après `#`, que le
  navigateur n'envoie jamais au service), et l'adresse de la page.

### 6.2 Données et chiffrement
- Clé = PBKDF2-SHA256(code, sel = identifiant, 200 000 itérations) → 64 octets : 32 pour chiffrer (AES-GCM), 32 pour
  s'authentifier auprès du service (le service ne garde que l'empreinte SHA-256 de cette seconde moitié).
- Contenu chiffré : `{"v":1,"playlists":[{uid, nom, adresse, identifiant, mot de passe, modifiéLe, supprimée}]}` ; `uid`
  aléatoire par playlist, commun à l'appareil et à la page.
- Le service garde, par appareil : identifiant, empreinte d'authentification, contenu chiffré, numéro de version, date.

### 6.3 Service (`remote/`, Cloudflare Worker + D1)
- `GET /` : la page de gestion (HTML, CSS, JS dans le Worker, sans dépendance).
- `POST /api/devices/{id}` (enregistrement ou nouveau code) — l'appareil envoie l'empreinte ; refusé si l'appareil
  existe déjà avec une autre empreinte, sauf preuve de l'ancienne.
- `GET /api/devices/{id}` et `PUT /api/devices/{id}` (en-tête `Authorization`) : lire et écrire le contenu chiffré ;
  écriture conditionnelle sur le numéro de version (conflit → 409, la page relit et réapplique).
- **Limite d'essais** : 10 essais faux par identifiant et par heure, puis refus ; même limite par adresse IP.
- Appareils inactifs depuis 1 an supprimés.

### 6.4 Synchronisation dans l'app (cœur commun)
- Au lancement, puis toutes les 10 minutes (app ouverte), si la gestion est activée : lire le contenu ; appliquer les
  changements par `uid` (le plus récent `modifiéLe` gagne) ; republier si l'appareil a changé quelque chose
  localement. Hors ligne ou service indisponible : rien ne change, nouvel essai plus tard.
- Une playlist ajoutée à distance apparaît dans l'écran Playlists ; si aucune n'est active, elle devient la première et
  son chargement bloquant se fait au lancement suivant (règles du 15/12 inchangées). Adresse ou identifiant changés
  pour la playlist active : chargement bloquant, comme une modification sur place.
- Les mots de passe restent dans le trousseau de l'appareil ; le contenu chiffré les contient pour que la page puisse
  les afficher et les modifier.

### 6.5 Page de gestion
- Saisie de l'identifiant et du code (ou ouverture par le code QR) ; liste des playlists ; ajouter, modifier, supprimer
  (nom, adresse — une adresse complète `get.php?…` remplit identifiant et mot de passe —, identifiant, mot de passe) ;
  « Enregistrer » ; rappel que l'appareil prendra le changement au prochain lancement ou dans les 10 minutes.

### 6.6 Ordre *(décision de l'utilisateur : « maintenant sur Apple aussi »)*
- Intégré à l'**étape 1 de l'app Apple TV**, avant les écrans d'ajout : service et page, cœur (identité, chiffrement,
  synchronisation), écran « Ajouter à distance » sur Apple TV ; intégration Android juste après, dans le même plan.

### 6.8 Playlists protégées *(décision de l'utilisateur : « pareil que sur l'app »)*
- Sur la page, une playlist protégée ou sous contrôle parental n'affiche que son **nom**, avec un cadenas ; son **code**
  (celui de la playlist) déverrouille son adresse, son identifiant et son mot de passe, pour les voir et les modifier ;
  la suppression ne demande pas de code, comme sur l'appareil.
- Réalisation *(choix du constructeur)* : ses champs sont chiffrés avec une clé propre aux playlists protégées, gardée
  dans le trousseau de l'appareil ; cette clé est aussi déposée chiffrée par le code de la playlist (PBKDF2), pour que la
  page la retrouve avec le bon code.
- Limite assumée : sur l'appareil, 5 essais puis 30 s d'attente ; sur la page, quelqu'un qui a le code d'accès de
  l'appareil et des connaissances techniques peut essayer les 10 000 codes à 4 chiffres hors ligne en quelques minutes.
  Le contrôle parental arrête un enfant, pas un adolescent motivé et outillé.

### 6.7 Précisions après relecture *(choix du constructeur, à vérifier)*
- **Conflits** : par playlist entière (nom, adresse, identifiant, mot de passe ensemble), départagés par un **numéro de
  version attribué par le service** (jamais l'horloge des appareils). Toute écriture, de l'appareil comme de la page,
  est conditionnelle ; un conflit (409) fait relire, réappliquer ses propres changements puis réécrire. Marques de
  suppression gardées 30 jours. Seuls ces quatre champs sont synchronisés ; favoris, reprises et choix de langues
  restent attachés à la playlist locale, même si son adresse change.
- **Première activation** : l'appareil publie ses playlists ; si le service a déjà un contenu pour cet identifiant, les
  deux sont fusionnés par `uid`.
- **Désactiver** supprime l'enregistrement chez le service (il contient des mots de passe). **Code perdu ou appareil
  réinitialisé** : « Réinitialiser » crée un nouvel identifiant et un nouveau code ; l'ancien enregistrement expire.
  Une page ouverte avec un ancien code reçoit un refus et redemande le code.
- **Limite d'essais** : seuls les échecs comptent, une bonne clé n'est jamais refusée ; compteurs en mémoire du service
  (limitation de débit de Cloudflare), pas en base : un attaquant ne peut ni bloquer un appareil ni épuiser l'offre
  gratuite. 10 échecs par identifiant et par heure, 30 par adresse IP.
- **Chiffrement** : PBKDF2-SHA256 à 200 000 itérations → 32 octets, puis HKDF → clé de chiffrement et clé
  d'authentification. La clé tirée est gardée dans le trousseau de l'appareil (pas recalculée à chaque vérification) ;
  la page la garde en mémoire le temps de la session.
- **Changements reçus pendant l'usage** : appliqués seulement hors chargement bloquant et hors fenêtre « Modifier » (sinon
  au passage suivant). Suppression à distance de la playlist active : comme une suppression sur place (la suivante
  complète devient active, sinon écran Playlists). Une playlist sous contrôle parental verrouillée reçoit les
  changements sans les afficher.

## 7. Laissé au constructeur

- Bibliothèque de chiffrement multiplateforme (par exemple cryptography-kotlin, Apache-2.0) ou expect/actual.
- Schéma D1 exact, format des erreurs du service, mise en page de la page.
- Fréquence exacte et déclencheurs de la synchronisation (retour au premier plan…).
