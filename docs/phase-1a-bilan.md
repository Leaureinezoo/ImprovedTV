# Phase 1a — Bilan et points à reprendre

*13 décembre 2026, branche `phase-1a`*

## Livré

Socle de données du cœur `core/`, sans interface :
- normalisation des textes ;
- détection de la langue des catégories et filtre (montrées, cachées, « à trier ») ;
- listes Xtream en flux et séries ;
- catalogue SQLite par générations (un rechargement ne fait rien perdre) ;
- synchronisation et recherche plein texte (FTS4) avec debounce ;
- rechargement automatique après 12 h ;
- favoris et reprises de lecture ;
- mots de passe dans le trousseau du système (Android Keystore, Keychain Apple).

## Vérifications

- Tests : 124 JVM, 68 Android (hôte), 25 sonde.
- Sur appareil (Pixel 10a, Android 17) : recherche FTS, mode WAL avec lecture non bloquée pendant une écriture, Keystore.
- CI GitHub verte : Linux, simulateurs iOS et tvOS (recherche FTS avec le SQLite d'Apple, code Keychain exécuté).
- Synchronisation de 202 238 films : environ 7 s, sous un tas de test de 320 Mo.

## Relecture finale (Opus 5.5) : corrigé

1. Un échec du nettoyage après la bascule effaçait le catalogue validé.
2. Deux rechargements simultanés dupliquaient ou tronquaient le catalogue (un seul rechargement à la fois désormais).
3. Une liste vide du fournisseur remplaçait le catalogue (refusée si le catalogue précédent avait du contenu).
4. La base Android n'était pas en mode WAL, et les grosses suppressions se faisaient en une seule transaction (désormais par lots de 500).
5. Le code Apple n'était jamais exécuté, et un échec Keychain était silencieux.
6. *(promu)* Une erreur de recherche pouvait planter l'app ; un texte très long dépassait les limites de FTS.

## À reprendre en phase 1c (app Android)

**À surveiller en priorité :** des noms en majuscules sans préfixe de langue (« AL PACINO », « DE NIRO ») sont détectés comme albanais, allemand…, donc **cachés**. Il faut valider les règles sur les vrais noms de catégories du fournisseur, et offrir une liste des catégories masquées consultable.

### Recherche et filtre
- Dédoublonner la recherche quand un même flux est dans deux catégories montrées.
- Mesurer la recherche sur la Xiaomi Box ; si besoin, `languageid` et `prefix` pour FTS4.
- Ignorer les accents en forme décomposée (marques combinantes).
- Écran de réglages : refuser les alias de plusieurs mots ou déjà utilisés par une autre langue.
- Reclasser toutes les playlists quand les règles changent.

### Synchronisation et catalogue
- Afficher une progression pendant la synchronisation.
- Ne pas perdre les rapports des sortes réussies quand une sorte échoue.
- Figer la génération pendant un défilement paginé.
- La suppression d'une playlist doit attendre la fin d'un rechargement en cours.
- Nettoyer au démarrage les lignes orphelines d'une suppression interrompue.
- Mesurer la mémoire et la durée d'une synchronisation complète des films sur la Xiaomi Box.
- Passer les appels SQLite bloquants sur `Dispatchers.IO`.

### Données utilisateur et sécurité
- Ajouter une sorte `EPISODE` (avec la série parente) dans les reprises de lecture.
- Ajouter une requête pour afficher favoris et reprises.
- Exclure les préférences « secrets » de la sauvegarde Android (manifeste).
- Keystore : synchroniser la création de clé lors du premier usage.
- Annuler l'ajout d'une playlist si l'enregistrement du mot de passe échoue.
- Laisser remonter les `Error` (mémoire) dans `XtreamClient.download`.

## Décisions prises pendant l'exécution (journal)

*Chaque ligne : la décision, sa raison et ce qu'elle coûterait si elle était fausse.*

- **Task 2** — un alias court (≤ 3 lettres) n'est reconnu que s'il est écrit en MAJUSCULES dans le nom (test en plus `shortCodeMustBeUppercase`, « De Funès » ≠ allemand) — évite les faux positifs sur des mots français/anglais — coût si faux : un « fr » en minuscules part dans « à trier » au lieu de « montré ».
- **Task 2** — alias « no » (Norvège) retiré de DEFAULT (« NO TIME TO DIE ») ; restent nor/norway/norge — coût : une catégorie « NO | … » part dans « à trier ».
- **Task 3** — test en plus dans seriesListTolerant (tmdb « 1399 » lu) et vérification de l'ordre saison/numéro ; saisons déduites des épisodes (le tableau « seasons » du serveur est souvent vide) — coût : nul.
- **Task 4** — FTS4 accepté par le dialecte SQLDelight par défaut (pas de changement de dialecte). Index supplémentaires Category_byId et CatalogItem_byGeneration (jointures de recherche et purge). Table Setting(key, value) ajoutée à Language.sq (marqueur « règles initialisées ») — coût : nul.
- **Task 4** — la requête `search` filtre la visibilité en SQL (décision = 1, ou pas de décision et langue dans :keptLanguages) au lieu d'une liste d'identifiants de catégories — évite la limite de 999 variables SQL d'Android 8 — coût : la règle de visibilité existe en double (SQL + CategoryVisibility), couverte par les tests de la tâche 7.
- **Task 4** — schéma laissé en version 1 sans migration — aucune base n'a encore été déployée (la sonde n'en utilise pas) — coût si faux : nul.
- **Task 5** — colonnes FTS4 typées (name_norm TEXT, item_rowid INTEGER) pour que SQLDelight génère un Long — SQLite ignore ces types dans FTS — coût : nul.
- **Task 5** — tests en plus `categoriesInPositionOrderWithLanguage` et `updateCategoryLanguagesRewritesCurrentGeneration` (fonction utilisée par la tâche 6) ; helper de test TestDatabase partagé — coût : nul.
- **Task 6** — tests en plus `keptLanguagesPersisted` et `newLanguageCanBeCreatedByAlias` ; `defaultsSeededOnce` vérifie aussi qu'un alias retiré n'est pas ré-injecté (marqueur Setting « language.seeded ») — coût : nul.
- **Task 7** — CatalogSearch(db, settings: LanguageSettings) au lieu de (db, filter: CategoryFilter) — la recherche a besoin des langues gardées pour filtrer en SQL (voir Task 4) — coût : nul.
- **Task 7** — tests en plus `secondRefreshReplacesContent`, `userDecisionShowsCategoryInSearch`, `kindReported` — coût : nul.
- **Task 8** — SearchController reçoit un `searchDispatcher` (défaut Dispatchers.Default) pour que les tests pilotent le temps virtuel ; test en plus `missingTimestampNeedsRefresh` — coût : nul.
- **Task 9** — tests en plus `refavoritingKeepsOriginalDate` et `continueWatchingMostRecentFirst` ; tri secondaire par rowid pour départager deux enregistrements de la même seconde — coût : nul.
- **Task 10** — test en plus `updatePassword` ; `passwordNeverInDatabase` vérifie la table Playlist et l'absence de toute colonne « password » dans le schéma (sqlite_master) au lieu d'un vidage générique — coût : nul.
- **Task 10** — un secret Keystore indéchiffrable (clé perdue après restauration) renvoie null → identifiants à ressaisir, plutôt qu'un plantage — coût : nul.
- **Final** — promu de Minor à Important — SearchController sans gestion d'erreur (une exception SQLite ferait planter l'app dans viewModelScope) et nombre de mots FTS non borné — effet pour l'utilisateur : plantage.
- **Final** — verrou unique pour toutes les playlists (pas un par playlist) — synchroniser deux playlists en parallèle n'apporte rien et double la charge — coût si faux : une 2e playlist attend la fin de la 1re.
- **Final** — une sorte réellement vidée par le fournisseur (ex. plus aucune série) reste affichée avec l'ancien contenu et le rechargement échoue avec un message clair — coût si faux : contenu périmé jusqu'à ce que l'utilisateur supprime/recrée la playlist (à revoir en 1c si ça arrive).
- **Final** — suppression d'une playlist pendant un rechargement (lignes orphelines) non couverte ici — PlaylistService.delete devra prendre le même verrou ; à faire en 1c quand l'écran existe — coût si faux : lignes orphelines invisibles jusqu'au prochain nettoyage.
- **Final** — CatalogItem.id INTEGER PRIMARY KEY ajouté (et index CatalogItem_byGeneration retiré) — nécessaire au correctif I4 (SQLDelight ne type pas « rowid ») ; règle au passage deux mineurs de la revue (lien rowid fragile, index redondant) — coût : nul, schéma jamais déployé.
- **Final** — deletePlaylistData efface d'abord l'état (plus rien de visible) puis le reste par lots ; une app tuée en cours laisse des lignes orphelines invisibles d'une playlist supprimée — à nettoyer au démarrage en 1c — coût : un peu d'espace disque.
- **Final** — catégorie nulle ou inconnue → éléments invisibles en navigation et recherche — cohérent avec une navigation par catégories ; à revoir si un fournisseur en a beaucoup — coût : contenu orphelin introuvable.
- **Final** — exclusion des préférences « secrets » de la sauvegarde Android → manifeste de l'app (1c) — coût si oublié : secret restauré indéchiffrable (renvoie null, identifiants à ressaisir).
- **Final** — DriverFactory JVM recrée le schéma sur une URL fichier — code de test de la phase 0, inchangé — coût : nul tant que la JVM ne sert qu'aux tests.
- **Final** — download() rattrape Throwable (y compris OutOfMemoryError) — code phase 0 ; à affiner en 1c (laisser remonter les Error) — coût : une OOM deviendrait une XtreamException.
- **Final** — qualité du masquage d'identifiants encodés par Redactor — code phase 0 testé, inchangé — coût : nul.
- **Final** — classement des résultats (nom le plus court puis alphabétique) — suffisant pour la v1 — coût : pertinence perfectible.
- **Final** — pagination OFFSET vs keyset → décision de 1c — coût : lenteur possible en bas de très longues listes.
- **Final** — aucune requête pour transformer favoris/reprises en lignes du catalogue → à ajouter en 1c — coût : nul ici.
- **Final** — détection de langue par drapeaux emoji → règles à affiner avec l'utilisateur sur ses vrais noms — coût : nul.
- **Final** — box sans horloge réglée au démarrage → rechargements en trop, conséquence acceptée du point de vigilance 4 — coût : réseau.
- **Final** — accents vietnamiens et autres non repliés — le plan limite au latin-1 et latin étendu-A — coût : recherche moins tolérante pour ces langues (non gardées par défaut).
- **Final** — sur simulateur, le binaire de test Kotlin/Native n'a pas de Keychain (errSecNotAvailable) : l'aller-retour réel ne sera vérifié que dans l'app signée (phase 2) — coût si faux : un défaut Keychain découvert seulement en phase 2.
