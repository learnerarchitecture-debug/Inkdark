"""Generate InkDark's brand assets: launcher icons, brand sheet, store graphics and SVG logo.

The InkDark mark is one shared geometry (108 x 108 viewBox):
  * an ink drop shaped like a fountain-pen nib, filled with an ink-blue -> quill-teal gradient
  * a breather hole + slit (transparent cut-outs via even-odd)
  * a warm amber "ember" floating inside the breather hole (the night light)
  * optional ink underlines for the full lockup

Run from the repo root:  python branding/generate_brand_assets.py
"""
from __future__ import annotations

from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
BRAND = ROOT / "branding"
RES = ROOT / "app" / "src" / "main" / "res"

# Brand palette
VOID = (6, 8, 13)
SURFACE = (12, 16, 24)
CARD = (18, 25, 38)
TEXT = (233, 238, 248)
MUTED = (141, 153, 175)
INK_BLUE = (108, 140, 255)
INK_BLUE_SOFT = (169, 190, 255)
QUILL_TEAL = (79, 209, 197)
EMBER = (255, 196, 107)
EMBER_DEEP = (255, 164, 74)

FONT_BOLD = r"C:\Windows\Fonts\segoeuib.ttf"
FONT_SEMI = r"C:\Windows\Fonts\seguisb.ttf"
FONT_REG = r"C:\Windows\Fonts\segoeui.ttf"
FONT_LIGHT = r"C:\Windows\Fonts\segoeuil.ttf"


# ----------------------------------------------------------------------------- helpers

def font(path: str, size: int) -> ImageFont.FreeTypeFont:
    try:
        return ImageFont.truetype(path, size)
    except OSError:
        return ImageFont.load_default()


def bezier(p0, c1, c2, p3, n=40):
    out = []
    for i in range(n + 1):
        t = i / n
        mt = 1 - t
        x = mt**3 * p0[0] + 3 * mt**2 * t * c1[0] + 3 * mt * t**2 * c2[0] + t**3 * p3[0]
        y = mt**3 * p0[1] + 3 * mt**2 * t * c1[1] + 3 * mt * t**2 * c2[1] + t**3 * p3[1]
        out.append((x, y))
    return out


def drop_points():
    pts = []
    pts += bezier((54, 20), (71, 20), (82, 31), (82, 46))
    pts += bezier((82, 46), (82, 63), (68, 77), (54, 92))
    pts += bezier((54, 92), (40, 77), (26, 63), (26, 46))
    pts += bezier((26, 46), (26, 31), (37, 20), (54, 20))
    return pts


def gradient_rgb(h: int, w: int, p0, p1, stops):
    """Linear gradient. stops: list of (pos, (r,g,b)). Returns float32 array (h,w,3)."""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    dx, dy = p1[0] - p0[0], p1[1] - p0[1]
    denom = dx * dx + dy * dy
    t = np.clip(((xx - p0[0]) * dx + (yy - p0[1]) * dy) / denom, 0, 1)
    out = np.zeros((h, w, 3), dtype=np.float32)
    for i in range(len(stops) - 1):
        a_pos, a_col = stops[i]
        b_pos, b_col = stops[i + 1]
        seg = (t >= a_pos) & (t <= b_pos if i == len(stops) - 2 else t < b_pos)
        local = np.clip((t - a_pos) / max(1e-6, (b_pos - a_pos)), 0, 1)
        for c in range(3):
            out[..., c] = np.where(seg, a_col[c] + (b_col[c] - a_col[c]) * local, out[..., c])
    return out


def rounded_mask(size: int, radius_frac: float) -> Image.Image:
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    r = int(size * radius_frac)
    d.rounded_rectangle((0, 0, size - 1, size - 1), radius=r, fill=255)
    return mask


def circle_mask(size: int) -> Image.Image:
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, size - 1, size - 1), fill=255)
    return mask


# ----------------------------------------------------------------------------- mark

