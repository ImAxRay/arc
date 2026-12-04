"""Finds tap targets in a uiautomator dump of Arc: `lyrics` (the middle of the player's bottom row of five
buttons) or `mini` (the mini player, a wide clickable bar near the bottom). Prints "x y" or nothing."""
import re
import sys
import xml.etree.ElementTree as ET

if len(sys.argv) < 5:
    sys.exit(0)

path, height, package, what = sys.argv[1], int(sys.argv[2]), sys.argv[3], sys.argv[4]
nodes = []
try:
    tree = ET.parse(path)
except ET.ParseError:
    sys.exit(0)
for n in tree.iter("node"):
    if n.get("package") != package or (n.get("clickable") != "true" and n.get("long-clickable") != "true"):
        continue
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds", "")))
    nodes.append((x0, y0, x1, y1))

if what == "lyrics":
    small = [b for b in nodes if 60 <= b[2] - b[0] <= 220 and 60 <= b[3] - b[1] <= 220 and b[1] > height * 0.7]
    exact = {}
    for b in small:
        exact.setdefault((b[1], b[3]), []).append(b)
    five = [r for r in exact.values() if len(r) == 5]
    if not five:
        rows = {}
        for b in small:
            rows.setdefault(round((b[1] + b[3]) / 2 / 20), []).append(b)
        five = [r for r in rows.values() if len(r) == 5]
    if five:
        row = sorted(max(five, key=lambda r: r[0][1]), key=lambda b: b[0])
        b = row[2]
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
elif what == "mini":
    wide = [b for b in nodes if b[2] - b[0] > 600 and 140 <= b[3] - b[1] <= 260 and b[1] > height * 0.7]
    if wide:
        b = min(wide, key=lambda b: b[1])
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
