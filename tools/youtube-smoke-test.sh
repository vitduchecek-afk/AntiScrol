#!/usr/bin/env bash
#
# Emulator test of AntiScrol Shorts, run by CI:
#   tools/youtube-smoke-test.sh <release.apk> <debug.apk> <fake-youtube.apk> <feed|links|restart*|feed-links>
#
# The stand-in app has YouTube's package name, view ids and labels, so the real service runs
# against it unchanged. What it cannot show is a change inside the real YouTube.
#
# No uiautomator here: it switches accessibility services off while it runs. The stand-in
# reports its screen to logcat instead, and the covers are visible in dumpsys window.
set -u

RELEASE_APK=$1
DEBUG_APK=$2
FAKE_APK=$3
PART=$4   # the parts are independent, CI runs them side by side
PKG=cz.antiscrol.shorts
SERVICE=$PKG/$PKG.guard.ShortsService
YT=com.google.android.youtube
OUT=smoke-out
mkdir -p "$OUT"
failures=0
shot=0

ok()   { echo "  ok   $*"; }
bad()  { echo "  FAIL $*"; failures=$((failures + 1)); screenshot "fail"; service_log | tail -15 | sed 's/^/      | /'; }
note() { echo; echo "### $*"; }
screenshot() { shot=$((shot + 1)); adb exec-out screencap -p > "$OUT/$(printf '%02d' "$shot")-$1.png" 2>/dev/null || true; }

service_log() { adb logcat -d -s AntiScrolShorts:D | grep -v '^-----' || true; }
fake_log()    { adb logcat -d -s FakeYouTube:I | grep -v '^-----' || true; }
fake_screen() { fake_log | grep -o 'screen=.*' | tail -1 | tr -d '\r'; }
clear_log()   { service_log >> "$OUT/service.log"; adb logcat -c; }

expect_screen() { # expect_screen <text> <what it means>
  local now; now=$(fake_screen)
  if [[ "$now" == "$1"* ]]; then ok "$2 ($now)"; else bad "$2: expected $1, got '$now'"; fi
}
expect_seen()     { if fake_log | grep -qF "$1"; then ok "$2"; else bad "$2: no '$1'"; fi; }
expect_not_seen() { if fake_log | grep -qF "$1"; then bad "$2: '$1' happened"; else ok "$2"; fi; }

expect_log()      { if service_log | grep -qF "$1"; then ok "$2"; else bad "$2: no '$1' in the log"; fi; }

in_front() { adb shell dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity' | head -1; }
expect_youtube_in_front() { if in_front | grep -q "$YT"; then ok "YouTube is still open ($1)"; else bad "YouTube was left ($1): $(in_front)"; fi; }

has_window() { adb shell dumpsys window windows | grep -q "Window #.*AntiScrolShorts:$1"; }
expect_window()    { if has_window "$1"; then ok "$2"; else bad "$2: no '$1' window"; fi; }
expect_no_window() { if has_window "$1"; then bad "$2: '$1' window is there"; else ok "$2"; fi; }

expect_no_crash() {
  if adb logcat -d -b crash | grep -q "$PKG"; then bad "crash ($1)"; adb logcat -d -b crash | tail -40; else ok "no crash ($1)"; fi
  if adb logcat -d -b all | grep -q "ANR in $PKG"; then bad "not responding ($1)"; fi
}

read -r W H < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr 'x' ' ')
DPI=$(adb shell wm density | tail -1 | grep -oE '[0-9]+')
dp()    { echo $(( $1 * DPI / 160 )); }
swipe() { adb shell input swipe $((W / 2)) $((H * $1 / 100)) $((W / 2)) $((H * $2 / 100)) "${3:-250}"; }

# On a slow emulator a swipe sometimes snaps back; then the guard rightly does nothing.
swipe_to_next() { for _ in 1 2 3 4; do swipe 85 15 "$(( RANDOM % 80 + 120 ))"; sleep 1; [[ $(fake_screen) == "screen=reel page=0" ]] || return 0; done; }
# Drags a little, holds still and lets go, so that there is no fling to carry it over.
half_swipe() {
  local x=$((W / 2)) y
  adb shell input motionevent DOWN $x $((H * 60 / 100))
  for y in 57 54 51 48 48 48; do adb shell input motionevent MOVE $x $((H * y / 100)); sleep 0.1; done
  adb shell input motionevent UP $x $((H * 48 / 100))
}

