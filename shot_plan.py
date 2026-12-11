"""shot_plan.py - one decision per shot, so the whole video looks as if it was filmed with only
the kept person.

Painting removed people out works when they cover a small part of the picture. When they
covered most of it, the painted shot is mostly invented background. Here each shot gets one of:

  keep   - as painted (the normal case)
  crop   - the kept person is there but other people covered much of the picture: a steady
           virtual camera zooms in on the kept person (at most ZOOM_MAX), so most of the
           invented area is outside the picture
  swap   - the kept person is not in the shot and other people filled it (for example a
           close-up of another singer): the shot is replaced with footage of the kept person
           from clean shots that are not used elsewhere (same length, so the sound stays in sync)
  empty  - the kept person is not in the shot and little was removed: kept as painted
           (an empty set / establishing shot)

Statistics come from the masks of each part (collected before the masks are deleted), so the
plan costs nothing on the GPU. Overrides: st["shot_actions"] = {shot index: action}.
"""
import json
import os
import subprocess

import cv2
import numpy as np

GRID = (18, 32)        # coarse map of the painted area (rows, cols)
PRESENT = 0.0005       # the kept person covers at least this share of the picture (small in wide shots)
HEAVY = 0.30           # removed people covered at least this share: the shot is mostly invented
CROP_FROM = 0.18       # crops are considered from this painted share on
ZOOM_MAX = 1.5         # never enlarge more than this (sharpness)
MARGIN = 0.10          # room around the kept person inside a crop (share of their size)
CLEAN = 0.12           # a shot may lend footage if at most this share of it was painted
ACTIONS = ("keep", "crop", "swap", "empty")


# ---------------------------------------------------------------- statistics (per part)
def frame_stats(painted, kept):
    """painted, kept: bool masks of one frame -> (painted share, kept share, kept box
    normalised [x1, y1, x2, y2] or NaNs, coarse painted map uint8 0..255)."""
    h, w = painted.shape
    ps = float(painted.mean())
    ks = float(kept.mean())
    box = np.full(4, np.nan, np.float32)
    if ks >= PRESENT:
        ys, xs = np.nonzero(kept)
        box[:] = (xs.min() / w, ys.min() / h, (xs.max() + 1) / w, (ys.max() + 1) / h)
    grid = cv2.resize(painted.astype(np.uint8) * 255, (GRID[1], GRID[0]),
                      interpolation=cv2.INTER_AREA)
    return ps, ks, box, grid


def collect(a, b, read_painted, read_kept, stride=2):
    """Statistics of frames [a, b) (every `stride`-th frame and the last one)."""
    idx = list(range(a, b, stride))
    if idx and idx[-1] != b - 1:
        idx.append(b - 1)
    ps, ks, boxes, grids = [], [], [], []
    for i in idx:
        p, k, bx, g = frame_stats(read_painted(i), read_kept(i))
        ps.append(p)
        ks.append(k)
        boxes.append(bx)
        grids.append(g)
    return dict(idx=np.asarray(idx, np.int32), painted=np.asarray(ps, np.float32),
                kept=np.asarray(ks, np.float32),
                box=np.asarray(boxes, np.float32).reshape(-1, 4),
                grid=np.asarray(grids, np.uint8).reshape(-1, *GRID))


def save_stats(path, s):
    np.savez_compressed(path + ".tmp.npz", **s)
    os.replace(path + ".tmp.npz", path)


def load_stats(paths):
    """Merge the saved statistics of several parts (missing files are skipped)."""
    parts = []
    for p in paths:
        if os.path.exists(p):
            try:
                with np.load(p) as z:
                    parts.append({k: z[k] for k in z.files})
            except Exception:
                continue
    if not parts:
        return None
    return {k: np.concatenate([q[k] for q in parts]) for k in parts[0]}


# ---------------------------------------------------------------- planning
def _smooth(x, sigma):
    if sigma < 0.5 or len(x) < 3:
        return x.copy()
    r = int(3 * sigma)
    k = np.exp(-0.5 * (np.arange(-r, r + 1) / sigma) ** 2)
    k /= k.sum()
    return np.convolve(np.pad(x, r, mode="edge"), k, mode="valid")


def _painted_in(grid, cx, cy, s):
    """Mean painted share inside the window (centre cx, cy, side s, normalised)."""
    gh, gw = grid.shape
    ys = (np.arange(gh) + 0.5) / gh
    xs = (np.arange(gw) + 0.5) / gw
    my = (ys >= cy - s / 2) & (ys <= cy + s / 2)
    mx = (xs >= cx - s / 2) & (xs <= cx + s / 2)
    if not my.any() or not mx.any():
        return 1.0
    return float(grid[np.ix_(my, mx)].mean()) / 255.0


