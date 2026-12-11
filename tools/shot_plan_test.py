"""Developer test of the shot plan (CPU only, no models, ~20 s):
python tools/shot_plan_test.py
Builds a synthetic 6-shot video whose frames carry their own frame number, fake masks for
each shot, plans, renders, and checks every decision and every output frame."""
import os
import subprocess
import sys
import tempfile

import cv2
import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import shot_plan as sp  # noqa: E402

W, H, FPS = 640, 360, 30
# (length, kept box [x1,y1,x2,y2] in pixels or None, painted rectangle or None)
SHOTS = [
    (90, (280, 120, 360, 340), None),                    # 0 clean: a donor
    (40, None, (100, 0, 600, 360)),                      # 1 another singer fills it: swap
    (80, (60, 140, 160, 300), (400, 0, 640, 360)),       # 2 crowd on the right: crop
    (150, (300, 100, 380, 340), (0, 300, 40, 360)),      # 3 clean, long: a donor
    (60, None, (500, 250, 560, 360)),                    # 4 small leftover, nobody kept: empty
    (50, (250, 60, 420, 360), (0, 0, 80, 120)),          # 5 normal: keep
]
EXPECT = ["keep", "swap", "crop", "keep", "empty", "keep"]


def code_frame(g):
    """Frame number as 12 big black/white blocks (survives H.264)."""
    img = np.full((H, W, 3), 90, np.uint8)
    cv2.rectangle(img, (0, 0), (W, H), (40 + (g * 7) % 150, 90, 140), -1)
    for b in range(12):
        v = 255 if (g >> b) & 1 else 0
        x = 20 + b * 50
        img[150:210, x:x + 40] = v
    return img


def decode(img):
    g = 0
    for b in range(12):
        x = 20 + b * 50
        if img[165:195, x + 10:x + 30].mean() > 127:
            g |= 1 << b
    return g


class Writer:
    def __init__(self, path):
        self.p = subprocess.Popen(["ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt",
                                   "bgr24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
                                   "-c:v", "libx264", "-preset", "ultrafast", "-crf", "12",
                                   "-pix_fmt", "yuv420p", path], stdin=subprocess.PIPE)

    def write(self, img):
        self.p.stdin.write(np.ascontiguousarray(img).tobytes())

    def close(self):
        self.p.stdin.close()
        assert self.p.wait() == 0