enable_service()  { adb shell settings put secure enabled_accessibility_services "$SERVICE"; adb shell settings put secure accessibility_enabled 1; sleep 3; }
disable_service() { adb shell settings delete secure enabled_accessibility_services > /dev/null; sleep 2; }
open_feed()  { adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am force-stop $YT; clear_log; adb shell monkey -p $YT -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 4; }
other_app()  { adb shell am start -a android.intent.action.DIAL > /dev/null; sleep 3; }
send_link()  { adb shell am start -n $YT/cz.antiscrol.fakeyoutube.FakeActivity --ez short true > /dev/null; sleep "${1:-4}"; }
open_link()  { adb shell am force-stop $YT; other_app; clear_log; send_link; }

# Fixed places of the stand-in's layout, below the status bar.
STATUS=$(adb shell dumpsys window | grep -oE 'statusBars.*frame=\[0,0\]\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+\]$' | head -1 | tr -d ']')
STATUS=${STATUS:-$(dp 24)}
VIDEO_Y=$((STATUS + $(dp 170)))
SHORT_Y=$((STATUS + $(dp 480)))
NAV=$(adb shell dumpsys window | grep -oE 'navigationBars.*frame=\[0,[0-9]+\]' | grep -oE '[0-9]+\]$' | head -1 | tr -d ']')
TAB_Y=$(( ${NAV:-$H} - $(dp 28) ))
echo "screen ${W}x$H @$DPI, status bar $STATUS, nav bar at ${NAV:-?}"

adb shell settings put global hide_error_dialogs 1
sleep 8
adb install -r "$FAKE_APK" | tail -1

if [[ $PART == feed* ]]; then # ------------------------------------------------------------

note "release APK: first run and switching on"
adb install -r "$RELEASE_APK" | tail -1
clear_log
adb shell am start -W -n $PKG/.MainActivity | grep -E "Status|TotalTime" | sed 's/^/  /'
sleep 6; screenshot setup
adb shell cmd uimode night yes > /dev/null; sleep 3; screenshot setup-dark; adb shell cmd uimode night no > /dev/null; sleep 2
swipe 80 20; sleep 2; screenshot setup-bottom
enable_service; sleep 2; screenshot home
adb shell cmd uimode night yes > /dev/null; sleep 3; screenshot home-dark; adb shell cmd uimode night no > /dev/null; sleep 2
if adb shell dumpsys accessibility | tr -d '\n' | grep -q "Bound services.*AntiScrol"; then ok "the system runs the service"; else bad "the service is not bound"; fi
expect_no_crash "release, own screens"

note "release APK: the essentials work after optimisation"
open_feed; screenshot feed-release
expect_window tab "the Shorts tab is covered"
expect_window sheet "the shelf is covered"
adb shell input tap $((W / 4)) $SHORT_Y; sleep 1; screenshot closing; sleep 3
expect_seen "screen=reel" "the tap reached the Short"
expect_screen "screen=home" "the Short was closed"
expect_youtube_in_front "release"
expect_no_crash "release, in YouTube"

fi # --------------------------------------------------------------------------------

note "debug APK"
disable_service
adb install -r "$DEBUG_APK" | tail -1
enable_service

if [[ $PART == feed* ]]; then # ------------------------------------------------------------

note "feed"
open_feed; screenshot feed
expect_window tab "the Shorts tab is covered"
expect_window sheet "the shelf is covered"

note "tapping the covered Shorts tab"
adb shell input tap $((W * 3 / 10)) $TAB_Y; sleep 1; screenshot tab-tapped; sleep 2
expect_not_seen "screen=reel" "the tap did not reach the tab"