def crop_path(frames, sidx, boxes, fps):
    """Steady virtual camera for one shot: constant size, smoothed centre that always contains
    the kept person. frames: all frame numbers of the shot; sidx/boxes: sampled frames with a
    kept box. Returns (side, cx[], cy[]) or None if no zoom is possible."""
    w_ = boxes[:, 2] - boxes[:, 0]
    h_ = boxes[:, 3] - boxes[:, 1]
    need = np.maximum(w_, h_) * (1 + 2 * MARGIN)
    s = float(max(np.percentile(need, 98), 1.0 / ZOOM_MAX))
    if s >= 0.92:
        return None
    s = min(s, 1.0)
    cx = np.interp(frames, sidx, (boxes[:, 0] + boxes[:, 2]) / 2)
    cy = np.interp(frames, sidx, (boxes[:, 1] + boxes[:, 3]) / 2)
    bx = [np.interp(frames, sidx, boxes[:, j]) for j in range(4)]
    sig = 0.5 * fps
    for it in range(3):
        cx, cy = _smooth(cx, sig), _smooth(cy, sig)
        # the person must stay inside: push the window where they would leave it
        cx = np.clip(cx, bx[2] - s / 2, bx[0] + s / 2)
        cy = np.clip(cy, bx[3] - s / 2, bx[1] + s / 2)
        cx = np.clip(cx, s / 2, 1 - s / 2)
        cy = np.clip(cy, s / 2, 1 - s / 2)
        sig = max(1.0, sig / 2)
    return s, cx.astype(np.float32), cy.astype(np.float32)


def _shot_summary(st_, lo, hi):
    """Sampled statistics inside [lo, hi)."""
    m = (st_["idx"] >= lo) & (st_["idx"] < hi)
    return {k: v[m] for k, v in st_.items()}


def plan(shots, stats, fps, overrides=None):
    """shots: [(start, end)]; stats: merged statistics (or None). Returns a list with one dict
    per shot: action, reason, numbers, and crop path / swap pieces where needed."""
    overrides = overrides or {}
    out = []
    for k, (lo, hi) in enumerate(shots):
        d = dict(shot=k, start=int(lo), end=int(hi), action="keep", reason="", auto="keep")
        s = _shot_summary(stats, lo, hi) if stats is not None else None
        if s is None or not len(s["idx"]):
            d["reason"] = "no statistics (part made by an older version)"
            d["known"] = False
            out.append(d)
            continue
        present = s["kept"] >= PRESENT
        d.update(known=True, presence=float(present.mean()), painted=float(np.median(s["painted"])),
                 painted_max=float(s["painted"].max()))
        if d["presence"] >= 0.6 and d["painted"] >= CROP_FROM:
            frames = np.arange(lo, hi)
            cp = crop_path(frames, s["idx"][present], s["box"][present], fps)
            if cp is not None:
                side, cx, cy = cp
                ci = np.interp(s["idx"], frames, cx)
                cyi = np.interp(s["idx"], frames, cy)
                inside = float(np.mean([_painted_in(g, a, b, side)
                                        for g, a, b in zip(s["grid"], ci, cyi)]))
                full = float(np.mean(s["grid"])) / 255.0
                if inside <= 0.5 * full and full - inside >= 0.08:
                    d.update(auto="crop", zoom=round(1.0 / side, 2), crop=(side, cx, cy),
                             painted_after=inside,
                             reason=f"others covered {full:.0%} of the picture; zoomed "
                                    f"{1 / side:.2f}x on your person, {inside:.0%} painted left")
        elif d["presence"] < 0.3 and d["painted"] >= HEAVY:
            d.update(auto="swap", reason=f"your person is not here and others filled "
                                         f"{d['painted']:.0%} of the picture")
        elif d["presence"] < 0.3:
            d.update(auto="empty", reason="your person is not here; little to remove")
        d["action"] = overrides.get(k, overrides.get(str(k), d["auto"]))
        if d["action"] not in ACTIONS:
            d["action"] = d["auto"]
        if d["action"] == "crop" and "crop" not in d:
            d["action"] = "keep"  # (a crop was asked for, but the person does not fit)
        out.append(d)
    _choose_swaps(out, fps)
    return out


