#!/usr/bin/env bash
# .ipa non signé (dossier Payload/) : atvloadly le signe avec le compte Apple de l'utilisateur.
set -euo pipefail
app="$1"; out="$2"
[ -f "$app/Info.plist" ] || { echo "::error::$app introuvable"; exit 1; }
work=$(mktemp -d)
mkdir -p "$work/Payload"
cp -R "$app" "$work/Payload/"
(cd "$work" && zip -qry ipa.zip Payload)
mv "$work/ipa.zip" "$out"
size=$(stat -f%z "$out")
[ "$size" -gt 1000000 ] || { echo "::error::$out trop petit ($size octets)"; exit 1; }
echo "$out : $size octets"
