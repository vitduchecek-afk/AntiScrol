#!/usr/bin/env bash
#
# Emulator test of AntiScrol, run by CI:
#   tools/youtube-smoke-test.sh <folder with APKs> <youtube|instagram|social|switches|closed|lock|strict|restart*>
#
# The stand-in apps have the package names and view ids of the real ones, so the real
# service runs against them unchanged. What they cannot show is a change inside the real apps.
#
# No uiautomator here: it switches accessibility services off while it runs. The stand-ins
# report their screens to logcat instead.
set -u

RELEASE_APK=$1/AntiScrol.apk
DEBUG_APK=$1/debug.apk
FAKES=("$1/fake-youtube.apk" "$1/fake-instagram.apk" "$1/fake-facebook.apk" "$1/fake-x.apk" "$1/fake-linkedin.apk")
PART=$2   # the parts are independent, CI runs them side by side
PKG=cz.antiscrol.shorts
SERVICE=$PKG/$PKG.guard.ShortsService
YT=com.google.android.youtube
IG=com.instagram.android
FB=com.facebook.katana
X=com.twitter.android
LI=com.linkedin.android
APP=$YT   # the app the helpers below work with
OUT=smoke-out
mkdir -p "$OUT"
failures=0
shot=0

ok()   { echo "  ok   $*"; }
bad()  { echo "  FAIL $*"; failures=$((failures + 1)); screenshot "fail"; service_log | tail -15 | sed 's/^/      | /'; }
note() { echo; echo "### $*"; }
screenshot() { shot=$((shot + 1)); adb exec-out screencap -p > "$OUT/$(printf '%02d' "$shot")-$1.png" 2>/dev/null || true; }

service_log() { adb logcat -d -s AntiScrolShorts:D | grep -v '^-----' || true; }
fake_log()    { adb logcat -d -s FakeYouTube:I FakeInstagram:I FakeSocial:I | grep -v '^-----' || true; }
fake_screen() { fake_log | grep -o 'screen=.*' | tail -1 | tr -d '\r'; }
clear_log()   { service_log >> "$OUT/service.log"; adb logcat -c; }

expect_screen() { # expect_screen <text> <what it means>
  local now; now=$(fake_screen)
  if [[ "$now" == "$1"* ]]; then ok "$2 ($now)"; else bad "$2: expected $1, got '$now'"; fi
}
expect_seen()     { if fake_log | grep -qF "$1"; then ok "$2"; else bad "$2: no '$1'"; fi; }
expect_not_seen() { if fake_log | grep -qF "$1"; then bad "$2: '$1' happened"; else ok "$2"; fi; }

expect_log()      { if service_log | grep -qF "$1"; then ok "$2"; else bad "$2: no '$1' in the log"; fi; }

expect_no_log()   { if service_log | grep -qF "$1"; then bad "$2: '$1' in the log"; else ok "$2"; fi; }
expect_at_top()   { # expect_at_top <list>
  local now _
  for _ in 1 2 3 4 5 6 7 8; do now=$(fake_log | grep "list=$1 " | tail -1 | tr -d '\r'); [[ $now == *"=0" ]] && break; sleep 1; done
  if [[ $now == *"=0" ]]; then ok "$1 is at the top"; else bad "$1 is not at the top: '$now'"; fi
}
until_pulled() { # scrolls until the guard has had enough
  local _; for _ in 1 2 3 4 5 6 7 8; do service_log | grep -q "back to the top" && break; swipe 80 30 200; sleep 0.7; done
  expect_log "back to the top" "after a while it goes back up"
}

in_front() { adb shell dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity' | head -1; }
expect_in_front() { if in_front | grep -q "$APP"; then ok "the app is still open ($1)"; else bad "the app was left ($1): $(in_front)"; fi; }
expect_nothing_drawn() { if adb shell dumpsys window windows | grep -q "ty=ACCESSIBILITY_OVERLAY"; then bad "something is drawn over the app ($1)"; else ok "nothing is drawn over the app ($1)"; fi; }

expect_no_crash() {
  if adb logcat -d -b crash | grep -q "$PKG"; then bad "crash ($1)"; adb logcat -d -b crash | tail -40; else ok "no crash ($1)"; fi
  if adb logcat -d -b all | grep -q "ANR in $PKG"; then bad "not responding ($1)"; fi
}

read -r W H < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr 'x' ' ')
DPI=$(adb shell wm density | tail -1 | grep -oE '[0-9]+')
dp()    { echo $(( $1 * DPI / 160 )); }
swipe() { adb shell input swipe $((W / 2)) $((H * $1 / 100)) $((W / 2)) $((H * $2 / 100)) "${3:-250}"; }

# On a slow emulator a swipe sometimes snaps back; then the guard rightly does nothing.
swipe_to_next() { for _ in 1 2 3 4; do swipe 85 15 "$(( RANDOM % 80 + 120 ))"; sleep 1; [[ $(fake_screen) == *" page=0" ]] || return 0; done; }
# Drags a little, holds still and lets go, so that there is no fling to carry it over.
half_swipe() {
  local x=$((W / 2)) y
  adb shell input motionevent DOWN $x $((H * 60 / 100))
  for y in 57 54 51 48 48 48; do adb shell input motionevent MOVE $x $((H * y / 100)); sleep 0.1; done
  adb shell input motionevent UP $x $((H * 48 / 100))
}

