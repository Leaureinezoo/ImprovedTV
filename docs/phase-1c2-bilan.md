# Phase 1c-2 — Bilan et points à reprendre

*16 décembre 2026, branche `phase-1c2` fusionnée dans `main` (be0986b), version de l'app 0.3.1*

La phase couvre le plan 1c-2 (films, séries, recherche, programme TV) puis les révisions demandées pendant les séances
sur le Pixel du 15/12, dont un second plan : écran Playlists, chargements bloquants, code de protection et refonte des
langues (`docs/superpowers/plans/2026-12-15-playlists-code-langues.md`).

## Livré

**Films et séries**
- Onglets Direct, Films et Séries (téléphone et télé) ; catégories « Favoris », « Reprendre », « Ajoutés récemment », puis celles du fournisseur ; grilles d'affiches.
- **Fiche** d'un film ou d'une série (mise en page B validée sur maquette) : affiche, année, durée, genre, note, résumé dépliable, acteurs et réalisation, étoile des favoris ; « Lecture », ou « Reprendre à … » et « Depuis le début ».
- Séries : saisons en pastilles, épisodes avec image, durée et coche « vu » ; « Reprendre S1 E3 » ou « Épisode suivant S1 E4 ».
- Lecteur de films : pause, ±10 s (plus vite en maintenant la touche sur télé), barre de progression, reprise enregistrée toutes les 10 s, à la pause et en quittant ; une coupure rouvre au même endroit ; **épisode suivant** avec un compte à rebours de 10 s annulable.
- **Sous-titres** dessinés par-dessus la vidéo (texte et images DVB/PGS), avec taille, couleur des lettres et fond réglables.

**Recherche et programme TV**
- Loupe : chaînes, films et séries regroupés, sans accents ni majuscules ; ouvrir une chaîne ramène au direct.
- Programme d'une chaîne : de 2 h avant à 24 h après, découpé par jour (Hier, Aujourd'hui, Demain…) ; guide court du fournisseur si le guide complet n'a rien.
- Guide : fin déduite du programme suivant, doublons écartés, titres dans les langues gardées.

