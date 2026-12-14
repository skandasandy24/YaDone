"""YaDone brand art, all from branding/logo.png (gradient, palm leaves, white tick).

Writes
  res/drawable-nodpi/splash_bg.jpg     tall 1080x2340 background: the gradient with the palms moved to the corners
  res/drawable-nodpi/splash_tick.png   900x900 white tick with glow and drop shadow (Splash.kt draws it at 225 dp)
  res/mipmap-*/ic_launcher_art.png     launcher art: the logo, tick with a drop shadow
  SplashShapes.kt                      phone and tick outlines for the splash morph
Run from the project root:  python tools/make_brand.py [preview.png]
"""
import sys
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage
from skimage import measure

RES = "app/src/main/res"
ICON_SCALE = 0.86                      # tick size in the launcher icon, relative to the logo
SHADOW_RGB = (38, 12, 84)

im = np.asarray(Image.open("branding/logo.png").convert("RGB")).astype(np.float64)
H, W, _ = im.shape
gy, gx = np.mgrid[0:H, 0:W]

# ---- smooth gradient under everything (robust fit that ignores the tick and the palms) ----
yy, xx = gy / (W - 1), gx / (W - 1)
A = np.stack([np.ones_like(xx), xx, yy, xx * yy, xx * xx, yy * yy, xx ** 3, yy ** 3], -1).reshape(-1, 8)
px = im.reshape(-1, 3)
keep = np.ones(len(px), bool)
for _ in range(5):
    coef, *_ = np.linalg.lstsq(A[keep], px[keep], rcond=None)
    keep = np.abs(px - A @ coef).mean(1) < 9
plane = (A @ coef).reshape(H, W, 3)

# ---- tick: the large near-white shape; alpha from how far each pixel goes from the gradient to white ----
white = im.min(2) > 200
lab, n = ndimage.label(white)
tick_core = lab == max(range(1, n + 1), key=lambda i: (lab == i).sum())
zone = ndimage.binary_dilation(tick_core, iterations=6)
tick_a = np.clip((im - plane).mean(2) / np.maximum(255 - plane.mean(2), 1), 0, 1) * zone
tick_a[tick_core] = 1.0

# ---- palms: darker than the gradient; split along the diagonal into top-right and bottom-left ----
# the logo's own soft shadow under the tick is also darker: ignore anything within 50 px of the tick
near_tick = ndimage.distance_transform_edt(~tick_core) < 50
dark = np.clip((plane - im).mean(2) - 4, 0, None) * ~near_tick
# keep only the big dark shapes (the palm leaves), with a little room for their soft edges
plab, pn = ndimage.label(dark > 8)
sizes = ndimage.sum(np.ones_like(dark), plab, range(1, pn + 1))
big_palms = np.isin(plab, 1 + np.nonzero(sizes > 3000)[0])
dark = dark * ndimage.binary_dilation(big_palms, iterations=3)
k = np.median(((plane - im)[dark > 20]) / dark[dark > 20][:, None], 0)   # palm tint per channel
bg_logo = np.clip(plane - dark[..., None] * k, 0, 255)                     # the logo without the tick

def blur(m, r): return np.asarray(Image.fromarray(np.clip(m * 255, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r))) / 255.0

# ---- launcher icon: logo, smaller tick, drop shadow ----
cy, cx = ndimage.center_of_mass(tick_core)
def place(alpha, scale):
    img = Image.fromarray((alpha * 255).astype(np.uint8))
    small = img.resize((round(W * scale), round(H * scale)), Image.LANCZOS)
    out = Image.new("L", (W, H), 0)
    out.paste(small, (round(W / 2 - cx * scale), round(H / 2 - cy * scale)))
    return np.asarray(out) / 255.0
t_icon = place(tick_a, ICON_SCALE)
sh = np.roll(blur(t_icon, W * 0.016), round(H * 0.022), axis=0) * 0.6
out = bg_logo * (1 - sh[..., None]) + np.array(SHADOW_RGB) * sh[..., None]
out = out * (1 - t_icon[..., None]) + 255 * t_icon[..., None]
icon = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))
for folder, size in [("mdpi", 108), ("hdpi", 162), ("xhdpi", 216), ("xxhdpi", 324), ("xxxhdpi", 432)]:
    icon.resize((size, size), Image.LANCZOS).save(f"{RES}/mipmap-{folder}/ic_launcher_art.png", optimize=True)

# ---- splash background: stretched gradient, palms in the top-right and bottom-left corners ----
TW, TH = 1080, 2340
ty, tx = np.mgrid[0:TH, 0:TW]
u, v = tx / (TW - 1), ty / (TH - 1)
bg = np.stack([np.ones_like(u), u, v, u * v, u * u, v * v, u ** 3, v ** 3], -1) @ coef
s = TW / W
def sized(m):
    m = Image.fromarray(np.clip(m * 3, 0, 255).astype(np.uint8)).resize((TW, round(H * s)), Image.LANCZOS)
    return np.asarray(m).astype(np.float64) / 3
top, bot = sized(dark * (gx > gy)), sized(dark * (gx <= gy))
layer = np.zeros((TH, TW)); dh = top.shape[0]
layer[:dh] += top; layer[TH - dh:] += bot
Image.fromarray(np.clip(bg - layer[..., None] * k, 0, 255).astype(np.uint8)).save(f"{RES}/drawable-nodpi/splash_bg.jpg", quality=90)

