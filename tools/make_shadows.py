#!/usr/bin/env python3
"""v3.32: draws the soft "hovering" shadows under event blocks and all-day markers as 9-patch pictures.

The block's colour sits on top, lifted a little (LIFT dp) off the bottom of its space, and this picture shows the
shadow peeking out underneath. The inside of the block is cut out of the shadow, because the event colour is
see-through (op_ev, 28% by default) and the shadow must not darken it.

One picture per corner size (the widget picks the nearest one for each block's real corner, which a short block
caps at half its height) and per strength. Only the bottom edge and bottom corners carry shadow; the rest stretches.
Run from the repo root:  python3 tools/make_shadows.py
"""
import os
import numpy as np
from PIL import Image, ImageDraw

D = 3                     # xxhdpi: 3 px per dp
SS = 4                    # supersampling for smooth curves
RADII = [0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 14, 16, 20, 24]
LEVELS = {1: (1.0, 0.5), 2: (1.5, 0.75)}   # level: (lift dp, blur sigma dp)
OUT = os.path.join(os.path.dirname(__file__), "..", "android", "res", "drawable-xxhdpi")


def rrect(w, h, x0, y0, x1, y1, r):
    """Anti-aliased rounded box mask (0..1), all in px."""
    im = Image.new("L", (w * SS, h * SS), 0)
    rr = max(0, min(r, (x1 - x0) / 2, (y1 - y0) / 2)) * SS
    ImageDraw.Draw(im).rounded_rectangle([x0 * SS, y0 * SS, x1 * SS - 1, y1 * SS - 1], radius=rr, fill=255)
    return np.asarray(im.resize((w, h), Image.BOX), dtype=np.float64) / 255.0


def blur(a, sigma):
    if sigma <= 0:
        return a
    n = int(np.ceil(sigma * 3))
    x = np.arange(-n, n + 1)
    k = np.exp(-x * x / (2 * sigma * sigma)); k /= k.sum()
    a = np.apply_along_axis(lambda r: np.convolve(r, k, mode="same"), 1, a)
    return np.apply_along_axis(lambda c: np.convolve(c, k, mode="same"), 0, a)


def shadow(Wp, Hp, r_px, lift_px, sig_px, pad):
    """Shadow of a Wp x Hp block (px) whose colour fills all but the bottom lift_px. Returns the visible alpha, 0..1."""
    W, H = Wp + 2 * pad, Hp + 2 * pad
    fill = rrect(W, H, pad, pad, pad + Wp, pad + Hp - lift_px, r_px)
    cast = rrect(W, H, pad, pad + lift_px, pad + Wp, pad + Hp, r_px)
    s = blur(cast, sig_px) * (1 - fill)
    return s[pad:pad + Hp, pad:pad + Wp]


def nine(r, lvl):
    lift, sig = LEVELS[lvl]
    r_px, lift_px, sig_px = r * D, round(lift * D), sig * D
    k = int(r_px + np.ceil(3 * sig_px) + 2)            # fixed width of each bottom corner
    B = int(r_px + lift_px + np.ceil(2 * sig_px) + 1)  # fixed height of the bottom band
    Wp, Hp = 2 * k + 41, 2 * B + 41
    a = shadow(Wp, Hp, r_px, lift_px, sig_px, pad=int(np.ceil(4 * sig_px)) + 2)
    a = a / max(1e-6, a.max())
    cols = list(range(k)) + [Wp // 2] + list(range(Wp - k, Wp))
    band = a[Hp - B:, :][:, cols]
    img = np.zeros((B + 2, len(cols)))                  # 1 empty top row + 1 empty stretch row + the bottom band
    img[2:, :] = band
    out = np.zeros((img.shape[0] + 2, img.shape[1] + 2, 4), dtype=np.uint8)
    out[1:-1, 1:-1, 3] = np.round(img * 255).astype(np.uint8)   # black, alpha = shadow
    out[0, 1 + k, 3] = 255                              # stretch the middle column...
    out[2, 0, 3] = 255                                  # ...and the empty row above the band
    return Image.fromarray(out, "RGBA")


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for lvl in LEVELS:
        for r in RADII:
            nine(r, lvl).save(os.path.join(OUT, f"sh{lvl}_r{r}.9.png"), optimize=True)
    print("wrote", len(LEVELS) * len(RADII), "shadows to", os.path.normpath(OUT))
