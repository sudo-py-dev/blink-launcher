#!/bin/bash
# Signs a debug APK with the release key so it installs over the release app without wiping
# its data. Run from the project root (reads keystore.properties).
#   tools/command_nlu/phone/resign.sh app-debug.apk out.apk && adb install -r out.apk
set -e
get() { grep "^$1=" keystore.properties | cut -d= -f2-; }
export KS_PASS="$(get storePassword)" KEY_PASS="$(get keyPassword)"
BT=$(dirname "$(which apksigner)")
$BT/zipalign -f -p 4 "$1" "$2.aligned"
$BT/apksigner sign --ks keystore/release.jks --ks-key-alias "$(get keyAlias)" --ks-pass env:KS_PASS --key-pass env:KEY_PASS --out "$2" "$2.aligned"
rm "$2.aligned"
$BT/apksigner verify --print-certs "$2" | grep SHA-256
