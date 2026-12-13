# Phase 1b — Bilan et points à reprendre

*13 décembre 2026, branche `phase-1b`*

## Livré

Guide TV (EPG) dans le cœur `core/`, sans interface :
- horodatages XMLTV, changement d'heure compris ;
- **analyseur XMLTV en flux** écrit dans le projet, qui tourne aussi sur iOS et tvOS ;
- téléchargement de `xmltv.php` **en flux vers un fichier temporaire** (toujours supprimé) ;
- guide par générations dans SQLite : **programme en cours et suivant**, programmes d'une chaîne sur une plage horaire ;
- synchronisation filtrée : seulement les chaînes montrées par le filtre des langues, de 6 h avant à 48 h après maintenant ;
- **EPG court** Xtream (`get_short_epg`, base64) ;
- rechargement automatique après **24 h** ;
- le guide est effacé avec la playlist.

Rappel de la préférence de l'utilisateur, inscrite dans la spec : **pas de grille par défaut**, programme TV consultable à part (plan 1c).

## Vérifications

- Tests : 186 JVM, Android (hôte) et sonde au vert. Les bases de test sont limitées à **999 variables SQL, comme Android 8**.
- Sur appareil (Pixel 10a, Android 17) : 3 tests (recherche FTS, mode WAL, Keystore).
- CI GitHub : Linux, simulateurs iOS et tvOS (l'analyseur XMLTV y tourne).
- Volumes :
  - 500 000 programmes (environ 110 Mo) analysés en environ 3 s ;
  - **1 000 000 de programmes** synchronisés (97 200 gardés) en environ 4 s, sous un tas de test de 320 Mo.

## Relecture finale (Opus 5.5) : corrigé

1. **Critique** : le téléchargement d'un gros guide échouait avec le vrai client HTTP (limite de 120 s sur tout le transfert, 10 s avant le premier octet). Il n'y a plus de limite de durée totale, mais 60 s au plus sans données. La règle vaut aussi pour les grandes listes du catalogue.
2. Un guide vide était daté « frais » pendant 24 h (catalogue pas encore chargé, corps non XML). Désormais : rien n'est fait sans chaîne montrée, et un document sans élément `tv` est refusé.
3. Un `&` non échappé près d'une balise faisait rejeter tout le guide. Il est maintenant gardé tel quel.
4. La requête « programme suivant » parcourait tout le guide. Elle fait maintenant une recherche exacte dans l'index, vérifiée par un test sur le plan d'exécution.
5. L'annulation était ignorée pendant l'analyse (environ 31 s), et le guide était quand même enregistré. L'arrêt est maintenant quasi immédiat, sans rien enregistrer.
6. Un élément démesuré pouvait faire manquer de mémoire. Les jetons sont limités à 1 Mi caractères.
7. *(promu)* Une fin de fichier au milieu d'un caractère accentué donne maintenant une erreur XMLTV propre.

## À reprendre en phase 1c (app Android)

- **Mesurer sur la Xiaomi Box** :
  - durée d'une synchronisation réelle et taille de la base (environ 118 Mo pendant un rechargement, plus 100 Mo de fichier temporaire, selon l'estimation de la relecture) ;
  - vitesse de l'analyseur sous ART (une chaîne allouée par caractère).
- Vérifier si le fournisseur compresse `xmltv.php` (gzip) ; envisager `auto_vacuum` ou des descriptions raccourcies.
- Le verrou de suppression d'une playlist doit couvrir `EpgSync`, et le nettoyage des données orphelines au démarrage doit inclure `EpgState` et `Programme`.
- Recharger le guide après un changement du filtre de langues ou l'ajout de chaînes.
- Utiliser `shortEpg` pour une chaîne absente du guide XMLTV.
- Heure de fin absente : la déduire du programme suivant plutôt que d'ajouter 1 h.
- Supprimer les doublons exacts ; lire `nowNext` dans une seule transaction.
- Langue préférée des titres déduite des langues gardées.
- Analyseur :
  - borner les références numériques (`&#x110000;`, surrogates) ;
  - gérer les entités HTML (`&eacute;`) et l'encodage déclaré (ISO-8859-1) ;
  - tester les formats « Z » et « +01:00 » des horodatages, ainsi que la règle de chevauchement.
- Fichier temporaire :
  - une erreur de suppression ne doit pas masquer le résultat ;
  - nettoyer les `xmltv-*.xml` orphelins ;
  - `download()` ne doit plus rattraper les `Error`.

## Décisions prises pendant l'exécution (journal)

*Chaque ligne : la décision, sa raison et ce qu'elle coûterait si elle était fausse.*