**Playlists et chargements** (révision du 15/12)
- **Écran Playlists** central : premier lancement, retour après un échec de chargement, code annulé ; état de chaque playlist (« Active · chargée il y a 2 h », « Chargement incomplet : films ») et « Réessayer ».
- **Tout chargement manuel bloque l'app** (ajout d'une playlist, « Recharger maintenant », ouverture d'une playlist incomplète, guide après un changement de langues) : étapes Direct, Guide TV, Films, Séries cochées une à une ; en échec, seulement « Réessayer » (les étapes en échec) et « Playlists ». Seul le rechargement automatique reste en arrière-plan.
- Une playlist ne devient active **qu'une fois entièrement chargée**. Un fournisseur sans guide, ou au guide vide, donne « Guide TV (indisponible) » sans bloquer.
- **Modifier une playlist** : nom, adresse, identifiant, mot de passe (compte vérifié avant d'enregistrer ; adresse ou identifiant changés → rechargement complet).
- **Protection par un code** (4 chiffres, empreinte PBKDF2, 5 essais puis 30 s d'attente même après redémarrage) :
  - *Protégée* : code pour modifier ; seul le nom est visible ;
  - *Contrôle parental* : code à chaque accès, redemandé après plus d'1 minute en arrière-plan ou après avoir quitté l'app ; écran masqué dans les apps récentes ; aucune chaîne ne joue derrière l'écran du code ;
  - supprimer une playlist ne demande jamais le code.

**Langues** (révision du 15/12, maquette validée)
- Plus d'« À trier ». Les langues sélectionnées décident ; un réglage global « Catégories sans langue » (cachées par défaut) ; les codes de pays (AFG, IR, BE, CH, CAN…) sont reconnus et cachés s'ils ne sont pas gardés ; les États-Unis sont une langue à part de l'anglais.
- Écran Langues : langues sélectionnées (Tout cocher / Tout décocher), quatre listes — montrées / cachées, automatiquement / manuellement — avec recherche et onglets Direct, Films, Séries ; « Réinitialiser… » (choix manuels, ou langues par défaut) avec confirmation.
- Même visibilité partout : listes, recherche, « Ajoutés récemment » et guide.

**Apparence et divers**
- Thème clair et sombre, qui suit le système et se règle dans Réglages > Apparence (télé comprise) ; bords de l'écran « façon Trade Republic ».
- Version de l'app dans Réglages ; **clé de signature définitive** (`~/.improvedtv`, hors du dépôt ; mises à jour sans désinstaller).
- Retirés à la demande : tirer pour recharger, zapping par glissement vertical.
- Base de données en **version 4** (migrations `2.sqm` dates d'ajout et reprises, `3.sqm` protection).

## Vérifications

- Tests JVM et Android (hôte) : cœur 273 + 134, sonde 25, app 204, tous au vert.
- **Sur le Pixel 10a** : cœur 4/4, app 63/63 (téléphone et télé, télécommande simulée sans touches chiffres).
- Version optimisée 0.3.1 signée avec la clé définitive, installée par-dessus les versions précédentes (migrations 2 → 3 → 4, données gardées), lancée sans plantage.
- CI GitHub : Linux, iOS et tvOS au vert sur la 0.3.0.
- **Pas encore fait** : la séance d'essai à la main de la 0.3.1 (Playlists, code, modification, Langues) ; aucun essai sur la box Xiaomi.

## Relectures finales (Opus) : corrigé

**Plan 1c-2**
1. *Critique* — plantage du programme TV quand le guide contenait deux fois le même horaire.
2. Coupure d'un film prise pour sa fin (la reprise était perdue).
3. Film en pause relancé au retour dans l'app ; compte à rebours de l'épisode suivant qui tournait en arrière-plan.
4. Télé : retour depuis Films ou Séries qui quittait l'app ; retour d'une chaîne trouvée par la recherche qui revenait sur la recherche avec le son.
5. Série retirée de « Reprendre » après un épisode fini.
6. *(regradés)* relectures de la base toutes les 10 s pendant la lecture ; ~20 réouvertures par seconde en maintenant une flèche ; titre brut « FR| Lupin 4K » dans le lecteur.

**Plan Playlists, code et langues**
1. *Critique* — au retour dans l'app, le son de la chaîne passait derrière l'écran du code parental.
2. *Critique* — ajout depuis l'écran Playlists : après un échec, « Playlists » ouvrait l'accueil à moitié chargé ; un deuxième ajout se refermait tout seul (et le formulaire gardait le mot de passe).
3. Fichier de guide vide traité comme une erreur (la playlist ne s'ouvrait jamais).
4. Direct en échec au premier chargement : guide enregistré vide et « frais » pour 24 h.
5. Playlist incomplète rendue active avant la fin de son chargement ; flèche de retour vers une app à moitié vide ; suppression qui activait une playlist incomplète.
6. Retour système sur l'écran Playlists qui quittait l'app.
7. Télé : Modifier, Supprimer et Réessayer inaccessibles au pavé directionnel.
8. Code accepté sans vérification si son empreinte devenait illisible.
9. *(regradés)* pavé du code inutilisable sans touches chiffres (box, Fire TV) ; horloge qui recule (attente de plusieurs heures) ; guide vide pour les chaînes montrées qui bloquait la playlist ; sortie par retour puis relance immédiate sans code (Android 8 à 11, celui de la box).
10. En passant : « Réessayer » pouvait être refusé à l'instant précis où l'échec s'affichait.

## Séances sur le Pixel (15/12) : corrigé

- Rechargement en remontant la liste ; zapping par glissement ; bords de l'écran ; thème clair et sombre ; version dans Réglages ; fiche avant la lecture ; séries « IR » dans « Ajoutés récemment ».
- Sous-titres jamais dessinés ; réglages des sous-titres ; « FR et US » seulement ; pays inconnus « à trier » ; écran Langues figé pendant un rechargement.
- Chargements manuels bloquants, écran Playlists, code de protection, refonte des langues, modification complète d'une playlist.

## À reprendre

- **Séance d'essai de la 0.3.1** sur le Pixel, avec la vraie playlist.
- **Mises à jour depuis l'app** : « Rechercher une mise à jour » dans Réglages, versions publiées sur GitHub.
- **Chargement plus rapide** : mesurer chaque étape, puis films et séries en parallèle du direct et du guide (mémoire de la box à surveiller).
- **Séance Xiaomi Box** (phase 1c-3) : bascule 50 Hz, son vers l'ampli, désentrelacement, catalogue complet sur 2 Go (mémoire de la déduplication du guide, lecture « en ce moment » en transaction), télécommande sur les nouveaux écrans (code, Playlists, Langues, champ de recherche et clavier de la box), fluidité des grilles d'affiches.
- Fire TV d'un ami : possible sur un modèle Fire OS, à essayer.
- Phase **1d** : décodeur Dolby (E-AC3) logiciel ; phase 3 : fiches TMDB.
- Version Apple : reportée (Mac, ou build sur GitHub + atvloadly pour l'Apple TV ; TestFlight demande le compte à 99 € par an).

### Remarques mineures reportées

*Plan 1c-2*
- M2 écritures de progression pouvant se croiser (valeurs quasi identiques).
- M3 lecteur ExoPlayer créé au lancement et non à la première lecture.
- M4 OK ne met pas en pause pendant la mise en mémoire tampon.
- M6 télé : focus après OK sur une catégorie, focus initial des saisons, course de focus en fin d'épisode ; dialogue « Reprendre à … » d'un épisode sans focus initial.
- M8 après une mise à jour depuis 0.1.4, ordre de « Ajoutés récemment » et ancien guide gardés jusqu'au prochain rechargement.
- M9 mémoire de la déduplication du guide (~15–35 Mo de plus) ; M10 « en ce moment » en transaction sur la connexion d'écriture — à mesurer sur la box.
- M12 touches multimédia de la télécommande ignorées.
- M13 aucun message si l'épisode suivant ne peut pas démarrer.

*Plan Playlists, code et langues*
- M2 le rechargement du guide en quittant Langues peut être manqué (retour très rapide, écran détruit) — prévoir un drapeau persistant.
- M3 un rechargement automatique pendant l'écran Langues peut déclencher un rechargement du guide inutile.
- M4 état de synchronisation non lié à la playlist (bandeaux).
- M6 motifs d'erreur réseau qui peuvent montrer l'hôte du serveur.
- M7 une image de l'accueil avant le chargement bloquant au lancement.
- M9 quelques lectures de base sur le fil principal.
- M10 la liste des langues se réordonne en cochant.
- M11 ménage (fonctions inutilisées, commentaires périmés).
- M12 code demandé une troisième fois juste après avoir réglé le contrôle parental ; « Aucune playlist » affiché un instant.

## Décisions prises pendant l'exécution (journal)

Chaque décision est notée avec ce qu'elle coûte si elle se révèle fausse.

**Plan 1c-2**
- « Ajoutés récemment » trié par date d'ajout seule (index, sans tri de 200 000 lignes) ; doublons écartés par la pagination — coût : égalités dans un ordre arbitraire.
- Fin du guide et langue des titres testées dans la synchronisation ; lecture de « en ce moment » en une transaction, sans test dédié — coût : régression possible non détectée.
- Le lecteur annonce arrêt, arrière-plan et fin à l'enregistreur de progression — coût nul.
- Film en échec avant la première image : erreur affichée sans nouvel essai ; après : 3 réouvertures à la dernière position — coût : un démarrage raté n'est pas retenté.
- « Ajoutés récemment » toujours présent ; catégorie par défaut « Reprendre » s'il existe ; reprise à ≥ 95 % ignorée — coût nul.
- Séries : informations en cache 30 min (20 séries) ; un seul écran pour téléphone et télé ; épisode à reprendre = l'entamé le plus récent — coût : pas d'écran télé dédié.
- L'épisode suivant n'enchaîne que si la série est ouverte — coût : pas d'enchaînement depuis « Reprendre » sans passer par la série.
- Lecteur de films télé : un état « barre seule » au démarrage (gauche/droite avancent au lieu de déplacer le focus) — coût nul.
- Télé : onglets ouverts par OK (traverser la barre ne coupe pas l'aperçu) ; une catégorie s'affiche dès qu'elle a le focus — coût : un appui de plus ; chargements en parcourant.
- Recherche : une seule fenêtre (téléphone et télé), clavier système de la box ; ouvrir la recherche arrête l'aperçu — coût : pas d'écran télé dédié.
- Programme TV : la lecture continue derrière ; rangée de boutons défilante (écrans étroits) ; libellé « Hier » ; guide court limité à 10 programmes — coût : le son continue sur le programme.
- Une série entièrement vue reste dans « Reprendre » sans bouton — coût : elle encombre la ligne.
- Signature définitive lue hors du dépôt ; sans elle, clé de débogage (CI) — coût : une désinstallation unique (faite).
- Thème : choix gardé dans les préférences Android (pas de flash sombre au lancement) ; « Système » par défaut, télé comprise — coût : deux lieux de stockage des réglages.
- Favoris des films et séries avec une catégorie « Favoris » — coût : une catégorie de plus.
- Sous-titres : tailles 4 / 5,33 / 7 % de la hauteur ; couleurs Blanc, Jaune, Vert, Cyan ; fonds Noir transparent, Noir, Gris, Aucun (contour) ; sous-titres en image non recolorés — coût : d'autres choix demanderont un ajout.
- Langues gardées par défaut : français, anglais, États-Unis — coût : décocher « Anglais » pour FR + US seulement.
- Tests sur appareil de la fiche écrits après les écrans (non vus en échec) — écart assumé.

**Plan Playlists, code et langues**
- Les fournisseurs sans guide ou sans chaîne avec identifiant de guide donnent un guide vide « indisponible » ; 404/410 de `xmltv.php` = indisponible — coût nul.
- Chargement manuel : progression par étape (les étapes réussies restent cochées) ; les états d'un rechargement automatique concurrent sont ignorés — coût : un rechargement automatique en cours retarde silencieusement l'écran manuel.
- « Réessayer » ne charge que les parties manquantes ; ouvrir une playlist complète recharge seulement le périmé (moins de 12 h → rien) — coût nul.
- La première playlist enregistrée est active d'office même incomplète ; l'écran Playlists ne propose pas d'y revenir et le lancement suivant refait un chargement bloquant — coût faible.
- Code : 5e essai faux = attente directe ; vérification hors du fil principal ; changer de niveau garde le même code, passer d'« Aucune » à un niveau demande un nouveau code saisi deux fois — coût nul.
- Contrôle parental : l'heure du dernier chargement reste visible dans Playlists ; l'écran de chargement au lancement montre le nom avant le code — coût : ces deux informations visibles sans code.
- Écran Langues : sous-écrans partageant un même modèle ; libellés des pays en français (« pays:af » = Afrique) ; ordre alphabétique français ; statut des playlists daté par le direct — coût nul.
- Modification : compte vérifié avant d'enregistrer ; adresse ou identifiant changés → rechargement complet ; nom vide refusé — coût faible.
- Plusieurs tests sur appareil écrits avec leurs écrans (ManualLoadScreenTest, PlaylistsScreenTest, editDialogRenamesThePlaylist) : non vus en échec — écart assumé. Les tests des corrections de la relecture ont tous été vus en échec sur l'ancien code.
- Écartés par la relecture, inchangés : solidité 5 essais / 30 s (fixée par la conception), PBKDF2 sur la box (à mesurer), 401/403 de `xmltv.php`, course des cases cochées vite, clavier télé du champ de recherche.
