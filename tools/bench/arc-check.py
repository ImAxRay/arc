#!/usr/bin/env python3
"""Scripted check of Arc on the emulator: playback by link, queue skips, spam taps, a UI tour and the
stress songs. Prints one PASS/WARN/FAIL line per check; details go to the log file.

Usage: python3 -I tools/bench/arc-check.py [--quick] [--songs FILE] [--log FILE]
Emulator by default. --phone allows a real phone (ARC_SERIAL=its serial): it must be unlocked, media volume is set
to 1 for the run and restored, and the UI tour is skipped if the phone locks meanwhile.
"""
import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "io.github.imaxray.arc"
SERIAL = os.environ.get("ARC_SERIAL", "emulator-5554")
ADB = [os.path.expanduser("~/Android/Sdk/platform-tools/adb"), "-s", SERIAL]
HERE = os.path.dirname(os.path.abspath(__file__))

results = []
log_file = None


def log(msg):
    if log_file:
        log_file.write(msg + "\n")
        log_file.flush()


def adb(*args, timeout=30):
    out = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=timeout)
    return out.stdout


def shell(cmd, timeout=30):
    return adb("shell", cmd, timeout=timeout)


def report(status, name, detail=""):
    line = f"{status:4} {name}" + (f"  ({detail})" if detail else "")
    results.append((status, name))
    print(line, flush=True)
    log(line)


def session():
    """(state, title, position_ms) of Arc's first media session, or (None, None, None)."""
    out = shell("dumpsys media_session")
    pkg = None
    state = title = pos = None
    for line in out.splitlines():
        m = re.search(r"package=(\S+)", line)
        if m:
            if pkg == PKG and state:
                break
            pkg = m.group(1)
            continue
        if pkg != PKG:
            continue
        m = re.search(r"state=PlaybackState \{state=(\w+)\(\d+\), position=(\d+)", line)
        if m and state is None:
            state, pos = m.group(1), int(m.group(2))
        m = re.search(r"metadata: size=\d+, description=(.*)", line)
        if m and title is None:
            title = m.group(1).strip()
    return state, title, pos


def wait_for(pred, timeout, step=0.25):
    start = time.time()
    while time.time() - start < timeout:
        s = session()
        if pred(*s):
            return time.time() - start, s
        time.sleep(step)
    return None, session()


def alive():
    return shell(f"pidof {PKG}").strip() != ""


def launcher():
    out = shell(f"cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {PKG}")
    return out.strip().splitlines()[-1].strip()


def open_link(url):
    shell(f"am start -a android.intent.action.VIEW -d '{url}' -p {PKG}")


def watch(vid, extra=""):
    return f"https://music.youtube.com/watch?v={vid}{extra}"


def dispatch(key):
    shell(f"cmd media_session dispatch {key}")


def dump_ui():
    for _ in range(4):
        shell("uiautomator dump --windows /sdcard/arc-check-ui.xml")
        local = os.path.join(os.environ.get("TMPDIR", "/tmp"), f"arc-check-ui-{os.getpid()}.xml")
        adb("pull", "/sdcard/arc-check-ui.xml", local)
        try:
            return ET.parse(local)
        except (ET.ParseError, FileNotFoundError):
            time.sleep(1)
    return None


def nodes(tree):
    out = []
    if tree is None:
        return out
    for n in tree.iter("node"):
        if n.get("package") != PKG:
            continue
        b = list(map(int, re.findall(r"\d+", n.get("bounds", "0 0 0 0"))))
        out.append((n, b))
    return out


def locked():
    win = shell("dumpsys window")
    return bool(re.search(r"(isKeyguardShowing|mShowingLockscreen|mDreamingLockscreen)=true", win))


def music_volume():
    m = re.search(r"volume is (\d+)", shell("cmd media_session volume --stream 3 --get"))
    return int(m.group(1)) if m else None


def tap(x, y):
    shell(f"input tap {x} {y}")


def ui_find(what, height=2400):
    tree = dump_ui()
    if tree is None:
        return None
    local = os.path.join(os.environ.get("TMPDIR", "/tmp"), f"arc-check-ui-{os.getpid()}.xml")
    out = subprocess.run([sys.executable, "-I", os.path.join(HERE, "ui_find.py"), local, str(height), PKG, what],
                         capture_output=True, text=True).stdout.split()
    return tuple(map(int, out)) if len(out) == 2 else None


def ensure_playing(timeout=20):
    t, s = wait_for(lambda st, ti, p: st == "PLAYING", 2)
    if t is None:
        dispatch("play")
        t, s = wait_for(lambda st, ti, p: st == "PLAYING", timeout)
    return t is not None


