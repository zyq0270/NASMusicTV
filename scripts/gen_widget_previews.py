#!/usr/bin/env python3
"""Generate square-cornered flat preview PNGs for the NASMusicTV phone widgets.

Outputs (all opaque RGB, no rounded outer corners — the launcher clips the card):

    app/src/main/res/drawable/widget_preview_2x2.png        608 x 608   (light)
    app/src/main/res/drawable/widget_preview_4x2.png       1216 x 608   (light)
    app/src/main/res/drawable/widget_preview_4x4.png       1216 x 1216  (light)
    app/src/main/res/drawable-night/widget_preview_2x2.png  608 x 608   (dark)
    app/src/main/res/drawable-night/widget_preview_4x2.png 1216 x 608   (dark)
    app/src/main/res/drawable-night/widget_preview_4x4.png 1216 x 1216  (dark)

Palette values mirror `values/colors_widget.xml` (light) and
`values-night/colors_widget.xml` (dark).  Rendering is done at 2x and
downsampled with LANCZOS so the icon glyphs have antialiased edges.
"""

from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"

# 4 px per dp at final resolution: 608 px = 152 dp, 1216 px = 304 dp.
PX_PER_DP = 4
SS = 2  # supersampling factor

PALETTES = {
    "light": {
        "surface1": "#FFFFFF",
        "surface2": "#E7ECF3",
        "hairline": "#AAB9CC",
        "primary": "#0F766E",
        "text": "#0F172A",
        "secondary": "#475569",
        "on_media": "#E8EDF5",
        "primary_on_media": "#2DD4BF",
    },
    "dark": {
        "surface1": "#162032",
        "surface2": "#1E2D42",
        "hairline": "#3A4F6B",
        "primary": "#2DD4BF",
        "text": "#E8EDF5",
        "secondary": "#8899B0",
        "on_media": "#E8EDF5",
        "primary_on_media": "#2DD4BF",
    },
}

# (file name, width px, height px, painter)
PREVIEWS = [
    ("widget_preview_2x2.png", 608, 608, "2x2"),
    ("widget_preview_4x2.png", 1216, 608, "4x2"),
    ("widget_preview_4x4.png", 1216, 1216, "4x4"),
]


def _rgb(hex_color: str) -> tuple[int, int, int]:
    h = hex_color.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


def _blend(fg: tuple[int, int, int], bg: tuple[int, int, int], alpha: float) -> tuple[int, int, int]:
    return tuple(int(round(f * alpha + b * (1.0 - alpha))) for f, b in zip(fg, bg))


def _rr(d: ImageDraw.ImageDraw, box, radius, fill=None, outline=None, width: int = 1) -> None:
    x0, y0, x1, y1 = box
    if x1 <= x0 or y1 <= y0:
        return
    r = max(0.0, min(float(radius), (x1 - x0) / 2.0, (y1 - y0) / 2.0))
    d.rounded_rectangle([x0, y0, x1, y1], radius=r, fill=fill, outline=outline, width=int(width))


def _bar(d: ImageDraw.ImageDraw, x: float, y: float, w: float, h: float, color) -> None:
    if w <= 0 or h <= 0:
        return
    _rr(d, [x, y, x + w, y + h], h / 2.0, fill=color)


# --------------------------------------------------------------------------
# Icon glyphs (Material Icons Filled silhouettes, box size = `s` px)
# --------------------------------------------------------------------------

def glyph_play(d, cx: float, cy: float, s: float, color) -> None:
    d.polygon([(cx - 0.32 * s, cy - 0.50 * s), (cx - 0.32 * s, cy + 0.50 * s), (cx + 0.52 * s, cy)], fill=color)


def glyph_pause(d, cx: float, cy: float, s: float, color) -> None:
    bw = 0.16 * s
    bh = 0.56 * s
    for off in (-0.17 * s, 0.17 * s):
        d.rectangle([cx + off - bw / 2, cy - bh / 2, cx + off + bw / 2, cy + bh / 2], fill=color)