# Not right after an installation: Android announces the update a moment later, and a service that is
# just starting then gets connected twice and disconnected for good (the second connection's binderDied
# in AccessibilityServiceConnection). Nobody gets to the settings that fast; an update with the
# service already on is a different path, tested in the restart part.
after_install()   { sleep 3; }
enable_service()  { adb shell settings put secure enabled_accessibility_services "$SERVICE"; adb shell settings put secure accessibility_enabled 1; sleep 3; }
disable_service() { adb shell settings delete secure enabled_accessibility_services > /dev/null; sleep 2; }
open_feed()  { adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am force-stop $APP; clear_log; adb shell monkey -p $APP -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 4; }
other_app()  { adb shell am start -a android.intent.action.DIAL > /dev/null; sleep 3; }
send_link()  { fake "--ez short true --ez reel true"; sleep "${1:-3}"; }
fake()       { local a=fakeyoutube; [[ $APP == "$IG" ]] && a=fakeinstagram; [[ $APP == "$FB" || $APP == "$X" || $APP == "$LI" ]] && a=fakesocial; adb shell am start -n $APP/cz.antiscrol.$a.FakeActivity $1 > /dev/null; sleep 1; }
return_to_app() { adb shell monkey -p $APP -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; }
open_link()  { adb shell am force-stop $APP; other_app; clear_log; send_link; }

# Fixed places of the stand-in's layout, below the status bar.
STATUS=$(adb shell dumpsys window | grep -oE 'statusBars.*frame=\[0,0\]\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+\]$' | head -1 | tr -d ']')
STATUS=${STATUS:-$(dp 24)}
at() { echo $(( STATUS + $(dp "$1") )); }   # that many dp below the status bar
VIDEO_Y=$((STATUS + $(dp 170)))
SHORT_Y=$((STATUS + $(dp 480)))
NAV=$(adb shell dumpsys window | grep -oE 'navigationBars.*frame=\[0,[0-9]+\]' | grep -oE '[0-9]+\]$' | head -1 | tr -d ']')
TAB_Y=$(( ${NAV:-$H} - $(dp 28) ))
tap() { adb shell input tap "$1" "$2"; }
ig_tab() { tap $((W * (2 * $1 - 1) / 10)) $TAB_Y; sleep "${2:-3}"; }   # 1 feed, 2 reels, 3 messages, 4 explore, 5 profile
REELS_Y=$((H * 625 / 1000)); FEED_Y=$((H * 733 / 1000))   # the first two choices in our own screen
echo "screen ${W}x$H @$DPI, status bar $STATUS, nav bar at ${NAV:-?}"

adb shell settings put global hide_error_dialogs 1
sleep 8
for apk in "${FAKES[@]}"; do adb install -r "$apk" | tail -1; done

if [[ $PART == youtube || $PART == switches ]]; then # ----------------------------------------------

note "release APK: first run and switching on"
adb install -r "$RELEASE_APK" | tail -1
clear_log
adb shell am start -W -n $PKG/.MainActivity | grep -E "Status|TotalTime" | sed 's/^/  /'
sleep 5; screenshot setup
if [[ $PART == switches ]]; then
  adb shell cmd uimode night yes > /dev/null; sleep 3; screenshot setup-dark; adb shell cmd uimode night no > /dev/null; sleep 2
  swipe 80 20; sleep 2; screenshot setup-bottom; swipe 20 80
fi
enable_service; sleep 2; screenshot home
if [[ $PART == switches ]]; then
  swipe 80 20; swipe 80 20; swipe 80 20; sleep 2; screenshot home-bottom; for _ in 1 2 3 4; do swipe 20 90; done; sleep 1
  adb shell cmd uimode night yes > /dev/null; sleep 3; screenshot home-dark; adb shell cmd uimode night no > /dev/null; sleep 2
fi
if adb shell dumpsys accessibility | tr -d '\n' | grep -q "Bound services.*AntiScrol"; then ok "the system runs the service"; else bad "the service is not bound"; fi

note "release APK: the essentials work after optimisation"
APP=$YT; open_feed
tap $((W / 4)) $SHORT_Y; sleep 3
expect_seen "screen=reel" "the tap opened a Short"
expect_screen "screen=home" "the Short was closed"
expect_in_front "YouTube, release"
APP=$IG; open_feed
ig_tab 2
expect_seen "screen=reels" "the tap opened the Reels tab"
expect_screen "screen=feed" "it went back to the feed"
expect_in_front "Instagram, release"
APP=$YT
expect_no_crash "release"

fi # --------------------------------------------------------------------------------

note "debug APK"
disable_service
adb install -r "$DEBUG_APK" | tail -1; after_install
enable_service

if [[ $PART == youtube ]]; then # ------------------------------------------------------------

note "the feed is left as it is"
open_feed; screenshot feed
expect_nothing_drawn "feed"

note "the Shorts tab"
tap $((W * 3 / 10)) $TAB_Y; sleep 0.3; expect_nothing_drawn "closing"; sleep 3
expect_seen "screen=reel" "it opened"
expect_screen "screen=home" "and went back"
expect_in_front "after the Shorts tab"

note "a Short in the feed"
clear_log; tap $((W / 4)) $SHORT_Y; sleep 3
expect_seen "screen=reel" "it opened"
expect_screen "screen=home" "and went back"
expect_in_front "after a Short"

note "scrolling"
clear_log
for _ in 1 2 3; do swipe 75 25 150; done; sleep 2; screenshot feed-scrolled
for _ in 1 2 3; do swipe 25 75 150; done; sleep 2
expect_not_seen "screen=reel" "opened nothing"
expect_in_front "after scrolling"