# ---- checks ----

def check_cold_start():
    shell(f"am force-stop {PKG}")
    time.sleep(1)
    out = shell(f"am start -W -n {launcher()}")
    m = re.search(r"TotalTime: (\d+)", out)
    ms = int(m.group(1)) if m else None
    log(out)
    if ms is None:
        report("FAIL", "cold start", "no TotalTime")
    else:
        report("PASS" if ms < 3000 else "WARN", "cold start", f"{ms} ms")
    time.sleep(4)
    report("PASS" if alive() else "FAIL", "alive 4 s after cold start")


def check_link_cold(vid, expect):
    shell(f"am force-stop {PKG}")
    time.sleep(1)
    t0 = time.time()
    open_link(watch(vid))
    # A restored queue can show first, so wait for the linked song itself.
    t, s = wait_for(lambda st, ti, p: st == "PLAYING" and expect in (ti or "") and p is not None and p > 0, 25)
    if t is None:
        report("FAIL", "link on a closed app plays", f"state={s[0]} title={s[1]}")
    else:
        report("PASS", "link on a closed app plays", f"{time.time() - t0:.1f} s to sound, {s[1]}")
    return s[1]


def check_link_warm(vid, old_title):
    ensure_playing()
    t0 = time.time()
    open_link(watch(vid))
    t, s = wait_for(lambda st, ti, p: st == "PLAYING" and ti and ti != old_title, 20)
    if t is None:
        report("FAIL", "link while a song plays switches song", f"still {s[1]} ({s[0]})")
    else:
        report("PASS", "link while a song plays switches song", f"{time.time() - t0:.1f} s, {s[1]}")
    return s[1]


def check_pause_play():
    ensure_playing()
    dispatch("pause")
    t1, _ = wait_for(lambda st, ti, p: st == "PAUSED", 5)
    dispatch("play")
    t2, _ = wait_for(lambda st, ti, p: st == "PLAYING", 8)
    ok = t1 is not None and t2 is not None
    report("PASS" if ok else "FAIL", "media-key pause and play",
           f"pause {t1 and round(t1 * 1000)} ms, play {t2 and round(t2 * 1000)} ms")


def check_radio_skips(vid, skips):
    open_link(watch(vid, f"&list=RDAMVM{vid}"))
    t, s = wait_for(lambda st, ti, p: st == "PLAYING" and p and p > 0, 25)
    if t is None:
        report("FAIL", "radio link plays", f"state={s[0]}")
        return
    titles = [s[1]]
    times = []
    failed = 0
    for _ in range(skips):
        prev = titles[-1]
        t0 = time.time()
        dispatch("next")
        t, s = wait_for(lambda st, ti, p: st == "PLAYING" and ti and ti != prev, 12, step=0.1)
        if t is None:
            failed += 1
            log(f"skip from {prev} failed: {s}")
        else:
            times.append(time.time() - t0)
            titles.append(s[1])
        time.sleep(2)
    detail = "skip ms " + ", ".join(str(round(x * 1000)) for x in times)
    report("PASS" if failed == 0 else "FAIL", f"radio: {skips} next skips", detail + (f", {failed} failed" if failed else ""))
    # Previous restarts the song after ~3 s of play, so press it right after a skip.
    expect = session()[1]
    dispatch("next")
    t, _ = wait_for(lambda st, ti, p: ti and ti != expect, 8, step=0.1)
    if t is not None:
        time.sleep(0.5)
        dispatch("previous")
        t, s = wait_for(lambda st, ti, p: ti == expect, 6, step=0.1)
        report("PASS" if t is not None else "FAIL", "previous goes back to the last song", s[1] or "")


def check_next_spam(n=8):
    ensure_playing()
    for _ in range(n):
        dispatch("next")
        time.sleep(0.25)
    t, s = wait_for(lambda st, ti, p: st == "PLAYING" and p is not None and p > 300, 20)
    ok = t is not None and alive()
    report("PASS" if ok else "FAIL", f"{n} fast next presses then plays", f"{s[0]}, {s[1]}")


def check_pause_spam(n=20):
    ensure_playing()
    for _ in range(n):
        dispatch("play-pause")
        time.sleep(0.15)
    time.sleep(1.5)
    st = session()[0]
    expected = "PLAYING" if n % 2 == 0 else "PAUSED"
    report("PASS" if st == expected else "FAIL", f"{n} fast play-pause presses end in the right state", f"got {st}, want {expected}")
    ensure_playing()


