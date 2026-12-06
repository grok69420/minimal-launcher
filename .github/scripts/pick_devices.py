"""Pick a spread of Test Lab virtual devices: oldest and newest Android
version of each virtual model, covering distinct versions first, plus one
right-to-left locale and one landscape run. Prints gcloud --device flags."""
import json
import sys

MIN_API = 24  # app minSdkVersion

models = json.load(open(sys.argv[1]))
limit = int(sys.argv[2]) if len(sys.argv) > 2 else 10
if not 1 <= limit <= 10:
    sys.exit("max_devices must be between 1 and 10.")

combos = []
for m in models:
    if m.get("form") != "VIRTUAL":
        continue
    tags = m.get("tags") or []
    if any("deprecated" in t for t in tags):
        continue
    versions = sorted(
        (v for v in m.get("supportedVersionIds", []) if v.isdigit() and int(v) >= MIN_API),
        key=int,
    )
    if not versions:
        continue
    for v in {versions[0], versions[-1]}:
        combos.append((m["id"], v))

# Prefer combos that add a new Android version, then the rest.
seen, first, rest = set(), [], []
for c in sorted(combos, key=lambda c: (-int(c[1]), c[0])):
    (first if c[1] not in seen else rest).append(c)
    seen.add(c[1])
chosen = (first + rest)[:limit]
if len(chosen) != limit:
    sys.exit(f"Requested {limit} device configurations but found {len(chosen)}.")

flags = []
for i, (model, ver) in enumerate(chosen):
    locale, orient = "en", "portrait"
    if i == 1:
        locale = "ar"  # right-to-left layout
    if i == 2:
        orient = "landscape"
    flags.append(f"--device model={model},version={ver},locale={locale},orientation={orient}")
print(" ".join(flags))
