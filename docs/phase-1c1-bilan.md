# Phase 1c-1 — Bilan et points à reprendre

*15 décembre 2026, branche `phase-1c1-direct`, version de l'app 0.1.4*

## Livré

La première vraie app **ImprovedTV pour Android** (`app.improvedtv`), centrée sur le **direct**, sur téléphone et Google TV :
- **premier lancement** : coller l'adresse de la playlist (Bitwarden compatible), vérification du compte, chargement du direct d'abord ; l'app s'ouvre dès que les chaînes sont prêtes, guide, films et séries suivent en arrière-plan ;
- **plusieurs playlists**, une active ; ajout, choix, ressaisie du mot de passe, suppression confirmée (une autre devient active) ;
- **téléphone** : liste « version B » (nom nettoyé + badge de qualité, programme en cours et progression, logo ou initiales), catégories avec Favoris en tête et « À trier », favoris par appui long ; plein écran qui suit la rotation, zapping par glissement vertical, icônes audio, sous-titres, favori, options ;
- **télé** : trois colonnes, OK = aperçu dans la fiche, OK sur la vidéo = plein écran sans rouvrir le flux ; en plein écran, haut / bas = zapping avec bandeau, OK = liste par-dessus l'image, droite ou Menu = rangée d'icônes avec leur nom ; retour par le gestionnaire d'Android (retour prédictif) ;
- **lecteur unique** (un seul flux à la fois) : TS par défaut, secours M3U8 au démarrage, 3 reconnexions si le direct se coupe, arrêt en arrière-plan, écran maintenu allumé, **calage de cadence au passage en plein écran seulement**, format d'image, infos techniques, message si le son Dolby n'est pas pris en charge ;
- **réglages** : Playlists, Langues (langues gardées, « À trier », « Masquées »), Lecteur (aperçu, calage, format du direct), « Recharger maintenant » avec un écran de chargement par étapes ;
- style **Nuit bleutée**, icônes Material « Rounded », aucun emoji ;
- cœur (multiplateforme) : noms nettoyés, synchronisation qui continue après un échec, coordinateur (ordre direct → guide → films → séries, verrou partagé avec la suppression), nettoyage des données orphelines, index de recherche par identifiant (**base en version 2**, migration `1.sqm`).

## Vérifications

- Tests JVM et Android (hôte) : cœur 223 + 119, app 110, sonde 25, tous au vert.
- **Sur le Pixel 10a (Android 17)** : cœur 4/4 (FTS, WAL, Keystore, création de clé simultanée), app 21/21 (interfaces téléphone et télé, télécommande simulée).
- L'APK optimisé (R8) tourne sur le Pixel avec la vraie playlist de l'utilisateur ; aucun plantage relevé.
- CI GitHub : Linux au vert ; le job Apple n'avait pas trouvé de machine macOS (capacité GitHub) lors du premier envoi.

## Relecture finale (Opus 5.5) : corrigé

1. **Critique** — télé : OK était intercepté par l'écran entier ; l'engrenage et « À trier » étaient inutilisables et un aperçu pouvait démarrer tout seul. OK appartient maintenant à l'élément qui a le focus.
2. Liste du direct : position perdue après un favori, le guide ou la fin d'un rechargement ; tempête d'invalidations à la bascule ; clés de lignes instables.
3. Télé : aperçu perdu au retour du plein écran, pas de focus initial, focus perdu dans la liste par-dessus l'image.
4. Suppression de la playlist active : retour forcé au premier lancement.
5. Suppression confirmée abandonnée si l'on quittait l'écran.
6. Ajout : échec du direct annoncé après films et séries ; playlist orpheline si l'on quittait l'écran.
7. Retour télé par événements clavier, inopérant avec le retour prédictif (targetSdk 36).
8. Zapping lent (index, trousseau à chaque zap, appuis perdus).
9. Lignes « en ce moment » jamais mises à jour.
10. *(regradé)* Son possible hors de l'app, et chaîne relancée toute seule au lancement suivant.