def check_ui_tour():
    shell("input keyevent KEYCODE_WAKEUP")
    time.sleep(1)
    if locked():
        report("WARN", "UI tour skipped", "device is locked")
        return
    shell(f"am start -n {launcher()}")
    time.sleep(2)
    mini = ui_find("mini")
    if not mini:
        report("FAIL", "UI: mini player found")
        return
    tap(*mini)
    time.sleep(2)
    lyr = ui_find("lyrics")
    report("PASS" if lyr else "FAIL", "UI: player opens from the mini player")
    if lyr:
        tap(*lyr)
        time.sleep(4)
        texts = [n.get("text") for n, b in nodes(dump_ui()) if (n.get("text") or "").strip()]
        lines = [t for t in texts if len(t) > 3]
        report("PASS" if len(lines) >= 5 else "WARN", "UI: lyrics show lines", f"{len(lines)} text lines")
        log("lyrics sample: " + " | ".join(lines[:6]))
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1)
    shell("input keyevent KEYCODE_BACK")
    time.sleep(1.5)
    tree = dump_ui()
    # Bottom tabs: clickable cells inside the pill at the bottom; top icons: clickable squares in the top bar.
    tabs = sorted({(b[0], b[1], b[2], b[3]) for n, b in nodes(tree)
                   if n.get("clickable") == "true" and b[1] > 2100 and 100 < b[2] - b[0] < 200 and b[3] - b[1] > 100})
    tops = sorted({(b[0], b[1], b[2], b[3]) for n, b in nodes(tree)
                   if n.get("clickable") == "true" and b[3] < 320 and 100 < b[2] - b[0] < 180})
    log(f"tabs={tabs} tops={tops}")
    crashed = []
    for i, b in enumerate(tabs):
        tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
        time.sleep(2.5)
        if not alive():
            crashed.append(f"tab {i + 1}")
            shell(f"am start -n {launcher()}")
            time.sleep(3)
    if tabs:
        tap((tabs[0][0] + tabs[0][2]) // 2, (tabs[0][1] + tabs[0][3]) // 2)
        time.sleep(2)
    for i, b in enumerate(tops):
        tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
        time.sleep(2.5)
        if not alive():
            crashed.append(f"top icon {i + 1}")
            shell(f"am start -n {launcher()}")
            time.sleep(3)
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1.5)
    report("PASS" if tabs and not crashed else "FAIL", f"UI: {len(tabs)} tabs and {len(tops)} top icons open",
           ", ".join(crashed) if crashed else "")


def check_background():
    ensure_playing()
    shell("input keyevent KEYCODE_HOME")
    time.sleep(5)
    st = session()[0]
    shell(f"am start -n {launcher()}")
    time.sleep(2)
    report("PASS" if st == "PLAYING" and alive() else "FAIL", "keeps playing in the background", st or "")


