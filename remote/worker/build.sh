#!/usr/bin/env bash
# Le script de la page est servi comme texte : copie sous un nom que wrangler n'interprète pas comme du code.
set -euo pipefail
cd "$(dirname "$0")"
cp src/page-app.js src/page-app.js.txt
