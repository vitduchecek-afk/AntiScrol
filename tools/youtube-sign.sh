#!/usr/bin/env bash
#
# Signs AntiScrol with its private key:  ANTISCROL_KEY=<password>:<base64 of the key store> tools/youtube-sign.sh <in.apk> <out.apk>
#
# Versions up to 1.0.0 were signed with a key that is public (keystore/antiscrol-test.jks), so anybody
# could have made an "update" for them. The proof of rotation lets Android 9+ install the new versions over the
# old ones and from then on refuse anything signed only with the old key. Android 8 does not know key rotation,
# there the old key still counts.
set -euo pipefail

: "${ANTISCROL_KEY:?The private key is missing. Add it on GitHub: Settings, Secrets and variables, Actions, ANTISCROL_KEY.}"
SIGNER="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/apksigner"
DIR=$(mktemp -d); chmod 700 "$DIR"
export KEY_PASS="${ANTISCROL_KEY%%:*}"
tr -d '[:space:]' <<< "${ANTISCROL_KEY#*:}" | base64 -d > "$DIR/new.p12"
OLD=(--ks keystore/antiscrol-test.jks --ks-key-alias antiscrol --ks-pass pass:antiscrol)
NEW=(--ks "$DIR/new.p12" --ks-key-alias antiscrol --ks-pass env:KEY_PASS)

# The old key may only hand over: the data and the one permission every version declares for itself
# (without that Android calls the update a duplicate). It cannot sign updates any more, that is "rollback".
"$SIGNER" rotate --out "$DIR/lineage" \
  --old-signer "${OLD[@]}" --set-installed-data true --set-rollback false --set-shared-uid false --set-permission true --set-auth false \
  --new-signer "${NEW[@]}"
"$SIGNER" sign "${OLD[@]}" --next-signer "${NEW[@]}" --lineage "$DIR/lineage" --rotation-min-sdk-version 28 --out "$2" "$1"
"$SIGNER" verify --min-sdk-version 28 --print-certs "$2"
