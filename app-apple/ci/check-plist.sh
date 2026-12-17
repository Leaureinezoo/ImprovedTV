#!/usr/bin/env bash
# Les flux et l'API du fournisseur sont souvent en http:// : NSAllowsArbitraryLoads doit être là, et SEUL — Apple
# l'ignore si NSAllowsArbitraryLoadsForMedia, NSAllowsArbitraryLoadsInWebContent ou NSAllowsLocalNetworking est présent.
set -euo pipefail
plist="${1:-app-apple/ImprovedTV/Info.plist}"
/usr/libexec/PlistBuddy -c "Print :NSAppTransportSecurity:NSAllowsArbitraryLoads" "$plist" | grep -qx true \
  || { echo "::error file=$plist::NSAllowsArbitraryLoads manquant ou faux"; exit 1; }
for key in NSAllowsArbitraryLoadsForMedia NSAllowsArbitraryLoadsInWebContent NSAllowsLocalNetworking; do
  if /usr/libexec/PlistBuddy -c "Print :NSAppTransportSecurity:$key" "$plist" >/dev/null 2>&1; then
    echo "::error file=$plist::$key annule NSAllowsArbitraryLoads : à retirer"; exit 1
  fi
done
echo "Info.plist : exception réseau correcte"
