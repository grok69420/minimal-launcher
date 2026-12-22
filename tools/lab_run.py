"""Developer tool: finds where best quality and speed meet. Runs the same clips through several
painter settings, measures time, left-over people and how far each result is from the slowest,
best one (the film painter on every frame, normal attention), then uploads a short report and
pictures and prints ONE link to paste to Claude. Only results of the built-in stock clips are
uploaded (the link is public); with your own clips everything stays in /content/lab.
python tools/lab_run.py [seconds_per_clip] [clip_url ...]"""
import glob
import json
import os
import re
import subprocess
import sys
import time

import cv2
import numpy as np

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, HERE)
import remove_people as rp  # noqa: E402

SECS = float(sys.argv[1]) if len(sys.argv) > 1 else 10
OWN_CLIPS = bool(sys.argv[2:])  # maybe private: never uploaded
CLIPS = sys.argv[2:] or [  # free Mixkit stock clips (Mixkit licence), several people each
    "https://assets.mixkit.co/videos/4640/4640-1080.mp4",
    "https://assets.mixkit.co/videos/46874/46874-1080.mp4",
]
# (name, level, extra environment). The first one is the quality reference.
RUNS = [("film_ref", "film", {"KOP_SAGE": "0"}),
        ("film_sage", "film", {"KOP_SAGE": "1"}),
        ("film_sage_compile", "film", {"KOP_SAGE": "1", "KOP_COMPILE": "1"}),
        ("better2_sage", "better2", {"KOP_SAGE": "1"}),
        ("better_sage", "better", {"KOP_SAGE": "1"}),
        ("sharpest_sage", "sharpest", {"KOP_SAGE": "1"})]
if os.environ.get("LAB_RUNS"):  # e.g. "film_ref,film_sage"
    RUNS = [r for r in RUNS if r[0] in os.environ["LAB_RUNS"].split(",")]
LAB = "/content/lab"
os.makedirs(LAB, exist_ok=True)


def read_frames(path, every=3):
    cap, out, i = cv2.VideoCapture(path), [], 0
    while True:
        ok, im = cap.read()
        if not ok:
            break
        if i % every == 0:
            out.append(im)
        i += 1
    return out


def psnr(a, b, m):
    if m.sum() < 100:
        return float("nan")
    d = (a.astype(np.float32) - b.astype(np.float32))[m]
    mse = float((d ** 2).mean())
    return 99.0 if mse < 1e-6 else 10 * np.log10(255 ** 2 / mse)


def fidelity(orig, ref, res):
    """PSNR of a result against the reference inside the painted area (where the reference
    differs from the original), and against the original everywhere else."""
    o, r, x = read_frames(orig), read_frames(ref), read_frames(res)
    n = min(len(o), len(r), len(x))
    pin, pout = [], []
    for k in range(n):
        if x[k].shape != r[k].shape:
            continue
        m = (np.abs(r[k].astype(np.int16) - o[k]).max(2) > 12).astype(np.uint8)
        m = cv2.dilate(m, np.ones((9, 9), np.uint8)) > 0
        pin.append(psnr(x[k], r[k], m))
        pout.append(psnr(x[k], o[k], ~m))
    f = lambda v: float(np.nanmean(v)) if v else float("nan")  # noqa: E731
    return f(pin), f(pout)


def people(orig, res):
    r = subprocess.run([sys.executable, os.path.join(HERE, "tools/people_count.py"), orig, res, "3"],
                       capture_output=True, text=True, cwd="/content")
    m = re.search(r"more than one person in ([\d.]+)% of pictures; extra people in total (\d+)", r.stdout)
    return (float(m.group(1)), int(m.group(2))) if m else (float("nan"), -1)