note "a regular video is left alone"
open_feed
tap $((W / 2)) $VIDEO_Y; sleep 4; screenshot regular-video
expect_screen "screen=watch" "the video stays open"
swipe 85 45; swipe 85 45; sleep 3
expect_screen "screen=watch" "scrolling under the video is fine"
adb shell input keyevent KEYCODE_BACK; sleep 2
expect_screen "screen=home" "back returns to the feed"

note "a Short from a link"
open_link; screenshot linked-short
expect_screen "screen=reel page=0" "the linked Short plays"
tap $((W / 2)) $((H / 2)); sleep 2
expect_seen "liked 0" "taps reach it"
sleep 10
expect_screen "screen=reel page=0" "it still plays after the link window is over"
half_swipe; sleep 3
expect_log "scroll Scroll" "the half swipe moved the player"
expect_screen "screen=reel page=0" "a half swipe that snaps back is fine"
adb shell input keyevent KEYCODE_HOME; sleep 2; return_to_app; sleep 3
expect_screen "screen=reel page=0" "it is still allowed after a visit to the home screen"
clear_log; swipe_to_next; sleep 3
expect_log "going back: Back, scrolled" "swiping was recognised"
expect_screen "screen=home" "the next Short was closed"
expect_in_front "after the next Short"
tap $((W / 4)) $SHORT_Y; sleep 3
expect_screen "screen=home" "the link does not allow another one from the feed"

note "a second link right after"
other_app; send_link
expect_screen "screen=reel page=0" "the second linked Short plays"
adb shell input keyevent KEYCODE_BACK; sleep 2
expect_screen "screen=home" "back closes it"

note "Shorts straight from the home screen"
adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am force-stop $YT; sleep 1; clear_log
send_link 4
expect_screen "screen=home" "closed: nobody sent it"
expect_no_crash "YouTube"

note "one Short"
# Without the other apps Shorts are the first choice in our settings.
for app in $IG $FB $X $LI; do adb uninstall $app > /dev/null; done
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
tap $((W / 2)) $REELS_Y; sleep 2; screenshot shorts-one
expect_log "shorts=ONE" "the choice reached the service"
open_feed; tap $((W / 4)) $SHORT_Y; sleep 8
expect_screen "screen=reel page=0" "a Short from the home page plays"
tap $((W / 2)) $((H / 2)); sleep 1; half_swipe; sleep 3
expect_screen "screen=reel page=0" "a like and a half swipe are fine"
swipe_to_next; sleep 3
# It may be closed before it settles, and then the stand-in does not get to say so.
if fake_log | grep -qF "page=1" || service_log | grep -qF "going back: Back, scrolled reel_recycler"; then ok "the next one came"; else bad "the next one did not come"; fi
expect_screen "screen=home" "and was closed"
tap $((W / 4)) $SHORT_Y; sleep 5
expect_screen "screen=reel page=0" "another one can be chosen"
clear_log; tap $((W * 3 / 10)) $TAB_Y; sleep 3
expect_screen "screen=home" "the Shorts button under it closes it"
clear_log; tap $((W * 3 / 10)) $TAB_Y; sleep 3
expect_seen "screen=reel" "the Shorts button opened them"
expect_screen "screen=home" "and they were closed"
open_link
expect_screen "screen=reel page=0" "a linked Short plays"
swipe_to_next; sleep 3
expect_screen "screen=home" "the next one is closed"
expect_in_front "one Short"
expect_no_crash "one Short"

fi
if [[ $PART == instagram ]]; then # ------------------------------------------------------------
APP=$IG

note "the Reels tab"
open_feed; screenshot ig-feed
expect_nothing_drawn "feed"
ig_tab 2
expect_seen "screen=reels" "it opened"
expect_screen "screen=feed" "and went back to the feed"
ig_tab 5; ig_tab 2
expect_screen "screen=profile" "from the profile it goes back to the profile"
ig_tab 1; sleep 4
expect_screen "screen=feed" "the player left alive behind does not matter"
expect_in_front "after the Reels tab"

note "a reel in the feed"
clear_log; tap $((W / 2)) $(at 300); sleep 3
expect_seen "screen=viewer" "it opened"
expect_screen "screen=feed" "and went back"
expect_in_front "after a reel"

note "the feed goes back to the top"
clear_log
swipe 70 40 400; sleep 2
expect_no_log "back to the top" "a little scrolling is fine"
until_pulled
sleep 4; screenshot ig-feed-top
expect_not_seen "screen=" "still in the feed"
expect_not_seen "top of feed" "without pressing the tab, which would reload the feed"
expect_at_top feed

note "a reel from a message"
ig_tab 3; tap $((W / 2)) $(at 100); sleep 2
expect_screen "screen=chat" "the chat is open"
swipe 80 30 200; swipe 80 30 200; swipe 80 30 200; swipe 80 30 200; swipe 30 80 100; swipe 30 80 100; swipe 30 80 100; swipe 30 80 100; sleep 2
expect_screen "screen=chat" "a chat scrolls freely"
clear_log; tap $((W / 2)) $(at 100); sleep 4; screenshot ig-sent-reel
expect_screen "screen=viewer page=0" "the sent reel plays"
tap $((W / 2)) $((H / 2)); sleep 1
expect_seen "liked 0" "taps reach it"
half_swipe; sleep 3
expect_screen "screen=viewer page=0" "a half swipe that snaps back is fine"
swipe_to_next; sleep 3
expect_log "going back: Back, scrolled" "swiping was recognised"
expect_screen "screen=chat" "the next one goes back to the chat"
tap $((W / 2)) $(at 100); sleep 3
expect_screen "screen=viewer page=0" "another sent reel plays"
adb shell input keyevent KEYCODE_BACK; sleep 2