## Séance sur le Pixel (15/12) : corrigé

- Tests sur appareil : navigation lancée hors du fil principal (portées de coroutines désormais fixées sur le fil principal) ; focus vidéo trop tôt ; « haut » sur l'engrenage ; panneaux audio / options sans focus.
- Retours de l'utilisateur : textes noirs invisibles ; écran qui s'éteignait pendant la lecture ; paysage imposé ; vidéo visible une seconde au retour ; barres système claires ; titre et retour qui défilaient dans les réglages ; vrai écran de chargement pour « Recharger maintenant » ; loupe sans réponse.

## À reprendre

- **Séance Xiaomi Box** (dès qu'elle est disponible) : bascule 50 Hz, son transmis à l'ampli, désentrelacement, passage aperçu → plein écran sans réinitialiser le décodeur, synchronisation complète (durée, mémoire, taille de la base), fluidité des listes, champs de saisie à la télécommande.
- Noms de chaîne : ajuster le nettoyage sur les vrais noms du fournisseur (séparateur « - », etc.).
- Vérifier le zapping rapide sur un abonnement à une seule connexion.
- Signature : l'APK est signé avec la clé de débogage locale ; prévoir une vraie clé avant de le donner à la famille.
- Plan **1c-2** : films, séries, recherche, guide TV (le bouton « Programme TV » et la loupe y renvoient).
- Plan **1c-3** : finitions et mesures sur la box.
- Phase **1d** : décodeur Dolby (E-AC3) logiciel.

### Remarques mineures de la relecture, reportées
- M1 un téléchargement du guide par appui sur une langue ; demandes de rechargement non fusionnées.
- M2 ménage avant le premier affichage à chaque lancement ; suppression de playlist qui retire la ligne Playlist en dernier (zombie possible).
- M4 pas de reprise après une pause (perte du focus audio, casque débranché).
- M5 double appui = écran du lecteur empilé deux fois (launchSingleTop).
- M6 liste des favoris qui s'arrête si un favori a disparu du catalogue.
- M7 indicateur de rechargement trop visible sur téléphone, absent sur télé.
- M8 la liste par-dessus l'image s'ouvre en haut de la catégorie, pas sur la chaîne en cours.
- M9 zapping plein écran selon la catégorie affichée, qui peut différer de celle de la chaîne en aperçu.
- M10 compte des appuis du test LivePlayerTvScreenTest vs icône désactivée focusable.
- M11 MainDispatcherRule ne restaure pas Dispatchers.Main.
- M12 formulaire d'ajout de l'activité réutilisé (mot de passe gardé en mémoire).

## Décisions prises pendant l'exécution (journal)

Chaque décision est notée avec ce qu'elle coûte si elle se révèle fausse.

- **Avant la tâche 1** (tâches 4 → 6, SyncState.Running.liveReady) — si le coordinateur échoue avant liveReady au premier lancement, AddStatus = Rejected(raison masquée) — sinon l'utilisateur resterait bloqué sur la progression — coût si faux : message au lieu d'entrer dans une app vide.
- **Avant la tâche 1** (AppContainer.player, listé en tâche 5 mais produit en tâche 8) — T5 crée le conteneur sans lecteur, T8 l'y ajoute — ordre des tâches — coût nul.
- **Tâche 3** — verrou de création de clé au niveau de la classe (objet KEY_LOCK partagé) au lieu de @Synchronized sur l'instance — plusieurs instances d'AndroidKeystoreSecretStore peuvent coexister, un verrou d'instance ne les sérialiserait pas — coût si faux : aucun (verrou plus large).
- **Tâche 3** — Maintenance réutilise les deletePlaylistData existants (par lots) plutôt que des DELETE … NOT IN directs — même code que la suppression normale, déjà testé sous la limite de 999 variables — coût si faux : nul.
- **Tâche 4** — test ajouté refreshIfNeededReloadsOnlyStaleParts (catalogue périmé, guide frais → pas de xmltv) — vérifie que la politique est appliquée par partie, pas seulement « tout ou rien » — coût nul.
- **Tâche 4** — playlist absente ou mot de passe introuvable → Failed("Mot de passe introuvable : ressaisis-le dans les playlists.") ; aucune étape à faire → rien, état inchangé — coût si faux : message affiché pour une playlist supprimée entre-temps (rare).
- **Tâche 5** — AppContainer prend ses dépendances au constructeur (base, secrets, cacheDir, clientFor, horloge) + AppContainer.create(context) — les ViewModels doivent être testables sur JVM sans Android — coût nul.
- **Tâche 5** — AppContainer.player ajouté en tâche 8 (pré-vol). Liste des playlists exposée en StateFlow (playlistsState, null = lecture en cours) + reloadPlaylists() — Root doit réagir aux ajouts/suppressions sans requête SQL sur le fil principal — coût faible.
- **Tâche 5** — version « release » optimisée R8 (minify + shrinkResources), signée avec la clé de débogage locale, est celle à installer ; « debug » a le suffixe .debug et sert aux tests sur appareil — sinon connectedDebugAndroidTest désinstallerait l'app de l'utilisateur (perte des playlists), et Compose en mode débogage fausserait les mesures de fluidité. La commande du plan connectedDebugAndroidTest reste valable — coût si faux : un souci R8 propre à la release, visible au test Pixel.
- **Tâche 5** — la base (catalogue de dizaines de Mo, au-delà de la limite de sauvegarde Android) est aussi exclue des sauvegardes, en plus de secrets.xml — test BackupRulesTest ajouté — coût : playlists à ressaisir après restauration (le mot de passe l'aurait été de toute façon).
- **Tâche 5** — icônes via material-icons-extended 1.7.8 (figée par Google mais compatible) — R8 retire les icônes inutilisées en release — coût : APK debug plus lourd (26 Mo).
- **Tâche 6** — une playlist ajoutée devient active (même si ce n'est pas la première), mais seulement une fois son direct chargé ; si le direct échoue, elle est supprimée et la raison affichée — l'utilisateur qui ajoute une playlist veut s'en servir, et une playlist sans chaînes ne doit pas rester — coût : il doit re-choisir l'ancienne s'il voulait juste l'enregistrer.
- **Tâche 6** — « prêt » = le direct de CETTE playlist est en base (vérifié à chaque changement d'état du coordinateur), pas seulement liveReady — un rechargement d'une autre playlist en cours aurait déclenché l'ouverture à tort — coût nul.
- **Tâche 6** — PlaylistsViewModelTest attend l'affichage des playlists avant requestDelete (on ne supprime qu'une playlist affichée) ; tests ajoutés : incompleteFormIsRejectedWithoutNetwork, liveFailureRemovesPlaylistAndShowsReason, confirmedDeleteRemovesPlaylist, PlaylistFormTest (adresse non recopiée, nom gardé, serveur simple) — coût nul.
- **Tâche 6** — formulaire en composants Material 3 aussi sur télé (Compose for TV n'a pas de champ de saisie) ; textes de l'interface en français directement dans le code (app en français seulement pour l'instant) — coût : traduction plus tard.
- **Tâche 6** — tests Pixel des tâches 6 à 9 regroupés en une séance après la tâche 9 (Pixel non branché ; une seule séance avec la vraie playlist couvre ajout, aperçu/plein écran et direct) — coût : retours plus tardifs.
- **Tâche 7** — LiveCategory.ToSort porte le nombre (data class ToSort(count)) au lieu d'un data object — libellé « À trier (n) » — coût nul.
- **Tâche 7** — LiveViewModel expose aussi toSortCategories (spec : « À trier » affiche les catégories non reconnues ; OK sur l'une d'elles ouvre ses chaînes via select(Normal(view))) — coût nul.
- **Tâche 7** — la génération figée ne survit pas au nettoyage qui suit la bascule (CatalogSync supprime l'ancienne génération) ; ChannelPagingSource renvoie donc LoadResult.Invalid dès que la génération courante a changé, et Paging recharge autour de la position visible — pas de doublon ni de trou, au prix d'un rechargement de la liste — coût : un petit saut visuel en fin de rechargement du direct.
- **Tâche 7** — pas d'index sur item_id pour itemsByIds (favoris : quelques dizaines d'ids, recherche dans l'index existant playlist/sorte/génération) — à revoir en 1c-2 pour les reprises sur 200 000 films — coût : favoris un peu plus lents sur la box.
- **Tâche 8** — PlayerController dépend d'une interface PlaybackEngine (ExoPlayerEngine en production, moteur simulé en test) au lieu d'une usine de Player Media3 — l'interface Player de Media3 est trop large pour être simulée proprement sur la JVM — coût nul.
- **Tâche 8** — en arrière-plan le flux est fermé (stop) et rouvert au retour, plutôt que mis en pause — point de vigilance 5 (« flux libéré ») et abonnements à une connexion — coût : reprise du direct en ~2 s au retour.
- **Tâche 8** — le secours M3U8 ne s'applique qu'au démarrage d'une chaîne (aucune image encore affichée) ; après une première image, une erreur est une coupure (3 reconnexions espacées de 2 s, compteur remis à zéro dès que les images reviennent). La fin de flux (STATE_ENDED) d'un direct est traitée comme une coupure. Si le format réglé est M3U8, le secours essaie TS — coût nul.
- **Tâche 8** — PlayerSettings expose un StateFlow<PlayerPrefs> + update() (lecture initiale en arrière-plan, écritures sérialisées) au lieu de var — pas de SQLite sur le fil principal — test PlayerSettingsTest ajouté — coût nul.
- **Tâche 8** — pas de PlayerControllerDeviceTest automatisé (il faudrait un vrai flux) : vérifié à la séance Pixel (aperçu → plein écran sans coupure, arrière-plan) — coût : pas de garde automatique sur ExoPlayerEngine.
- **Tâche 8** — AppContainer reçoit engineFactory (ExoPlayerEngine via create(context)) ; lecteur créé à la première lecture, sur le fil principal — coût nul.
- **Tâche 9** — Zapper.next/previous renvoient Long? (null si la liste est vide) — une catégorie vide ne doit pas planter — test emptyListHasNoNeighbour — coût nul.
- **Tâche 9** — LiveViewModel gagne zap(fromItemId, forward), nowPlaying(row) (URL construite avec le format réglé, TS par défaut) et decide(categoryId, visible) (« À trier » : Montrer / Cacher) — le lecteur et l'entrée « À trier » en ont besoin — tests zapGoesToNeighbourInSelectedCategory, playbackUsesTsByDefaultWithCleanTitle, decidingAToSortCategoryShowsIt — coût nul.
- **Tâche 9** — une décision Montrer sur une catégorie « À trier » ne relance pas le guide (téléchargement XMLTV de 100 Mo et plus) : ses programmes arrivent au rechargement quotidien du guide — coût : pas de ligne « en ce moment » pour cette catégorie jusque-là.
- **Tâche 9** — pistes audio et sous-titres choisissables dès le lecteur téléphone (TrackKind, TrackOption, selectTrack dans PlaybackEngine / PlayerController), format d'image persistant (PlayerPrefs.aspect, VideoFrame + test), OptionsPanel partagé téléphone/télé — les icônes audio, sous-titres et options du lecteur téléphone sont dans la spec — coût nul.
- **Tâche 9** — plein écran téléphone en paysage avec barres système masquées, rétablis à la sortie ; appui long sur une ligne = favori ; quitter le lecteur ferme le flux (pas d'aperçu sur téléphone) — coût nul.
- **Tâche 9** — tests ajoutés InitialsTest (tuile d'initiales), PlayerControllerTest.trackChoiceGoesToEngine ; LivePhoneScreenTest (appareil) compilé, NON exécuté (Pixel non branché).
- **Tâche 10** — TvAction.OpenFullscreen porte l'id de la chaîne (data class) et la transition a un drapeau handled (touche laissée à Compose : déplacement dans une liste, bouton de la fiche, sortie de l'app) — aperçu désactivé = ouvrir directement cette chaîne ; retour depuis les catégories = quitter l'app — tests ajoutés (OK sur la chaîne déjà en aperçu, gauche/droite entre colonnes, retour depuis les catégories) — coût nul.
- **Tâche 10** — retour depuis la liste des chaînes = colonne des catégories (puis retour = quitter) ; droite depuis la liste = fiche (vidéo si aperçu, sinon boutons) ; la colonne qui a vraiment le focus met à jour l'état (robuste aux déplacements géométriques de Compose) — coût nul.
- **Tâche 10** — une catégorie est affichée dès qu'elle reçoit le focus (pas besoin d'OK) — comportement habituel des box ; la dernière catégorie est donc enregistrée à chaque déplacement (écriture minuscule) — coût nul.
- **Tâche 10** — LiveViewModel.nowNext(row) ajouté (fiche : en cours + suivant) — test sheetShowsNowAndNext — coût nul.
- **Tâche 10** — quitter l'écran du direct vers les réglages arrête l'aperçu (spec : « jusqu'à la sortie de l'écran ») ; le plein écran télé minimal est posé ici et complété en tâche 11 — coût nul.
- **Tâche 11** — retour depuis le bandeau ferme le bandeau (pas de sortie) ; Menu bascule la rangée d'icônes ; depuis les options (ou audio / sous-titres), retour revient à la rangée d'icônes ; dans la liste par-dessus l'image, gauche / droite changent de catégorie (« À trier » exclue) ; transition avec drapeau handled comme en tâche 10 — tests zappingAgainFromBanner, menuOpensActions, keysInsideOverlaysAreLeftToThem ajoutés — coût nul.
- **Tâche 11** — audio et sous-titres s'ouvrent dans le même panneau latéral que les options (LiveOverlay.OPTIONS + contenu choisi) plutôt que dans de nouveaux états de surimpression — coût nul.
- **Tâche 11** — correctif de test hors tâche — PlaylistsViewModelTest.selectSwitchesActivePlaylist utilisait single{} dans un prédicat de first{}, qui lève une exception sur la liste encore vide (échec intermittent) ; remplacé par singleOrNull — vérifié par trois relances — coût nul.
- **Tâche 12** — LanguagesViewModel.toSort / hidden sont des listes de CategoryEntry(kind, view) (« toutes sortes confondues, avec la sorte » du plan) ; AppContainer.catalogVersion + notifyCatalogChanged() : une décision prise dans les réglages (ou via « À trier ») est relue par la liste du direct — test liveListFollowsDecisionsMadeInSettings ajouté, ainsi que resetReturnsToAutomaticRule — coût nul.
- **Tâche 12** — « Modifier » une playlist (spec, Réglages > Playlists) = ressaisir son mot de passe (perdu après restauration ou changé chez le fournisseur ; les messages d'erreur y renvoient) ; renommer reporté (pas de requête de renommage dans le cœur) — test updatePasswordReplacesSecret — coût : pas de renommage en 1c-1.
- **Tâche 12** — correctif de test — MainDispatcherRule remplace Dispatchers.Main par Dispatchers.Unconfined et ne le retire plus : les ViewModels ne sont pas détruits, et une lecture en base terminée après la fin d'un test reprenait sur un Dispatchers.Main absent (échec signalé au hasard) ; un UnconfinedTestDispatcher laissé en place bloquait la suite (runTest adopte son horloge). Vérifié : trois relances complètes, 92 tests — coût nul.
- **Tâche 12** — l'engrenage ouvre Réglages (Playlists, Langues, Lecteur, Recharger maintenant) sur téléphone et télé, via des routes communes — coût nul.
- **Relecture finale** — noms « FR - TF1 » (tiret) non nettoyés — la spec demande d'ajuster la règle sur de vrais noms : on attend ceux du Pixel — coût : noms bruts pour ces fournisseurs.
- **Relecture finale** — mesures box (désentrelacement, passthrough, HDR, décodeur réutilisé) — séance box — coût : inconnues jusque-là.
- **Relecture finale** — zapping sur un abonnement à une connexion (ExoPlayer ferme l'ancienne connexion de façon asynchrone) — à vérifier sur le vrai compte au Pixel — coût : éventuel refus du fournisseur au zapping rapide.
- **Relecture finale** — demandes de fréquence « sans coupure » d'ExoPlayer pendant l'aperçu (API 30+) gardées : seulement des bascules sans écran noir — coût : faible, à vérifier sur la box.
- **Relecture finale** — rognage de la SurfaceView en mode « Remplir » dans l'aperçu — une SurfaceView n'est pas rognée par Compose et déborderait sur les colonnes : l'aperçu est désormais toujours en « Ajusté » (dans la passe de corrections) — coût nul.
- **Relecture finale** — champs de saisie Material 3 à la télécommande — séance box/télé — coût : à confirmer.
- **Relecture finale** — calage désactivé sur téléphone = mode de départ (inchangé en pratique) — reste — coût nul.
- **Relecture finale** — la fiche montre les infos de la chaîne surlignée sous la vidéo de la chaîne en aperçu — conforme à la spec (« la fiche affiche le programme de la chaîne sélectionnée ») — reste — coût : léger décalage visuel.
- **Relecture finale** — adresse de playlist complète tapée à la main (relue à chaque frappe) — on colle en pratique — reste — coût : saisie manuelle pénible.
- **Relecture finale** — journaux internes de Media3 et URL — contrôle du logcat à la séance Pixel — coût : à confirmer.
- **Relecture finale** — R8 à l'exécution — vérifié par l'APK release que l'utilisateur essaie — coût : à confirmer.
- **Relecture finale** — aperçu toujours en « Ajusté » (cf. rognage SurfaceView) — appliqué dans ChannelSheet — coût nul.
- **Séance Pixel** — portées de coroutines de l'interface fixées sur Dispatchers.Main.immediate (Root, LiveTvScreen, lecteurs) — dans l'environnement de test Compose, une tâche reprenait après une lecture en base sur un fil d'arrière-plan et naviguait hors du fil principal (plantage « setCurrentState must be called on the main thread » puis à la destruction) ; en production le fil principal était implicite, il est désormais garanti — coût nul.
- **Séance Pixel** — hôte des tests sur appareil = TestHostActivity (version debug seulement), configurée comme MainActivity — coût nul.
- **Séance Pixel** — tests télé en mode de saisie « clavier » (TvInputMode), comme une box sans écran tactile : les composants Material 3 n'y prennent le focus qu'en mode non tactile — coût : sur un appareil tactile en interface télé (cas de test seulement), ces panneaux seraient moins navigables.
- **Séance Pixel** — « Recharger maintenant » et « tirer pour recharger » affichent un écran de chargement qui remplace l'app jusqu'à la fin, avec l'avancement par étape et un bouton « Continuer en arrière-plan » (et retour = continuer en arrière-plan) ; le rechargement automatique au lancement reste en arrière-plan (spec : ouvrir vite) — demande de l'utilisateur ; ReloadNowTest (3 tests JVM) RED→GREEN, SettingsScreensTest.reloadNowShowsALoadingScreen RED (ancienne interface) → GREEN — coût : si l'utilisateur voulait aussi bloquer au lancement, à revoir.
- **Séance Pixel** — la loupe affiche « La recherche arrive avec les films et les séries, à la prochaine étape. » tant que la recherche (plan 1c-2) n'existe pas — SettingsScreensTest.searchIconExplainsWhenSearchArrives RED → GREEN — coût nul.
- **Fusion** — après un changement de catégorie ou une invalidation, Paging rejoue d'abord l'ancienne liste : les tests du direct attendent la liste à jour (test instable relevé une fois sur 477 ; défaut du test, l'écran écoute en continu) — coût nul.
