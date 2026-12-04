#!/bin/bash
# Whole-app release profiling suite for Arc over adb.
# Captures APK/DEX size, 5x cold start, Home idle redraw, Home + Library scroll gfxinfo,
# Player cover-swipe / lyrics / open-close atrace (via arc-bench.sh), memory PSS, and playback CPU.
#
# Usage:
#   SERIAL=<adb-serial> tools/bench/arc-profile.sh [label] [apk_path]
# Keep the phone awake, unlocked, and untouched while it runs (~2.5 min).
set -u

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$HERE/../.." && pwd)"
ADB_BIN="${ADB:-$HOME/Android/Sdk/platform-tools/adb}"
if [ -z "${SERIAL:-}" ]; then
  SERIAL="$($ADB_BIN devices | awk 'NR>1 && $2=="device"{print $1; exit}')"
fi
[ -n "$SERIAL" ] || { echo "profile: no adb device connected" >&2; exit 1; }
ADB="$ADB_BIN -s $SERIAL"
PKG="${PKG:-io.github.imaxray.arc}"
LABEL="${1:-$(git -C "$REPO_ROOT" rev-parse --short HEAD 2>/dev/null || echo run)}"
APK="${2:-$REPO_ROOT/app/build/outputs/apk/foss/release/app-foss-release.apk}"
OUT="${BENCH_OUT:-$HOME/arc-bench}/$(date +%Y%m%d-%H%M%S)-profile-$LABEL"
mkdir -p "$OUT"
REPORT="$OUT/profile-report.txt"
: > "$REPORT"

log() { echo "$@" | tee -a "$REPORT"; }
fail() { echo "profile: $*" >&2; exit 1; }

$ADB get-state >/dev/null 2>&1 || fail "phone not connected ($SERIAL)"
$ADB shell dumpsys power | grep -q "mWakefulness=Awake" || fail "screen is off: unlock the phone first"
$ADB shell dumpsys window | grep -q "isKeyguardShowing=true\|mDreamingLockscreen=true\|mCurrentFocus=.*NotificationShade" && fail "phone is locked: unlock it first"

MODEL="$($ADB shell getprop ro.product.model | tr -d '\r')"
ANDROID="$($ADB shell getprop ro.build.version.release | tr -d '\r')"
SDK="$($ADB shell getprop ro.build.version.sdk | tr -d '\r')"
VER="$($ADB shell dumpsys package "$PKG" | awk -F= '/versionName=/{print $2; exit}' | tr -d '\r')"
VCODE="$($ADB shell dumpsys package "$PKG" | awk '/versionCode=/{print $1; exit}' | cut -d= -f2 | tr -d '\r')"
LAUNCHER="$($ADB shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" | tail -1 | tr -d '\r')"
read -r W H < <($ADB shell wm size | awk -F'[ x]' '/Physical/{print $3, $4}')

log "=== Arc Whole-App Profile [$LABEL] ==="
log "Date: $(date -Iseconds)"
log "Device: $MODEL (Android $ANDROID, API $SDK, ${W}x${H})"
log "App: $PKG $VER ($VCODE) | Commit: $(git -C "$REPO_ROOT" rev-parse --short HEAD 2>/dev/null || echo unknown)"
log ""

# 1. APK & DEX size
if [ -f "$APK" ]; then
  APK_BYTES=$(stat -c%s "$APK")
  APK_MB=$(awk "BEGIN {printf \"%.2f\", $APK_BYTES / 1048576}")
  DEX_INFO=$(python3 - "$APK" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    dex = [i for i in z.infolist() if i.filename.endswith('.dex')]
    raw = sum(i.file_size for i in dex)
    comp = sum(i.compress_size for i in dex)
    print(f"{len(dex)} dex, {raw/1048576:.2f} MB uncompressed ({comp/1048576:.2f} MB zipped)")
PY
)
  log "1. APK & DEX"
  log "   APK: ${APK_MB} MB (${APK_BYTES} bytes)"
  log "   DEX: ${DEX_INFO}"
