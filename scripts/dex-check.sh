#!/usr/bin/env bash
# dex-check.sh APK: the classes Google Play services' own code, running in her process, loads from her APK; a Play
# build without them dies on its GoogleApiHandler thread (NoClassDefFoundError PendingIntentCompat, 160, 2026-12-17).
#   scripts/dex-check.sh out/nina-pocket-arm64.apk     (exit 1 and the missing class named)
set -u
apk=$1
BT=$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/* | grep -v rc | sort -V | tail -1)
need=(androidx/core/app/PendingIntentCompat androidx/core/content/ContextCompat)
have=$("$BT/dexdump" "$apk" 2>/dev/null | grep -oE "Class descriptor  : 'L[^;]+;" | sed -E "s/.*'L//; s/;$//")
[ -n "$have" ] || { echo "dex-check: no classes read from $apk" >&2; exit 1; }
miss=0
for c in "${need[@]}"; do
  grep -qx "$c" <<<"$have" || { echo "dex-check: $apk has no $c" >&2; miss=1; }
done
[ $miss = 0 ] && echo "dex-check: $apk has ${need[*]}"
exit $miss