rows, pics = [], []
for ci, url in enumerate(CLIPS):
    src = None
    for u in (url, url.replace("-1080.", "-720."), url.replace("-1080.", "-360.")):
        try:
            src = rp.fetch_link(u, os.path.join(LAB, "clips"))
            break
        except Exception as e:
            print("download failed:", u, str(e)[:200], flush=True)
    if src is None:
        rows.append(dict(clip=ci + 1, run="download", failed=url))
        continue
    print(f"\n=== clip {ci + 1}: {url}", flush=True)
    ref_out = None
    for name, level, env in RUNS:
        tag = f"c{ci + 1}_{name}"
        t = time.time()
        r = subprocess.run([sys.executable, os.path.join(HERE, "tools/film_bench.py"), src, "0", str(SECS),
                            "0", level, tag], capture_output=True, text=True,
                           env={**os.environ, **env, "KOP_ENGINE": HERE}, cwd="/content")
        wall = time.time() - t
        log = r.stdout + r.stderr
        open(f"{LAB}/{tag}.log", "w").write(log)
        out = f"/content/film_{tag}.mp4"
        if r.returncode != 0 or not os.path.exists(out):
            print(f"{tag}: FAILED\n{log[-1500:]}", flush=True)
            rows.append(dict(clip=ci + 1, run=name, failed=log[-300:]))
            continue
        steps = json.loads((re.search(r"^STEPS (.*)$", log, re.M) or [None, "{}"])[1])
        orig = glob.glob(f"/content/kop_film_{tag}/cache/**/master.mp4", recursive=True)
        orig = orig[0] if orig else src
        if ref_out is None:
            ref_out, ref_orig = out, orig
        fin, fout = fidelity(ref_orig, ref_out, out)
        share, extra = people(orig, out)
        row = dict(clip=ci + 1, run=name, total_min=round(wall / 60, 2),
                   paint_s=round(sum(v for k, v in steps.items() if "background" in k.lower())),
                   steps=steps, psnr_vs_ref_painted=round(fin, 2), psnr_vs_orig_rest=round(fout, 2),
                   pictures_with_extra_person_pct=share, extra_people=extra,
                   sage="Faster attention (SageAttention) on" in log, compiled="blocks compiled" in log)
        rows.append(row)
        print(json.dumps(row), flush=True)
        if os.path.exists(f"/content/film_{tag}.jpg"):
            pics.append(f"/content/film_{tag}.jpg")


def upload(path):
    if OWN_CLIPS:
        return f"(not uploaded: {path})"
    try:
        r = subprocess.run(["curl", "-s", "-F", "reqtype=fileupload", "-F", f"fileToUpload=@{path}",
                            "https://catbox.moe/user/api.php"], capture_output=True, text=True, timeout=300)
        return r.stdout.strip() if r.stdout.startswith("http") else f"(upload failed: {r.stdout[:80]})"
    except Exception as e:
        return f"(upload failed: {e})"


gpu = subprocess.run(["nvidia-smi", "--query-gpu=name", "--format=csv,noheader"], capture_output=True,
                     text=True).stdout.strip()
lines = [f"# Keep One Person lab report ({time.strftime('%Y-%m-%d %H:%M')} UTC, {gpu}, {SECS:.0f} s per clip)",
         "", "clip | run | minutes | paint s | PSNR vs best (painted area) | PSNR vs original (rest) | "
         "% pictures w/ extra person | extra people | sage | compiled", "---|" * 10]
for r in rows:
    if "failed" in r:
        lines.append(f"{r['clip']} | {r['run']} | FAILED: {r['failed'][-150:]!r}")
        continue
    lines.append(f"{r['clip']} | {r['run']} | {r['total_min']} | {r['paint_s']} | {r['psnr_vs_ref_painted']} | "
                 f"{r['psnr_vs_orig_rest']} | {r['pictures_with_extra_person_pct']} | {r['extra_people']} | "
                 f"{r['sage']} | {r['compiled']}")
lines += ["", "## pictures (original | result)"] + [f"- {os.path.basename(p)}: {upload(p)}" for p in pics]
lines += ["", "## raw", "```", json.dumps(rows, indent=1), "```"]
rep = "\n".join(lines)
open(f"{LAB}/report.md", "w").write(rep)
print("\n" + rep[:4000])
link = upload(f"{LAB}/report.md")
what = "YOUR OWN CLIPS - NOTHING UPLOADED, REPORT IS ABOVE" if OWN_CLIPS else f"PASTE THIS LINK TO CLAUDE:  {link}"
print("\n" + "=" * 70 + f"\n  {what}\n" + "=" * 70, flush=True)