def draw_mark(size: int, mark_scale: float = 1.0, with_underline: bool = False, ss: int = 4) -> Image.Image:
    """RGBA layer (size x size) containing the InkDark mark on transparency."""
    S = size * ss
    u = S / 108.0

    def P(x, y):
        return (((x - 54) * mark_scale + 54) * u, ((y - 54) * mark_scale + 54) * u)

    # --- drop mask (supersampled)
    mask = Image.new("L", (S, S), 0)
    md = ImageDraw.Draw(mask)
    md.polygon([P(x, y) for x, y in drop_points()], fill=255)
    # breather hole
    hx, hy = P(54, 47)
    hr = 6.0 * mark_scale * u
    md.ellipse((hx - hr, hy - hr, hx + hr, hy + hr), fill=0)
    # slit tapering to the tip
    slit = [(52.7, 47.5), (55.3, 47.5), (54.35, 86.5), (53.65, 86.5)]
    md.polygon([P(x, y) for x, y in slit], fill=0)

    # --- gradient fill
    g0, g1 = P(36, 22), P(64, 92)
    stops = [(0.0, INK_BLUE_SOFT), (0.45, INK_BLUE), (1.0, QUILL_TEAL)]
    grad = gradient_rgb(S, S, g0, g1, stops)
    alpha = np.asarray(mask, dtype=np.float32) / 255.0
    layer = np.zeros((S, S, 4), dtype=np.float32)
    layer[..., :3] = grad
    layer[..., 3] = alpha * 255.0

    # --- sheen on the left flank
    sheen_pts = []
    for i in range(25):
        t = i / 24
        # quadratic-ish curve hugging the left edge of the drop
        x = 36.5 + 16.0 * t * t - 9.0 * t
        y = 31.0 + 34.0 * t
        sheen_pts.append(P(x, y))
    sheen = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sheen)
    sw = max(1, int(2.0 * mark_scale * u))
    sd.line(sheen_pts, fill=(255, 255, 255, 78), width=sw, joint="curve")
    for pt in (sheen_pts[0], sheen_pts[-1]):
        r = sw / 2
        sd.ellipse((pt[0] - r, pt[1] - r, pt[0] + r, pt[1] + r), fill=(255, 255, 255, 78))

    # --- ember glow inside the breather hole
    cx, cy = P(54, 47)
    glow_r = 13.0 * mark_scale * u
    x0, x1 = int(max(0, cx - glow_r)), int(min(S, cx + glow_r + 1))
    y0, y1 = int(max(0, cy - glow_r)), int(min(S, cy + glow_r + 1))
    if x1 > x0 and y1 > y0:
        gy, gx = np.mgrid[y0:y1, x0:x1].astype(np.float32)
        dist = np.sqrt((gx - cx) ** 2 + (gy - cy) ** 2)
        ga = np.clip(1.0 - dist / glow_r, 0, 1) ** 2.2 * 0.55
        glow = np.zeros((y1 - y0, x1 - x0, 4), dtype=np.float32)
        glow[..., 0], glow[..., 1], glow[..., 2] = EMBER
        glow[..., 3] = ga * 255.0
        layer[y0:y1, x0:x1] = alpha_composite(layer[y0:y1, x0:x1], glow)

    er = 2.9 * mark_scale * u
    ealpha = np.zeros((S, S), dtype=np.float32)
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    edist = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    emask = np.clip((er - edist) + 1.0, 0, 1)
    emb = np.zeros((S, S, 4), dtype=np.float32)
    emb[..., 0], emb[..., 1], emb[..., 2] = EMBER
    emb[..., 3] = emask * 255.0
    layer = alpha_composite(layer, emb)

    # --- underlines (full lockup only)
    if with_underline:
        ul = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        ud = ImageDraw.Draw(ul)
        # stroke 1: blue -> teal gradient wave
        wave1 = []
        for i in range(61):
            t = i / 60
            x = 28.0 + 54.0 * t
            y = 99.0 - 2.4 * np.sin(t * np.pi * 2.0) * (0.4 + 0.6 * t)
            wave1.append((x * u, y * u))
        w1 = max(1, int(2.7 * u))
        for i in range(len(wave1) - 1):
            k = i / (len(wave1) - 1)
            col = lerp_rgb(INK_BLUE, QUILL_TEAL, k)
            ud.line([wave1[i], wave1[i + 1]], fill=(*col, 235), width=w1)
            r = w1 / 2
            ud.ellipse((wave1[i][0] - r, wave1[i][1] - r, wave1[i][0] + r, wave1[i][1] + r), fill=(*col, 235))
        # stroke 2: short amber tail
        wave2 = []
        for i in range(31):
            t = i / 30
            x = 42.0 + 30.0 * t
            y = 104.5 + 1.2 * np.sin(t * np.pi)
            wave2.append((x * u, y * u))
        w2 = max(1, int(2.1 * u))
        for i in range(len(wave2) - 1):
            ud.line([wave2[i], wave2[i + 1]], fill=(*EMBER, 215), width=w2)
            r = w2 / 2
            ud.ellipse((wave2[i][0] - r, wave2[i][1] - r, wave2[i][0] + r, wave2[i][1] + r), fill=(*EMBER, 215))
        ul_arr = np.asarray(ul, dtype=np.float32)
        layer = alpha_composite(layer, ul_arr)

    layer = np.clip(layer, 0, 255).astype(np.uint8)
    out = Image.fromarray(layer, "RGBA")
    out = out.resize((size, size), Image.LANCZOS)
    out = out.filter(ImageFilter.GaussianBlur(0.25)) if size >= 512 else out
    return out


