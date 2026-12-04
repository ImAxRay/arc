#!/bin/bash
# Scripted player benchmark on a phone over adb: 6 cover swipes (3 next, 3 back), lyrics open + drags + close,
# all under atrace, then a short copyable report. Keep the phone unlocked and don't touch it while it runs (~45 s).
# usage: tools/bench/arc-bench.sh [label]     env: SERIAL (adb serial), PKG (app id), MODE=openclose (only 5x close + open)
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
ADB="${ADB:-$HOME/Android/Sdk/platform-tools/adb} -s ${SERIAL:-adb-34011FDH20077Z-Y8cyD0._adb-tls-connect._tcp}"
PKG="${PKG:-io.github.imaxray.arc}"
LABEL="${1:-run}"
OUT="${BENCH_OUT:-$HOME/arc-bench}/$(date +%Y%m%d-%H%M%S)-$LABEL"
mkdir -p "$OUT"
ACTIONS="$OUT/actions.txt"
: > "$ACTIONS"

fail() { echo "bench: $*" >&2; exit 1; }
uptime_s() { $ADB shell cat /proc/uptime | cut -d' ' -f1; }
mark() { echo "$(uptime_s) $*" >> "$ACTIONS"; }
# the old file is removed first, so a dump that fails can't be read as the screen from before
# right after a cold start the dump can fail for a few seconds, so it is tried a few times
dump_ui() {
  for _ in 1 2 3 4; do
    $ADB shell rm -f /sdcard/arc-bench-ui.xml
    $ADB shell uiautomator dump --windows /sdcard/arc-bench-ui.xml >/dev/null 2>&1
    $ADB exec-out cat /sdcard/arc-bench-ui.xml > "$OUT/ui.xml" 2>/dev/null
    grep -q "<hierarchy" "$OUT/ui.xml" && return
    sleep 2
  done
  fail "screen dump failed (uiautomator)"
}

$ADB get-state >/dev/null 2>&1 || fail "phone not connected"
$ADB shell dumpsys power | grep -q "mWakefulness=Awake" || fail "screen is off: unlock the phone first"
$ADB shell dumpsys window | grep -q "isKeyguardShowing=true\|mDreamingLockscreen=true\|mCurrentFocus=.*NotificationShade" && fail "phone is locked: unlock it first"
read -r W H < <($ADB shell wm size | awk -F'[ x]' '/Physical/{print $3, $4}')

LAUNCHER=$($ADB shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" | tail -1)
$ADB shell am start -n "$LAUNCHER" >/dev/null
sleep 2
WAS_PAUSED=0
$ADB shell dumpsys media_session | grep -A3 "package=$PKG" | grep -q "state=PLAYING" || WAS_PAUSED=1
# right after a cold start the session may not take the first play yet, and a paused run measures less work
if [ $WAS_PAUSED = 1 ]; then
  for _ in 1 2 3 4 5; do
    $ADB shell cmd media_session dispatch play
    sleep 2
    $ADB shell dumpsys media_session | grep -A12 "package=$PKG" | grep -q "state=PLAYING\|state=3" && break
  done
  $ADB shell dumpsys media_session | grep -A12 "package=$PKG" | grep -q "state=PLAYING\|state=3" || fail "playback didn't start"
fi

MINI=""
# Open the player from the mini player if it isn't open yet, then find the lyrics button (middle of the bottom row of five).
dump_ui
LYRICS=$(python3 -I "$HERE/ui_find.py" "$OUT/ui.xml" "$H" "$PKG" lyrics)
if [ -z "$LYRICS" ]; then
  MINI=$(python3 -I "$HERE/ui_find.py" "$OUT/ui.xml" "$H" "$PKG" mini)
  [ -n "$MINI" ] || fail "can't find the mini player or the player (see $OUT/ui.xml)"
  $ADB shell input tap $MINI
  sleep 2
  dump_ui
  LYRICS=$(python3 -I "$HERE/ui_find.py" "$OUT/ui.xml" "$H" "$PKG" lyrics)
  [ -n "$LYRICS" ] || fail "player opened but no lyrics button found (see $OUT/ui.xml)"
fi
SONG_BEFORE=$($ADB shell dumpsys media_session | grep -A20 "package=$PKG" | grep -m1 -o "description=[^,]*")
PID=$($ADB shell pidof "$PKG")
# uiautomator turns accessibility on for a moment; let Compose's semantics settle before measuring
sleep 3

$ADB exec-out atrace -t 50 -b 32768 -a "$PKG" gfx view dalvik am > "$OUT/trace.txt" 2>&1 &
TRACE=$!
sleep 2
if [ "${MODE:-}" = openclose ]; then
  for i in 1 2 3 4 5; do
    mark "player close"
    $ADB shell input keyevent KEYCODE_BACK
    sleep 2.5
    mark "player open"
    $ADB shell input tap ${MINI:-$((W / 2)) $((H * 87 / 100))}
    sleep 2.5
  done
  mark "end"
else
CY=$((W / 2))
for dir in next next next back back back; do
  mark "swipe $dir"
  if [ $dir = next ]; then $ADB shell input swipe $((W * 85 / 100)) $CY $((W * 15 / 100)) $CY 140
  else $ADB shell input swipe $((W * 15 / 100)) $CY $((W * 85 / 100)) $CY 140; fi
  sleep 2.5
done
mark "lyrics open"
$ADB shell input tap $LYRICS
sleep 2.5
for i in 1 2 3 4 5 6; do
  mark "lyrics drag"
  $ADB shell input swipe $((W / 2)) $((H * 60 / 100)) $((W / 2)) $((H * 35 / 100)) 400
  $ADB shell input swipe $((W / 2)) $((H * 35 / 100)) $((W / 2)) $((H * 60 / 100)) 400
  sleep 0.3
done
sleep 1
mark "lyrics close"
$ADB shell input tap $LYRICS
sleep 2
mark "player close"
$ADB shell input keyevent KEYCODE_BACK
sleep 2.5
mark "player open"
$ADB shell input tap ${MINI:-$((W / 2)) $((H * 87 / 100))}
sleep 2.5
mark "end"
fi
wait $TRACE
SONG_AFTER=$($ADB shell dumpsys media_session | grep -A20 "package=$PKG" | grep -m1 -o "description=[^,]*")
[ $WAS_PAUSED = 1 ] && $ADB shell cmd media_session dispatch pause

python3 -I "$HERE/bench_report.py" "$OUT/trace.txt" "$PID" "$ACTIONS" "$LABEL" | tee "$OUT/report.txt"
gzip -f "$OUT/trace.txt"
[ "$SONG_BEFORE" = "$SONG_AFTER" ] || echo "note: song changed over the run ($SONG_BEFORE -> $SONG_AFTER): a swipe was missed or doubled" | tee -a "$OUT/report.txt"
echo "files: $OUT"