def main():
    tmp = tempfile.mkdtemp()
    src, dst = os.path.join(tmp, "src.mp4"), os.path.join(tmp, "out.mp4")
    shots, painted, kept, a = [], {}, {}, 0
    wr = Writer(src)
    for ln, kb, pb in SHOTS:
        shots.append((a, a + ln))
        for g in range(a, a + ln):
            wr.write(code_frame(g))
            pm, km = np.zeros((H, W), bool), np.zeros((H, W), bool)
            if pb:
                pm[pb[1]:pb[3], pb[0]:pb[2]] = True
            if kb:
                dx = int(10 * np.sin(g / 9))  # the person moves a little
                km[kb[1]:kb[3], kb[0] + dx:kb[2] + dx] = True
            painted[g], kept[g] = pm, km
        a += ln
    wr.close()
    n = a
    # statistics as the parts would save them (two parts, saved and merged again)
    paths = []
    for k, (pa, pb_) in enumerate([(0, 170), (170, n)]):
        s = sp.collect(pa, pb_, painted.__getitem__, kept.__getitem__)
        paths.append(os.path.join(tmp, f"part_{k}_shots.npz"))
        sp.save_stats(paths[-1], s)
    stats = sp.load_stats(paths + [os.path.join(tmp, "missing.npz")])
    p = sp.plan(shots, stats, FPS)
    got = [d["action"] for d in p]
    for line in sp.report(p, FPS):
        print(line)
    assert got == EXPECT, (got, EXPECT)
    sw = p[1]
    assert sum(b - a for _, a, b in sw["pieces"]) == 40
    assert all(sh in (0, 3) for sh, _, _ in sw["pieces"])
    assert all(abs(sh - 1) > 1 or sh == 3 for sh, _, _ in sw["pieces"])  # neighbour 0 avoided
    cr = p[2]
    side, cx, cy = cr["crop"]
    assert 1.0 < 1 / side <= sp.ZOOM_MAX + 1e-6
    # the kept person stays inside the window in every frame
    for g in range(*shots[2]):
        ys, xs = np.nonzero(kept[g])
        o = g - shots[2][0]
        assert xs.min() / W >= cx[o] - side / 2 - 1e-3 and (xs.max() + 1) / W <= cx[o] + side / 2 + 1e-3
        assert ys.min() / H >= cy[o] - side / 2 - 1e-3 and (ys.max() + 1) / H <= cy[o] + side / 2 + 1e-3
    assert np.abs(np.diff(cx)).max() < 0.01, "virtual camera must move smoothly"
    # overrides
    p2 = sp.plan(shots, stats, FPS, overrides={1: "keep", "2": "keep"})
    assert [d["action"] for d in p2][:3] == ["keep", "keep", "keep"]
    assert sp.signature(p2) != sp.signature(p)
    # a long swap is filled from several clean shots; too long -> kept painted
    for need, ok in ((200, True), (400, False)):
        idx = np.arange(0, 90 + need + 150, 2)
        lo1, hi1 = 90, 90 + need
        inside = (idx >= lo1) & (idx < hi1)
        fake = dict(idx=idx.astype(np.int32),
                    painted=np.where(inside, 0.6, 0.0).astype(np.float32),
                    kept=np.where(inside, 0.0, 0.05).astype(np.float32),
                    box=np.tile(np.float32([0.4, 0.2, 0.6, 0.9]), (len(idx), 1)),
                    grid=np.zeros((len(idx), *sp.GRID), np.uint8))
        q = sp.plan([(0, 90), (lo1, hi1), (hi1, hi1 + 150)], fake, FPS)
        if ok:
            assert q[1]["action"] == "swap" and sum(b - a for _, a, b in q[1]["pieces"]) == need
            assert len(q[1]["pieces"]) == 2
        else:
            assert q[1]["action"] == "empty", q[1]
    # no statistics (old parts): everything kept
    assert all(d["action"] == "keep" for d in sp.plan(shots, None, FPS))
    # render and check every frame
    wr = Writer(dst)
    sp.render(src, wr, p, n, W, H, FPS)
    wr.close()
    cap = cv2.VideoCapture(dst)
    src_of = {}
    for sh, a_, b_ in sw["pieces"]:
        pass
    off = 0
    for sh, a_, b_ in sw["pieces"]:
        for j in range(b_ - a_):
            src_of[shots[1][0] + off + j] = a_ + j
        off += b_ - a_
    bad = 0
    for g in range(n):
        ok, img = cap.read()
        assert ok, f"output ended at frame {g}"
        if shots[2][0] <= g < shots[2][1]:
            continue  # cropped: the code blocks are enlarged/shifted
        want = src_of.get(g, g)
        if decode(img) != want:
            bad += 1
            print("frame", g, "has", decode(img), "want", want)
    assert not cap.read()[0], "output longer than input"
    assert bad == 0
    # cropped frame = the window of the original, enlarged
    g = shots[2][0] + 20
    o = g - shots[2][0]
    cap = cv2.VideoCapture(dst)
    cap.set(cv2.CAP_PROP_POS_FRAMES, g)
    ok, img = cap.read()
    ref = sp.crop_frame(code_frame(g), side, float(cx[o]), float(cy[o]))
    err = float(np.abs(img.astype(np.float32) - ref).mean())
    assert err < 6, err
    print(f"OK: {got}; swap from {sw['pieces']}; zoom {1 / side:.2f}x (crop error {err:.1f})")


if __name__ == "__main__":
    main()
