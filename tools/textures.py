"""Procedural texture painting for the Disaster Remote and all mod sprites."""
import math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

rng = np.random.default_rng(7)

def noise(w, h, scale=1.0, octaves=3, seed=0):
    r = np.random.default_rng(seed)
    out = np.zeros((h, w))
    amp = 1.0
    for o in range(octaves):
        cw, ch = max(2, int(w / (8 / (2 ** o)) * scale)), max(2, int(h / (8 / (2 ** o)) * scale))
        base = r.random((ch, cw))
        img = Image.fromarray((base * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC)
        out += np.asarray(img) / 255.0 * amp
        amp *= 0.5
    out -= out.min(); out /= max(out.max(), 1e-6)
    return out

def tileable_noise(w, h, cells=8, octaves=4, seed=0):
    r = np.random.default_rng(seed)
    out = np.zeros((h, w)); amp = 1; total = 0
    for o in range(octaves):
        c = cells * (2 ** o)
        grid = r.random((c, c))
        ys = np.linspace(0, c, h, endpoint=False); xs = np.linspace(0, c, w, endpoint=False)
        x0 = np.floor(xs).astype(int); y0 = np.floor(ys).astype(int)
        fx = xs - x0; fy = ys - y0
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
        a = grid[np.ix_(y0 % c, x0 % c)]; b = grid[np.ix_(y0 % c, (x0 + 1) % c)]
        cc = grid[np.ix_((y0 + 1) % c, x0 % c)]; d = grid[np.ix_((y0 + 1) % c, (x0 + 1) % c)]
        top = a + (b - a) * fx[None, :]; bot = cc + (d - cc) * fx[None, :]
        out += (top + (bot - top) * fy[:, None]) * amp
        total += amp; amp *= 0.5
    out /= total
    out -= out.min(); out /= max(out.max(), 1e-6)
    return out

def clamp8(a): return np.clip(a, 0, 255).astype(np.uint8)

# ----------------------------------------------------------------------------- device materials
# Each painter receives (w, h) in texels and returns an RGBA array (h, w, 4).

def metal(w, h, base, seed, brushed=True, bevel=True, light=1.0):
    n = noise(w, h, 2.0, 3, seed)
    arr = np.zeros((h, w, 4))
    col = np.array(base, dtype=float)
    shade = 0.88 + n * 0.18
    if brushed:
        streak = np.asarray(Image.fromarray(clamp8(np.random.default_rng(seed).random((h, w)) * 255)).filter(ImageFilter.BoxBlur(0)).resize((w, h))) / 255.0
        streak = np.repeat(streak.mean(axis=0, keepdims=True), h, axis=0) * 0.08
        shade += streak - 0.04
    # vertical gradient (top light)
    grad = np.linspace(1.08, 0.9, h)[:, None]
    shade = shade * grad * light
    arr[..., :3] = col[None, None, :] * shade[..., None]
    arr[..., 3] = 255
    if bevel and w > 3 and h > 3:
        arr[0, :, :3] *= 1.35; arr[:, 0, :3] *= 1.25
        arr[-1, :, :3] *= 0.6; arr[:, -1, :3] *= 0.7
    return arr

def solid(w, h, c):
    a = np.zeros((h, w, 4)); a[..., :3] = c; a[..., 3] = 255; return a

def paint(name, w, h):
    import zlib; seed = zlib.crc32(name.encode()) % 1000
    GUN = (62, 66, 74); DARK = (34, 36, 41); LIGHT = (96, 101, 110)
    if name == "shell_front_rim" or name == "shell_side" or name == "shell_top" or name == "shell_bottom":
        a = metal(w, h, GUN, seed)
        if name == "shell_side":
            for y in range(2, h - 2, 3): a[y, :, :3] *= 0.82  # machined grooves
        return a
    if name == "shell_back":
        a = metal(w, h, (52, 55, 62), seed)
        return a
    if name == "face_plate":
        a = metal(w, h, (78, 83, 92), seed, light=1.05)
        img = Image.fromarray(clamp8(a)); d = ImageDraw.Draw(img)
        # engraved panel seams
        d.line([(1, int(h * 0.42)), (w - 2, int(h * 0.42))], fill=(44, 47, 53, 255))
        d.line([(1, int(h * 0.42) + 1), (w - 2, int(h * 0.42) + 1)], fill=(120, 126, 136, 255))
        # hazard stripe band at the bottom
        band = int(h * 0.06) + 1
        for x in range(w):
            for y in range(h - band - 1, h - 1):
                if ((x + y) // 2) % 2 == 0: img.putpixel((x, y), (214, 170, 32, 255))
                else: img.putpixel((x, y), (28, 28, 30, 255))
        # tiny label
        for i, x in enumerate(range(2, min(w - 2, 12))):
            if i % 2 == 0: img.putpixel((x, int(h * 0.47)), (170, 176, 186, 255))
        return np.asarray(img).astype(float)
    if name == "bezel":
        a = metal(w, h, DARK, seed, brushed=False)
        a[1:-1, 1:-1, :3] *= 0.7
        return a
    if name == "screen":
        a = np.zeros((h, w, 4)); a[..., 3] = 255
        yy, xx = np.mgrid[0:h, 0:w]
        g = 0.35 + 0.65 * (1 - yy / h)
        a[..., 0] = 8 + 10 * g; a[..., 1] = 22 + 30 * g; a[..., 2] = 20 + 22 * g
        refl = ((xx + yy * 0.6) % (w * 1.4) < w * 0.25)
        a[refl, :3] += 18
        for y in range(0, h, 2): a[y, :, :3] *= 0.85  # scanlines
        return a
    if name == "guard":
        a = np.zeros((h, w, 4)); a[..., 3] = 255
        yy, xx = np.mgrid[0:h, 0:w]
        stripe = ((xx + yy) // 3) % 2 == 0
        a[stripe, :3] = (222, 176, 30); a[~stripe, :3] = (26, 26, 28)
        cx, cy = w / 2, h / 2
        inner = ((xx - cx + 0.5) / (w * 0.36)) ** 2 + ((yy - cy + 0.5) / (h * 0.36)) ** 2 < 1
        a[inner, :3] = (20, 20, 22)
        return a
    if name == "guard_side": return metal(w, h, (190, 150, 30), seed, brushed=False)
    if name == "button_top" or name == "button_dome":
        a = np.zeros((h, w, 4)); a[..., 3] = 255
        yy, xx = np.mgrid[0:h, 0:w]
        cx, cy = (w - 1) / 2, (h - 1) / 2
        r = np.sqrt(((xx - cx) / max(w / 2, 1)) ** 2 + ((yy - cy) / max(h / 2, 1)) ** 2)
        base = np.clip(1.15 - r * 0.55, 0.45, 1.2)
        a[..., 0] = 205 * base; a[..., 1] = 26 * base; a[..., 2] = 22 * base
        hl = ((xx - cx * 0.6) ** 2 + (yy - cy * 0.55) ** 2) < (min(w, h) * 0.18) ** 2
        a[hl, :3] = (255, 140, 130)
        if name == "button_top":
            ring = (r > 0.82)
            a[ring, :3] *= 0.6
        return a
    if name == "button_side":
        a = solid(w, h, (150, 18, 16)); a[0, :, :3] = (220, 60, 50); a[-1, :, :3] = (90, 10, 8); return a
    if name == "rubber":
        a = solid(w, h, (30, 31, 34))
        for y in range(0, h, 2): a[y, :, :3] = (44, 45, 49)
        n = noise(w, h, 3, 2, seed); a[..., :3] *= (0.9 + n[..., None] * 0.2)
        return a
    if name in ("cap", "cap_bottom", "antenna", "edge_dark", "dial_side", "clip"):
        a = metal(w, h, (40, 42, 47) if name != "clip" else (70, 74, 82), seed)
        if name == "cap_bottom":
            img = Image.fromarray(clamp8(a)); d = ImageDraw.Draw(img)
            d.rectangle([w // 2 - 2, h // 2 - 1, w // 2 + 2, h // 2], fill=(18, 18, 20, 255))  # usb-c port
            a = np.asarray(img).astype(float)
        if name == "clip":
            for y in range(1, h - 1, 3): a[y, 1:-1, :3] *= 0.75
        return a
    if name == "vent":
        a = metal(w, h, (40, 42, 47), seed)
        for x in range(1, w - 1, 2): a[1:-1, x, :3] = (16, 16, 18)
        return a
    if name == "antenna_top": return solid(w, h, (30, 30, 32))
    if name == "edge_light": return metal(w, h, LIGHT, seed, brushed=False)
    if name == "battery":
        a = metal(w, h, (46, 49, 55), seed)
        img = Image.fromarray(clamp8(a)); d = ImageDraw.Draw(img)
        d.rectangle([1, 1, w - 2, h - 2], outline=(30, 32, 36, 255))
        for y in range(4, h - 4, 3): d.line([(3, y), (w - 4, y)], fill=(62, 66, 74, 255))
        # warning label
        lw, lh = max(6, w // 2), max(4, h // 6)
        x0, y0 = (w - lw) // 2, h // 6
        d.rectangle([x0, y0, x0 + lw, y0 + lh], fill=(214, 170, 32, 255))
        d.line([(x0 + 1, y0 + lh // 2), (x0 + lw - 1, y0 + lh // 2)], fill=(30, 30, 30, 255))
        return np.asarray(img).astype(float)
    if name == "screw":
        a = np.zeros((h, w, 4)); a[..., :3] = (168, 172, 180); a[..., 3] = 255
        a[0, :, :3] = (210, 214, 220); a[-1, :, :3] = (90, 92, 98)
        if w >= 2 and h >= 2: a[h // 2, :, :3] = (60, 62, 66)
        return a
    if name == "speaker":
        a = solid(w, h, (22, 22, 24))
        for x in range(0, w, 2): a[:, x, :3] = (50, 52, 56)
        return a
    if name == "dial":
        a = metal(w, h, (150, 154, 162), seed, brushed=False)
        a[h // 2, w // 2:, :3] = (200, 40, 30)
        return a
    if name == "led_green":
        a = solid(w, h, (40, 230, 90)); a[0, 0, :3] = (200, 255, 210); return a
    if name == "led_red":
        a = solid(w, h, (240, 40, 30)); a[0, 0, :3] = (255, 200, 190); return a
    raise KeyError(name)

# ----------------------------------------------------------------------------- packer

class Packer:
    def __init__(self, size):
        self.size = size; self.x = 0; self.y = 0; self.row = 0
    def place(self, w, h):
        if self.x + w > self.size:
            self.x = 0; self.y += self.row; self.row = 0
        if self.y + h > self.size: raise RuntimeError("texture atlas full")
        p = (self.x, self.y); self.x += w; self.row = max(self.row, h)
        return p

# ----------------------------------------------------------------------------- skins / sprites

def steve_skin():
    """Neutral placeholder skin used only inside the Blockbench project (the game uses the player's skin)."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    skin = (196, 140, 108, 255); sleeve = (0, 168, 168, 255)
    for (x, y, w, h) in [(40, 16, 16, 16), (32, 48, 16, 16)]:
        d.rectangle([x, y, x + w - 1, y + h - 1], fill=skin)
        d.rectangle([x, y + 4, x + w - 1, y + 7], fill=sleeve)
    return img

def icon_sheet():
    """15 disaster icons, 32x32 each in a 4x4 grid (128x128)."""
    S = 32
    sheet = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    def cell(i):
        im = Image.new("RGBA", (S * 4, S * 4), (0, 0, 0, 0))  # supersample
        return im, ImageDraw.Draw(im)
    W = S * 4
    drawers = []
    def tornado(d):
        for k in range(9):
            y = 14 + k * 12; w = 52 - k * 5.2
            d.ellipse([W / 2 - w + (k % 2) * 6 - 3, y, W / 2 + w + (k % 2) * 6 - 3, y + 10], outline=(210, 220, 230, 255), width=5)
        d.line([(W / 2 + 4, 118), (W / 2 + 10, 125)], fill=(170, 180, 190, 255), width=5)
    def supercell(d):
        d.ellipse([12, 20, 116, 64], fill=(110, 120, 150, 255)); d.rectangle([20, 40, 108, 66], fill=(90, 98, 128, 255))
        d.polygon([(64, 62), (50, 92), (64, 92), (52, 122), (82, 82), (66, 82), (78, 62)], fill=(255, 230, 80, 255))
    def hurricane(d):
        for arm in range(3):
            pts = []
            for t in range(60):
                a = t * 0.12 + arm * 2.094; r = 6 + t * 0.95
                pts.append((W / 2 + math.cos(a) * r, W / 2 + math.sin(a) * r))
            d.line(pts, fill=(200, 225, 245, 255), width=9)
        d.ellipse([W / 2 - 9, W / 2 - 9, W / 2 + 9, W / 2 + 9], fill=(40, 60, 90, 255))
    def flood(d):
        d.polygon([(20, 70), (44, 50), (68, 70)], fill=(160, 90, 60, 255)); d.rectangle([26, 70, 62, 92], fill=(210, 190, 160, 255))
        for k in range(3):
            y = 78 + k * 14
            d.line([(x, y + math.sin(x * 0.12 + k) * 5) for x in range(6, 124, 4)], fill=(80, 160, 235, 255), width=8)
    def tsunami(d):
        pts = [(4, 118)] + [(x, 118 - (90 * math.exp(-((x - 70) / 34) ** 2))) for x in range(4, 124, 4)] + [(124, 118)]
        d.polygon(pts, fill=(40, 120, 200, 255))
        d.arc([56, 20, 110, 70], 180, 330, fill=(230, 245, 255, 255), width=8)
    def quake(d):
        d.rectangle([6, 70, 122, 118], fill=(130, 100, 70, 255))
        d.line([(40, 70), (52, 86), (44, 98), (60, 118)], fill=(30, 20, 10, 255), width=7)
        d.line([(84, 70), (76, 88), (90, 104)], fill=(30, 20, 10, 255), width=6)
        for k in range(3): d.arc([20 - k * 10, 20 - k * 6, 108 + k * 10, 80 + k * 6], 200, 340, fill=(240, 200, 120, 255), width=4)
    def volcano(d):
        d.polygon([(6, 120), (48, 52), (80, 52), (122, 120)], fill=(80, 60, 55, 255))
        d.polygon([(48, 52), (56, 66), (64, 56), (72, 70), (80, 52)], fill=(255, 110, 20, 255))
        for k, (x, y) in enumerate([(40, 30), (64, 14), (90, 32), (54, 22), (76, 24)]): d.ellipse([x - 7, y - 7, x + 7, y + 7], fill=(255, 150 - k * 15, 30, 255))
    def wildfire(d):
        for x, h in [(24, 70), (58, 92), (96, 76)]:
            d.polygon([(x - 18, 120), (x, 120 - h), (x + 18, 120)], fill=(240, 100, 20, 255))
            d.polygon([(x - 9, 120), (x, 120 - h * 0.55), (x + 9, 120)], fill=(255, 220, 70, 255))
    def blizzard(d):
        for cx, cy, r in [(64, 64, 44), (28, 28, 14), (102, 100, 14)]:
            for k in range(3):
                a = k * math.pi / 3
                d.line([(cx - math.cos(a) * r, cy - math.sin(a) * r), (cx + math.cos(a) * r, cy + math.sin(a) * r)], fill=(225, 240, 255, 255), width=7 if r > 20 else 4)
    def sandstorm(d):
        for k in range(6):
            y = 18 + k * 18
            d.line([(8 + (k % 2) * 16, y), (120 - (k % 3) * 10, y + 6)], fill=(220, 180, 110, 255), width=8)
    def meteor(d):
        for k, (x, y, r) in enumerate([(84, 44, 16), (40, 88, 10), (104, 96, 7)]):
            d.line([(x - r, y + r), (x - r * 5, y + r * 5)], fill=(255, 170, 60, 200), width=int(r * 1.2))
            d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 230, 160, 255))
    def windstorm(d):
        for k, y in enumerate([34, 62, 90]):
            d.line([(10, y), (90, y)], fill=(200, 230, 210, 255), width=8)
            d.arc([78, y - 22, 112, y + 2], 270, 120, fill=(200, 230, 210, 255), width=8)
    def landslide(d):
        d.polygon([(6, 30), (122, 120), (6, 120)], fill=(110, 85, 60, 255))
        for x, y in [(56, 72), (80, 92), (96, 104), (70, 98)]: d.rectangle([x - 8, y - 8, x + 8, y + 8], fill=(150, 120, 90, 255), outline=(70, 50, 30, 255), width=3)
    def drought(d):
        d.ellipse([40, 8, 88, 56], fill=(255, 210, 60, 255))
        d.rectangle([6, 76, 122, 120], fill=(190, 150, 90, 255))
        for pts in [[(20, 80), (34, 96), (26, 116)], [(64, 78), (56, 98), (74, 114)], [(100, 80), (110, 100)]]: d.line(pts, fill=(100, 70, 40, 255), width=4)
    def hail(d):
        d.ellipse([14, 6, 114, 50], fill=(150, 165, 190, 255))
        for x, y, r in [(30, 70, 9), (62, 86, 12), (96, 66, 8), (46, 110, 8), (88, 108, 10)]: d.ellipse([x - r, y - r, x + r, y + r], fill=(230, 245, 255, 255), outline=(150, 190, 220, 255), width=3)
    drawers = [tornado, supercell, hurricane, flood, tsunami, quake, volcano, wildfire, blizzard, sandstorm, meteor, windstorm, landslide, drought, hail]
    for i, fn in enumerate(drawers):
        im, d = cell(i); fn(d)
        im = im.resize((S, S), Image.LANCZOS)
        sheet.alpha_composite(im, ((i % 4) * S, (i // 4) * S))
    return sheet

def particle_textures():
    out = {}
    def soft(size, color, falloff=2.0, seed=0, alpha=1.0, lumpy=0.0):
        yy, xx = np.mgrid[0:size, 0:size]
        c = (size - 1) / 2
        r = np.sqrt((xx - c) ** 2 + (yy - c) ** 2) / (size / 2)
        n = noise(size, size, 1.5, 3, seed) if lumpy else 0
        a = np.clip(1 - r - (n - 0.5) * lumpy, 0, 1) ** falloff * alpha
        a *= np.clip((1 - r) * 3.5, 0, 1)  # guarantee a fully transparent round edge (no square outline)
        arr = np.zeros((size, size, 4)); arr[..., :3] = color
        if lumpy: arr[..., :3] *= (0.8 + n[..., None] * 0.35)
        arr[..., 3] = a * 255
        return Image.fromarray(clamp8(arr))
    for i in range(4): out[f"smoke_{i}"] = soft(64, (200, 200, 200), 1.3, seed=10 + i, lumpy=0.9)
    for i in range(4): out[f"dust_{i}"] = soft(64, (190, 170, 140), 1.5, seed=20 + i, lumpy=0.9, alpha=0.9)
    for i in range(3): out[f"funnel_{i}"] = soft(64, (170, 175, 182), 1.1, seed=30 + i, lumpy=1.0)
    for i in range(3):
        im = Image.new("RGBA", (8, 8), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
        cols = [(90, 70, 50), (60, 90, 40), (120, 110, 100)][i]
        pts = [(1, 2 + i % 2), (5, 1), (7, 4), (4, 7), (1, 6)]
        d.polygon(pts, fill=cols + (255,), outline=tuple(int(c * 0.6) for c in cols) + (255,))
        out[f"debris_{i}"] = im
    for i in range(2):
        im = Image.new("RGBA", (8, 8), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
        d.ellipse([1, 2, 6, 5], fill=(70 + i * 40, 120, 40, 255)); d.line([(1, 4), (7, 3)], fill=(40, 70, 20, 255))
        out[f"leaf_{i}"] = im
    for i in range(3): out[f"ash_{i}"] = soft(8, (60 + i * 15, 60 + i * 15, 62 + i * 15), 0.6, seed=40 + i, lumpy=0.6)
    out["ember"] = soft(8, (255, 170, 60), 1.2)
    out["snow_0"] = soft(8, (255, 255, 255), 0.9)
    out["snow_1"] = soft(6, (240, 248, 255), 0.7)
    out["sand"] = soft(4, (220, 190, 130), 0.5)
    out["hail"] = soft(8, (235, 245, 255), 0.4)
    im = Image.new("RGBA", (4, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    for y in range(16): d.point((1, y), fill=(190, 205, 225, int(60 + y * 10))); d.point((2, y), fill=(170, 190, 215, int(30 + y * 6)))
    out["rain"] = im
    out["spray"] = soft(32, (235, 245, 255), 1.4, seed=50, lumpy=0.7)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    d.ellipse([2, 2, 61, 61], outline=(255, 240, 210, 200), width=4); d.ellipse([8, 8, 55, 55], outline=(255, 220, 180, 80), width=3)
    out["shockwave"] = im
    return out

def funnel_texture():
    w, h = 256, 256
    n = tileable_noise(w, h, cells=4, octaves=5, seed=3)
    streak = tileable_noise(w, 1, cells=16, octaves=3, seed=4)[0]
    yy, xx = np.mgrid[0:h, 0:w]
    v = n * 0.6 + streak[None, :] * 0.5
    a = np.zeros((h, w, 4))
    a[..., 0] = 120 + v * 90; a[..., 1] = 124 + v * 90; a[..., 2] = 132 + v * 88
    a[..., 3] = np.clip(0.68 + v * 0.4, 0, 1) * 255
    return Image.fromarray(clamp8(a))

def cloud_texture(seed=5, dark=False):
    w = h = 512
    n = tileable_noise(w, h, cells=4, octaves=6, seed=seed)
    a = np.zeros((h, w, 4))
    base = 70 if dark else 150
    a[..., 0] = base + n * 80; a[..., 1] = base + 4 + n * 80; a[..., 2] = base + 14 + n * 82
    t = np.clip((n - 0.2) / 0.6, 0, 1)
    a[..., 3] = (t * t * (3 - 2 * t)) * 255  # smooth, soft-edged cloud cells
    return Image.fromarray(clamp8(a))

def spiral_texture():
    w = h = 512
    yy, xx = np.mgrid[0:h, 0:w]
    cx = cy = (w - 1) / 2
    r = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / (w / 2)
    ang = np.arctan2(yy - cy, xx - cx)
    n = noise(w, h, 2, 5, 9)
    spiral = (np.sin(ang * 3 + np.log(r + 0.03) * 6) * 0.5 + 0.5)
    dens = np.clip(spiral * 0.7 + n * 0.5, 0, 1)
    eye = np.clip((r - 0.06) / 0.05, 0, 1)
    edge = np.clip((1 - r) / 0.25, 0, 1)
    a = np.zeros((h, w, 4))
    a[..., 0] = 140 + dens * 90; a[..., 1] = 148 + dens * 88; a[..., 2] = 160 + dens * 85
    a[..., 3] = np.clip(dens * eye * edge * 1.3, 0, 1) * 255
    return Image.fromarray(clamp8(a))

def foam_texture():
    w, h = 256, 256
    n = tileable_noise(w, h, cells=4, octaves=4, seed=11)
    a = np.zeros((h, w, 4))
    a[..., 0] = 170 + n * 85; a[..., 1] = 205 + n * 50; a[..., 2] = 225 + n * 30
    a[..., 3] = np.clip(0.45 + n * 0.6, 0, 1) * 255
    return Image.fromarray(clamp8(a))

def smoke_column_texture():
    w, h = 256, 256
    n = tileable_noise(w, h, cells=4, octaves=5, seed=21)
    a = np.zeros((h, w, 4))
    a[..., 0] = 55 + n * 70; a[..., 1] = 52 + n * 66; a[..., 2] = 50 + n * 62
    a[..., 3] = np.clip(0.3 + n * 0.8, 0, 1) * 255
    return Image.fromarray(clamp8(a))

def vignette():
    s = 256
    yy, xx = np.mgrid[0:s, 0:s]
    r = np.sqrt(((xx - s / 2) / (s / 2)) ** 2 + ((yy - s / 2) / (s / 2)) ** 2)
    a = np.zeros((s, s, 4)); a[..., 3] = np.clip((r - 0.55) / 0.75, 0, 1) ** 1.6 * 255
    return Image.fromarray(clamp8(a))

def gui_panel():
    """Scanline + grid overlay for the control interface."""
    s = 64
    a = np.zeros((s, s, 4))
    for y in range(0, s, 2): a[y, :, :3] = (120, 255, 200); a[y, :, 3] = 10
    for x in range(0, s, 16): a[:, x, :3] = (120, 255, 200); a[:, x, 3] = 22
    for y in range(0, s, 16): a[y, :, :3] = (120, 255, 200); a[y, :, 3] = 22
    return Image.fromarray(clamp8(a))

def mod_icon(remote_preview=None):
    s = 128
    im = Image.new("RGBA", (s, s), (18, 20, 26, 255)); d = ImageDraw.Draw(im)
    for k in range(12):
        y = 18 + k * 8; w = 46 - k * 3.4
        d.ellipse([64 - w + (k % 2) * 4, y, 64 + w + (k % 2) * 4, y + 7], outline=(150, 165, 185, 255), width=3)
    d.rounded_rectangle([42, 70, 86, 122], radius=6, fill=(66, 70, 78, 255), outline=(30, 32, 36, 255), width=3)
    d.rectangle([48, 76, 80, 92], fill=(16, 40, 34, 255))
    d.ellipse([54, 98, 74, 116], fill=(210, 30, 24, 255), outline=(220, 175, 30, 255), width=3)
    return im

# ----------------------------------------------------------------------------- effect textures (v2)

def streak_texture(kind, seed=0):
    """Tileable precipitation curtain: vertical streaks (rain/hail) or soft flakes (snow) or grit (sand)."""
    w, h = 128, 256
    r = np.random.default_rng(seed)
    a = np.zeros((h, w, 4))
    if kind == "rain":
        for _ in range(260):
            x = r.integers(0, w); y = r.integers(0, h); L = r.integers(18, 46); al = r.uniform(0.25, 0.75)
            for k in range(L):
                yy = (y + k) % h
                a[yy, x, :3] = (190, 205, 225); a[yy, x, 3] = max(a[yy, x, 3], al * 255 * (k / L))
        a = np.asarray(Image.fromarray(clamp8(a)).filter(ImageFilter.GaussianBlur(0.5))).astype(float)
    elif kind == "hail":
        for _ in range(140):
            x = r.integers(1, w - 1); y = r.integers(0, h); L = r.integers(6, 14)
            for k in range(L):
                yy = (y + k) % h
                a[yy, x, :3] = (230, 245, 255); a[yy, x, 3] = max(a[yy, x, 3], 255 * (0.3 + 0.7 * k / L))
            a[(y + L) % h, x - 1:x + 2, :3] = 255; a[(y + L) % h, x - 1:x + 2, 3] = 255
    elif kind == "snow":
        img = Image.new("RGBA", (w, h), (0, 0, 0, 0)); d = ImageDraw.Draw(img)
        for _ in range(420):
            x = r.uniform(0, w); y = r.uniform(0, h); s = r.uniform(0.6, 2.2); al = int(r.uniform(120, 255))
            for ox in (-w, 0, w):
                for oy in (-h, 0, h):
                    d.ellipse([x + ox - s, y + oy - s, x + ox + s, y + oy + s], fill=(250, 252, 255, al))
        img = img.filter(ImageFilter.GaussianBlur(0.6))
        base = tileable_noise(w, h, cells=4, octaves=3, seed=seed + 1)
        arr = np.asarray(img).astype(float)
        arr[..., 3] = np.clip(arr[..., 3] + base * 40, 0, 255)
        arr[..., :3] = np.maximum(arr[..., :3], 235)
        return Image.fromarray(clamp8(arr))
    elif kind == "sand":
        n = tileable_noise(w, h, cells=8, octaves=5, seed=seed + 2)
        streak = tileable_noise(1, h, cells=32, octaves=3, seed=seed + 3)[:, 0]
        v = n * 0.6 + streak[:, None] * 0.6
        a[..., 0] = 170 + v * 60; a[..., 1] = 128 + v * 50; a[..., 2] = 78 + v * 30
        a[..., 3] = np.clip(v - 0.25, 0, 1) * 210
    return Image.fromarray(clamp8(a))

def dust_wall_texture():
    """Billowing dust cells for the haboob wall and landslide front (tileable horizontally)."""
    w, h = 512, 256
    n = tileable_noise(w, h, cells=4, octaves=6, seed=31)
    yy = np.linspace(0, 1, h)[:, None]
    cells = np.clip(n * 1.25 - yy * 0.15, 0, 1)
    a = np.zeros((h, w, 4))
    a[..., 0] = 120 + cells * 95; a[..., 1] = 88 + cells * 80; a[..., 2] = 56 + cells * 60
    a[..., 3] = np.clip(0.55 + cells * 0.6, 0, 1) * 255
    return Image.fromarray(clamp8(a))

def mud_water_texture():
    w = h = 256
    n = tileable_noise(w, h, cells=4, octaves=5, seed=41)
    foam = np.clip((tileable_noise(w, h, cells=8, octaves=3, seed=42) - 0.62) * 4, 0, 1)
    a = np.zeros((h, w, 4))
    a[..., 0] = 110 + n * 50 + foam * 110; a[..., 1] = 84 + n * 40 + foam * 140; a[..., 2] = 52 + n * 30 + foam * 160
    a[..., 3] = np.clip(0.72 + foam * 0.3, 0, 1) * 255
    return Image.fromarray(clamp8(a))

def glow_texture():
    s = 64
    yy, xx = np.mgrid[0:s, 0:s]
    r = np.sqrt((xx - (s - 1) / 2) ** 2 + (yy - (s - 1) / 2) ** 2) / (s / 2)
    a = np.zeros((s, s, 4)); a[..., :3] = 255
    a[..., 3] = np.clip(1 - r, 0, 1) ** 2.2 * 255
    return Image.fromarray(clamp8(a))

def streak_ribbon_texture():
    """Soft horizontal ribbon used for wind streaks and meteor trails (bright head at u=1)."""
    w, h = 64, 8
    xx = np.linspace(0, 1, w)[None, :]; yy = np.linspace(-1, 1, h)[:, None]
    a = np.zeros((h, w, 4)); a[..., :3] = 255
    a[..., 3] = (xx ** 1.6) * np.clip(1 - np.abs(yy), 0, 1) ** 1.5 * 255
    return Image.fromarray(clamp8(a))

def flame_frames():
    out = {}
    for i in range(4):
        s = 32
        r = np.random.default_rng(60 + i)
        yy, xx = np.mgrid[0:s, 0:s]
        cx = (s - 1) / 2 + np.sin(yy / s * 6 + i) * 1.5
        width = (1 - yy / s) * 0.35 + 0.08
        dx = np.abs(xx - cx) / (s * width + 1e-6)
        n = noise(s, s, 2, 3, 70 + i)
        body = np.clip(1 - dx - (n - 0.5) * 0.6, 0, 1) * np.clip(yy / (s * 0.15), 0, 1)
        a = np.zeros((s, s, 4))
        hot = np.clip(1 - dx * 1.6, 0, 1) * (yy / s)
        a[..., 0] = 255; a[..., 1] = 90 + 160 * hot; a[..., 2] = 20 + 120 * hot ** 2
        a[..., 3] = body ** 1.2 * 255
        out[f"flame_{i}"] = Image.fromarray(clamp8(a))
    for i in range(3):
        im = Image.new("RGBA", (8, 8), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
        c = [(120, 110, 100), (95, 88, 80), (140, 128, 112)][i]
        d.polygon([(1, 3), (3, 1), (6, 2), (7, 5), (4, 7), (1, 6)], fill=c + (255,), outline=tuple(int(x * 0.6) for x in c) + (255,))
        out[f"rock_{i}"] = im
    return out

def soft_sprite_sheet():
    """512x512 sheet of 128px soft volumetric sprites (sampled linearly, unlike the particle atlas):
    0-3 smoke puffs, 4-5 dust, 6-9 flame frames, 10-11 spray, 12-13 funnel cloud, 14 glow, 15 ember streak."""
    S = 128
    sheet = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    yy, xx = np.mgrid[0:S, 0:S]
    c = (S - 1) / 2
    r = np.sqrt((xx - c) ** 2 + (yy - c) ** 2) / (S / 2)
    def puff(seed, tint, lumpy=1.0, falloff=1.4, density=1.0):
        n = noise(S, S, 0.32, 4, seed)
        n2 = noise(S, S, 0.6, 3, seed + 100)
        edge = np.clip(1 - r * (0.9 + (n - 0.5) * 0.5 * lumpy), 0, 1)
        a = edge ** falloff * (0.6 + 0.4 * n2) * density
        a *= np.clip((1 - r) * 3, 0, 1)
        arr = np.zeros((S, S, 4))
        shade = 0.72 + 0.28 * n + 0.15 * (1 - yy / S)  # lighter tops, like sunlit billows
        arr[..., :3] = np.array(tint)[None, None, :] * shade[..., None]
        arr[..., 3] = np.clip(a, 0, 1) * 255
        return Image.fromarray(clamp8(arr))
    cells = []
    for i in range(4): cells.append(puff(200 + i, (235, 235, 235)))
    for i in range(2): cells.append(puff(220 + i, (225, 205, 175), lumpy=1.2, falloff=1.6, density=0.9))
    for i in range(4):
        n = noise(S, S, 0.5, 3, 240 + i)
        up = 1 - yy / S  # 0 at the base (bottom of the cell), 1 at the tip
        cx = c + np.sin(up * 6 + i * 1.7) * S * 0.06 * up
        width = (1 - up) ** 0.7 * 0.32 + 0.03
        dx = np.abs(xx - cx) / (S * width + 1e-6)
        body = np.clip(1 - dx - (n - 0.5) * 0.6 * up, 0, 1) * np.clip((1 - up) / 0.12, 0, 1) * np.clip(up / 0.06, 0, 1)
        core = np.clip(1 - dx * 1.8, 0, 1) * (1 - up)
        arr = np.zeros((S, S, 4))
        arr[..., 0] = 255; arr[..., 1] = 110 + 145 * core; arr[..., 2] = 30 + 170 * core ** 2
        arr[..., 3] = np.clip(body ** 1.1, 0, 1) * 255
        cells.append(Image.fromarray(clamp8(arr)).filter(ImageFilter.GaussianBlur(2.0)))
    for i in range(2): cells.append(puff(260 + i, (240, 248, 255), lumpy=1.4, falloff=1.2, density=0.85))
    for i in range(2): cells.append(puff(280 + i, (190, 194, 200), lumpy=1.1, falloff=1.0, density=1.0))
    g = np.zeros((S, S, 4)); g[..., :3] = 255; g[..., 3] = np.clip(1 - r, 0, 1) ** 2.4 * 255
    cells.append(Image.fromarray(clamp8(g)))
    e = np.zeros((S, S, 4)); e[..., :3] = (255, 190, 90)
    e[..., 3] = np.clip(1 - np.abs(xx - c) / (S * 0.06), 0, 1) * np.clip(1 - np.abs(yy - c) / (S * 0.45), 0, 1) * 255
    cells.append(Image.fromarray(clamp8(e)).filter(ImageFilter.GaussianBlur(1.5)))
    for i, im in enumerate(cells): sheet.alpha_composite(im, ((i % 4) * S, (i // 4) * S))
    return sheet