def glyph_prev(d, cx: float, cy: float, s: float, color) -> None:
    d.rectangle([cx - 0.44 * s, cy - 0.44 * s, cx - 0.30 * s, cy + 0.44 * s], fill=color)
    d.polygon([(cx + 0.34 * s, cy - 0.44 * s), (cx + 0.34 * s, cy + 0.44 * s), (cx - 0.24 * s, cy)], fill=color)


def glyph_next(d, cx: float, cy: float, s: float, color) -> None:
    d.rectangle([cx + 0.30 * s, cy - 0.44 * s, cx + 0.44 * s, cy + 0.44 * s], fill=color)
    d.polygon([(cx - 0.34 * s, cy - 0.44 * s), (cx - 0.34 * s, cy + 0.44 * s), (cx + 0.24 * s, cy)], fill=color)


def _heart_parts(cx: float, cy: float, s: float, scale: float = 1.0):
    scale *= s
    r = 0.27 * scale
    ccy = cy - 0.14 * scale
    circles = [
        (cx - 0.22 * scale - r, ccy - r, cx - 0.22 * scale + r, ccy + r),
        (cx + 0.22 * scale - r, ccy - r, cx + 0.22 * scale + r, ccy + r),
    ]
    tri = [
        (cx - 0.47 * scale, cy - 0.03 * scale),
        (cx + 0.47 * scale, cy - 0.03 * scale),
        (cx, cy + 0.52 * scale),
    ]
    return circles, tri


def glyph_heart(d, cx: float, cy: float, s: float, color, filled: bool = True, bg=None) -> None:
    circles, tri = _heart_parts(cx, cy, s)
    d.polygon(tri, fill=color)
    for c in circles:
        d.ellipse(c, fill=color)
    if not filled and bg is not None:
        circles, tri = _heart_parts(cx, cy, s, 0.58)
        d.polygon(tri, fill=bg)
        for c in circles:
            d.ellipse(c, fill=bg)


def glyph_timer(d, cx: float, cy: float, s: float, color) -> None:
    w = max(1, int(round(0.08 * s)))
    d.line([(cx - 0.24 * s, cy - 0.40 * s), (cx - 0.10 * s, cy - 0.52 * s)], fill=color, width=w)
    d.line([(cx + 0.24 * s, cy - 0.40 * s), (cx + 0.10 * s, cy - 0.52 * s)], fill=color, width=w)
    r = 0.33 * s
    ccy = cy + 0.04 * s
    d.ellipse([cx - r, ccy - r, cx + r, ccy + r], outline=color, width=w)
    d.line([(cx, ccy), (cx, ccy - 0.20 * s)], fill=color, width=w)
    d.line([(cx, ccy), (cx + 0.14 * s, ccy + 0.08 * s)], fill=color, width=w)


def glyph_repeat(d, cx: float, cy: float, s: float, color, one: bool = False) -> None:
    w = max(1, int(round(0.09 * s)))
    y_top = cy - 0.22 * s
    y_bot = cy + 0.22 * s
    x_l = cx - 0.36 * s
    x_r = cx + 0.36 * s
    # upper arrow: left -> right
    d.line([(x_l, y_top), (x_r - 0.06 * s, y_top)], fill=color, width=w)
    d.polygon([(x_r - 0.18 * s, y_top - 0.16 * s), (x_r + 0.04 * s, y_top), (x_r - 0.18 * s, y_top + 0.16 * s)], fill=color)
    # lower arrow: right -> left
    d.line([(x_l + 0.06 * s, y_bot), (x_r, y_bot)], fill=color, width=w)
    d.polygon([(x_l + 0.18 * s, y_bot - 0.16 * s), (x_l - 0.04 * s, y_bot), (x_l + 0.18 * s, y_bot + 0.16 * s)], fill=color)
    if one:
        d.rectangle([cx - 0.055 * s, cy - 0.12 * s, cx + 0.055 * s, cy + 0.12 * s], fill=color)
        d.polygon([(cx - 0.13 * s, cy - 0.07 * s), (cx - 0.02 * s, cy - 0.17 * s), (cx + 0.055 * s, cy - 0.17 * s), (cx - 0.055 * s, cy - 0.07 * s)], fill=color)