note "tapping a Short in the feed"
adb shell input tap $((W / 4)) $SHORT_Y; sleep 4
expect_seen "screen=reel" "the tap went through the cover"
expect_screen "screen=home" "the Short was closed"
expect_youtube_in_front "after closing a Short"
sleep 3; expect_window sheet "the shelf is covered again"
expect_no_window notice "the message went away"

note "the feed scrolls under the covers"
adb shell input swipe $((W / 4)) $SHORT_Y $((W / 4)) $((SHORT_Y - $(dp 130))) 700; sleep 2; screenshot feed-scrolled
expect_window sheet "the shelf is still covered"
expect_not_seen "screen=reel page=1" "scrolling opened nothing"
swipe 75 25 120; sleep 3; screenshot feed-after-fling
swipe 25 75 120; swipe 25 75 120; swipe 25 75 120; sleep 3
expect_youtube_in_front "after scrolling"

note "a regular video is left alone"
open_feed
adb shell input tap $((W / 2)) $VIDEO_Y; sleep 5; screenshot regular-video
expect_screen "screen=watch" "the video stays open"
expect_no_window sheet "nothing is drawn over it"
swipe 85 45; swipe 85 45; sleep 3
expect_screen "screen=watch" "scrolling under the video is fine"
adb shell input keyevent KEYCODE_BACK; sleep 3
expect_screen "screen=home" "back returns to the feed"
expect_window sheet "covers are back"

note "a dialog over the feed is not covered"
adb shell am start -n $YT/cz.antiscrol.fakeyoutube.FakeActivity --ez dialog true > /dev/null; sleep 3; screenshot dialog
expect_no_window sheet "covers stepped aside"
adb shell input keyevent KEYCODE_BACK; sleep 3
expect_window sheet "covers are back after the dialog"

note "notification shade"
adb shell cmd statusbar expand-notifications; sleep 3; screenshot shade
expect_no_window sheet "nothing is drawn over the shade"
adb shell cmd statusbar collapse; sleep 3
expect_window sheet "covers are back after the shade"

note "leaving YouTube"
adb shell input keyevent KEYCODE_HOME; sleep 3; screenshot launcher
expect_no_window tab "no cover on the home screen"
expect_no_window sheet "no tile on the home screen"

fi
if [[ $PART == *links ]]; then # ------------------------------------------------------------

note "a Short from a link"
open_link; screenshot linked-short
expect_screen "screen=reel page=0" "the linked Short plays"
adb shell input tap $((W / 2)) $((H / 2)); sleep 2
expect_seen "liked 0" "taps reach it"
expect_screen "screen=reel page=0" "a tap does not close it"
sleep 12
expect_screen "screen=reel page=0" "it still plays after the link window is over"
half_swipe; sleep 3
expect_log "player scroll" "the half swipe moved the player"
expect_screen "screen=reel page=0" "a half swipe that snaps back is fine"

note "leaving the linked Short and coming back"
adb shell input keyevent KEYCODE_HOME; sleep 3
adb shell monkey -p $YT -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 4
expect_screen "screen=reel page=0" "it is still allowed"

note "swiping to the next Short"
swipe_to_next; screenshot next-short; sleep 4
expect_log "CLOSE_NEXT" "it was recognised as the next one"
expect_screen "screen=home" "the next Short was closed"
expect_youtube_in_front "after the next Short"
adb shell input tap $((W / 4)) $SHORT_Y; sleep 4
expect_screen "screen=home" "the link does not allow another one from the feed"

note "a second link right after"
other_app; send_link
expect_screen "screen=reel page=0" "the second linked Short plays"
adb shell input keyevent KEYCODE_BACK; sleep 3
expect_screen "screen=home" "back closes it"

note "a link that opens YouTube cold, then the feed"
open_link
expect_screen "screen=reel page=0" "it plays"
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input tap $((W / 4)) $SHORT_Y; sleep 4
expect_screen "screen=home" "a Short from the feed afterwards is closed"

note "Shorts straight from the home screen"
adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am force-stop $YT; sleep 1; clear_log
send_link 5
expect_screen "screen=home" "closed: nobody sent it"