note "stories, comments and profiles are left alone"
open_feed; tap $((W / 2)) $(at 110); sleep 4
expect_screen "screen=story" "a story stays open"
adb shell input keyevent KEYCODE_BACK; sleep 1
fake "--es go comments"; sleep 1; clear_log
for _ in 1 2 3 4 5 6; do swipe 80 30 200; sleep 0.4; done; sleep 2
expect_no_log "back to the top" "comments scroll freely"
adb shell input keyevent KEYCODE_BACK; sleep 1; ig_tab 5; clear_log
for _ in 1 2 3 4 5 6; do swipe 80 30 200; sleep 0.4; done; sleep 2
expect_no_log "back to the top" "a profile scrolls freely"

note "Explore"
ig_tab 4; clear_log
until_pulled
sleep 4; expect_at_top explore
 clear_log; tap $((W / 2)) $(at 120); sleep 3
expect_seen "screen=viewer" "a reel opened"
expect_screen "screen=explore" "and went back"
tap $((W / 2)) $(at 250); sleep 2
expect_screen "screen=posts" "a photo opens"
for _ in 1 2 3 4 5 6 7 8; do [[ $(fake_screen) == screen=posts ]] || break; swipe 80 30 200; sleep 0.7; done; sleep 2
expect_screen "screen=explore" "the posts under it do not go on forever"
tap $((W / 2)) $(at 28); sleep 3; clear_log
for _ in 1 2 3 4 5 6; do swipe 45 15 200; sleep 0.4; done; sleep 2
expect_no_log "back to the top" "searching is left alone"
adb shell input keyevent KEYCODE_BACK; sleep 1

note "a reel from a link"
open_link
expect_screen "screen=viewer page=0" "the linked reel plays"
swipe_to_next; sleep 3
expect_screen "screen=feed" "the next one goes back"
expect_in_front "after the next reel"

note "from Instagram to YouTube"
fake "--es go chat"; sleep 2; clear_log
APP=$YT; send_link 4
expect_screen "screen=reel page=0" "a Short sent in a message plays"
swipe_to_next; sleep 3
expect_screen "screen=home" "the next one is closed"
expect_no_crash "Instagram"

fi
if [[ $PART == social ]]; then # ------------------------------------------------------------

note "Facebook"
APP=$FB; open_feed; screenshot facebook
FB_TAB_Y=$(at 28)
tap $((W * 3 / 8)) $FB_TAB_Y; sleep 3
expect_seen "screen=Reels" "the Reels tab opened"
expect_screen "screen=Home" "and went back home"
clear_log; tap $((W / 2)) $(at 180); sleep 3
expect_seen "screen=player" "a reel in the feed opened"
expect_screen "screen=Home" "and was closed"
expect_in_front "after a reel"
clear_log; swipe 70 45 400; sleep 2
expect_no_log "back to the top" "a little scrolling is fine"
until_pulled
sleep 4; expect_at_top Home
expect_not_seen "pressed" "without reloading the feed"
tap $((W * 5 / 8)) $FB_TAB_Y; sleep 2; clear_log
for _ in 1 2 3 4 5 6; do swipe 80 30 200; sleep 0.4; done; sleep 2
expect_no_log "back to the top" "another tab scrolls freely"
open_link
expect_screen "screen=player" "a reel from a link plays"
sleep 3; swipe 85 15 150; sleep 3
expect_screen "screen=Home" "the next one is closed"
expect_no_crash "Facebook"

note "X"
APP=$X; open_feed; clear_log
until_pulled
sleep 4; screenshot x-top; expect_at_top Home
tap $((W / 2)) $(at 180); sleep 2
expect_screen "screen=post" "a post opens"
clear_log; for _ in 1 2 3 4 5 6; do swipe 80 30 200; sleep 0.4; done; sleep 2
expect_no_log "back to the top" "its replies scroll freely"
expect_in_front "after a post"
expect_no_crash "X"

note "LinkedIn"
APP=$LI; open_feed; clear_log; screenshot linkedin
tap $((W * 3 / 8)) $TAB_Y; sleep 3
expect_seen "screen=Video" "the Video tab opened"
expect_screen "screen=Home" "and went back home"
clear_log; until_pulled
sleep 4; expect_at_top Home
swipe 30 60; sleep 2; tap $((W * 5 / 8)) $TAB_Y; sleep 2; clear_log
for _ in 1 2 3 4 5 6; do swipe 80 30 200; sleep 0.4; done; sleep 2
expect_no_log "back to the top" "another tab scrolls freely"
expect_in_front "after another tab"
expect_no_crash "LinkedIn"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
for _ in 1 2 3; do swipe 80 25; done; sleep 2; screenshot settings-end; swipe 25 60 600; sleep 2; screenshot settings-linkedin

fi
if [[ $PART == switches ]]; then # ------------------------------------------------------------

note "rotation"
APP=$YT; open_feed
adb shell cmd window user-rotation lock 1; sleep 4; screenshot landscape
if adb shell dumpsys display | grep -m1 -o 'mCurrentOrientation=[0-9]' | grep -q '=1'; then ok "the screen really turned"; else bad "the screen did not turn"; fi
expect_in_front "landscape"
adb shell cmd window user-rotation lock 0; sleep 4
clear_log; tap $((W / 4)) $SHORT_Y; sleep 3
expect_seen "screen=reel" "a Short opened after turning back"
expect_screen "screen=home" "and was closed"

note "one part switched off"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
tap $((W / 4)) $REELS_Y; sleep 2; screenshot reels-off
expect_log "reels=false" "the switch reached the service"
APP=$IG; open_feed; ig_tab 2 4
expect_screen "screen=reels" "the Reels tab works normally"

