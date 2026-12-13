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
