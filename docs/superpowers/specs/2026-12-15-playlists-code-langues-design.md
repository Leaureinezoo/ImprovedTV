# Écran Playlists, code de protection, chargements manuels et tri des langues — conception

Date : 15/12/2026. Suite des retours de l'utilisateur sur la 0.2.2 (Pixel). Complète la conception de la phase 1c
(`2026-12-14-phase-1c-app-android-design.md`, §12) et la remplace quand elle la contredit.

## 1. Intention

L'app est utilisée par l'utilisateur puis par sa famille et ses amis. Trois irritants :
- un chargement lancé à la main (ajout de playlist, rechargement) laisse l'app utilisable alors que tout n'est pas
  là, et il n'y a nulle part où revenir quand un chargement échoue ;
- une playlist ne peut pas être protégée (contrôle parental, ou playlist qu'on ne veut montrer à personne) ;
- le tri des langues mélange un mode automatique et des choix manuels d'une façon difficile à comprendre ; trop de
  catégories finissent « à trier ».

Ce qui compte : que ce soit **clair pour tout le monde** ; qu'on puisse **tout laisser faire** en choisissant
seulement ses langues, mais aussi **aller vérifier et corriger**.

## 2. Objectifs

1. Un écran central **« Playlists »** (nom choisi par l'utilisateur).
2. Tout chargement **manuel** est **bloquant**, étapes cochées ; seul le rechargement **automatique** est en arrière-plan.
3. Une playlist peut être **protégée par un code** : contre les modifications, ou en contrôle parental (code à
   chaque accès).
4. Un écran **Langues** refait : langues sélectionnées, réglage des catégories sans langue, quatre listes
   (montrées / cachées, automatiquement / manuellement), réinitialisation.

## 3. Non-objectifs

- Protéger l'app entière, ou des catégories précises (par ex. « adultes ») d'une playlist non protégée.
- Modifier les règles de détection des langues depuis l'app (alias) : toujours hors de portée.
- Recherche et installation des mises à jour de l'app : étape suivante, à part.

## 4. Anti-objectifs

- Qu'un enfant accède au contenu d'une playlist sous contrôle parental, ou modifie une playlist protégée, sans le code.
- Qu'un utilisateur reste bloqué sur un écran sans issue (chargement en échec, code oublié).
- Qu'une catégorie apparaisse ou disparaisse sans qu'on puisse comprendre pourquoi.
- Qu'un réglage de langue fige l'écran à chaque case cochée.

## 5. Contraintes

- Android téléphone (Pixel) et Google TV (Xiaomi TV Box S, 2 Go), Compose et Compose for TV ; tout se fait aussi à
  la télécommande.
- Les données existantes sont conservées à la mise à jour (playlists, favoris, reprises, choix Montrer/Cacher).
- Identifiants et code jamais en clair dans les journaux, les messages, la base.
- Tests d'abord (test qui échoue, puis correction), tests sur le Pixel.

## 6. Approches

Une seule voie raisonnable, en partant de l'existant (choix de l'utilisateur sur le fond, voie de construction
proposée par Claude, sans objection) :
- **Langues** : la base distingue déjà la langue détectée (automatique) et la décision de l'utilisateur
  (`CategoryDecision`, manuelle). On garde ce modèle ; on ajoute le réglage « catégories sans langue » et on refait
  l'écran. Écartées : un modèle « seulement les langues, sans correction » (aucun recours contre une erreur de
  détection, refusé par l'utilisateur) et un modèle « tout à la main » (chaque rechargement apporterait des
  catégories à décider).
- **Playlists** : l'écran Réglages > Playlists devient l'écran central (pas de nouvel écran en double).
- **Chargements** : l'écran de rechargement existant (`ReloadScreen`) devient l'écran unique des chargements
  manuels.
- **Code** : empreinte salée (jamais le code lui-même) gardée dans le stockage sécurisé ; verrou tenu en mémoire.

## 7. Décisions

### 7.1 Écran Playlists

