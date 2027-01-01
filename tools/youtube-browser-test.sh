#!/usr/bin/env bash
# The guard against the real Chrome on made-up sites: <debug.apk>
set -u
PKG=cz.antiscrol.shorts
CHROME=com.android.chrome
OUT=smoke-out; mkdir -p "$OUT"
LOG=$OUT/pages.log; : > "$LOG"
CERTS=$(mktemp -d)
failures=0; shot=0
note() { echo; echo "### $*"; }
ok()   { echo "  ok   $*"; }
service_log() { adb logcat -d -s AntiScrolShorts:D | grep -v '^-----' || true; }
screenshot() { shot=$((shot + 1)); adb exec-out screencap -p > "$OUT/$(printf '%02d' "$shot")-$1.png"; }
bad()  { echo "  FAIL $*"; failures=$((failures + 1)); screenshot fail; grep -v "^now" "$LOG" | tail -5 | sed 's/^/      page | /'; service_log | grep -v 'looked in' | tail -30 | cut -c1-300 | sed 's/^/      | /'; }
start() { : > "$LOG"; adb logcat -c; }
# The page on screen keeps saying so every second; one that is just being left may say "show" late.
shown() { grep -E '^(show|now)' "$LOG" | sed -E 's/^[a-z]+ ([^ ]+) t=([0-9]+).*/\2 \1/' | sort -n | tail -1 | cut -d' ' -f2; }
until_shown() { local _; for _ in $(seq 1 15); do grep -q "^show" "$LOG" && break; sleep 1; done; }
expect_page() { if [[ $(shown) == "$1" ]]; then ok "$2 ($1)"; else bad "$2: expected $1, got '$(shown)'"; fi; }
# The guard may be quicker than the page's own report; then its log says that the address was there.
expect_seen() { # expect_seen <address> <what it means> <what the guard calls it>
  if grep -qF "show $1" "$LOG"; then ok "$2"
  elif service_log | grep -qF "$3"; then ok "$2 (closed before it loaded)"
  else bad "$2: $1 was not shown"; fi
}
expect_top()  { local now; now=$(tail -1 "$LOG"); if [[ $now == *" y=0" ]]; then ok "$1"; else bad "$1: '$now'"; fi; }
expect_low()  { local y; y=$(tail -1 "$LOG" | sed 's/.*y=//'); if (( ${y:-0} > 2500 )); then ok "$1 (y=$y)"; else bad "$1: y=${y:-none}"; fi; }
read -r W H < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr 'x' ' ')
early=0
swipe() { adb shell input swipe $((W / 2)) $((H * 75 / 100)) $((W / 2)) $((H * 30 / 100)) "${1:-200}"; sleep 0.6; }
open() { adb shell am start -a android.intent.action.VIEW -d "$1" -p $CHROME > /dev/null; until_shown; sleep "${2:-5}"; }
# Without old tabs: Chrome on an emulator crashes with more of them.
home() { adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell pm clear $CHROME > /dev/null; adb shell pm grant $CHROME android.permission.POST_NOTIFICATIONS; sleep 1; }
# Chrome sometimes dies on the emulator by itself. Then the step is done again; when it was the guard
# who went back, it is not.
steady() { # steady <function>
  local n; for n in 1 2 3; do
    "$1"
    if service_log | grep -q "going back" || adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity" | grep -q $CHROME; then return; fi
    echo "  --   Chrome closed itself, attempt $n"
    adb shell dumpsys activity exit-info $CHROME | grep -m2 -E "reason=" | cut -c1-240
    adb logcat -d -b all | grep -E "Killing [0-9]+:$CHROME|$CHROME.*has died|lowmemorykiller.*chrome|FATAL|Fatal signal" | head -4 | cut -c1-240
  done
}
other_app() { adb shell am start -a android.intent.action.DIAL > /dev/null; sleep 3; }

openssl req -x509 -newkey rsa:2048 -nodes -keyout "$CERTS/key.pem" -out "$CERTS/crt.pem" -days 2 -subj /CN=test 2> /dev/null
cat "$CERTS/key.pem" "$CERTS/crt.pem" > "$CERTS/both.pem"
python3 "$(dirname "$0")/youtube-browser-pages.py" 8443 "$CERTS/both.pem" "$LOG" &
PAGES=$!
trap 'kill $PAGES' EXIT

adb shell dumpsys package $CHROME | grep -m1 versionName || { echo "no Chrome in this image"; exit 1; }
adb shell "echo '_ --disable-fre --no-default-browser-check --no-first-run --ignore-certificate-errors --host-resolver-rules=\"MAP * 10.0.2.2:8443\"' > /data/local/tmp/chrome-command-line"
adb shell am set-debug-app --persistent $CHROME
adb shell settings put global hide_error_dialogs 1
adb shell pm grant $CHROME android.permission.POST_NOTIFICATIONS
adb install -r "$1" | tail -1; sleep 4
adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.guard.ShortsService"
adb shell settings put secure accessibility_enabled 1
sleep 15