note "a locked feed"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
tap $((W * 5 / 6)) $FEED_Y; sleep 2; screenshot feed-locked
expect_log "instagramFeed=LOCKED" "the choice reached the service"
APP=$IG; open_feed; clear_log
for _ in 1 2 3; do swipe 75 45 300; sleep 3; expect_at_top feed; done
expect_not_seen "screen=" "still in the feed"
swipe 80 20 80; swipe 80 20 80; sleep 4; screenshot locked; expect_at_top feed
expect_not_seen "top of feed" "without reloading"
tap $((W / 2)) $(at 110); sleep 3
expect_screen "screen=story" "stories open as usual"
APP=$YT; open_feed; tap $((W / 4)) $SHORT_Y; sleep 3
expect_screen "screen=home" "Shorts are still closed"

note "everything switched off"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
swipe 20 90 300; swipe 20 90 300; sleep 1; tap $((W / 2)) $(at 145); sleep 2; screenshot paused
expect_log "enabled=false" "the switch reached the service"
open_feed; tap $((W / 4)) $SHORT_Y; sleep 3
expect_screen "screen=reel" "Shorts work normally"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
tap $((W / 2)) $(at 145); sleep 2
open_feed; tap $((W / 4)) $SHORT_Y; sleep 3
expect_screen "screen=home" "closed again after switching on"

note "the log for troubleshooting"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
for _ in 1 2 3; do swipe 80 20; done; sleep 2; screenshot home-end
if { cat "$OUT/service.log"; service_log; } | grep -q "names: .*reel_recycler\|names: .*feed_tab"; then ok "it has the names of what was on screen"; else bad "no names in the log"; fi

note "the permission taken away"
disable_service
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3; screenshot setup-again
expect_no_crash "debug build"

fi
if [[ $PART == closed || $PART == lock || $PART == strict ]]; then # ------------------------------------------------------------

# Finger is a second accessibility service, in the stand-in: it finds things by their text.
finger()  { adb logcat -c -b main; adb shell "am broadcast -a cz.antiscrol.FINGER --es text '$1' $2" > /dev/null; sleep 1; adb logcat -d -s Finger:I | grep -v '^-----' | tail -1; }
sees()    { [[ $(finger "$1" "--ez part true") == *"sees "* ]]; }
find_it() { local _; for _ in 1 2 3 4 5 6 7 8; do sees "$1" && return; swipe 75 40 300; sleep 1; done; return 1; }
expect_text()    { if find_it "$1"; then ok "$2"; else bad "$2: '$1' is not there"; fi; }
expect_no_text() { to_top; if find_it "$1"; then bad "$2: '$1' is there"; else ok "$2"; fi; to_top; }
press() { local r; find_it "$1"; r=$(finger "$1" "--ez tap true"); sleep 1; if [[ $r == *" tapped"* && $r != *"not tapped"* ]]; then ok "tapped '$1'"; else bad "could not tap '$1': $r"; fi; }
ours()  { adb shell am force-stop com.android.settings; adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3; }
mail()  { adb logcat -d -s FakeMail:I | grep -v '^-----'; }
expect_mail() { if mail | grep -qF "$1"; then ok "$2"; else bad "$2: $(mail)"; fi; }
to_top() { local _; for _ in 1 2 3 4 5; do swipe 25 90 150; done; sleep 1; }
write() { # into the only field on the screen, and puts the keyboard away
  to_top; adb shell input tap $((W / 2)) $((H * 33 / 100)); sleep 2; adb shell input text "$1"; sleep 1
  if adb shell dumpsys input_method | grep -q "mInputShown=true"; then adb shell input keyevent KEYCODE_BACK; sleep 1; fi
}
both_services() { adb shell settings put secure enabled_accessibility_services "$SERVICE:$YT/cz.antiscrol.fakeyoutube.Finger"; adb shell settings put secure accessibility_enabled 1; sleep 4; }
both_services
adb root > /dev/null; sleep 3; adb wait-for-device

still_locked() { ours; swipe 20 95 200; expect_text "Odemkne se za" "$1"; expect_no_text "Domovská stránka" "no settings to change"; }
admin()     { adb shell dumpsys device_policy | grep -q "$PKG/.*LockAdmin"; }
# Android hides this button from accessibility services, so it is tapped by its place.
activate()  { screenshot admin-question; tap $((W / 4)) $((H * 57 / 100)); sleep 2; }
installed() { adb shell pm list packages "$PKG" | grep -q "package:$PKG"; }

fi
if [[ $PART == closed ]]; then # ------------------------------------------------------------
APP=$YT
# Then the choices of YouTube are the only ones in our settings.
for app in $IG $FB $X $LI; do adb uninstall $app > /dev/null; done

