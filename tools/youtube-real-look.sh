#!/usr/bin/env bash
# Looks at how the guard gets on with the real YouTube of the emulator image: <debug.apk>
set -u
PKG=cz.antiscrol.shorts
YT=com.google.android.youtube
OUT=smoke-out
mkdir -p "$OUT"
shot=0
look() {
  shot=$((shot + 1)); adb exec-out screencap -p > "$OUT/$(printf '%02d' "$shot")-$1.png"
  echo "== $1"; adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity'
  adb logcat -d -s AntiScrolShorts:D | grep -v '^-----' | tail -12; adb logcat -c
}
adb shell dumpsys package $YT | grep -m2 -E 'versionName|versionCode' || echo "no YouTube in this image"
adb install -r "$1" | tail -1
adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.guard.ShortsService"
adb shell settings put secure accessibility_enabled 1
sleep 20
adb shell monkey -p $YT -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 25; look home
adb shell input swipe 540 1800 540 700 600; sleep 5; look scrolled
adb shell am start -a android.intent.action.DIAL > /dev/null; sleep 4
adb shell am start -a android.intent.action.VIEW -d "https://www.youtube.com/shorts/aqz-KE-bpKQ" -p $YT > /dev/null; sleep 20; look link
adb shell input swipe 540 1700 540 500 250; sleep 5; look swiped
adb logcat -d -b crash | grep -A20 "$PKG" || echo "no crash"
exit 0
