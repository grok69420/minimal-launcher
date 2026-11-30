"""Summarise a Test Lab results folder as Markdown: per-device outcome plus
crashes, ANRs and React Native JS errors from the app's logcat."""
import json
import os
import re
import sys

root, outcome_path = sys.argv[1], sys.argv[2]
PKG = "com.minimallauncher"

print("## Test Lab results\n")
try:
    outcomes = json.load(open(outcome_path))
    print("| Device | Outcome | Details |\n|---|---|---|")
    for o in outcomes:
        print(f"| {o.get('axis_value')} | {o.get('outcome')} | {o.get('test_details')} |")
    print()
except Exception as e:  # noqa: BLE001
    print(f"No outcome table ({e}).\n")

patterns = [
    re.compile(r"FATAL EXCEPTION"),
    re.compile(r"ANR in " + re.escape(PKG)),
    re.compile(r"E ReactNativeJS|E/ReactNativeJS"),
    re.compile(r"Fatal signal \d+"),
    re.compile(r"Process: " + re.escape(PKG)),
]
found_any = False
for dirpath, _, files in os.walk(root):
    for f in files:
        if f != "logcat":
            continue
        lines = open(os.path.join(dirpath, f), errors="replace").read().splitlines()
        hits = []
        for i, line in enumerate(lines):
            if any(p.search(line) for p in patterns):
                hits.append("\n".join(lines[i:i + 25]))
        if hits:
            found_any = True
            device = os.path.relpath(dirpath, root)
            print(f"### {device}\n")
            for h in hits[:10]:
                print("```\n" + h + "\n```\n")
if not found_any:
    print("No crashes, ANRs or JS errors found in logcat.")