def glyph_shuffle(d, cx: float, cy: float, s: float, color) -> None:
    w = max(1, int(round(0.09 * s)))
    # two crossing arrows: lower-left -> upper-right and upper-left -> lower-right
    d.line([(cx - 0.38 * s, cy + 0.27 * s), (cx + 0.22 * s, cy - 0.17 * s)], fill=color, width=w)
    d.polygon([(cx + 0.24 * s, cy - 0.18 * s), (cx + 0.06 * s, cy - 0.20 * s), (cx + 0.20 * s, cy - 0.36 * s)], fill=color)
    d.line([(cx - 0.38 * s, cy - 0.27 * s), (cx + 0.22 * s, cy + 0.17 * s)], fill=color, width=w)
    d.polygon([(cx + 0.24 * s, cy + 0.18 * s), (cx + 0.06 * s, cy + 0.20 * s), (cx + 0.20 * s, cy + 0.36 * s)], fill=color)


def glyph_queue(d, cx: float, cy: float, s: float, color) -> None:
    w = max(1, int(round(0.09 * s)))
    x0 = cx - 0.42 * s
    for i, frac in enumerate((0.52, 0.52, 0.32)):
        y = cy + (-0.30 + 0.24 * i) * s
        d.rectangle([x0, y - w / 2, x0 + frac * s, y + w / 2], fill=color)
    # note head + stem on the right
    hcx, hcy = cx + 0.26 * s, cy + 0.26 * s
    d.ellipse([hcx - 0.12 * s, hcy - 0.09 * s, hcx + 0.12 * s, hcy + 0.09 * s], fill=color)
    d.rectangle([hcx + 0.08 * s, cy - 0.30 * s, hcx + 0.14 * s, hcy], fill=color)


def glyph_note(d, cx: float, cy: float, s: float, color) -> None:
    hcx, hcy = cx - 0.14 * s, cy + 0.26 * s
    d.ellipse([hcx - 0.20 * s, hcy - 0.14 * s, hcx + 0.20 * s, hcy + 0.14 * s], fill=color)
    d.rectangle([cx + 0.02 * s, cy - 0.42 * s, cx + 0.12 * s, cy + 0.26 * s], fill=color)
    d.polygon([
        (cx + 0.02 * s, cy - 0.42 * s),
        (cx + 0.40 * s, cy - 0.32 * s),
        (cx + 0.40 * s, cy - 0.14 * s),
        (cx + 0.12 * s, cy - 0.22 * s),
    ], fill=color)


# --------------------------------------------------------------------------
# Card painters.  `w`, `h`, `u` are in supersampled drawing pixels.
# --------------------------------------------------------------------------

def paint_2x2(d, w, h, u, p, cover_bg, on_media) -> None:
    band_h = 100 * u
    cover_h = h - band_h
    # artwork area (full bleed top)
    d.rectangle([0, 0, w, cover_h], fill=cover_bg)
    glyph_note(d, w / 2, cover_h / 2, 44 * u, on_media)
    # favourite on media (top-right, offset 4dp inside a 44dp target)
    glyph_heart(d, w - 26 * u, 26 * u, 20 * u, on_media, filled=False, bg=cover_bg)
    # bottom info band (surface1)
    d.rectangle([0, cover_h, w, h], fill=p["surface1"])
    tx = 10 * u
    inner_w = w - 16 * u  # paddingLeft 10 + paddingRight 6
    title_y = cover_h + 7 * u
    _bar(d, tx, title_y, inner_w * 0.62, 15 * u, p["text"])
    _bar(d, tx, title_y + 20 * u, inner_w * 0.44, 10 * u, p["secondary"])
    # action row: play 56dp + 4dp gap + next 44dp, centered
    ops_total = 104 * u
    sx = (w - ops_total) / 2
    cy = h - 4 * u - 28 * u
    glyph_play(d, sx + 28 * u, cy, 24 * u, p["primary"])
    glyph_next(d, sx + 60 * u + 22 * u, cy, 20 * u, p["secondary"])