else
  log "1. APK & DEX: skipped (APK not found at $APK)"
fi
log ""

# 2. Cold start (5 runs)
log "2. Cold Start (5 runs, force-stop -> am start -W)"
COLD_TOTALS=()
for i in 1 2 3 4 5; do
  $ADB shell am force-stop "$PKG"
  sleep 1.2
  START_OUT="$($ADB shell am start -W -n "$LAUNCHER" 2>/dev/null | tr -d '\r')"
  TOTAL_MS="$(echo "$START_OUT" | awk '/TotalTime:/{print $2}')"
  WAIT_MS="$(echo "$START_OUT" | awk '/WaitTime:/{print $2}')"
  [ -n "$TOTAL_MS" ] && COLD_TOTALS+=("$TOTAL_MS")
  log "   run $i: TotalTime=${TOTAL_MS:-?} ms, WaitTime=${WAIT_MS:-?} ms"
  sleep 2
done
COLD_SUMMARY=$(python3 - "${COLD_TOTALS[@]}" <<'PY'
import statistics, sys
vals = [int(x) for x in sys.argv[1:] if x.isdigit()]
if vals:
    print(f"median {statistics.median(vals):.0f} ms (min {min(vals)}, max {max(vals)})")
else:
    print("no data")
PY
)
log "   -> Cold start: $COLD_SUMMARY"
log ""

# 3. Home idle redraw (5 s at rest)
log "3. Home Idle Redraw (5 s at rest, screen on, Home visible)"
sleep 2
$ADB shell dumpsys gfxinfo "$PKG" reset >/dev/null
sleep 5
IDLE_FRAMES="$($ADB shell dumpsys gfxinfo "$PKG" | awk '/Total frames rendered:/{print $4; exit}' | tr -d '\r')"
IDLE_JANK="$($ADB shell dumpsys gfxinfo "$PKG" | awk '/Janky frames:/{print $3, $4; exit}' | tr -d '\r')"
log "   5 s idle: ${IDLE_FRAMES:-0} frames rendered (janky: ${IDLE_JANK:-0})"
log ""

# Helper for scroll gfxinfo
swipes() {
  local y1=$((H * 76 / 100)) y2=$((H * 22 / 100)) x=$((W / 2))
  for _ in 1 2 3 4 5 6; do $ADB shell input swipe $x $y1 $x $y2 120; sleep 0.45; done
  for _ in 1 2 3 4 5 6; do $ADB shell input swipe $x $y2 $x $y1 120; sleep 0.45; done
}

measure_scroll() {
  local name="$1"
  sleep 1.5
  $ADB shell dumpsys gfxinfo "$PKG" reset >/dev/null
  swipes
  swipes
  local gfx="$($ADB shell dumpsys gfxinfo "$PKG" | tr -d '\r')"
  local line
  line=$(python3 - "$gfx" <<'PY'
import re, sys
t = sys.argv[1]
def g(pat):
    m = re.search(pat, t)
    return m.group(1) if m else "?"
total = g(r"Total frames rendered:\s*(\d+)")
jank = g(r"Janky frames:\s*([^\n]+)")
p50 = g(r"50th percentile:\s*(\d+ms)")
p90 = g(r"90th percentile:\s*(\d+ms)")
p95 = g(r"95th percentile:\s*(\d+ms)")
p99 = g(r"99th percentile:\s*(\d+ms)")
slow_ui = g(r"Number Slow UI thread:\s*(\d+)")
missed = g(r"Number Frame deadline missed:\s*(\d+)")
print(f"frames={total}, janky={jank}, p50={p50}, p90={p90}, p95={p95}, p99={p99}, slowUI={slow_ui}, missed={missed}")
PY
)
  log "   $name: $line"
}