def lerp_rgb(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def alpha_composite(dst: np.ndarray, src: np.ndarray) -> np.ndarray:
    """Straight-alpha 'over' compositing on float arrays (H,W,4), values 0..255."""
    sa = src[..., 3:4] / 255.0
    da = dst[..., 3:4] / 255.0
    out_a = sa + da * (1 - sa)
    out_rgb = (src[..., :3] * sa + dst[..., :3] * da * (1 - sa)) / np.maximum(out_a, 1e-6)
    out = np.concatenate([out_rgb, out_a * 255.0], axis=-1)
    return np.where(out_a > 1e-6, out, dst)


# ----------------------------------------------------------------------------- backgrounds

def aurora_wide(w: int, h: int) -> Image.Image:
    """Deep ink background with soft blue/teal/ember glows, any aspect ratio."""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    aspect = w / h
    x = (xx / (w - 1)) * aspect
    y = yy / (h - 1)

    base = np.zeros((h, w, 3), dtype=np.float32)
    top = np.array([13, 19, 34], dtype=np.float32)
    bot = np.array([5, 7, 11], dtype=np.float32)
    for c in range(3):
        base[..., c] = top[c] + (bot[c] - top[c]) * y

    def add_glow(gx, gy, sigma, color, power):
        d2 = ((x - gx) ** 2 + (y - gy) ** 2) / (sigma * sigma)
        g = np.exp(-d2 * 1.4) * power
        for c in range(3):
            base[..., c] += color[c] * g

    add_glow(0.16 * aspect, 0.88, 0.62, (34, 62, 140), 0.85)
    add_glow(0.88 * aspect, 0.94, 0.50, (26, 104, 98), 0.62)
    add_glow(0.86 * aspect, 0.08, 0.36, (255, 172, 84), 0.20)
    add_glow(0.52 * aspect, 0.46, 0.68, (46, 74, 168), 0.30)

    rx = (xx / (w - 1) - 0.5) * 1.25
    ry = yy / (h - 1) - 0.5
    r = np.sqrt(rx * rx + ry * ry)
    vig = np.clip(1.12 - r * 0.55, 0.72, 1.05)[..., None]
    return Image.fromarray(np.clip(base * vig, 0, 255).astype(np.uint8), "RGB")


def aurora_background(size: int, hi: int | None = None) -> Image.Image:
    """Square deep-ink background (kept for icons)."""
    return aurora_wide(hi or size, hi or size)


# ----------------------------------------------------------------------------- icon composition

def make_icon(size: int, mark_scale: float = 0.9, mask: str | None = "squircle",
              with_underline: bool = False, bg_hi: int | None = None) -> Image.Image:
    hi = bg_hi or (size * 2 if size <= 256 else size)
    bg = aurora_background(hi).convert("RGBA")

    # soft glow behind the mark
    arr = np.asarray(bg, dtype=np.float32).copy()
    yy, xx = np.mgrid[0:hi, 0:hi].astype(np.float32)
    cx = cy = hi / 2
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / hi
    glow = np.clip(1 - d / 0.36, 0, 1) ** 2
    for c, v in enumerate((52, 86, 170)):
        arr[..., c] = np.clip(arr[..., c] + glow * v * 0.55, 0, 255)
    bg = Image.fromarray(arr.astype(np.uint8), "RGBA")

    mark = draw_mark(hi, mark_scale=mark_scale, with_underline=with_underline, ss=2 if hi >= 1024 else 4)
    bg.alpha_composite(mark)
    img = bg.resize((size, size), Image.LANCZOS) if hi != size else bg

    if mask == "squircle":
        m = rounded_mask(size, 0.225)
        out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        out.paste(img, (0, 0), m)
        return out
    if mask == "round":
        m = circle_mask(size)
        out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        out.paste(img, (0, 0), m)
        return out
    return img


# ----------------------------------------------------------------------------- typography helpers

def draw_text_gradient(base: Image.Image, xy, text: str, fnt: ImageFont.FreeTypeFont, stops):
    mask = Image.new("L", base.size, 0)
    ImageDraw.Draw(mask).text(xy, text, font=fnt, fill=255)
    bbox = mask.getbbox()
    if not bbox:
        return
    w, h = base.size
    grad = gradient_rgb(h, w, (bbox[0], bbox[1]), (bbox[2], bbox[1]), stops).astype(np.uint8)
    layer = Image.fromarray(np.dstack([grad, np.asarray(mask)]), "RGBA")
    if base.mode == "RGBA":
        base.alpha_composite(layer)
    else:
        base.paste(Image.fromarray(grad), (0, 0), mask)


def draw_wordmark(base: Image.Image, x: int, y: int, size: int, tagline: bool = True):
    f = font(FONT_BOLD, size)
    d = ImageDraw.Draw(base)
    d.text((x, y), "Ink", font=f, fill=(*TEXT, 255))
    ink_w = d.textlength("Ink", font=f)
    draw_text_gradient(base, (x + int(ink_w) - int(size * 0.02), y), "Dark", f,
                       [(0.0, (255, 214, 150)), (0.55, EMBER), (1.0, EMBER_DEEP)])
    if tagline:
        tf = font(FONT_REG, max(14, int(size * 0.235)))
        d.text((x + 4, y + int(size * 1.22)), "Read anything. Stay in the dark.", font=tf, fill=(*MUTED, 255))
    return ink_w


# ----------------------------------------------------------------------------- outputs

def build_sheet(icon_path: Path):
    W, H = 1600, 1000
    base = aurora_wide(W, H).convert("RGBA")

    icon = make_icon(540, mark_scale=0.9, mask="squircle", bg_hi=540)
    # soft shadow / glow behind icon
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.rounded_rectangle((96, 236, 96 + 528, 236 + 528), radius=115, fill=(60, 104, 230, 100))
    glow = glow.filter(ImageFilter.GaussianBlur(64))
    base.alpha_composite(glow)
    base.alpha_composite(icon, (90, 230))

    d = ImageDraw.Draw(base)
    draw_wordmark(base, 720, 250, 138)
    d = ImageDraw.Draw(base)

    # chip line
    cf = font(FONT_SEMI, 24)
    chip = "100% OFFLINE   ·   0 INTERNET PERMISSIONS   ·   DARK BY DEFAULT"
    d.text((726, 500), chip, font=cf, fill=(*INK_BLUE, 255))

    # divider
    d.line([(726, 566), (1500, 566)], fill=(*CARD, 255), width=2)

    # palette
    swatches = [
        ("Ink Void", VOID), ("Surface", SURFACE), ("Ink Blue", INK_BLUE),
        ("Quill Teal", QUILL_TEAL), ("Ember", EMBER), ("Ink Text", TEXT),
    ]
    sx = 726
    sf = font(FONT_SEMI, 20)
    sff = font(FONT_REG, 18)
    for name, col in swatches:
        d.rounded_rectangle((sx, 606, sx + 96, 702), radius=22, fill=(*col, 255), outline=(*CARD, 255), width=2)
        d.text((sx, 716), name, font=sf, fill=(*TEXT, 255))
        d.text((sx, 744), "#%02X%02X%02X" % col, font=sff, fill=(*MUTED, 255))
        sx += 126

    # format badges
    fy = 826
    d.text((726, fy - 34), "READS", font=font(FONT_SEMI, 18), fill=(*MUTED, 255))
    bf = font(FONT_BOLD, 22)
    for i, label in enumerate(["TXT", "LOG", "MD", "HTML", "JSON", "XML", "CSV", "CODE"]):
        bx = 726 + i * 92
        d.rounded_rectangle((bx, fy, bx + 80, fy + 44), radius=14, fill=(*CARD, 255), outline=(30, 42, 66, 255), width=2)
        tw = d.textlength(label, font=bf)
        d.text((bx + (80 - tw) / 2, fy + 8), label, font=bf, fill=(*INK_BLUE_SOFT, 255))

    d.text((90, 880), "INK", font=font(FONT_SEMI, 20), fill=(*MUTED, 255))
    d.text((90, 908), "Ink drop nib  ·  ember breather hole  ·  ink flourish", font=font(FONT_REG, 20), fill=(*TEXT, 255))
    d.text((90, 940), "Adaptive icon · splash · animated intro · reading chrome", font=font(FONT_REG, 18), fill=(*MUTED, 255))

    d.text((1500 - d.textlength("v1.0.0", font=font(FONT_SEMI, 20)), 940), "v1.0.0",
           font=font(FONT_SEMI, 20), fill=(*MUTED, 255))
    base.convert("RGB").save(BRAND / "inkdark-brand-sheet.png")


def build_feature_graphic():
    W, H = 1024, 500
    base = aurora_wide(W, H).convert("RGBA")

    icon = make_icon(300, mark_scale=0.9, mask="squircle")
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.rounded_rectangle((72, 108, 72 + 284, 108 + 284), radius=64, fill=(60, 104, 230, 95))
    glow = glow.filter(ImageFilter.GaussianBlur(40))
    base.alpha_composite(glow)
    base.alpha_composite(icon, (64, 100))
    draw_wordmark(base, 416, 150, 92)
    d = ImageDraw.Draw(base)
    d.text((420, 356), "TXT · MD · HTML · JSON · XML · CSV · CODE", font=font(FONT_SEMI, 22), fill=(*INK_BLUE, 255))
    d.text((420, 402), "Dark by default. Offline forever.", font=font(FONT_REG, 20), fill=(*MUTED, 255))
    base.convert("RGB").save(BRAND / "inkdark-feature-graphic.png")


def build_mipmaps():
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, size in densities.items():
        folder = RES / f"mipmap-{name}"
        folder.mkdir(parents=True, exist_ok=True)
        legacy = make_icon(size, mark_scale=0.9, mask="squircle")
        legacy.save(folder / "ic_launcher.png")
        rnd = make_icon(size, mark_scale=0.84, mask="round")
        rnd.save(folder / "ic_launcher_round.png")


def write_svg_logo():
    svg = """<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 108 108">
  <defs>
    <radialGradient id="bg" cx="50%" cy="46%" r="75%">
      <stop offset="0%" stop-color="#1A2748"/>
      <stop offset="55%" stop-color="#0D1322"/>
      <stop offset="100%" stop-color="#05070C"/>
    </radialGradient>
    <linearGradient id="ink" x1="36" y1="22" x2="64" y2="92" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#A9BEFF"/>
      <stop offset="45%" stop-color="#6C8CFF"/>
      <stop offset="100%" stop-color="#4FD1C5"/>
    </linearGradient>
    <radialGradient id="ember" cx="50%" cy="50%" r="50%">
      <stop offset="0%" stop-color="#FFC46B"/>
      <stop offset="100%" stop-color="#FFA44A"/>
    </radialGradient>
    <radialGradient id="emberGlow" cx="50%" cy="50%" r="50%">
      <stop offset="0%" stop-color="#FFC46B" stop-opacity="0.55"/>
      <stop offset="100%" stop-color="#FFC46B" stop-opacity="0"/>
    </radialGradient>
  </defs>
  <rect width="108" height="108" rx="24" fill="url(#bg)"/>
  <g transform="translate(54 54) scale(0.9) translate(-54 -54)">
    <path fill="url(#ink)" fill-rule="evenodd" d="M54 20 C71 20 82 31 82 46 C82 63 68 77 54 92 C40 77 26 63 26 46 C26 31 37 20 54 20 Z M54 41 A6 6 0 1 0 54 53 A6 6 0 1 0 54 41 Z M52.7 47.5 L55.3 47.5 L54.35 86.5 L53.65 86.5 Z"/>
    <circle cx="54" cy="47" r="13" fill="url(#emberGlow)"/>
    <circle cx="54" cy="47" r="2.9" fill="url(#ember)"/>
  </g>
</svg>
"""
    (BRAND / "inkdark-logo.svg").write_text(svg, encoding="utf-8")

    svg_plain = svg.replace('  <rect width="108" height="108" rx="24" fill="url(#bg)"/>\n', "")
    (BRAND / "inkdark-mark.svg").write_text(svg_plain, encoding="utf-8")


def main():
    BRAND.mkdir(parents=True, exist_ok=True)
    icon1024 = make_icon(1024, mark_scale=0.9, mask=None)
    icon1024.convert("RGB").save(BRAND / "inkdark-icon-1024.png")
    make_icon(512, mark_scale=0.9, mask=None).convert("RGB").save(BRAND / "inkdark-icon-512.png")
    make_icon(192, mark_scale=0.9, mask="squircle").save(BRAND / "inkdark-icon-192.png")
    build_sheet(BRAND / "inkdark-icon-1024.png")
    build_feature_graphic()
    build_mipmaps()
    write_svg_logo()
    print("Brand assets written to", BRAND)


if __name__ == "__main__":
    main()