# ---- splash tick: centred on a 900 px canvas, 560 px wide, with glow and drop shadow ----
S, TICK_W = 900, 560
ys, xs = np.nonzero(tick_core)
x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
f = TICK_W / (x1 - x0)
crop = Image.fromarray((tick_a * 255).astype(np.uint8)).crop((x0 - 10, y0 - 10, x1 + 11, y1 + 11))
crop = crop.resize((round(crop.width * f), round(crop.height * f)), Image.LANCZOS)
canvas = Image.new("L", (S, S), 0)
canvas.paste(crop, ((S - crop.width) // 2, (S - crop.height) // 2))
shape = np.asarray(canvas) / 255.0

art = Image.new("RGBA", (S, S), (0, 0, 0, 0))
def put(rgb, alpha):
    l = np.zeros((S, S, 4), np.uint8); l[..., :3] = rgb; l[..., 3] = np.clip(alpha * 255, 0, 255)
    art.alpha_composite(Image.fromarray(l))
put((255, 255, 255), blur(shape, 18) * 0.5)                        # glow
put(SHADOW_RGB, np.roll(blur(shape, 12), 18, axis=0) * 0.55)       # drop shadow
put((255, 255, 255), shape)
art.save(f"{RES}/drawable-nodpi/splash_tick.png", optimize=True)

# ---- outlines for the phone -> tick morph: N points each, by arc length, same direction, best-matched start ----
N = 400
def resample(pts):
    seg = np.r_[0, np.cumsum(np.hypot(*np.diff(pts, axis=0).T))]
    t = np.linspace(0, seg[-1], N, endpoint=False)
    return np.stack([np.interp(t, seg, pts[:, 0]), np.interp(t, seg, pts[:, 1])], 1)
def area(p): return 0.5 * np.sum(p[:, 0] * np.roll(p[:, 1], -1) - np.roll(p[:, 0], -1) * p[:, 1])

c = max(measure.find_contours(shape, 0.5), key=len)[:, ::-1]        # (x, y)
tick = resample(c)
PW, PH, PR = 330, 560, 64                                           # phone body on the 900 canvas
cxp, cyp = S / 2, S / 2
ang = np.linspace(0, 2 * np.pi, 4000, endpoint=False)
def rr_point(a):
    """Rounded rectangle edge along angle a, by bisection on a signed distance."""
    dx, dy = np.cos(a), np.sin(a); lo, hi = 0.0, 1000.0
    for _ in range(40):
        mid = (lo + hi) / 2
        qx, qy = abs(dx * mid) - (PW / 2 - PR), abs(dy * mid) - (PH / 2 - PR)
        inside = np.hypot(max(qx, 0), max(qy, 0)) + min(max(qx, qy), 0) <= PR
        lo, hi = (mid, hi) if inside else (lo, mid)
    return cxp + dx * lo, cyp + dy * lo
phone = resample(np.array([rr_point(a) for a in ang] + [rr_point(0)]))
if np.sign(area(tick)) != np.sign(area(phone)): tick = tick[::-1]
shift = min(range(N), key=lambda k_: np.sum((np.roll(tick, -k_, 0) - phone) ** 2))
tick = np.roll(tick, -shift, 0)

fmt = lambda v: ", ".join(f"{x:.4f}f" for x in v)
open("app/src/main/java/com/missionremind/app/SplashShapes.kt", "w").write(f"""package com.missionremind.app

// Generated by tools/make_brand.py. Do not edit.
/** Phone -> tick morph: {N} matching outline points each, as fractions of the splash box. */
internal object SplashShapes {{
    const val PHONE_W = {PW / S:.4f}f
    const val PHONE_H = {PH / S:.4f}f
    val PHONE_X = floatArrayOf({fmt(phone[:, 0] / S)})
    val PHONE_Y = floatArrayOf({fmt(phone[:, 1] / S)})
    val TICK_X = floatArrayOf({fmt(tick[:, 0] / S)})
    val TICK_Y = floatArrayOf({fmt(tick[:, 1] / S)})
}}
""")
print("ok; tick contour", len(c), "pts; palm tint", np.round(k, 2))

if len(sys.argv) > 1:   # preview sheet: icon, round mask, splash bg (small), tick art on bg, morph frames
    from PIL import ImageDraw
    p = icon.resize((360, 360), Image.LANCZOS)
    mask = Image.new("L", (360, 360), 0); ImageDraw.Draw(mask).ellipse((60, 60, 300, 300), fill=255)
    rnd = Image.new("RGB", (360, 360), (20, 20, 30)); rnd.paste(p, (0, 0), mask)
    bgs = Image.open(f"{RES}/drawable-nodpi/splash_bg.jpg").resize((166, 360))
    on = Image.open(f"{RES}/drawable-nodpi/splash_bg.jpg").crop((90, 720, 990, 1620)).convert("RGBA")
    on.alpha_composite(art); on = on.convert("RGB").resize((360, 360))
    frames = Image.new("RGB", (5 * 180, 180), (70, 40, 150)); d = ImageDraw.Draw(frames)
    for j, t in enumerate([0, .25, .5, .75, 1]):
        pts = phone * (1 - t) + tick * t
        d.polygon([(j * 180 + x / S * 180, y / S * 180) for x, y in pts], fill="white")
    sheet = Image.new("RGB", (360 * 3 + 166 + 40, 360 + 190), (0, 0, 0))
    sheet.paste(p, (0, 0)); sheet.paste(rnd, (370, 0)); sheet.paste(on, (740, 0)); sheet.paste(bgs, (1110, 0)); sheet.paste(frames, (0, 370))
    sheet.save(sys.argv[1])