def paint_4x2(d, w, h, u, p, cover_bg, on_media) -> None:
    x0, y0 = 10 * u, 9 * u
    x1, y1 = w - 10 * u, h - 7 * u
    # rows from the bottom: ops 46dp, progress 4dp (+5dp gaps)
    ops_y1 = y1
    ops_y0 = ops_y1 - 46 * u
    prog_y1 = ops_y0 - 5 * u
    prog_y0 = prog_y1 - 4 * u
    top_y0 = y0
    top_y1 = prog_y0 - 5 * u
    top_h = top_y1 - top_y0
    # cover frame 56dp wide, 8dp rounded, hairline outline
    cw = 56 * u
    _rr(d, [x0, top_y0, x0 + cw, top_y1], 8 * u, fill=cover_bg, outline=p["hairline"], width=max(1, int(round(1 * u))))
    glyph_note(d, x0 + cw / 2, top_y0 + top_h / 2, 20 * u, on_media)
    # text block
    fav_x0 = x1 - 44 * u
    tx = x0 + cw + 9 * u
    avail = fav_x0 - 4 * u - tx
    title_h = 16 * u
    sub_h = 10 * u
    gap = 5 * u
    stack_h = title_h + gap + sub_h
    ty = top_y0 + (top_h - stack_h) / 2
    _bar(d, tx, ty, avail * 0.70, title_h, p["text"])
    _bar(d, tx, ty + title_h + gap, avail * 0.48, sub_h, p["secondary"])
    # favourite (unselected) top-right
    glyph_heart(d, fav_x0 + 22 * u, top_y0 + top_h / 2, 20 * u, p["secondary"], filled=False, bg=p["surface1"])
    # thin progress bar (4dp): hairline track + primary fill
    px0, px1 = 2 * u, w - 2 * u
    _rr(d, [px0, prog_y0, px1, prog_y1], 2 * u, fill=p["hairline"])
    _rr(d, [px0, prog_y0, px0 + (px1 - px0) * 0.38, prog_y1], 2 * u, fill=p["primary"])
    # five equal action slots
    sw = (x1 - x0) / 5.0
    cy = (ops_y0 + ops_y1) / 2
    cxs = [x0 + sw * (i + 0.5) for i in range(5)]
    glyph_repeat(d, cxs[0], cy, 20 * u, p["secondary"])
    glyph_prev(d, cxs[1], cy, 20 * u, p["secondary"])
    glyph_play(d, cxs[2], cy, 24 * u, p["primary"])
    glyph_next(d, cxs[3], cy, 20 * u, p["secondary"])
    glyph_timer(d, cxs[4], cy, 20 * u, p["secondary"])