note "rotation"
open_feed
adb shell cmd window user-rotation lock 1; sleep 5; screenshot landscape
if adb shell dumpsys display | grep -m1 -o 'mCurrentOrientation=[0-9]' | grep -q '=1'; then ok "the screen really turned"; else bad "the screen did not turn"; fi
expect_youtube_in_front "landscape"
expect_window tab "the tab is covered in landscape"
adb shell cmd window user-rotation lock 0; sleep 5; screenshot portrait-again
expect_window tab "the tab is covered after rotating back"

note "dark covers"
adb shell cmd uimode night yes > /dev/null; sleep 4; screenshot feed-dark-covers
adb shell cmd uimode night no > /dev/null; sleep 2

note "switched off in the app"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 4
adb shell input tap $((W / 2)) $((STATUS + $(dp 145))); sleep 2; screenshot paused
if service_log | grep -q "enabled=false"; then ok "the switch reached the service"; else bad "the switch did nothing"; fi
open_feed
expect_no_window tab "nothing is covered"
adb shell input tap $((W / 4)) $SHORT_Y; sleep 4
expect_screen "screen=reel" "Shorts work normally"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
adb shell input tap $((W / 2)) $((STATUS + $(dp 145))); sleep 2
open_feed
expect_window tab "covered again after switching on"

note "the permission taken away"
disable_service
expect_no_window tab "the covers go with the service"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3; screenshot setup-again
expect_no_crash "debug build"

fi
if [[ $PART == restart* ]]; then # ------------------------------------------------------------

# The service gets stopped and started by updates and by the system. It has to pick up in the
# middle of YouTube, over and over; this once failed in one run out of two.
open_feed
works() {
  expect_window tab "covered without leaving YouTube"
  open_feed
  expect_window tab "covered after opening YouTube again"
  adb shell input tap $((W / 4)) $SHORT_Y; sleep 3
  expect_screen "screen=home" "a Short is closed"
}
bound() { adb shell dumpsys accessibility | grep -E 'Bound services|Binding services|Crashed services|Enabled services' | cut -c1-160 | sed 's/^ */      | /'; }
for round in 1 2 3; do
  note "update $round with the guard on and YouTube in front"
  clear_log
  adb install -r "$DEBUG_APK" | tail -1; sleep 5
  works; bound
done
for round in 1 2 3 4 5 6; do
  note "restart $round, with YouTube in front"
  clear_log
  disable_service
  if (( round % 2 )); then adb install -r "$RELEASE_APK" | tail -1; enable_service; disable_service; adb install -r "$DEBUG_APK" | tail -1; fi
  enable_service
  works; bound
  adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 4; screenshot "status-$round"
  adb shell monkey -p $YT -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 3
done
for round in 1 2 3; do
  note "quick switching between apps $round"
  open_link
  expect_screen "screen=reel page=0" "the linked Short plays"
  for _ in 1 2 3; do
    adb shell input keyevent KEYCODE_HOME; sleep 0.4
    adb shell monkey -p $YT -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 0.6
  done
  sleep 3
  expect_screen "screen=reel page=0" "it survived"
  expect_window tab "the tab is covered"
  swipe_to_next; sleep 4
  expect_screen "screen=home" "the next one is closed"
done
expect_no_crash "restarts"

fi # --------------------------------------------------------------------------------

note "how long reading the screen took"
service_log | grep -oE 'in [0-9]+ ms' | sort -t' ' -k2 -n | awk '{v[NR]=$2} END {if (NR) print "  " NR " readings, median " v[int((NR+1)/2)] " ms, worst " v[NR] " ms"}'

service_log >> "$OUT/service.log"
if [[ $failures -ne 0 ]]; then
  note "whole service log"; cut -c1-260 "$OUT/service.log" | head -400
  note "accessibility state"; adb shell dumpsys accessibility | grep -vE '^\s*$' | head -60 | cut -c1-300
fi

echo
if [[ $failures -eq 0 ]]; then echo "SMOKE TEST PASSED"; else echo "SMOKE TEST FAILED: $failures check(s)"; fi
exit $(( failures > 0 ? 1 : 0 ))