note "YouTube only for searching"
ours; press "Jen hledat"; sleep 1; screenshot only-search
expect_log "onlySearch=true" "the choice reached the service"
open_feed; clear_log; swipe 70 40 400; sleep 3; screenshot search-home
expect_log "back to the top" "the home page does not scroll"; expect_at_top home
tap $((W * 7 / 10)) $TAB_Y; sleep 1; expect_seen "tab=Odběry" "another tab is open"
clear_log; swipe 70 40 400; sleep 3
expect_log "back to the top" "it does not scroll either"; expect_at_top home
clear_log; tap $((W / 2)) $VIDEO_Y; sleep 4
expect_seen "screen=watch" "an offered video opened"
expect_screen "screen=home" "and was closed"
expect_seen "small player closed" "the small player, too"
expect_in_front "after an offered video"
clear_log; tap $((W - $(dp 40))) $(at 28); sleep 2; screenshot search-results
expect_screen "screen=search" "searching works"
swipe 70 40 400; sleep 2; expect_no_log "back to the top" "the results scroll"
until_pulled
far=$(service_log | grep 'scroll Scroll(id=results.*up=true' | grep -oE 'from=[0-9]+' | head -1 | grep -oE '[0-9]+')   # where the guard had enough
sleep 4; expect_at_top search
if (( ${far:-0} >= 8 && ${far:-0} <= 20 )); then ok "the furthest video on top was number $far"; else bad "the furthest video on top was number ${far:-none}"; fi
clear_log; tap $((W / 2)) $(at 170); sleep 5; screenshot search-video
expect_screen "screen=watch" "the found video plays"
expect_no_log "going back" "nobody touches it"
clear_log; swipe 80 50 400; sleep 3
expect_log "back to the top" "videos under it do not scroll"; expect_at_top watch
expect_not_seen "screen=" "it still plays"
tap $((W / 2)) $(at 350); sleep 4
expect_seen "screen=watch" "one of them was tapped"
expect_screen "screen=search" "and closed"
tap $((W / 2)) $(at 170); sleep 3; adb shell input keyevent KEYCODE_BACK; sleep 2
expect_screen "screen=search" "a found video made small"
clear_log; tap $((W - $(dp 130))) $(( ${NAV:-$H} - $(dp 99) )); sleep 4; screenshot search-large
expect_screen "screen=watch" "may be made large again"
open_link; expect_screen "screen=reel page=0" "a Short from a link plays"
adb shell input keyevent KEYCODE_BACK; sleep 2; clear_log; tap $((W / 4)) $SHORT_Y; sleep 3
expect_screen "screen=home" "another one does not"

note "a closed app"
closed() { # closed <how it was opened>
  sleep 5; if in_front | grep -q "$APP"; then bad "still open: $1"; else ok "closed: $1"; fi
  expect_log "closing $APP" "by us"
}
both_services   # Finger lives in the stand-in, and closing that by force switched it off
ours; clear_log; press "Zavírat"; sleep 1; screenshot closed-choice
expect_log "closed=[youtube.com]" "the choice reached the service"
expect_log "onlySearch=false" "instead of the other one"
adb shell input keyevent KEYCODE_HOME; sleep 2; clear_log; return_to_app; closed "from the home screen"; screenshot closed
other_app; clear_log; send_link; closed "by a link"
clear_log; fake "--ez small true"; sleep 5; screenshot closed-small
expect_seen "small window=true" "it tried to stay in a small window"
if adb shell dumpsys activity activities | grep -qi "mode=pinned"; then bad "the small window stayed"; else ok "the small window is gone"; fi
sleep 3; clear_log; other_app; if in_front | grep -q "$APP"; then bad "it came back"; else ok "another app opens after it"; fi
expect_no_log "closing" "and is left alone"
ours; press "Pouštět"; sleep 1; expect_log "closed=[]" "it can be opened again"
open_feed; sleep 2; expect_in_front "opened again"

note "the lock holds it closed"
both_services; ours; press "Zavírat"; press "5 minut"; press "Zamknout na 5 minut"; press "Zamknout"; sleep 2; activate
still_locked "it is locked"; ours; screenshot closed-locked; expect_text "Test feed" "the locked screen names it"
adb shell input keyevent KEYCODE_HOME; sleep 2; clear_log; return_to_app; closed "while locked"
expect_no_crash "closed"

fi
if [[ $PART == lock ]]; then # ------------------------------------------------------------

note "a report of a problem"
ours; press "Něco nefunguje"; screenshot report
if [[ $(finger "Otevřít v e-mailu" "--ez tap true") == *"not tapped"* ]]; then ok "an empty one does not go anywhere"; else bad "an empty message can be sent"; fi
write "Shorts%sproklouzly"; screenshot report-written
press "Přečíst si záznam"; expect_text "Rules(" "the log can be read first"
press "Otevřít v e-mailu"; sleep 2; screenshot report-mail
expect_mail "to=antiscrol@dukvit.cz subject=AntiScrol: Něco nefunguje" "the e-mail app got it"
expect_mail "first=Shorts proklouzly log=true phone=true" "with the words and the log"
adb shell input keyevent KEYCODE_BACK; sleep 2; to_top
press "Přiložit záznam"; press "Otevřít v e-mailu"; sleep 2
expect_mail "first=Shorts proklouzly log=false phone=true" "without the log when it is not wanted"
adb shell input keyevent KEYCODE_BACK; sleep 2; to_top; press "Zpět"

note "an idea"
press "Mám nápad"; screenshot idea
expect_no_text "Přiložit záznam" "no log with an idea"
write "Tmavy%srezim"
press "Otevřít v e-mailu"; sleep 2
expect_mail "first=Tmavy rezim log=false phone=false" "the e-mail app got it"
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2

