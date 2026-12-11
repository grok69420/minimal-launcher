# Keep One Person – upgrade roadmap (research, December 2026)

What newer open-source work can make the tool faster and cleaner, ranked by value for effort.
"Done" items are in branch `keep-one-person-next`; everything else is still to be built and measured.

## Speed

| # | What | Source | Expected gain | Risk | Status |
|---|---|---|---|---|---|
| 1 | **SageAttention** inside both painters (MiniMax-Remover, SVOR) | thu-ml/SageAttention (ICLR 2025) | papers report ~2x attention kernel speed over FlashAttention-2 with no measurable quality loss; attention is most of the painters' time, so maybe 1.3–1.7x on painting (**not yet measured on Colab**) | low: self-test on the GPU, falls back on any error, `KOP_SAGE=0` turns it off | **Done** (needs an A100 timing) |
| 2 | **SAM 3.1** for scan + tracking (text prompt "person") | facebookresearch/sam3 (SAM 3.1, March 2026) | tracks up to 16 objects per pass; Meta reports ~7x faster than SAM 3 at 128 objects and about half the memory | medium: replaces YOLO+SAM 2 hand-off; checkpoint is gated on Hugging Face (needs a free HF token) | to build |
| 3 | **Step distillation** for the SVOR painter (4 steps instead of 12) | rCM / DMD2 Wan2.1-1.3B students (StepBridge, worstcoder), LightX2V | up to ~3x on SVOR | high: these are T2V students; stacking them with SVOR's removal LoRAs on VACE is untested and may break removal quality | experiment only |
| 4 | **TeaCache** (already in SVOR's videox_fun code) | ali-vilab TeaCache / MagCache | ~1.2x at 12 steps (few steps to skip) | medium: can soften detail | experiment only |
| 5 | `torch.compile` of the painter blocks (fixed 832x480 shape) | PyTorch | ~1.1–1.3x after a 1–2 min first compile | low–medium | built, opt-in `KOP_COMPILE=1`, in the lab test |
| 6b | **SVOR on every 2nd frame** (`better2`) - between Film and Better | own | ~2x faster than Film if the in-between frames hold up | measured by the lab | built, in the lab test |

## Quality

| # | What | Source | Why it helps here | Status |
|---|---|---|---|---|
| 6 | **SAM 3 / 3.1 as a second "who is still there" check** | SAM 3 | open-vocabulary "person" detection+tracking catches the left-over people the self-check misses (the Better level still leaves 23 extra people on the 42 s crowd test) | to build (low effort once #2 is installed) |
| 7 | **YOLO26x** instead of YOLO11x for the scan | Ultralytics YOLO26 (Jan 2026, already supported by the pinned ultralytics 8.4) | 57.5 vs 54.7 COCO mAP; but it is NMS-free, so crowd overlap behaviour must be checked with `tools/det_test.py` before switching | to benchmark |
| 8 | **EffectErase** as an alternative film painter | FudanCVL/EffectErase (CVPR 2026 Highlight; Wan2.1-Fun-1.3B-InP) | trained for shadows, reflections, light changes, deformations; same model size as SVOR | to A/B against SVOR on the crowd test |
| 9 | **MatAnyone 2** for the kept person's edge (hair, motion blur) | pq-yang/MatAnyone2 (CVPR 2026) | real video matting instead of the guided-filter soft edge; removes halos | to build |
| 10 | **VOID** (Netflix) for scenes where a removed person touches things | Netflix/void-model (ECCV 2026, CogVideoX) | removes physical interactions too (objects they hold or move) | niche; later |

## Whole-video goal ("filmed with only that person")

| # | What | Status |
|---|---|---|
| 11 | **Shot plan**: per shot keep / zoom in on the kept person / replace with unused clean footage of them / empty (`shot_plan.py`, undo from the fix screen) | **Done** - CPU-tested on synthetic video; needs a real music-video run on Colab to tune the thresholds (18% zoom, 30% replace) |
| 12 | One background per location: fill a shot from other shots of the same set where the background is visible | to build |
| 13 | Gradual transitions (dissolves, fades) and strobe-safe cut detection (TransNetV2) | to build |
| 14 | High-res painted areas (painters work at 832x480): upscale only the painted pixels + grain match on 1080p/4K | to build |
| 15 | Contact between people (hands on shoulders, hugs): VOID (#10) moves from niche to core | to build |

## Licences to keep in mind
SAM 3: SAM License (permissive, gated download). EffectErase: CC BY-NC 4.0. MatAnyone 2: NTU S-Lab License 1.0 (non-commercial). YOLO26: AGPL-3.0. SageAttention: Apache 2.0.
The tool is already non-commercial because of MiniMax-Remover, ProPainter and InsightFace.

## Phone workflow (no uploads)
- The app now takes a **video link** (Google Drive "anyone with the link", YouTube, Instagram, Dropbox, direct).
- **Lab.ipynb** (one play button, no files, no Drive) runs free stock clips through Film / Film+Sage /
  Film+Sage+compile / better2 / better / sharpest, measures minutes, left-over people and PSNR against the
  Film reference, and prints one link to a report to paste to Claude:
  https://colab.research.google.com/github/grok69420/minimal-launcher/blob/keep-one-person-next/Lab.ipynb
- Rule for "no compromise": a faster setting is adopted only if its PSNR against the Film reference in the
  painted area stays high (≥ 35 dB) and it leaves no more people than Film.

## How to test the done items
Open the notebook from branch `keep-one-person-next` (the BRANCH box defaults to it), run a video, and compare the
painting time on the finished screen with the same video on `keep-one-person`. The log shows
"Faster attention (SageAttention) on" when it is active. `KOP_SAGE=0 python tools/bench_fill.py` vs
`python tools/bench_fill.py` gives the painter-only speed difference.
