# Installer ImprovedTV sur l'Apple TV avec atvloadly

ImprovedTV pour Apple TV est construite par GitHub, sans Mac, puis installée par **atvloadly**, qui tourne sur un PC
Linux du même réseau. atvloadly signe l'app avec un compte Apple gratuit et la **renouvelle chaque semaine** : le PC doit
être allumé au moins une fois par semaine, sinon l'app cesse de s'ouvrir jusqu'au renouvellement suivant.

Prérequis : Apple TV en **tvOS 17.4 ou plus récent** (Réglages > Général > Informations), sur le même réseau que le PC.

## 1. Lancer atvloadly sur le PC (une seule fois)

Il faut Docker et `avahi-daemon` (qui permet de trouver l'Apple TV sur le réseau) :

```bash
sudo apt-get -y install avahi-daemon
```

```bash
sudo systemctl restart avahi-daemon
```

Puis atvloadly, qui redémarre tout seul avec le PC :

```bash
sudo docker run --security-opt seccomp:unconfined -d --name=atvloadly --restart=always -p 5533:80 -v /etc/atvloadly:/data -v /var/run/dbus:/var/run/dbus -v /var/run/avahi-daemon:/var/run/avahi-daemon bitxeno/atvloadly:latest
```

Sa page s'ouvre dans le navigateur du PC : <http://localhost:5533>. Elle n'a **pas de mot de passe** : ne l'ouvre pas
au-delà du réseau de la maison.

## 2. Appairer l'Apple TV (une seule fois, et après chaque mise à jour de tvOS)

1. Sur l'Apple TV : **Réglages > Télécommandes et appareils > App Télécommande et appareils**. Elle attend un appairage.
2. Sur la page d'atvloadly, l'Apple TV apparaît : clique dessus et suis l'appairage (code affiché sur la télé).

## 3. Le compte Apple

Utilise un **compte Apple dédié** (gratuit), pas ton compte principal : Apple peut bloquer un compte qui signe des
apps de cette façon. Tu le saisis toi-même dans atvloadly, avec le code de double authentification qu'Apple envoie.
Un compte gratuit permet 3 apps actives à la fois.

## 4. Installer ImprovedTV

1. Télécharge le dernier `ImprovedTV.ipa` sur la page des versions du dépôt, pré-versions « Apple TV N » :
   <https://github.com/Leaureinezoo/ImprovedTV/releases>.
2. Dans atvloadly, clique sur l'Apple TV appairée, choisis le fichier `.ipa`, puis **Install**.
3. Une nouvelle version s'installe de la même façon, par-dessus l'ancienne.

## Si l'Apple TV n'apparaît pas

1. Coupe tout VPN, redémarre l'Apple TV et remets-la en mode appairage.
2. Redémarre avahi : `sudo systemctl restart avahi-daemon`.
3. En dernier recours, relance atvloadly avec `--privileged` à la place de `--security-opt seccomp:unconfined`
   (après `sudo docker rm -f atvloadly`).

Source : <https://github.com/bitxeno/atvloadly>.