note "locking"
ours; expect_text "5 minut" "the lengths are there"; screenshot lock-choice
press "5 minut"; swipe 75 40 300; sleep 1; screenshot lock-chosen
press "Zamknout na 5 minut"; sleep 1; screenshot lock-asking
press "Ještě ne"; sleep 1; expect_no_text "Odemkne se za" "it can still be refused"
press "Zamknout na 5 minut"; press "Zamknout"; sleep 2; screenshot lock-admin
adb shell input keyevent KEYCODE_BACK; sleep 2; screenshot lock-refused
expect_text "Půjde odinstalovat" "it says what a refusal means"
press "Zkusit znovu"; sleep 2; activate; LOCKED_AT=$SECONDS; sleep 2; screenshot locked
if admin; then ok "it administers the device"; else bad "it does not administer the device"; fi
still_locked "it is locked"
clear_log; tap $((W / 2)) $(at 145); sleep 2; expect_no_log "enabled=false" "the main switch does nothing"
expect_text "Mám nápad" "writing to us still works"; swipe 20 95 200
adb shell cmd uimode night yes > /dev/null; sleep 3; screenshot locked-dark; adb shell cmd uimode night no > /dev/null; sleep 2
APP=$YT; open_feed; tap $((W / 4)) $SHORT_Y; sleep 3
expect_seen "screen=reel" "a Short opened"
expect_screen "screen=home" "and was closed, the guard works"

