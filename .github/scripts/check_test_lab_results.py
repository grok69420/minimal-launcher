"""Require one passing outcome for every requested Test Lab device."""
import json
import sys
from pathlib import Path

device_flags, outcome_file = map(Path, sys.argv[1:])
expected = set()
for spec in device_flags.read_text().split("--device ")[1:]:
    dimensions = dict(part.split("=", 1) for part in spec.strip().split(","))
    expected.add("-".join(dimensions[key] for key in ("model", "version", "locale", "orientation")))

results = json.loads(outcome_file.read_text())
reported = {row["axis_value"] for row in results}
if not expected or reported != expected or len(results) != len(expected):
    sys.exit(f"Expected results for {sorted(expected)}, received {sorted(reported)}.")
failed = sorted(row["axis_value"] for row in results if row["outcome"] != "Passed")
if failed:
    sys.exit(f"Test Lab devices without a pass: {failed}.")
print(f"All {len(expected)} requested Test Lab device configurations passed.")