def check_songs(path):
    rows = []
    for line in open(path, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = [p.strip() for p in line.split("|")]
        rows.append((parts[0], parts[1] if len(parts) > 1 else "", parts[2] if len(parts) > 2 else ""))
    last = session()[1]
    for vid, label, checks in rows:
        t0 = time.time()
        open_link(watch(vid))
        t, s = wait_for(lambda st, ti, p: st == "PLAYING" and ti and ti != last and p is not None and p > 0, 25, step=0.1)
        name = f"song {vid} {label.split(':')[0]}"
        if t is None:
            report("FAIL", name, f"did not start ({s[0]}, {s[1]})")
            continue
        start_s = time.time() - t0
        last = s[1]
        detail = [f"{start_s:.1f} s", s[1]]
        status = "PASS"
        m = re.search(r"min_pos=(\d+)", checks)
        if m:
            want = int(m.group(1)) * 1000
            t2, s2 = wait_for(lambda st, ti, p: p is not None and p >= want, 12)
            if t2 is None:
                status = "FAIL"
                detail.append(f"position {s2[2]} ms < {want} ms (skip did not happen)")
            else:
                detail.append(f"skipped to {s2[2] // 1000} s")
        else:
            p0 = s[2]
            time.sleep(4)
            p1 = session()[2]
            if p1 is None or p0 is None or p1 <= p0:
                status = "FAIL"
                detail.append(f"position stuck {p0} -> {p1}")
        if "advances" in checks:
            t3, s3 = wait_for(lambda st, ti, p: ti and ti != last and st == "PLAYING", 60, step=0.5)
            if t3 is None:
                status = "WARN" if status == "PASS" else status
                detail.append("no next song after the end")
            else:
                detail.append(f"next song: {s3[1]}")
                last = s3[1]
        report(status, name, ", ".join(detail))


def check_logs(since_marker):
    crash = adb("logcat", "-b", "crash", "-d", "-v", "brief", timeout=30)
    ours = [l for l in crash.splitlines() if PKG in l or "FATAL" in l]
    main = adb("logcat", "-d", "-v", "brief", "-T", since_marker, timeout=60) if since_marker else ""
    anr = [l for l in main.splitlines() if f"ANR in {PKG}" in l]
    strict = [l for l in main.splitlines() if "Davey!" in l]
    log("crash buffer:\n" + "\n".join(ours[:200]))
    log("ANR lines:\n" + "\n".join(anr))
    report("PASS" if not ours else "FAIL", "no crashes in the crash log", f"{len(ours)} lines" if ours else "")
    report("PASS" if not anr else "FAIL", "no ANRs", f"{len(anr)}" if anr else "")
    report("PASS" if len(strict) < 5 else "WARN", "few very long frames (Davey)", f"{len(strict)}")
    gfx = shell(f"dumpsys gfxinfo {PKG}")
    m1 = re.search(r"Total frames rendered: (\d+)", gfx)
    m2 = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", gfx)
    m3 = re.search(r"99th percentile: (\d+)ms", gfx)
    if m1 and m2:
        report("INFO", "frames", f"{m1.group(1)} drawn, {m2.group(1)} janky ({m2.group(2)}%), 99th {m3 and m3.group(1)} ms")


def main():
    global log_file
    ap = argparse.ArgumentParser()
    ap.add_argument("--quick", action="store_true", help="skip the stress songs")
    ap.add_argument("--songs", default=os.path.join(HERE, "stress-songs.txt"))
    ap.add_argument("--log", default=os.path.expanduser("~/arc-bench/arc-check.log"))
    ap.add_argument("--phone", action="store_true", help="allow a real phone (it gets taps and plays songs)")
    args = ap.parse_args()
    if not SERIAL.startswith("emulator-") and not args.phone:
        sys.exit("arc-check drives the device with taps: emulator only, or pass --phone with ARC_SERIAL set")
    if SERIAL not in adb_devices():
        sys.exit(f"{SERIAL} is not connected")
    if PKG not in shell(f"pm list packages {PKG}"):
        sys.exit(f"{PKG} is not installed on {SERIAL}")
    os.makedirs(os.path.dirname(args.log), exist_ok=True)
    log_file = open(args.log, "w", encoding="utf-8")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    old_volume = None
    if args.phone:
        shell("input keyevent KEYCODE_WAKEUP")
        if locked():
            sys.exit("the phone is locked: unlock it and run again")
        old_volume = music_volume()
        # 1, not 0: Arc pauses on mute
        shell("cmd media_session volume --stream 3 --set 1")
    else:
        shell("settings put system accelerometer_rotation 0")
    adb("logcat", "-b", "crash", "-c")
    marker = time.strftime("%m-%d %H:%M:%S.000")
    shell(f"dumpsys gfxinfo {PKG} reset")
    version = re.search(r"versionName=(\S+)", shell(f"dumpsys package {PKG}"))
    print(f"Arc {version.group(1) if version else '?'} on {SERIAL}, log {args.log}", flush=True)

    steps = [
        check_cold_start,
        lambda: check_link_warm("3_g2un5M350", check_link_cold("jYcqdB72Cfs", "SAPSAN")),
        check_pause_play,
        # Despacito's id is a music video: its radio checks that songs-only radio keeps a full queue.
        lambda: check_radio_skips("kJQP7kiw5Fk", 4),
        check_next_spam,
        check_pause_spam,
        check_ui_tour,
        check_background,
    ]
    if not args.quick:
        steps.append(lambda: check_songs(args.songs))
    for step in steps:
        try:
            step()
        except Exception as e:  # keep going: one broken step must not hide the others
            report("FAIL", f"step error {getattr(step, '__name__', 'step')}", repr(e))
        if not alive():
            report("FAIL", "app died", "restarting")
            shell(f"am start -n {launcher()}")
            time.sleep(4)
    check_logs(marker)
    if args.phone:
        dispatch("pause")
        if old_volume is not None:
            shell(f"cmd media_session volume --stream 3 --set {old_volume}")
    fails = sum(1 for s, _ in results if s == "FAIL")
    warns = sum(1 for s, _ in results if s == "WARN")
    print(f"\n{len(results)} checks: {fails} failed, {warns} warnings", flush=True)
    sys.exit(1 if fails else 0)


def adb_devices():
    return adb("devices")


if __name__ == "__main__":
    main()