note "ways around it"
adb shell am force-stop $PKG; both_services; still_locked "closing the app by force does not help"
adb shell settings put global auto_time 0
adb shell cmd alarm set-time $(( ($(date +%s) + 40 * 86400) * 1000 )); sleep 2
if (( $(adb shell date +%s) > $(date +%s) + 30 * 86400 )); then ok "the clock is 40 days ahead"; else bad "the clock did not move"; fi
still_locked "that does not help"
adb reboot; sleep 5; adb wait-for-device
for _ in $(seq 1 60); do [[ $(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]] && break; sleep 2; done
sleep 8; adb shell input keyevent KEYCODE_MENU; adb shell wm dismiss-keyguard; both_services
echo "  ${SECONDS} s, locked at $LOCKED_AT s, the phone says $(adb shell date)"
if (( SECONDS - LOCKED_AT < 285 )); then still_locked "a restart does not help"; else bad "the test was too slow to try a restart"; fi

note "the time is up"
while (( SECONDS - LOCKED_AT < 305 )); do sleep 5; done
# While the phone was off, only the clock can tell; when that was moved, a little more may be left.
for _ in $(seq 1 12); do ours; find_it "Odemkne se za" || break; sleep 10; done
to_top; expect_text "Domovská stránka" "the settings are back"
echo "  unlocked $(( SECONDS - LOCKED_AT )) s after locking"
to_top; clear_log; tap $((W / 2)) $(at 145); sleep 2; screenshot unlocked
expect_log "enabled=false" "and can be changed"
if admin; then bad "it still administers the device"; else ok "it no longer administers the device"; fi
adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$PKG > /dev/null; sleep 4; screenshot unlocked-info
if in_front | grep -q com.android.settings && sees "AntiScrol"; then ok "its page in the settings opens again"; else bad "its page in the settings does not open"; fi
expect_no_crash "lock"
adb shell pm uninstall $PKG | tail -1
if installed; then bad "it cannot be uninstalled"; else ok "it can be uninstalled"; fi

fi
if [[ $PART == strict ]]; then # ------------------------------------------------------------

SET=com.android.settings
guarded() { adb shell settings get secure enabled_accessibility_services | grep -q "$SERVICE"; }
alive()   { if guarded && installed && admin; then ok "$1"; else bad "$1: guarded=$(guarded && echo yes) installed=$(installed && echo yes) admin=$(admin && echo yes)"; fi; }
opens()   { adb shell am force-stop $SET; clear_log; adb shell am start "$@" > /dev/null 2>&1; sleep 4; }
left()    { screenshot "$1"; expect_log "going back: Back" "$2 is left"; if in_front | grep -q $SET && sees "$3"; then bad "$2 is still open"; else ok "$2 is closed"; fi; }
stays()   { if in_front | grep -q $SET && sees "$1"; then ok "$2 stays open"; else bad "$2 was closed: $(in_front)"; fi; expect_no_log "going back" "nothing pressed in $2"; }
details() { opens -a android.settings.ACCESSIBILITY_DETAILS_SETTINGS --es android.intent.extra.COMPONENT_NAME "$SERVICE"; }

note "before locking everything is left alone"
adb install -r "$1/fake-tiktok.apk" | tail -1; after_install; clear_log
adb shell monkey -p com.zhiliaoapp.musically -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 5
if in_front | grep -q musically; then ok "TikTok stays open"; else bad "TikTok was closed"; fi; expect_no_log "closing" "nobody touches it"
details; screenshot open-details; stays "AntiScrol" "the page of the service"
opens -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$PKG; screenshot open-info; stays "AntiScrol" "the page of the app"

note "a shortcut would be a way out"
adb shell settings put secure accessibility_shortcut_target_service "$SERVICE"; sleep 1
ours; press "30 minut"; press "Zamknout na 30 minut"; press "Zamknout"; sleep 1; screenshot shortcut
expect_text "Nejdřív zruš zkratku" "it asks to remove it"
press "Zavřít"; adb shell settings delete secure accessibility_shortcut_target_service > /dev/null

note "locking"
to_top; press "Zamknout na 30 minut"; sleep 1; screenshot asking; expect_text "Celé se zavřou aplikace" "it says what will be closed"; press "Zamknout"; sleep 2; activate
still_locked "it is locked"; alive "guarded, installed, administering"

note "switching the service off"
details; left details "the page of the service" "Use AntiScrol"
opens -a android.settings.ACCESSIBILITY_SETTINGS; stays "Display" "the list of accessibility"
clear_log; press "AntiScrol"; sleep 3; left from-list "the page opened from the list" "Use AntiScrol"
opens -a android.settings.ACCESSIBILITY_SETTINGS; find_it "AntiScrol"
for t in "AntiScrol" "Use AntiScrol" "Use AntiScrol" "Stop" "Turn off"; do adb shell "am broadcast -a cz.antiscrol.FINGER --es text '$t' --ez tap true" > /dev/null; done
sleep 3; screenshot in-a-hurry; alive "tapping in a hurry does not help"

details; for _ in 1 2 3 4; do tap $((W / 2)) $((H * 31 / 100)); done; sleep 3; alive "nor does tapping the switch by hand"

note "apps that cannot be guarded"
TT=com.zhiliaoapp.musically; BR=org.example.browser
shuts() { # shuts <package> <what it is>
  sleep 5; screenshot shut
  if in_front | grep -q "$1"; then bad "$2 is still open"; else ok "$2 is closed"; fi
  expect_log "closing $1" "by us"
}
start() { adb shell input keyevent KEYCODE_HOME; sleep 2; clear_log; adb shell monkey -p "$1" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; }
start $TT; shuts $TT "TikTok"
sleep 3; clear_log; other_app; if in_front | grep -q $TT; then bad "TikTok came back"; else ok "another app opens after it"; fi
expect_no_log "closing" "and nothing closes that one"
adb install -r "$1/fake-browser.apk" | tail -1; after_install
start $BR; shuts $BR "a browser installed during the lock"
adb shell input keyevent KEYCODE_HOME; sleep 2; clear_log; adb shell am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d https://example.com $BR > /dev/null; shuts $BR "a link in it"
ours; screenshot shut-list; expect_text "zavřené celé aplikace" "the locked screen names them"

note "removing the app"
opens -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$PKG; left info "the page of the app" "Force stop"
clear_log; adb shell su 2000 am start -a android.intent.action.DELETE -d package:$PKG; sleep 4; screenshot delete
finger "OK" "--ez tap true"; sleep 4; screenshot delete-ok; alive "the uninstaller does not remove it"
adb shell pm uninstall $PKG | tail -1; alive "nor does a command"
opens -n "$SET/.Settings\\\$DeviceAdminSettingsActivity"; screenshot admins
# The rows are hidden from accessibility services, too.
if in_front | grep -q DeviceAdminSettingsActivity; then ok "the list of administrators stays open"; else bad "the list of administrators was closed: $(in_front)"; fi
clear_log; tap $((W * 40 / 100)) $((H * 32 / 100)); sleep 3; left admin "the page for deactivating" "Deactivate"
if in_front | grep -q DeviceAdminAdd; then bad "the page for deactivating is in front"; else ok "the page for deactivating is gone"; fi
alive "still an administrator"

note "the rest of the phone works"
opens -a android.settings.SETTINGS; stays "Network" "the main page"
opens -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$IG; screenshot other-info; stays "Force stop" "the page of another app"
opens -a android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS; screenshot all-apps; stays "All apps" "the list of apps"
if find_it "AntiScrol"; then sleep 2; expect_no_log "going back" "being in the list is fine"; else echo "  AntiScrol not found in the list"; fi

note "an update while locked"
if adb install -r "$DEBUG_APK" | grep -q Success; then ok "it can be installed"; else bad "it cannot be installed"; fi
sleep 6; still_locked "the lock stays"; alive "guarded, installed, administering"
details; left after-update "the page of the service after the update" "Use AntiScrol"
expect_no_crash "strict"

fi
if [[ $PART == restart* ]]; then # ------------------------------------------------------------

# The service gets stopped and started by updates and by the system. It has to pick up in the
# middle of an app, over and over; this once failed in one run out of two.
APP=$YT; open_feed
works() {
  clear_log; tap $((W / 4)) $SHORT_Y; sleep 3
  expect_seen "screen=reel" "a Short opened"
  expect_screen "screen=home" "it is closed without leaving YouTube"
  open_feed; tap $((W / 4)) $SHORT_Y; sleep 3
  expect_screen "screen=home" "it is closed after opening YouTube again"
}
for round in 1 2 3; do
  note "update $round with the guard on and YouTube in front"
  adb install -r "$DEBUG_APK" | tail -1; sleep 4
  works
done
for round in 1 2 3 4 5 6; do
  note "restart $round, with YouTube in front"
  disable_service
  if (( round % 2 )); then adb install -r "$RELEASE_APK" | tail -1; after_install; enable_service; disable_service; adb install -r "$DEBUG_APK" | tail -1; after_install; fi
  enable_service
  works
done
for round in 1 2 3; do
  note "quick switching between apps $round"
  open_link
  expect_screen "screen=reel page=0" "the linked Short plays"
  for _ in 1 2 3; do adb shell input keyevent KEYCODE_HOME; sleep 0.4; return_to_app; sleep 0.6; done
  sleep 3
  expect_screen "screen=reel page=0" "it survived"
  swipe_to_next; sleep 3
  expect_screen "screen=home" "the next one is closed"
done
expect_no_crash "restarts"

fi # --------------------------------------------------------------------------------

note "how long a look at the screen took"
service_log >> "$OUT/service.log"
grep -oE 'looked in [0-9]+ ms' "$OUT/service.log" | sort -t' ' -k3 -n | awk '{v[NR]=$3} END {if (NR) print "  " NR " looks, median " v[int((NR+1)/2)] " ms, worst " v[NR] " ms"}'

if [[ $failures -ne 0 ]]; then
  note "whole service log"; cut -c1-260 "$OUT/service.log" | tail -400
  note "accessibility state"; adb shell dumpsys accessibility | grep -vE '^\s*$' | head -60 | cut -c1-300
fi

echo
if [[ $failures -eq 0 ]]; then echo "SMOKE TEST PASSED"; else echo "SMOKE TEST FAILED: $failures check(s)"; fi
exit $(( failures > 0 ? 1 : 0 ))