def paint_4x4(d, w, h, u, p, cover_bg, on_media) -> None:
    x0, y0 = 12 * u, 12 * u
    x1, y1 = w - 12 * u, h - 9 * u
    content_w = x1 - x0
    # stack fixed rows upward from the bottom
    bot_y1 = y1
    bot_y0 = bot_y1 - 44 * u
    ops_y1 = bot_y0 - 2 * u
    ops_y0 = ops_y1 - 58 * u
    times_y1 = ops_y0 - 2 * u
    times_y0 = times_y1 - 15 * u
    prog_y1 = times_y0 - 2 * u
    prog_y0 = prog_y1 - 4 * u
    sub_y1 = prog_y0 - 6 * u
    sub_y0 = sub_y1 - 12 * u
    title_y1 = sub_y0 - 1 * u
    title_y0 = title_y1 - 17 * u
    cover_y0 = y0
    cover_y1 = title_y0 - 4 * u
    # centered cover frame 112dp wide
    cw = 112 * u
    cx0 = (w - cw) / 2
    _rr(d, [cx0, cover_y0, cx0 + cw, cover_y1], 8 * u, fill=cover_bg, outline=p["hairline"], width=max(1, int(round(1 * u))))
    glyph_note(d, w / 2, (cover_y0 + cover_y1) / 2, 32 * u, on_media)
    # centered title / subtitle bars
    _bar(d, w / 2 - content_w * 0.30, title_y0 + 1 * u, content_w * 0.60, 15 * u, p["text"])
    _bar(d, w / 2 - content_w * 0.22, sub_y0, content_w * 0.44, 10 * u, p["secondary"])
    # progress bar + time bars (left elapsed / right total)
    px0, px1 = x0 + 2 * u, x1 - 2 * u
    _rr(d, [px0, prog_y0, px1, prog_y1], 2 * u, fill=p["hairline"])
    _rr(d, [px0, prog_y0, px0 + (px1 - px0) * 0.38, prog_y1], 2 * u, fill=p["primary"])
    tcy = (times_y0 + times_y1) / 2
    _bar(d, x0, tcy - 5 * u, 26 * u, 10 * u, p["secondary"])
    _bar(d, x1 - 26 * u, tcy - 5 * u, 26 * u, 10 * u, p["secondary"])
    # main controls: 46 / 46 / 58 / 46 / 46 with 6dp gaps, centered
    widths = [46, 46, 58, 46, 46]
    gaps = [0, 6, 6, 6, 6]
    total = sum(widths) + sum(gaps)
    gx = (w - total * u) / 2
    ocy = (ops_y0 + ops_y1) / 2
    painters = [
        lambda cx: glyph_heart(d, cx, ocy, 20 * u, p["secondary"], filled=False, bg=p["surface1"]),
        lambda cx: glyph_prev(d, cx, ocy, 20 * u, p["secondary"]),
        lambda cx: glyph_play(d, cx, ocy, 24 * u, p["primary"]),
        lambda cx: glyph_next(d, cx, ocy, 20 * u, p["secondary"]),
        lambda cx: glyph_timer(d, cx, ocy, 20 * u, p["secondary"]),
    ]
    x = gx
    for bw, gap, fn in zip(widths, gaps, painters):
        x += gap * u
        fn(x + bw * u / 2)
        x += bw * u
    # bottom row: mode icon | next-up text | queue icon
    bcy = (bot_y0 + bot_y1) / 2
    glyph_repeat(d, x0 + 22 * u, bcy, 20 * u, p["secondary"])
    glyph_queue(d, x1 - 22 * u, bcy, 20 * u, p["secondary"])
    nx0 = x0 + 44 * u + 4 * u
    nx1 = x1 - 44 * u - 4 * u
    _bar(d, nx0, bcy - 5 * u, (nx1 - nx0) * 0.55, 10 * u, p["secondary"])


PAINTERS = {
    "2x2": paint_2x2,
    "4x2": paint_4x2,
    "4x4": paint_4x4,
}


def render(width_px: int, height_px: int, theme: str, kind: str) -> Image.Image:
    palette = {k: _rgb(v) for k, v in PALETTES[theme].items()}
    w, h = width_px * SS, height_px * SS
    u = float(PX_PER_DP * SS)
    img = Image.new("RGB", (w, h), palette["surface1"])
    d = ImageDraw.Draw(img)
    cover_bg = palette["secondary"]
    on_media = palette["on_media"]
    PAINTERS[kind](d, w, h, u, palette, cover_bg, on_media)
    # 1dp hairline card border (square-cornered — the host clips the card)
    border = max(1, int(round(1 * u)))
    d.rectangle([0, 0, w - 1, h - 1], outline=palette["hairline"], width=border)
    return img.resize((width_px, height_px), Image.LANCZOS)


def main() -> None:
    targets = [
        ("light", RES / "drawable"),
        ("dark", RES / "drawable-night"),
    ]
    for theme, out_dir in targets:
        out_dir.mkdir(parents=True, exist_ok=True)
        for filename, width, height, kind in PREVIEWS:
            img = render(width, height, theme, kind)
            path = out_dir / filename
            img.save(path, format="PNG", optimize=True)
            size_kb = path.stat().st_size / 1024.0
            print(f"{theme:5s} {path.relative_to(ROOT)}  {img.size[0]}x{img.size[1]}  {size_kb:.1f} KiB")


if __name__ == "__main__":
    main()