- Écran affiché :
  - au premier lancement (aucune playlist) : vide, avec **« Ajouter une playlist »** ;
  - après l'échec d'un chargement manuel (bouton « Playlists ») ;
  - quand on annule la saisie du code d'une playlist sous contrôle parental ;
  - depuis Réglages > Playlists.
- Chaque playlist : nom (pour une playlist protégée, seulement son nom et un cadenas, voir 7.3), état (« active », « chargée il y a 2 h », « chargement
  incomplet : … »), actions **Ouvrir** (la rend active), **Réessayer** (si incomplète), **Modifier** (mot de passe,
  protection), **Supprimer** ; en bas **Ajouter une playlist**.
- *Choix de Claude :* une playlist est **complète** quand chacune des quatre étapes a réussi au moins une fois
  (ses données existent). Ouvrir une playlist complète et chargée il y a moins de 12 h l'ouvre tout de suite ;
  complète mais plus ancienne : elle s'ouvre et se recharge en arrière-plan (comme au lancement) ; incomplète :
  chargement manuel (bloquant). Retour depuis « Playlists » : vers l'accueil si une playlist est ouverte, sinon
  sortie de l'app.
- *Choix de Claude :* au lancement, si la playlist active est incomplète (échec précédent, app tuée en plein
  chargement), chargement manuel bloquant ; si elle est complète, rechargement automatique en arrière-plan quand
  elle a plus de 12 h (inchangé).

### 7.2 Chargements manuels bloquants

- Manuels : ajout d'une playlist, « Recharger maintenant », « Réessayer », ouverture d'une playlist à charger
  (7.1), mise à jour du guide en quittant l'écran Langues (7.4).
- Écran plein, impossible à quitter (retour sans effet, plus de « Continuer en arrière-plan ») ; étapes **Direct,
  Guide TV, Films, Séries** cochées une à une (seulement « Guide TV » pour une mise à jour du guide).
- Ajout d'une playlist : l'app ne s'ouvre qu'une fois les quatre étapes faites (avant : dès le direct).
- Échec d'une étape : l'étape est marquée, la raison affichée (sans identifiants), boutons **Réessayer** et
  **Playlists**, et rien d'autre (pas d'« Ouvrir quand même » : décision de l'utilisateur). *Choix de Claude :*
  « Réessayer » reprend à l'étape en échec ; les étapes réussies restent acquises.
- *Choix de Claude :* un fournisseur **sans guide TV** (pas de fichier XMLTV, ou fichier vide) n'est pas un échec :
  l'étape « Guide TV » est cochée avec la mention « indisponible » (le programme d'une chaîne utilise alors le guide
  court du fournisseur). Seule une vraie erreur (réseau, réponse illisible) est un échec ; sinon une telle playlist
  ne s'ouvrirait jamais.
- Automatique (en arrière-plan, rien de bloquant) : rechargement au lancement quand les données ont plus de 12 h.
  Un échec ne bloque rien ; il est signalé discrètement comme aujourd'hui.

### 7.3 Protection par un code : deux niveaux

Précisé par l'utilisateur (15/12) : **un code par playlist**, et deux niveaux, au choix dans **Modifier** :

1. **Playlist protégée** : le code est demandé pour la **modifier** (mot de passe, protection, nom) ;
   on ne voit d'elle **que le nom que l'utilisateur lui a donné** (ni adresse du serveur, ni identifiant) ; son
   contenu reste accessible sans code.
2. **Contrôle parental** (inclut le niveau 1) : le code est demandé **à chaque accès** à la playlist ; sans lui,
   rien de son contenu n'est accessible (chaînes, films, séries, recherche, reprises, favoris, programme TV).

Commun aux deux :
- Code de **4 chiffres**, saisi deux fois à la création ; changer de niveau ou retirer la protection demande le
  code actuel.
