"""Reads an atrace text dump of Arc's main thread plus the bench's action log and prints a short report per action:
UI-thread frame times, frames over the refresh budget, recompose time, and which probed scopes recomposed (R:name
markers from a temporary probe build, if any). usage: bench_report.py trace.txt pid actions.txt label"""
import re
import statistics
import sys
from collections import Counter

trace, pid, actions_path, label = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
mark = re.compile(r"^\s*\S+-(\d+)\s+\(\s*\d+\).*?\s(\d+\.\d+): tracing_mark_write: ([BE])\|(\d+)\|?(.*)")

frames = []  # (start, ms, recompose ms, forgotten ms, remembered ms, Counter of probes)
inputs = []
stack = []
for line in open(trace, errors="ignore"):
    m = mark.match(line)
    if not m or m[1] != pid:
        continue
    ts = float(m[2])
    if m[3] == "B":
        stack.append([m[5].strip(), ts, Counter(), Counter()])
        continue
    if not stack:
        continue
    name, t0, sums, probes = stack.pop()
    ms = (ts - t0) * 1000
    for key in ("Recomposer:recompose", "Compose:onForgotten", "Compose:onRemembered"):
        if name == key:
            sums[key] += ms
    if name.startswith("R:"):
        probes[name[2:]] += 1
    if stack:
        stack[-1][2].update(sums)
        stack[-1][3].update(probes)
    elif name.startswith("Choreographer#doFrame"):
        frames.append((t0, ms, sums["Recomposer:recompose"], sums["Compose:onForgotten"], sums["Compose:onRemembered"], probes))
    elif name.startswith("deliverInputEvent"):
        inputs.append(t0)

if not frames:
    sys.exit("no frames from pid %s in the trace (was the app in front?)" % pid)

starts = [f[0] for f in frames]
gaps = [b - a for a, b in zip(starts, starts[1:]) if 0.005 < b - a < 0.03]
period = statistics.median(gaps) * 1000 if gaps else 1000 / 90
hz = round(1000 / period)

actions = []
for line in open(actions_path):
    t, what = line.split(" ", 1)
    actions.append((float(t), what.strip()))
# the clocks match, but adb adds latency: line the first swipe up with the first touch the app saw
first_input = next((t for t in inputs if t >= actions[0][0] - 1), None)
offset = first_input - actions[0][0] if first_input is not None and abs(first_input - actions[0][0]) < 1.5 else 0.0
actions = [(t + offset, w) for t, w in actions]


def window(a, b):
    return [f for f in frames if a <= f[0] < b]


def describe(fs, seconds):
    if not fs:
        return "no frames"
    ms = sorted(f[1] for f in fs)
    over = sum(1 for x in ms if x > period)
    probes = Counter()
    for f in fs:
        probes.update(f[5])
    text = (
        f"{len(fs)} frames ({len(fs) / seconds:.0f}/s), over {period:.1f} ms: {over}, "
        f"worst {ms[-1]:.0f} ms, p90 {ms[int(len(ms) * 0.9)]:.0f} ms, "
        f"recompose {sum(f[2] for f in fs):.0f} ms, dispose max {max(f[3] for f in fs):.0f} ms, remember max {max(f[4] for f in fs):.0f} ms"
    )
    if probes:
        text += "\n      recomposed: " + ", ".join(f"{n} {c}" for n, c in probes.most_common(8))
    return text


print(f"Arc bench [{label}] {hz} Hz, offset {offset * 1000:.0f} ms")
switches = []
drag_start = None
for i, (t, what) in enumerate(actions):
    end = actions[i + 1][0] if i + 1 < len(actions) else t + 2
    if what == "lyrics drag":
        drag_start = drag_start or t
        continue
    if drag_start is not None:
        fs = window(drag_start, t)
        print(f"  lyrics drag: {describe(fs, t - drag_start)}")
        drag_start = None
    if what == "end":
        break
    fs = window(t, end)
    print(f"  {what}: {describe(fs, end - t)}")
    if what.startswith("swipe"):
        switches.append(fs)

if switches:
    worst = [max(f[1] for f in fs) for fs in switches if fs]
    over = [sum(1 for f in fs if f[1] > period) for fs in switches]
    print(f"SUMMARY switches: worst frame avg {statistics.mean(worst):.0f} ms (max {max(worst):.0f}), frames over budget avg {statistics.mean(over):.1f} per switch")
