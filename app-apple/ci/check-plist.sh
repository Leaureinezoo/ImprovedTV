#!/usr/bin/env bash
# Les flux du fournisseur sont souvent en http:// : l'exception de sécurité réseau doit être là.
set -euo pipefail
plist="${1:-app-apple/ImprovedTV/Info.plist}"
for key in NSAllowsArbitraryLoads NSAllowsArbitraryLoadsForMedia; do
  /usr/libexec/PlistBuddy -c "Print :NSAppTransportSecurity:$key" "$plist" | grep -qx true \
    || { echo "::error file=$plist::$key manquant ou faux dans NSAppTransportSecurity"; exit 1; }
done
echo "Info.plist : exception réseau présente"