- Dans « Playlists » : le nom donné par l'utilisateur et un cadenas ; rien d'autre.
- Code faux : message ; après **5** essais faux, attente de **30 s**. Annuler ramène à « Playlists ».
- Télé : saisie à la télécommande (chiffres de la télécommande ou pavé à l'écran).
- *Choix de Claude :* tant qu'une playlist sous contrôle parental est ouverte, l'écran de l'app est marqué
  « sécurisé » (Android) : pas d'aperçu de son contenu dans les apps récentes, mais pas non plus de capture d'écran
  ni de diffusion pendant ce temps. Les autres playlists ne sont pas concernées.
- *Choix de Claude :* le code est stocké sous forme d'empreinte salée et lente (PBKDF2), dans le stockage sécurisé
  déjà utilisé pour les mots de passe.
- **Supprimer** une playlist ne demande jamais de code (décision de l'utilisateur) : c'est aussi le recours en
  cas de code oublié (on la supprime, on la rajoute).

Contrôle parental, « à chaque accès » :
- au lancement de l'app quand c'est la playlist active ;
- quand on l'ouvre depuis « Playlists » ;
- *choix de Claude :* au retour dans l'app après plus d'**1 minute** en arrière-plan.
- Le rechargement automatique d'une playlist sous contrôle parental continue en arrière-plan, sans rien afficher.

### 7.4 Langues

Règle de visibilité d'une catégorie, dans l'ordre :
1. un **choix manuel** (Montrer ou Cacher) s'il existe ;
2. sinon, sa **langue détectée** : montrée si elle fait partie des langues sélectionnées, cachée sinon (les pays
   reconnus par leur code, « pays:afg », sont des langues jamais sélectionnables, donc cachées). Décision de
   l'utilisateur : Belgique, Suisse, Canada, Luxembourg et « AF » ne sont ni FR ni US : ce sont des pays reconnus
   comme les autres (`CountryCodes` n'a plus d'exception), donc cachés ;
3. sinon (aucune langue détectée), le réglage **Catégories sans langue** : Montrées ou Cachées, **Cachées par
   défaut** (*choix de Claude* : les catégories « adultes » des fournisseurs sont souvent sans langue).

La notion « À trier » disparaît.

Écran Langues (Réglages > Langues) :

```
Langues
  Langues sélectionnées        Français, États-Unis   >
  Catégories sans langue       ( Montrées | Cachées )
  Montrées automatiquement     145                     >
  Cachées automatiquement      2 308                   >
  Montrées manuellement        3                       >
  Cachées manuellement         2                       >
  Réinitialiser…
```

- **Langues sélectionnées** : liste à cocher ; **Tout cocher** et **Tout décocher** en haut ; sélectionnées d'abord.
- **Montrées / Cachées automatiquement** : recherche, regroupement Direct / Films / Séries, langue de chaque
  catégorie (ou « sans langue ») ; un bouton bascule la catégorie, qui passe dans la liste « manuellement »
  correspondante.
- **Montrées / Cachées manuellement** : mêmes listes ; **Annuler** rend la catégorie à l'automatique.
- **Réinitialiser…** : « Effacer les choix manuels » ; « Revenir aux langues par défaut » (Français, Anglais,
  États-Unis ; catégories sans langue cachées). Confirmation avant chacun.
- En quittant l'écran, si la visibilité des catégories du **direct** a changé (langues, réglage sans langue,
  choix manuels du direct) : chargement manuel bloquant « Guide TV » (le guide ne garde que les chaînes montrées).
- Les choix manuels existants sont conservés à la mise à jour ; les anciennes catégories « à trier » suivent le
  réglage « sans langue ».
- *Choix de Claude :* langues sélectionnées et réglage « sans langue » restent **communs à toute l'app** (comme
  aujourd'hui) ; les choix manuels restent **propres à chaque playlist**. Ce ne sont pas des « modifications » de
  playlist au sens de 7.3 : ils ne demandent pas de code. Le guide des autres playlists est marqué périmé et sera
  rechargé à leur prochaine ouverture.
- Une maquette de l'écran est montrée à l'utilisateur avant la construction.

## 8. Laissé au constructeur

- L'ordre exact des listes, les libellés secondaires, le style (dans le thème clair/sombre existant).
- La forme du pavé numérique du code sur téléphone et sur télé.
- Le découpage en tâches et en commits, et les tests (dont des tests sur le Pixel pour les écrans bloquants, la
  saisie du code et l'écran Langues).
