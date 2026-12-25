#!/usr/bin/env bash
#
# Emulator test of the signature, run by CI: tools/youtube-update-test.sh <folder with APKs>
# The keys are made up for this one run; the private one is not needed here.
set -u
PKG=cz.antiscrol.shorts
SERVICE=$PKG/$PKG.guard.ShortsService
failures=0
ok()  { echo "  ok   $*"; }
bad() { echo "  FAIL $*"; failures=$((failures + 1)); }

key() { # key <name>: prints what ANTISCROL_KEY would hold
  keytool -genkeypair -keystore "$DIR/$1.p12" -storetype PKCS12 -storepass "test-$1" -alias antiscrol -keyalg EC -groupname secp256r1 -validity 365 -dname "CN=$1" > /dev/null 2>&1
  echo "test-$1:$(base64 -w0 "$DIR/$1.p12")"
}
allowed()  { adb shell settings get secure enabled_accessibility_services | grep -q "$SERVICE"; }
# Android itself keeps the service connected.
bound()    { local s; s=$(adb shell dumpsys activity services $PKG); grep -q "ServiceRecord{.*ShortsService" <<< "$s" && grep -q "app=ProcessRecord{" <<< "$s"; }
try()      { adb install -r "$1" 2>&1 | tr -s '\r\n' '  ' | cut -c1-900; }
installs() { local r; r=$(try "$1"); if [[ $r == *Success* ]]; then ok "$2"; else bad "$2: $r"; fi; }
refused()  { local r; r=$(try "$1"); if [[ $r == *UPDATE_INCOMPATIBLE* || $r == *signatures\ do\ not\ match* ]]; then ok "$2 ($(grep -oE "INSTALL_[A-Z_]+" <<< "$r" | head -1))"; else bad "$2: $r"; fi; }

DIR=$(mktemp -d)
ANTISCROL_KEY=$(key ours) bash tools/youtube-sign.sh "$1/AntiScrol.apk" "$DIR/new.apk" || bad "signing"
ANTISCROL_KEY=$(key evil) bash tools/youtube-sign.sh "$1/AntiScrol.apk" "$DIR/evil.apk" || bad "signing"
curl -sSfL -o "$DIR/1.0.0.apk" "https://github.com/$GITHUB_REPOSITORY/releases/download/v1.0.0/AntiScrol.apk" || bad "download"

echo "### Android $(adb shell getprop ro.build.version.release)"
sleep 5
installs "$DIR/1.0.0.apk" "version 1.0.0, signed with the public key"
sleep 3; adb shell settings put secure enabled_accessibility_services "$SERVICE"; adb shell settings put secure accessibility_enabled 1; sleep 3
if bound; then ok "the service runs"; else bad "the service does not run"; adb shell dumpsys activity services $PKG | head -20; fi
installs "$DIR/new.apk" "the new version installs over it"
sleep 5
if allowed; then ok "the permission stays"; else bad "the permission is gone"; fi
if bound; then ok "and the service runs"; else bad "the service does not run"; adb shell dumpsys activity services $PKG | head -20; fi
refused "$1/AntiScrol.apk" "an update signed with the public key is refused"
refused "$DIR/evil.apk" "so is one with a key somebody else derived from the public one"
installs "$DIR/new.apk" "the next update with our key is fine"
if adb logcat -d -b crash | grep -q "$PKG"; then bad "crash"; else ok "no crash"; fi

if (( failures )); then echo "UPDATE TEST FAILED: $failures"; exit 1; fi
echo "UPDATE TEST PASSED"