- **Task 1** — décalages « Z » et « ±HH:MM » acceptés en plus (formats vus chez certains fournisseurs) ; décalage au-delà de ±14 h refusé — coût : nul.
- **Task 2** — tests en plus `englishWhenNoFrench` et `truncatedInsideTagThrows` ; heure de fin ≤ heure de début traitée comme absente (début + 1 h) ; texte des éléments imbriqués dans un champ (ex. <desc><b>…</b></desc>) ignoré — coût : rare perte de mise en forme.
- **Task 3** — « en cours » et « suivant » en deux requêtes (currentFor, nextFor avec MIN + jointure) — pas de fonctions de fenêtre dans le SQLite d'Android 8 (3.18) ; test en plus `programmeTableExists` — coût : nul.
- **Task 4** — toutes les bases de test JVM limitées à 999 variables (limit_variable_number) — le SQLite de la JVM en accepte bien plus et masquait le risque (manyIdsDoNotHitVariableLimit passait même sans découpage) ; vérifié RED (« too many SQL variables ») sans découpage → GREEN ; toute la suite 1a + 1b passe sous cette limite — coût : nul.
- **Task 4** — nowNext renvoie une entrée NowNext(null, null) pour chaque id demandé sans programme (test en plus `unknownChannelGivesEmptyEntry`) ; en cas de chevauchement, « en cours » = celui qui a commencé le plus tard — coût : nul.
- **Task 5** — Dispatchers.IO utilisable en code commun (toutes les cibles sont JVM ou Native) — downloadXmltv s'exécute dessus — coût : nul.
- **Task 5** — EPG court — base64 strict puis UTF-8 strict, sinon texte brut ; entrées sans titre ou sans horaires valides ignorées (test en plus `invalidEntriesSkipped`) ; id de chaîne = epg_id, à défaut channel_id, normalisé — coût : nul.
- **Task 6** — test de 1 M programmes servi en flux depuis un fichier (ByteReadChannel) plutôt qu'en tableau d'octets — sinon le test mesurerait la mémoire du faux serveur, pas celle de l'app ; plan prévoyait « programmeCount = nombre attendu » → 300 chaînes × 324 = 97 200 — coût : nul.
- **Task 6** — titres du guide choisis dans l'ordre fr puis en (XmltvParser par défaut), pas selon l'ordre des langues gardées (un ensemble non ordonné) — coût : un utilisateur gardant d'autres langues verrait le titre français en priorité.
- **Task 6** — storesOnlyShownChannelsWithinWindow attend 2 programmes (le plan écrivait 1 par erreur : la fixture en contient deux dans la fenêtre) — coût : nul.
- **Final** — promu de Minor — M1 (EOFException au milieu d'un caractère UTF-8 au lieu de XmltvException) : même chemin d'erreur que I2/I5, une exception hors contrat pourrait échapper à l'app en 1c.
- **Final** — appliqué aussi aux listes du catalogue (download()), comme suggéré — mêmes volumes (40 Mo+) ; plafond de 60 s sans données — coût si faux : un serveur figé est détecté en 60 s au lieu de 10.
- **Final** — test de plan qui lit la requête dans Epg.sq (pas de SQL dupliqué) ; planificateur de sqlite-jdbc 3.53, celui d'Android 8 (3.18) non vérifié — CROSS JOIN fixe l'ordre de jointure dans toutes les versions de SQLite — coût si faux : lenteur sur Android 8 seulement.
- **Final** — réglage de décalage horaire du guide (heures fausses ou absentes) — hors plan, « sans décalage = UTC » conforme à la DTD XMLTV ; réglage utilisateur éventuel en 1c+ — coût : guide décalé chez un fournisseur mal configuré.
- **Final** — recharger le guide après un changement de filtre ou l'ajout de chaînes → 1c (déjà au plan) — coût : guide incomplet jusqu'au rechargement suivant.
- **Final** — resynchronisation après une zone malformée plutôt qu'échec complet — le plan veut l'échec complet avec guide précédent conservé ; I2 a supprimé la principale cause d'échec — coût : un guide très abîmé n'est jamais chargé.
- **Final** — analyse directe depuis le réseau sans fichier temporaire — choix du plan (reprise et lecture en flux plus simples) — coût : espace disque temporaire.
- **Final** — champs XMLTV supplémentaires (épisode, icône, note, distribution, noms des chaînes) non stockés — présentation en 1c — coût : à ajouter au schéma plus tard (pas encore déployé).
- **Final** — EPG court ni mis en cache ni stocké — « en complément », usage décidé en 1c — coût : nul.
- **Final** — fenêtre passée plus large pour le rattrapage → phase 3 — coût : nul.
