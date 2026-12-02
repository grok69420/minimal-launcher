"""Pick a spread of Test Lab virtual devices: oldest and newest Android
version of each virtual model, covering distinct versions first, plus one
right-to-left locale and one landscape run. Prints gcloud --device flags."""
import json
import sys

MIN_API = 24  # app minSdkVersion

models = json.load(open(sys.argv[1]))
limit = int(sys.argv[2]) if len(sys.argv) > 2 else 10
diagnostic_pair = len(sys.argv) > 3 and sys.argv[3] == "true"
if not 1 <= limit <= 10:
    sys.exit("max_devices must be between 1 and 10.")

api36_models = []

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
    if "36" in versions:
        api36_models.append(m["id"])
    if not versions:
        continue
    for v in {versions[0], versions[-1]}:
        combos.append((m["id"], v))

# Prefer combos that add a new Android version, then the rest.
seen, first, rest = set(), [], []
for c in sorted(combos, key=lambda c: (-int(c[1]), c[0])):
    (first if c[1] not in seen else rest).append(c)
    seen.add(c[1])
if diagnostic_pair:
    if not api36_models:
        sys.exit("No virtual device supports the Android 16 locale comparison.")
    model = min(api36_models, key=lambda item: (item != "MediumPhone.arm", item))
    print(" ".join(
        f"--device model={model},version=36,locale={locale},orientation=portrait"
        for locale in ("ar", "en")
    ))
    sys.exit(0)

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
