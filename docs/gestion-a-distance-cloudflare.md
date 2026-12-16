# Mettre en ligne la gestion à distance (Cloudflare, gratuit)

La gestion des playlists à distance passe par un petit service sur Cloudflare (offre gratuite). Il ne voit que des
données chiffrées par le code de chaque appareil. GitHub le met en ligne tout seul ; il faut une seule fois un compte
Cloudflare et deux secrets dans le dépôt. **Tu les crées toi-même** : personne d'autre ne doit voir le jeton.

## 1. Le compte Cloudflare

1. Crée un compte gratuit sur <https://dash.cloudflare.com/sign-up>.
2. Ouvre **Workers & Pages** (menu de gauche, « Compute »). À la première visite, Cloudflare demande un
   **sous-domaine `workers.dev`** : choisis-en un (par exemple `ton-pseudo`). La page de gestion aura l'adresse
   `https://improvedtv-remote.<ton-sous-domaine>.workers.dev`.
3. Note l'**identifiant de compte** (« Account ID ») affiché sur la page d'accueil de Workers & Pages, à droite.

## 2. Le jeton de déploiement

1. En haut à droite : ton profil > **My Profile** > **API Tokens** > **Create Token**.
2. Modèle **« Edit Cloudflare Workers »** ; ajoute la permission **Account > D1 > Edit**.
3. Limite-le à ton compte, valide, puis **copie le jeton** (il n'est affiché qu'une fois ; garde-le dans Bitwarden).

## 3. Les secrets du dépôt GitHub

Sur <https://github.com/Leaureinezoo/ImprovedTV/settings/secrets/actions>, **New repository secret** :

- `CLOUDFLARE_API_TOKEN` : le jeton ;
- `CLOUDFLARE_ACCOUNT_ID` : l'identifiant de compte.

## 4. La mise en ligne

Au prochain envoi qui touche `remote/` (ou via **Actions > remote > Run workflow**), GitHub teste le service, crée la
base D1 si besoin et met le service en ligne. L'adresse de la page s'affiche dans le résumé du travail.

Coût : nul dans les limites de l'offre gratuite (100 000 requêtes par jour), très au-delà d'un usage familial.