note "an ordinary page"
ordinary() { home; start; open https://www.noviny.test/ 10; for _ in 1 2 3 4 5 6 7 8 9; do swipe; done; sleep 2; }
steady ordinary; screenshot ordinary
expect_page www.noviny.test/ "it opened"
expect_low "it scrolls freely"

note "Reels opened from a page"
reels() { home; start; open "https://www.noviny.test/znovu" 7; adb shell input tap $((W / 2)) $((H * 14 / 100)); sleep 7; }
steady reels; screenshot after-reels
expect_seen "www.instagram.com/reels/abc/" "Reels opened" "site=instagram.com page=VIDEO"
expect_page www.noviny.test/znovu "and the browser went back"
if service_log | grep -q "going back"; then ok "because of the guard"; else bad "the guard did nothing"; fi

for site in www.instagram.com/ x.com/home www.facebook.com/ www.linkedin.com/feed/ cz.pinterest.com/; do
  note "the feed at $site"
  feed() {
    home; start; open "https://$site" 4; swipe 500; sleep 1
    early=$(service_log | grep -c "back to the top")
    for _ in 1 2 3 4 5 6 7 8 9; do service_log | grep -q "back to the top" && break; swipe; done
    sleep 6
  }
  steady feed; screenshot feed
  if (( early )); then bad "a little scrolling is not fine"; else ok "a little scrolling is fine"; fi
  if service_log | grep -q "back to the top"; then ok "it went up"; else bad "it did not go up"; fi
  expect_top "it is at the top"
  sed "s/^/      page | /" "$LOG"; service_log | grep -E "up to|the top"
done

note "a profile is not a feed"
profile() { home; start; open https://www.instagram.com/kamarad/ 7; for _ in 1 2 3 4 5 6 7 8 9; do swipe; done; sleep 2; }
steady profile
expect_low "it scrolls freely"

note "a Short from a link in another app"
linked() { home; other_app; start; open https://www.youtube.com/shorts/one 14; }
steady linked; screenshot linked
expect_page www.youtube.com/shorts/one "it plays"
if service_log | grep -q "going back"; then bad "it was closed"; else ok "it was left alone"; fi
adb shell input tap $((W / 2)) $((H * 22 / 100)); sleep 5; screenshot next
expect_seen "www.youtube.com/shorts/two" "the next one opened" "site=youtube.com page=VIDEO player=CLOSE_NEXT"
expect_page www.youtube.com/shorts/one "and was closed"

# YouTube is the only guarded app in this image, so the app as a whole is the third choice.
whole() { # whole <place across the screen in sixths>
  adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 4
  adb logcat -c; adb shell input tap $((W * $1 / 6)) $((H * 84 / 100)); sleep 2; screenshot choice
}
note "YouTube only for searching"
whole 3; if service_log | grep -q "onlySearch=true"; then ok "it is set"; else bad "it is not set"; fi
offers() { home; start; open https://m.youtube.com/ 4; swipe 500; sleep 5; }
steady offers
if service_log | grep -q "back to the top"; then ok "the home page does not scroll"; else bad "the home page scrolls"; fi
expect_top "it is at the top"
results() {
  home; start; open "https://m.youtube.com/results?search_query=dort" 4; swipe 500; swipe 500; sleep 1
  early=$(service_log | grep -c "back to the top")
  for _ in 1 2 3 4 5 6 7 8 9; do service_log | grep -q "back to the top" && break; swipe; done
  sleep 6
}
steady results; screenshot results
if (( early )); then bad "the results do not scroll"; else ok "the results scroll"; fi
if service_log | grep -q "back to the top"; then ok "and end after a while"; else bad "the results are endless"; fi

note "YouTube closed as a whole"
home; start; open "https://m.youtube.com/watch?v=abc" 6
whole 5; if service_log | grep -q "closed=\[youtube.com\]"; then ok "it is set"; else bad "it is not set"; fi
start
# The first time Back may leave Chrome. It must not do so again and again.
for _ in 1 2; do
  adb shell input keyevent KEYCODE_HOME; sleep 2
  adb shell monkey -p $CHROME -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 8
done
screenshot tabs
if service_log | grep -q "going back: tab_switcher_button"; then ok "Chrome shows its tabs instead of the page"; else bad "the page left open was not recognised"; fi
if adb shell dumpsys activity activities | grep -m1 topResumedActivity | grep -q $CHROME; then ok "and can be used"; else bad "Chrome was left"; fi
fromlink() { home; start; open "https://www.noviny.test/pred" 7; open "https://m.youtube.com/watch?v=abc" 7; }
steady fromlink; screenshot closed-site
if service_log | grep -q "going back"; then ok "a link does not open it"; else bad "a link opens it"; fi
start; sleep 3   # a page that is not on screen says nothing
if [[ $(shown) == m.youtube.com* ]]; then bad "it is still on screen"; else ok "it is gone"; fi

note "TikTok"
tiktok() { home; start; open https://www.noviny.test/potom 7; open https://www.tiktok.com/foryou 7; }
steady tiktok
expect_seen "www.tiktok.com/foryou" "its feed opened" "site=tiktok.com page=SHOW"
if service_log | grep -q "going back"; then ok "and was closed"; else bad "it stayed"; fi
screenshot tiktok
if adb logcat -d -b crash | grep -q "$PKG"; then bad crash; adb logcat -d -b crash | tail -40; else ok "no crash"; fi

service_log | grep -oE 'looked in [0-9]+ ms' | sort -t' ' -k3 -n | awk '{v[NR]=$3} END {if (NR) print NR " looks, median " v[int((NR+1)/2)] " ms, worst " v[NR] " ms"}'
echo; if [[ $failures -eq 0 ]]; then echo "BROWSER TEST PASSED"; else echo "BROWSER TEST FAILED: $failures"; fi
exit $(( failures > 0 ))