def _choose_swaps(out, fps):
    """Footage for the swapped shots: windows of clean shots of the kept person, each window
    used once, neighbours of the swapped shot avoided (they would look like a repeat)."""
    donors = [d for d in out if d["action"] == "keep" and d.get("known")
              and d.get("presence", 0) >= 0.9 and d.get("painted_max", 1) <= CLEAN * 2
              and d.get("painted", 1) <= CLEAN]
    used = {d["shot"]: [] for d in donors}  # shot -> used [a, b) windows
    min_piece = max(1, int(round(0.75 * fps)))

    def free(dn):
        """Free windows [a, b) of donor shot dn."""
        segs, cur = [], dn["start"]
        for a, b in sorted(used[dn["shot"]]):
            if a > cur:
                segs.append((cur, a))
            cur = max(cur, b)
        if cur < dn["end"]:
            segs.append((cur, dn["end"]))
        return segs

    for d in out:
        if d["action"] != "swap":
            continue
        need, pieces = d["end"] - d["start"], []
        cand = sorted(donors, key=lambda dn: (abs(dn["shot"] - d["shot"]) <= 1,
                                              -max([b - a for a, b in free(dn)] or [0]),
                                              abs(dn["shot"] - d["shot"])))
        for dn in cand:
            if need <= 0:
                break
            for a, b in sorted(free(dn), key=lambda ab: ab[0] - ab[1]):
                take = min(need, b - a)
                if take < min(need, min_piece):
                    continue
                st = a + (b - a - take) // 2  # the middle of the free window
                pieces.append((dn["shot"], int(st), int(st + take)))
                used[dn["shot"]].append((st, st + take))
                need -= take
                break
        if need > 0:  # not enough clean footage: undo, keep the painted shot
            for sh, a, b in pieces:
                used[sh].remove((a, b))
            d["action"] = "empty"
            d["reason"] += "; no unused clean footage of your person long enough - kept painted"
        else:
            d["pieces"] = pieces
            d["reason"] += "; replaced with footage of your person from shot(s) " + \
                ", ".join(str(sh + 1) for sh, _, _ in pieces)


def changes(p):
    return [d for d in p if d["action"] in ("crop", "swap")]


def signature(p):
    return json.dumps([[d["shot"], d["action"], d.get("pieces"), d.get("zoom")] for d in changes(p)])


def report(p, fps):
    """Readable lines (for the finished screen and the job folder)."""
    def t(f):
        s = f / fps
        return f"{int(s // 60)}:{s % 60:04.1f}"
    lines = []
    for d in p:
        if d["action"] in ("crop", "swap") or d["auto"] != d["action"]:
            lines.append(f"Shot {d['shot'] + 1} ({t(d['start'])}-{t(d['end'])}): {d['action']}"
                         + (f" (automatic: {d['auto']})" if d["auto"] != d["action"] else "")
                         + (f" - {d['reason']}" if d["reason"] else ""))
    return lines


def to_json(p):
    """Plan without the per-frame crop arrays."""
    return [{k: v for k, v in d.items() if k != "crop"} for d in p]


# ---------------------------------------------------------------- rendering
def _reader(path, w, h, start=0, fps=None):
    cmd = ["ffmpeg", "-v", "error"]
    if start:
        cmd += ["-ss", f"{max(0.0, (start - 0.5) / fps):.4f}"]  # frame-exact (constant fps)
    cmd += ["-i", path, "-f", "rawvideo", "-pix_fmt", "bgr24", "-vsync", "passthrough", "-"]
    return subprocess.Popen(cmd, stdout=subprocess.PIPE, bufsize=10 ** 8)


def _read(proc, w, h):
    buf = proc.stdout.read(w * h * 3)
    if len(buf) < w * h * 3:
        return None
    return np.frombuffer(buf, np.uint8).reshape(h, w, 3)


def crop_frame(img, side, cx, cy):
    """The window (normalised centre, side) enlarged back to the full picture size."""
    h, w = img.shape[:2]
    cw, ch = side * w, side * h
    x0, y0 = cx * w - cw / 2, cy * h - ch / 2
    s = 1.0 / side
    m = np.float32([[s, 0, -x0 * s], [0, s, -y0 * s]])  # sub-pixel: no jitter from rounding
    return cv2.warpAffine(img, m, (w, h), flags=cv2.INTER_LANCZOS4, borderMode=cv2.BORDER_REFLECT)


def render(src, writer, p, n, w, h, fps, progress=None):
    """Copy src to writer frame by frame, applying crops and swaps."""
    by_frame = {}
    for d in p:
        if d["action"] in ("crop", "swap"):
            for g in range(d["start"], d["end"]):
                by_frame[g] = d
    main = _reader(src, w, h)
    side_rd, side_next = None, None
    try:
        for g in range(n):
            img = _read(main, w, h)
            if img is None:
                break
            d = by_frame.get(g)
            if d is not None and d["action"] == "crop":
                side, cx, cy = d["crop"]
                img = crop_frame(img, side, float(cx[g - d["start"]]), float(cy[g - d["start"]]))
            elif d is not None and d["action"] == "swap":
                off = g - d["start"]
                for sh, a, b in d["pieces"]:
                    if off < b - a:
                        break
                    off -= b - a
                want = a + off
                if side_rd is None or side_next != want:
                    if side_rd is not None:
                        side_rd.kill()
                    side_rd = _reader(src, w, h, want, fps)
                rep = _read(side_rd, w, h)
                side_next = want + 1
                if rep is not None:
                    img = rep
            writer.write(img)
            if progress and g % 50 == 0:
                progress(g / max(1, n))
    finally:
        main.kill()
        if side_rd is not None:
            side_rd.kill()