tap_text() {
  local target="$1"
  for _ in 1 2 3; do
    $ADB shell rm -f /sdcard/arc-prof-ui.xml
    $ADB shell uiautomator dump --windows /sdcard/arc-prof-ui.xml >/dev/null 2>&1
    $ADB exec-out cat /sdcard/arc-prof-ui.xml > "$OUT/ui.xml" 2>/dev/null
    grep -q "<hierarchy" "$OUT/ui.xml" && break
    sleep 1
  done
  local xy
  xy=$(python3 - "$OUT/ui.xml" "$PKG" "$target" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if n.get("package") == sys.argv[2] and n.get("text") == sys.argv[3]:
        a = list(map(int, re.findall(r"\d+", n.get("bounds", ""))))
        if len(a) == 4:
            print((a[0]+a[2])//2, (a[1]+a[3])//2)
            break
PY
)
  if [ -n "$xy" ]; then
    $ADB shell input tap $xy
    return 0
  fi
  return 1
}

# 4. Home & Library scroll
log "4. Scroll Smoothness (24 fast swipes each, dumpsys gfxinfo)"
measure_scroll "Home"

$ADB shell am force-stop "$PKG"
sleep 1
$ADB shell am start -a com.metrolist.music.action.LIBRARY -n "$LAUNCHER" >/dev/null
sleep 3.5
measure_scroll "Library (initial)"
if tap_text "Songs"; then sleep 1.2; measure_scroll "Library Songs"; fi
if tap_text "Playlists"; then sleep 1.2; measure_scroll "Library Playlists"; fi
if tap_text "Albums"; then sleep 1.2; measure_scroll "Library Albums"; fi
log ""

is_arc_playing() {
  $ADB shell dumpsys media_session | grep -A12 "package=$PKG" | grep -q "state=PLAYING\|state=3"
}

toggle_arc_mini_play() {
  $ADB shell am start -n "$LAUNCHER" >/dev/null
  sleep 1.5
  $ADB shell rm -f /sdcard/arc-prof-ui.xml
  $ADB shell uiautomator dump --windows /sdcard/arc-prof-ui.xml >/dev/null 2>&1
  $ADB exec-out cat /sdcard/arc-prof-ui.xml > "$OUT/ui-play.xml" 2>/dev/null
  local xy
  xy=$(python3 - "$OUT/ui-play.xml" "$H" "$PKG" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
h = int(sys.argv[2])
pkg = sys.argv[3]
wide = []
for n in root.iter("node"):
    if n.get("package") != pkg or n.get("clickable") != "true":
        continue
    a = list(map(int, re.findall(r"\d+", n.get("bounds", ""))))
    if len(a) == 4 and a[2] - a[0] > 600 and 140 <= a[3] - a[1] <= 260 and a[1] > h * 0.7:
        wide.append(a)
if wide:
    b = min(wide, key=lambda r: r[1])
    # Mini-player cover sits on the left; tapping it toggles play/pause.
    print(b[0] + (b[3] - b[1]) // 2, (b[1] + b[3]) // 2)
PY
)
  [ -n "$xy" ] && $ADB shell input tap $xy
}

# 5. Player benchmark (cover swipes, lyrics open/drag, player open/close)
# Optional: set BENCH_SONG_ID=<youtube_video_id> to load a pinned reference track with dense synced lyrics.
log "5. Player & Lyrics (atrace via arc-bench.sh)"
STARTED_BY_PROFILE=0
if [ -n "${BENCH_SONG_ID:-}" ]; then
  log "   loading pinned reference track: https://music.youtube.com/watch?v=$BENCH_SONG_ID"
  $ADB shell am start -a android.intent.action.VIEW -d "https://music.youtube.com/watch?v=$BENCH_SONG_ID" "$PKG" >/dev/null
  sleep 5
  is_arc_playing && STARTED_BY_PROFILE=1
elif ! is_arc_playing; then
  toggle_arc_mini_play
  sleep 2.5
  is_arc_playing && STARTED_BY_PROFILE=1
fi
BENCH_DESC="$($ADB shell dumpsys media_session | grep -A20 "package=$PKG" | grep -m1 -o "description=[^,]*" | tr -d '\r')"
log "   active track: ${BENCH_DESC:-unknown}"
if SERIAL="$SERIAL" PKG="$PKG" BENCH_OUT="$OUT" "$HERE/arc-bench.sh" "${LABEL}-main" > "$OUT/bench-main.txt" 2>&1; then
  sed 's/^/   /' "$OUT/bench-main.txt" | tee -a "$REPORT"
else
  log "   arc-bench (main) failed — see $OUT/bench-main.txt"
  tail -n 5 "$OUT/bench-main.txt" | sed 's/^/   /' | tee -a "$REPORT"
fi
if SERIAL="$SERIAL" PKG="$PKG" MODE=openclose BENCH_OUT="$OUT" "$HERE/arc-bench.sh" "${LABEL}-openclose" > "$OUT/bench-openclose.txt" 2>&1; then
  sed 's/^/   /' "$OUT/bench-openclose.txt" | tee -a "$REPORT"
else
  log "   arc-bench (openclose) failed — see $OUT/bench-openclose.txt"
  tail -n 5 "$OUT/bench-openclose.txt" | sed 's/^/   /' | tee -a "$REPORT"
fi
log ""

# 6. Memory snapshot
log "6. Memory (dumpsys meminfo)"
MEM="$($ADB shell dumpsys meminfo "$PKG" | tr -d '\r')"
echo "$MEM" > "$OUT/meminfo.txt"
python3 - "$MEM" <<'PY' | tee -a "$REPORT"
import re, sys
t = sys.argv[1]
def kb(label):
    m = re.search(rf"^\s*{re.escape(label)}:\s*(\d+)", t, re.M)
    return f"{int(m.group(1))/1024:.1f} MB" if m else "?"
m_tot = re.search(r"TOTAL PSS:\s*(\d+)", t)
tot = f"{int(m_tot.group(1))/1024:.1f} MB" if m_tot else "?"
views = re.search(r"Views:\s*(\d+)", t)
acts = re.search(r"Activities:\s*(\d+)", t)
print(f"   Total PSS={tot} | Java={kb('Java Heap')} | Native={kb('Native Heap')} | Graphics={kb('Graphics')} | Code={kb('Code')} | Stack={kb('Stack')}")
print(f"   Views={views.group(1) if views else '?'} | Activities={acts.group(1) if acts else '?'}")
PY
log ""

# 7. Playback CPU & thread count (active background playback on Home screen)
log "7. Playback CPU & Threads"
PID="$($ADB shell pidof "$PKG" | awk '{print $1}' | tr -d '\r')"
if [ -n "$PID" ]; then
  if ! is_arc_playing; then
    toggle_arc_mini_play
    sleep 2.5
  fi
  PLAY_STATE="$(is_arc_playing && echo PLAYING || echo PAUSED)"
  $ADB shell input keyevent KEYCODE_HOME
  sleep 2
  CPU_BG="$(python3 - "$ADB_BIN" "$SERIAL" "$PID" "$PLAY_STATE" <<'PY'
import subprocess, sys, time
adb, serial, pid, state = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
def read_stat():
    s = subprocess.check_output([adb, "-s", serial, "shell", f"cat /proc/{pid}/stat; cat /proc/uptime; ls /proc/{pid}/task | wc -l"], text=True).strip().splitlines()
    after = s[0].rsplit(")", 1)[1].split()
    utime, stime = int(after[11]), int(after[12])
    uptime = float(s[1].split()[0])
    threads = int(s[2].strip())
    return utime + stime, uptime, threads
t0, u0, th0 = read_stat()
time.sleep(10)
t1, u1, th1 = read_stat()
hz = 100.0
dt = max(u1 - u0, 0.1)
cpu_pct = ((t1 - t0) / hz) / dt * 100.0
print(f"background {state} (10 s): {cpu_pct:.2f}% of 1 core (delta_ticks={t1-t0}, threads={th1})")
PY
)"
  log "   $CPU_BG"
  if [ "$STARTED_BY_PROFILE" = 1 ]; then
    $ADB shell cmd media_session dispatch pause >/dev/null 2>&1
  fi
else
  log "   process not running"
fi
log ""
log "Saved full outputs to: $OUT"
