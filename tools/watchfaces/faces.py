"""Le dodici watchface. python3 faces.py <cartella> [chiave ...]"""
import math, os, sys
from PIL import Image, ImageDraw, ImageFilter
from kit import *

LIME, WHITE, GREY, DIM, CARD = 0xC8FF2E, 0xFFFFFF, 0x9AA3AB, 0x2A3036, 0x101317
STEPS, KCAL, BLUE, HEART, STRESS, SLEEP = 0x7FD13B, 0xFF6A33, 0x45B5E8, 0xFF5560, 0xFFC247, 0xA588FF
B, S, M = "InterDisplay-Bold", "InterDisplay-SemiBold", "InterDisplay-Medium"

def battery(f, x, y, st, size=19, color=GREY, a="c"):
    """numero e icona della batteria, con il fulmine in carica"""
    f.run(x, y, a, f.num(st, "bat"), f.unit("%", S, size, color, 1))

def tutto():
    f = Face("tutto", "Walkly Tutto 3", "167990301")
    # stato
    f.box(158, 22, 38, 19, 6, 0x59626B); f.box(160, 24, 34, 15, 4.5, 0); f.box(197.5, 28, 3, 7, 1.5, 0x59626B)
    f.bar("bat", 162, 26, 30, 11, STEPS)
    f.style("bat", S, 24, WHITE); battery(f, 208, 32, "bat", 21, GREY, "l")
    f.flag("bt", 128, 21, icon("bt", 22, BLUE)); f.flag("charging", 280, 21, icon("bolt", 22, STRESS)); f.flag("dnd", 306, 22, icon("dnd", 20, SLEEP))
    # ora
    f.style("h", B, 118, WHITE, "0123456789"); f.style("m", B, 118, LIME, "0123456789"); f.style("s", S, 36, GREY, "0123456789")
    f.run(188, 104, "c", f.num("h", "hh", 2), dict(file=f.word(":", B, 98, 0x59626B)), f.num("m", "mm", 2))
    f.run(402, 134, "r", f.num("s", "ss", 2))
    # giorno e data
    f.style("d", S, 29, WHITE)
    f.run(216, 178, "c", f.weekday(B, 29, LIME), f.num("d", "dd", 2, 9), f.month(S, 29, WHITE, 8))
    # meteo
    f.box(16, 204, 400, 72, 24, CARD); f.weather(25, 213, 54)
    f.style("t", B, 42, WHITE); f.style("x", S, 24, WHITE, "0123456789-:"); f.style("hu", S, 22, WHITE); f.style("lo", S, 24, BLUE); f.style("hi", S, 24, KCAL)
    f.run(82, 240, "l", f.num("t", "temp"), f.unit("°", B, 42, WHITE, 0))
    f.run(181, 224, "l", f.num("hi", "hi"), f.unit("°", S, 24, KCAL, 0)); f.run(181, 256, "l", f.num("lo", "lo"), f.unit("°", S, 24, BLUE, 0))
    f.icon("drop", 234, 240, 18, BLUE); f.run(252, 240, "l", f.num("hu", "hum"), f.unit("%", S, 18, GREY, 1))
    f.icon("rise", 313, 224, 21, STRESS); f.icon("set", 313, 256, 21, KCAL)
    f.run(338, 224, "l", f.num("x", "rise", 5)); f.run(338, 256, "l", f.num("x", "set", 5))
    f.style("v", B, 37, WHITE)
    def card(x, y, w, ic, label, color, field, corners=None, n=3, unit=None, sep=False):
        f.box(x, y, w, 70, 22, CARD, corners); top = y + (15 if n > 5 else 19); f.icon(ic, x + 14, top, 20, color); f.text(label, x + 38, top, S, 21, GREY)
        f.run(x + 14, y + (43 if sep and n > 5 else 50), "l", f.num("v", field, n, 0, sep), *([f.unit(unit, S, 17, GREY, 3)] if unit else []))
    # passi, con la barra dell'obiettivo
    card(16, 284, 264, "walk", "Passi", STEPS, "steps", n=7, sep=True)
    f.style("g", S, 21, GREY); f.style("pc", B, 21, STEPS)
    f.run(264, 299, "r", f.num("pc", "steppct"), f.unit("%", B, 21, STEPS, 1)); f.run(264, 326, "r", dict(file=f.word("/", S, 21, GREY)), f.num("g", "goal", 6, 3, True))
    f.box(31, 344, 234, 6, 3, DIM); f.bar("steppct", 31, 344, 234, 6, STEPS)
    card(288, 284, 128, "heart", "Cuore", HEART, "hr", unit="bpm")
    card(16, 362, 128, "flame", "Calorie", KCAL, "kcal", n=5, sep=True)
    card(152, 362, 128, "o2", "SpO2", BLUE, "spo2", unit="%")
    card(288, 362, 128, "stress", "Stress", STRESS, "stress")
    # sotto gli angoli tondi dello schermo
    f.style("w", B, 32, WHITE)
    for x, ic, label, c, fld, n, u, corners in ((16, "bed", "Sonno", SLEEP, "sleep", 5, None, (22, 22, 22, 58)), (152, "clock", "Attività", LIME, "active", 4, "min", None), (288, "stand", "In piedi", BLUE, "stand", 2, None, (22, 22, 58, 22))):
        dx = 21 if x == 16 else 14
        f.box(x, 440, 128, 62, 22, CARD, corners); f.icon(ic, x + dx, 456, 19, c); f.text(label, x + dx + 23, 456, S, 20, GREY)
        f.run(x + dx + (3 if x == 16 else 0), 483, "l", f.num("w", fld, n), *([f.unit(u, S, 17, GREY, 3)] if u else []))
    f.style("km", S, 20, GREY); f.run(200, 299, "r", f.num("km", "km", 5), f.unit("km", S, 20, GREY, 3), need="km")
    return f

def cerchi():
    f = Face("cerchi", "Walkly Cerchi 3", "167990302")
    cx, cy = 216, 206
    for r, c, fld in ((190, KCAL, "kcalpct"), (164, STEPS, "steppct"), (138, BLUE, "standpct")):
        f.track(cx, cy, r, 22, sum((v * 22 // 100) << s for v, s in zip(rgb(c), (16, 8, 0)))); f.ring(fld, cx, cy, r, 22, c)
    for r, ic in ((190, "flame"), (164, "walk"), (138, "stand")):
        n = f.add(icon(ic, 16, 0x0A0A0A)); f.layout.append(dict(k="i", f="hh", x=cx - 8, y=cy - r + 3, first=n, files={}))
        f.icons = getattr(f, "icons", []) + [(n, cx - 8, cy - r + 3)]
    f.layout = [e for e in f.layout if not (e["k"] == "i" and not e["files"])]
    f.custom = "".join(f'img("{n}", {x}, {y})\n' for n, x, y in f.icons)
    f.style("t", B, 76, WHITE, "0123456789"); f.style("d", S, 26, WHITE)
    f.run(cx, 150, "c", f.weekday(B, 26, LIME, short=True), f.num("d", "dd", 2, 7), f.month(S, 26, WHITE, 6, short=True))
    f.run(cx, cy - 1, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 62, GREY)), f.num("t", "mm", 2))
    f.style("h", S, 28, WHITE); f.icon("heart", 162, 259, 24, HEART); f.run(192, 259, "l", f.num("h", "hr"), f.unit("bpm", S, 20, GREY, 4))
    f.style("w", S, 26, WHITE); f.weather(178, 278, 30); f.run(213, 294, "l", f.num("w", "temp"), f.unit("°", S, 26, WHITE, 0))
    # i valori dei tre cerchi, poi il resto
    for x, st, c, fld, ic, sep in ((84, "a", KCAL, "kcal", "flame", True), (226, "b", STEPS, "steps", "walk", True), (362, "c", BLUE, "stand", "stand", False)):
        f.style(st, B, 34, c); f.run(x, 426, "c", dict(file=f.sprite(icon(ic, 24, c))), f.num(st, fld, 6, 6, sep))
    f.box(66, 449, 300, 2, 1, DIM); f.style("z", S, 24, WHITE)
    for x, ic, c, fld, u in ((82, "o2", BLUE, "spo2", "%"), (163, "stress", STRESS, "stress", ""), (249, "bed", SLEEP, "sleep", ""), (347, "bolt", LIME, "bat", "%")):
        f.run(x, 472, "c", dict(file=f.sprite(icon(ic, 18, c))), f.num("z", fld, 5, 5), *([f.unit(u, S, 17, GREY, 1)] if u else []))
    return f

def sport():
    f = Face("sport", "Walkly Sport 3", "167990303"); BI, SI = "InterDisplay-BlackItalic", "InterDisplay-SemiBoldItalic"
    f.style("h", BI, 196, LIME, "0123456789", .95); f.style("m", BI, 196, WHITE, "0123456789", .95)
    f.run(148, 146, "c", f.num("h", "hh", 2)); f.run(148, 308, "c", f.num("m", "mm", 2))
    f.style("v", "InterDisplay-BoldItalic", 31, WHITE)
    rows = (("walk", STEPS, "steps", "PASSI", 6), ("heart", HEART, "hr", "BPM", 3), ("flame", KCAL, "kcal", "KCAL", 5), ("o2", BLUE, "spo2", "SPO2 %", 3), ("stress", STRESS, "stress", "STRESS", 3))
    for i, (ic, c, fld, lab, n) in enumerate(rows):
        y = 80 + i * 70
        f.box(300, y - 22, 5, 46, 2.5, c); f.run(311, y - 8, "l", f.num("v", fld, n, 0, True)); f.icon(ic, 312, y + 18, 18, c); f.text(lab, 334, y + 18, SI, 19, GREY)
    # barra a tacche dell'obiettivo passi
    def notch(n, color):
        m = Image.new("RGBA", (372 * SS, 14 * SS)); d = ImageDraw.Draw(m)
        for i in range(n):
            x = i * 18.6; d.polygon([((x + 4) * SS, 0), ((x + 17) * SS, 0), ((x + 13) * SS, 14 * SS), (x * SS, 14 * SS)], fill=rgb(color) + (255,))
        return m.convert("RGBa").resize((372, 14), Image.LANCZOS).convert("RGBA")
    f.big.alpha_composite(notch(20, DIM).resize((372 * SS, 14 * SS), Image.LANCZOS), (30 * SS, 408 * SS))
    fs = [f.add(notch(i, LIME)) for i in range(1, 21)]; f.layout.append(dict(k="p", f="steppct", x=30, y=408, first=fs[0], files=fs))
    f.style("d", SI, 28, WHITE); f.run(216, 446, "c", f.weekday("InterDisplay-BoldItalic", 28, LIME), f.num("d", "dd", 2, 8), f.month(SI, 28, WHITE, 7))
    f.style("z", SI, 25, WHITE); f.weather(56, 465, 30)
    f.run(91, 481, "l", f.num("z", "temp"), f.unit("°", SI, 25, WHITE, 0))
    f.run(214, 481, "c", dict(file=f.sprite(icon("bed", 19, SLEEP))), f.num("z", "sleep", 5, 5))
    f.run(374, 481, "r", dict(file=f.sprite(icon("bolt", 19, LIME))), f.num("z", "bat", 3, 4), f.unit("%", SI, 20, GREY, 1))
    return f

def lancette():
    f = Face("lancette", "Walkly Lancette 3", "167990304"); cx, cy = 216, 257
    # tacche lungo il bordo dello schermo: rettangolo con angoli tondi, percorso per angolo
    def edge(a, inset):
        hw, hh, r = 216 - inset, 257 - inset, 80 - inset * .6; dx, dy = math.sin(a), -math.cos(a); lo, hi = 0, 400
        for _ in range(40):
            t = (lo + hi) / 2; x, y = abs(dx * t), abs(dy * t); qx, qy = x - hw + r, y - hh + r
            inside = x <= hw and y <= hh and not (qx > 0 and qy > 0 and qx * qx + qy * qy > r * r); lo, hi = (t, hi) if inside else (lo, t)
        return cx + dx * lo, cy + dy * lo
    for i in range(60):
        a = math.radians(i * 6); big = i % 5 == 0; p = edge(a, 14); q = (p[0] - math.sin(a) * (30 if big else 12), p[1] + math.cos(a) * (30 if big else 12))
        w = 7 if big else 3; c = rgb(LIME if i == 0 else WHITE if big else 0x59626B) + (255,)
        f.d.line([(p[0] * SS, p[1] * SS), (q[0] * SS, q[1] * SS)], fill=c, width=w * SS)
        for e in (p, q): f.d.ellipse([(e[0] - w / 2) * SS, (e[1] - w / 2) * SS, (e[0] + w / 2) * SS, (e[1] + w / 2) * SS], fill=c)
    # quattro quadranti piccoli
    def dial(x, y, ic, c, fld, st, pct=None, unit=None, n=3, sep=False):
        f.box(x - 50, y - 50, 100, 100, 50, CARD); f.track(x, y, 50, 6, DIM, 135, 270)
        if pct: f.ring(pct, x, y, 50, 6, c, 30, 135, 270)
        f.icon(ic, x - 11, y - 19, 22, c); f.run(x, y + 9, "c", f.num(st, fld, n, 0, sep), *([f.unit(unit, S, 18, GREY, 1)] if unit else []))
    f.style("v", B, 29, WHITE); f.style("vs", B, 23, WHITE); f.style("vk", B, 26, WHITE)
    dial(112, 210, "walk", STEPS, "steps", "vs", "steppct", None, 6, True); dial(320, 210, "bolt", LIME, "bat", "v", "bat", "%")
    dial(112, 328, "flame", KCAL, "kcal", "vk", "kcalpct", None, 5, True); dial(320, 328, "heart", HEART, "hr", "v")
    f.style("d", S, 28, WHITE); f.run(cx, 88, "c", f.weekday(B, 28, LIME)); f.run(cx, 121, "c", f.num("d", "dd", 2), f.month(S, 28, WHITE, 6, short=True))
    f.weather(174, 374, 40); f.run(220, 395, "l", f.num("v", "temp"), f.unit("°", B, 29, WHITE, 0))
    f.style("z", S, 23, WHITE)
    for x, ic, c, fld in ((130, "o2", BLUE, "spo2"), (204, "stress", STRESS, "stress"), (288, "bed", SLEEP, "sleep")): f.run(x, 436, "c", dict(file=f.sprite(icon(ic, 18, c))), f.num("z", fld, 5, 4))
    def stick(top, w, color, tail=0, core=None):
        def go(m, c, s):
            d = ImageDraw.Draw(m); d.rounded_rectangle([c - w * s / 2, c - top * s, c + w * s / 2, c + tail * s], w * s / 2, fill=rgb(color) + (255,))
            if core: d.rounded_rectangle([c - w * s / 5, c - (top - w * .3) * s, c + w * s / 5, c - 44 * s], w * s / 5, fill=rgb(core) + (255,))
        return go
    f.hand("hours", cx, cy, stick(112, 15, WHITE, 0, 0x15191D)); f.hand("mins", cx, cy, stick(172, 12, WHITE, 0, 0x15191D)); f.hand("secs", cx, cy, stick(188, 4, LIME, 34))
    m = Image.new("RGBA", (26 * SS, 26 * SS)); d = ImageDraw.Draw(m); d.ellipse([0, 0, 26 * SS - 1, 26 * SS - 1], fill=rgb(LIME) + (255,)); d.ellipse([8 * SS, 8 * SS, 18 * SS, 18 * SS], fill=(0, 0, 0, 255))
    f.custom = f'img("{f.add(m.convert("RGBa").resize((26, 26), Image.LANCZOS).convert("RGBA"))}", {cx - 13}, {cy - 13})\n'
    return f

def cielo():
    import random
    f = Face("cielo", "Walkly Cielo 3", "167990305", editable=False); rnd = random.Random(6)
    stars = [(rnd.randrange(432), rnd.randrange(300), rnd.choice((.7, .9, 1.3)), rnd.randrange(110, 255)) for _ in range(110)]
    skies = {"night": [(0, 0x050816), (.55, 0x111C42), (1, 0x2A3A6E)], "dawn": [(0, 0x1B2250), (.5, 0x7A4A86), (.8, 0xE98A6A), (1, 0xFFC98A)],
             "day": [(0, 0x1258B0), (.6, 0x3E94DE), (1, 0xA9D8F5)], "dusk": [(0, 0x1C1642), (.5, 0x7D2F6B), (.8, 0xE8593F), (1, 0xFFB04F)]}
    hills = {"night": (0x1B2750, 0x111A38, 0x070B18), "dawn": (0x6A4A78, 0x3B2F5C, 0x100E20), "day": (0x3C7FA8, 0x215B70, 0x08161C), "dusk": (0x6E2C5E, 0x3A1B47, 0x10091A)}
    def ridge(x, k): return ((300, 338, 366)[k] - (26, 18, 10)[k] * math.sin(x / (61, 83, 120)[k] + k * 2.1) - (9, 7, 4)[k] * math.sin(x / (23, 31, 47)[k] + k))
    back, front = {}, {}
    for n, st in skies.items():
        g = Image.new("RGB", (1, H * 2))
        for y in range(H * 2):
            t = min(1, y / (330 * 2)); i = max(j for j in range(len(st)) if st[j][0] <= t); a, b = st[i], st[min(i + 1, len(st) - 1)]; u = 0 if b[0] == a[0] else (t - a[0]) / (b[0] - a[0])
            g.putpixel((0, y), tuple(round(p + (q - p) * u) for p, q in zip(rgb(a[1]), rgb(b[1]))))
        im = g.resize((W * 2, H * 2)).convert("RGB")
        if n != "day":
            d = ImageDraw.Draw(im, "RGBA")
            for x, y, r, al in stars:
                al = round(al * (1 if n == "night" else .45 * max(0, 1 - y / 200))); d.ellipse([(x - r) * 2, (y - r) * 2, (x + r) * 2, (y + r) * 2], fill=(255, 255, 255, al))
        back[n] = f.add(im.resize((W, H), Image.LANCZOS), f"sky_{n}.png")
        h = Image.new("RGBA", (W * 2, 260 * 2)); d = ImageDraw.Draw(h)
        for k in range(3): d.polygon([(0, 520)] + [(x * 2, (ridge(x, k) - 254) * 2) for x in range(0, W + 2, 2)] + [(W * 2, 520)], fill=rgb(hills[n][k]) + (255,))
        front[n] = f.add(h.convert("RGBa").resize((W, 260), Image.LANCZOS).convert("RGBA"), f"land_{n}.png")
    def ball(core, glow, size=110, r=19, bite=False):
        m = Image.new("L", (size * 2,) * 2, 0); ImageDraw.Draw(m).ellipse([size - 2 * r - 6, size - 2 * r - 6, size + 2 * r + 6, size + 2 * r + 6], fill=190)
        a = tint(m.filter(ImageFilter.GaussianBlur(22)), glow); b = Image.new("L", (size * 2,) * 2, 0); d = ImageDraw.Draw(b); d.ellipse([size - 2 * r, size - 2 * r, size + 2 * r, size + 2 * r], fill=255)
        if bite: d.ellipse([size - 2 * r + 20, size - 2 * r - 14, size + 2 * r + 20, size + 2 * r - 14], fill=0); a = Image.new("RGBA", a.size)
        a.alpha_composite(tint(b, core)); return a.convert("RGBa").resize((size, size), Image.LANCZOS).convert("RGBA")
    s, mo = f.add(ball(0xFFF1B8, 0xFFC04A), "sun.png"), f.add(ball(0xE6ECFF, 0x8FA8FF, bite=True), "moon.png")
    f.files["lua/bg.png"] = f.files["lua/sky_night.png"]
    f.early = 'local sky = img("sky_night.png", 0, 0)\nlocal orb = img("sun.png", 0, 0)\nlocal land = img("land_night.png", 0, 254)'
    # l'arco va da un bordo all'altro: di giorno il sole, di notte la luna
    f.custom = '''
local function paint()
    local day, n, a, b = daytime()
    local t = day and (n - a) / (b - a) or ((n - b) % 1440) / max(1, 1440 - (b - a))
    put(orb, day and "sun.png" or "moon.png", 8 + 416 * t - 55, 300 - 262 * math.sin(math.pi * clamp(t, 0, 1)) ^ 0.2 - 55)
    local w = math.abs(n - a) <= 45 and "dawn" or math.abs(n - b) <= 45 and "dusk" or day and "day" or "night"
    put(sky, "sky_" .. w .. ".png", 0, 0); put(land, "land_" .. w .. ".png", 0, 254)
end
local scene = { go = paint }
for _, k in ipairs(join(TIME, SUN)) do deps[k] = deps[k] or {}; deps[k][scene] = true end
pcall(paint)'''
    f.style("t", B, 128, WHITE, "0123456789"); f.run(216, 186, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 110, WHITE)), f.num("t", "mm", 2))
    f.style("d", S, 28, WHITE); f.run(216, 114, "c", f.weekday(B, 28, WHITE), f.num("d", "dd", 2, 8), f.month(S, 28, WHITE, 7))
    f.weather(96, 240, 48); f.style("w", B, 40, WHITE); f.style("x", S, 25, WHITE, "0123456789-:.")
    f.run(150, 264, "l", f.num("w", "temp"), f.unit("°", B, 40, WHITE, 0), f.num("x", "lo", 3, 16), f.unit("°", S, 25, WHITE, 0), f.unit("/", S, 25, WHITE, 5), f.num("x", "hi", 3, 5), f.unit("°", S, 25, WHITE, 0))
    f.style("v", B, 28, WHITE)
    def cell(x, y, ic, c, fld, u=None, n=3, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 23, c))), f.num("v", fld, n, 6, sep), *([f.unit(u, S, 20, 0xC9D2DC, 2)] if u else []))
    cell(80, 400, "walk", STEPS, "steps", None, 6, True); cell(216, 400, "heart", HEART, "hr", "bpm"); cell(352, 400, "flame", KCAL, "kcal", None, 5, True)
    cell(80, 440, "o2", BLUE, "spo2", "%"); cell(216, 440, "stress", STRESS, "stress"); cell(352, 440, "bed", SLEEP, "sleep", None, 5)
    f.style("r", S, 24, 0xC9D2DC, "0123456789-:")
    f.run(56, 481, "l", dict(file=f.sprite(icon("rise", 21, STRESS))), f.num("r", "rise", 5, 6)); f.run(376, 481, "r", f.num("r", "set", 5, 0), dict(file=f.sprite(icon("set", 21, KCAL)), gap=6))
    f.run(216, 481, "c", dict(file=f.sprite(icon("bolt", 19, LIME))), f.num("r", "bat", 3, 3), f.unit("%", S, 18, 0xC9D2DC, 1))
    return f

def parole():
    f = Face("parole", "Walkly Parole 3", "167990306")
    grid = ["SONORLEBORE", "ÈRLUNASDUEZ", "TREOTTONOVE", "DIECIUNDICI", "DODICISETTE", "QUATTROCSEI", "CINQUESMENO", "ECUNOQUARTO", "VENTICINQUE", "DIECIPMEZZA"]
    x0, y0, dx, dy = 51, 44, 33, 31; fnt = font(S, 27 * SS); cap = -fnt.getbbox("H", anchor="ls")[1]
    for r, row in enumerate(grid):
        assert len(row) == 11, row
        for c, ch in enumerate(row): f.d.text(((x0 + c * dx) * SS, (y0 + r * dy) * SS + cap / 2), ch, font=fnt, fill=rgb(0x30363C) + (255,), anchor="ms")
    def lit(r, c, n, color=LIME):
        w, h = n * dx, 40; m = Image.new("L", (w * SS, h * SS), 0); d = ImageDraw.Draw(m)
        for i in range(n): d.text(((i + .5) * dx * SS, 23 * SS + cap / 2), grid[r][c + i], font=fnt, fill=255, anchor="ms")
        return (f.add(tint(m.resize((w, h), Image.LANCZOS), color)), x0 + c * dx - dx // 2, y0 + r * dy - 23)
    words = dict(sono=lit(0, 0, 4), le=lit(0, 5, 2), ore=lit(0, 8, 3), e=lit(1, 0, 1), meno=lit(6, 7, 4), et=lit(7, 0, 1), un=lit(7, 2, 2), quarto=lit(7, 5, 6), venti=lit(8, 0, 5), cinque=lit(8, 5, 6), dieci=lit(9, 0, 5), mezza=lit(9, 6, 5))
    hours = [lit(4, 0, 6, WHITE), lit(1, 2, 4, WHITE), lit(1, 7, 3, WHITE), lit(2, 0, 3, WHITE), lit(5, 0, 7, WHITE), lit(6, 0, 6, WHITE), lit(5, 8, 3, WHITE), lit(4, 6, 5, WHITE), lit(2, 3, 4, WHITE), lit(2, 7, 4, WHITE), lit(3, 0, 5, WHITE), lit(3, 5, 6, WHITE)]
    dot = Image.new("L", (12 * SS, 12 * SS), 0); ImageDraw.Draw(dot).ellipse([0, 0, 12 * SS - 1, 12 * SS - 1], fill=255); dot = dot.resize((12, 12), Image.LANCZOS)
    for i in range(4): f.box(162 + i * 32, 348, 12, 12, 6, 0x30363C)
    f.custom = "local WORDS = " + lua(words) + "\nlocal HOURS = " + lua(hours) + f'\nlocal DOT = "{f.add(tint(dot, LIME))}"' + '''
local on = {}
for k, w in pairs(WORDS) do on[k] = img(w[1], w[2], w[3]); show(on[k], false) end
local hr, dotv = img(HOURS[1][1], 0, 0), {}
for i = 1, 4 do dotv[i] = img(DOT, 130 + i * 32, 348); show(dotv[i], false) end
-- cinque minuti alla volta, i puntini dicono quelli in più
local STEP = { [0] = "", "et cinque", "et dieci", "et un quarto", "et venti", "et venti cinque", "et mezza", "meno venti cinque", "meno venti", "meno un quarto", "meno dieci", "meno cinque" }
local function say()
    local m = (V.timeMinute or 0) % 60
    local k = m // 5
    local h = (hour() + (k >= 7 and 1 or 0)) % 12
    local s = " " .. (h == 1 and "e " or "sono le ") .. STEP[k] .. " "
    for w, o in pairs(on) do show(o, s:find(" " .. w .. " ", 1, true) ~= nil) end
    local f = HOURS[h + 1]
    put(hr, f[1], f[2], f[3])
    for i = 1, 4 do show(dotv[i], m % 5 >= i) end
end
local words = { go = say }
for _, k in ipairs(TIME) do deps[k] = deps[k] or {}; deps[k][words] = true end
pcall(say)'''
    f.style("d", S, 26, WHITE); f.run(216, 386, "c", f.weekday(B, 26, LIME), f.num("d", "dd", 2, 7), f.month(S, 26, WHITE, 7))
    f.style("v", S, 25, WHITE)
    def cell(x, y, ic, c, fld, u=None, n=3, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 20, c))), f.num("v", fld, n, 5, sep), *([f.unit(u, S, 18, GREY, 1)] if u else []))
    for i, a in enumerate((("walk", STEPS, "steps", None, 6, True), ("heart", HEART, "hr"), ("flame", KCAL, "kcal", None, 5, True), ("o2", BLUE, "spo2", "%"))): cell((70, 168, 259, 361)[i], 424, *a)
    f.style("tm", S, 25, WHITE); f.weather(42, 446, 30); f.run(76, 462, "l", f.num("tm", "temp"), f.unit("°", S, 25, WHITE, 0))
    for i, a in enumerate((("stress", STRESS, "stress"), ("bed", SLEEP, "sleep", None, 5), ("bolt", LIME, "bat", "%"))): cell((171, 262, 364)[i], 462, *a)
    return f

AMBER, CREAM = 0xFFB020, 0xFFF1D2

def terminale():
    f = Face("terminale", "Walkly Terminale", "167990207"); XB, MB, MM = "JetBrainsMono-ExtraBold", "JetBrainsMono-Bold", "JetBrainsMono-Medium"
    HI, MID, LOW, BG = 0x4DFF97, 0x27B262, 0x0F3D23, 0x000000
    x = f.text("walkly@polso", 58, 38, MB, 21, HI); f.text(":~$ stato", 58 + x, 38, MM, 21, MID)
    f.style("t", XB, 94, HI, "0123456789:"); f.style("s", MB, 38, MID, "0123456789")
    f.run(26, 98, "l", f.num("t", "time", 5)); f.run(404, 115, "r", f.num("s", "ss", 2))
    f.style("d", MB, 25, HI); f.run(30, 160, "l", f.weekday(MB, 25, HI), f.num("d", "dd", 2, 11), f.month(MB, 25, HI, 11))
    f.box(30, 180, 372, 2, 0.5, LOW); f.style("v", MB, 26, HI)
    rows = (("passi", "steps", "steppct", None, True), ("calorie", "kcal", "kcalpct", None, True), ("batteria", "bat", "bat", "%", False), ("cuore", "hr", None, "bpm", False), ("ossigeno", "spo2", None, "%", False), ("stress", "stress", "stress", None, False), ("sonno", "sleep", None, None, False), ("attività", "active", None, "min", False))
    for i, (lab, fld, pct, u, sep) in enumerate(rows):
        y = 202 + i * 32; f.text(lab, 31, y, MM, 23, MID); f.run(252, y, "r", f.num("v", fld, 6, 0, sep))
        if pct:
            for k in range(10): f.box(268 + k * 13.2, y - 8, 10.5, 16, 1, LOW)
            n = [f.add(blocks(k, HI)) for k in range(1, 11)]; f.layout.append(dict(k="p", f=pct, x=268, y=y - 8, first=n[0], files=n))
        if u and not pct: f.text(u, 262, y, MM, 23, MID)
    f.text("meteo", 33, 460, MM, 23, MID); f.run(252, 460, "r", f.num("v", "temp"), f.unit("°", MB, 26, HI, 0)); f.style("w", MM, 23, MID)
    f.run(268, 460, "l", f.num("w", "lo"), f.unit("/", MM, 23, MID, 0), f.num("w", "hi"), f.unit("°", MM, 23, MID, 0))
    f.text(">", 74, 488, MB, 20, HI); f.box(92, 480, 11, 17, 1, HI)
    return f

def blocks(n, color):
    m = Image.new("L", (132 * SS, 16 * SS), 0); d = ImageDraw.Draw(m)
    for k in range(n): d.rounded_rectangle([k * 13.2 * SS, 0, (k * 13.2 + 10.5) * SS - 1, 16 * SS - 1], SS, fill=255)
    return tint(m.resize((132, 16), Image.LANCZOS), color)

def tabellone():
    f = Face("tabellone", "Walkly Tabellone", "167990208"); X = "InterDisplay-ExtraBold"; TOP, BOT = 0x26282C, 0x1B1D20
    def flap(x, y, w, h, r):
        f.box(x, y, w, h, r, BOT); f.box(x, y, w, h / 2, r, TOP, (r, r, 0, 0)) if r else None
    for x in (20, 220): flap(x, 58, 192, 160, 18)
    f.style("h", X, 140, CREAM, "0123456789", .96); f.run(116, 138, "c", f.num("h", "hh", 2)); f.run(316, 138, "c", f.num("h", "mm", 2))
    cut = Image.new("RGBA", (392, 12), (0, 0, 0, 0)); d = ImageDraw.Draw(cut); d.rectangle([0, 4, 391, 7], fill=(0, 0, 0, 255))
    for x in (4, 180, 204, 380): d.rounded_rectangle([x, 0, x + 7, 11], 2, fill=rgb(0x4A4D52) + (255,))
    f.custom = f'img("{f.add(cut)}", 20, 132)\n'
    # il giorno, una lettera per tessera
    def tiles(s):
        m = Image.new("RGBA", ((len(s) * 38 - 4) * SS, 46 * SS)); d = ImageDraw.Draw(m); ft = font(B, 30 * SS); cap = -ft.getbbox("H", anchor="ls")[1]
        for i, ch in enumerate(s):
            x = i * 38 * SS; d.rounded_rectangle([x, 0, x + 34 * SS - 1, 46 * SS - 1], 6 * SS, fill=rgb(BOT) + (255,)); d.rounded_rectangle([x, 0, x + 34 * SS - 1, 23 * SS], 6 * SS, fill=rgb(TOP) + (255,)); d.rectangle([x, 12 * SS, x + 34 * SS - 1, 23 * SS], fill=rgb(TOP) + (255,))
            d.text((x + 17 * SS, 23 * SS + cap / 2), ch, font=ft, fill=rgb(AMBER) + (255,), anchor="ms"); d.rectangle([x, 22.5 * SS, x + 34 * SS - 1, 23.7 * SS], fill=(0, 0, 0, 255))
        return f.sprite(m.convert("RGBa").resize((m.width // SS, 46), Image.LANCZOS).convert("RGBA"))
    f.run(216, 253, "c", dict(f="wk", words={i: tiles(w) for i, w in enumerate(WEEK)}))
    f.style("d", S, 28, CREAM); f.run(216, 299, "c", f.num("d", "dd", 2), f.month(S, 28, CREAM, 8))
    f.style("z", S, 25, CREAM); f.weather(112, 19, 32); f.run(150, 36, "l", f.num("z", "temp"), f.unit("°", S, 25, CREAM, 0)); f.run(322, 36, "r", dict(file=f.sprite(icon("bolt", 19, AMBER))), f.num("z", "bat", 3, 4), f.unit("%", S, 21, GREY, 1))
    f.style("v", B, 28, CREAM)
    cells = (("walk", "steps", True), ("heart", "hr", False), ("flame", "kcal", True), ("o2", "spo2", False), ("stress", "stress", False), ("bed", "sleep", False), ("clock", "active", False), ("rise", "rise", False), ("set", "set", False))
    f.style("c", B, 28, CREAM, "0123456789-:")
    for i, (ic, fld, sep) in enumerate(cells):
        x, y = 18 + i % 3 * 134, 320 + i // 3 * 58
        c = [14] * 4
        if i == 6: c[3] = 26
        if i == 8: c[2] = 26
        f.box(x, y, 128, 52, 14, BOT, c); f.box(x, y, 128, 26, 14, TOP, (14, 14, 0, 0)); f.box(x, y + 25.4, 128, 1.2, .1, 0)
        f.run(x + 64, y + 26, "c", dict(file=f.sprite(icon(ic, 20, AMBER))), f.num("c" if i > 6 else "v", fld, 6, 4, sep))
    return f

SEG = {"0": "abcdef", "1": "bc", "2": "abged", "3": "abgcd", "4": "fgbc", "5": "afgcd", "6": "afgedc", "7": "abc", "8": "abcdefg", "9": "abcdfg", "-": "g", "h": "fegc"}
def segments(on, w, h, t):
    """le barrette di una cifra, con il taglio obliquo; misure già ingrandite"""
    m = Image.new("L", (round(w + h * .08), round(h)), 0); d = ImageDraw.Draw(m); g = t * .14; y = h / 2; sl = lambda p: [(a + (h - b) * .08, b) for a, b in p]
    H = lambda yy: [(t / 2 + g, yy), (t + g, yy - t / 2), (w - t - g, yy - t / 2), (w - t / 2 - g, yy), (w - t - g, yy + t / 2), (t + g, yy + t / 2)]
    U = lambda xx, a, b: [(xx, a + g), (xx + t / 2, a + t / 2 + g), (xx + t / 2, b - t / 2 - g), (xx, b - g), (xx - t / 2, b - t / 2 - g), (xx - t / 2, a + t / 2 + g)]
    P = dict(a=H(t / 2), g=H(y), d=H(h - t / 2), f=U(t / 2, t / 2, y), b=U(w - t / 2, t / 2, y), e=U(t / 2, y, h - t / 2), c=U(w - t / 2, y, h - t / 2))
    for k in on: d.polygon(sl(P[k]), fill=255)
    return m

def retro():
    f = Face("retro", "Walkly Retro", "167990209"); LCD, INK, GHOST = 0xA8CC6C, 0x18210F, 0x9BBD62; J = "JetBrainsMono-ExtraBold"
    f.box(6, 6, 420, 502, 74, 0x2B3320); f.box(10, 10, 412, 494, 70, LCD)
    def seven(name, w, h, t):
        st = {}
        for c in "0123456789-h":
            m = segments(SEG[c], w * SS, h * SS, t * SS); n = m.resize((round(m.width / SS), h), Image.LANCZOS); st[c] = (f.add(tint(n, INK)), round(w + t * .75), 0, h)
        for c, dots in ((":", (.3, .7)), (".", (.95,)), (",", (.95,))):
            m = Image.new("L", (round((t + h * .08) * SS), h * SS), 0); d = ImageDraw.Draw(m)
            for q in dots: a = h * SS * q; xx = (h * SS - a) * .08; d.rectangle([xx, a - t * SS / 2, xx + t * SS, min(h * SS - 1, a + t * SS / 2)], fill=255)
            st[c] = (f.add(tint(m.resize((round(t + h * .08), h), Image.LANCZOS), INK)), round(t * 1.75), 0, h)
        f.styles[name] = st
    def ghost(x, y, w, h, t):
        m = segments("abcdefg", w * SS, h * SS, t * SS); f.big.paste(rgb(GHOST) + (255,), (round(x * SS), round((y - h / 2) * SS)), m)
    seven("t", 60, 114, 13); seven("s", 27, 48, 6); seven("v", 19, 35, 4)
    f.text("WALKLY", 216, 34, J, 20, INK, "c"); f.style("d", J, 27, INK)
    f.run(216, 68, "c", f.weekday(J, 27, INK), f.num("d", "dd", 2, 10), f.month(J, 27, INK, 10, short=True))
    x = 26
    for fld in ("hh", "mm"):
        for k in range(2): ghost(x + k * 70, 154, 60, 114, 13)
        f.run(x, 154, "l", f.num("t", fld, 2)); x += 164 if fld == "hh" else 0
    m = f.styles["t"][":"]; f.custom = f'img("{m[0]}", 168, 97)\n'
    for k in range(2): ghost(343 + k * 31, 187, 27, 48, 6)
    f.run(343, 187, "l", f.num("s", "ss", 2)); f.weather(348, 100, 50, INK)
    f.box(26, 224, 380, 3, 1, INK)
    cells = (("PASSI", "steps", 6, True), ("CUORE", "hr", 3, False), ("KCAL", "kcal", 5, True), ("SPO2 %", "spo2", 3, False), ("STRESS", "stress", 3, False), ("SONNO", "sleep", 5, False), ("ATTIVITÀ", "active", 4, False), ("GRADI", "temp", 3, False), ("BATTERIA", "bat", 3, False))
    for i, (lab, fld, n, sep) in enumerate(cells):
        cx, y = 86 + i % 3 * 130, 246 + i // 3 * 76; f.text(lab, cx, y, J, 19, INK, "c"); f.run(cx, y + 32, "c", f.num("v", fld, n, 0, sep))
    for i in (0, 1): f.box(150 + i * 130, 238, 2, 208, 1, GHOST); f.box(30, 302 + i * 76, 372, 2, 1, GHOST)
    for k in range(20): f.box(76 + k * 14.1, 468, 11, 14, 1, GHOST)
    def cells20(n):
        m = Image.new("L", (282 * SS, 14 * SS), 0); d = ImageDraw.Draw(m)
        for k in range(n): d.rectangle([k * 14.1 * SS, 0, (k * 14.1 + 11) * SS - 1, 14 * SS], fill=255)
        return f.add(tint(m.resize((282, 14), Image.LANCZOS), INK))
    n = [cells20(k) for k in range(1, 21)]; f.layout.append(dict(k="p", f="steppct", x=76, y=468, first=n[0], files=n))
    return f

def luna():
    import numpy as np
    f = Face("luna", "Walkly Luna", "167990210"); ICE, SOFT = 0x9DBBFF, 0xAEB6C6; L = "InterDisplay-Light"; cx, cy, R = 216, 134, 100; rnd = np.random.default_rng(12)
    for _ in range(120):
        x, y, r, a = rnd.integers(0, 432), rnd.integers(0, 246), rnd.choice([.6, .8, 1.2]), rnd.integers(50, 200)
        f.d.ellipse([(x - r) * SS, (y - r) * SS, (x + r) * SS, (y + r) * SS], fill=(a, a, min(255, a + 20), 255))
    n = R * 2 * 2; yy, xx = np.mgrid[0:n, 0:n]; X, Y = (xx + .5) / R / 2 - 1, (yy + .5) / R / 2 - 1; rr = np.sqrt(X * X + Y * Y)
    def noise(k):
        g = Image.fromarray((rnd.random((k, k)) * 255).astype("uint8")).resize((n, n), Image.BICUBIC); return np.asarray(g, float) / 255 - .5
    tex = 206 + 26 * noise(9) + 20 * noise(22) + 16 * noise(60) + 10 * noise(140)
    for x, y, r, k in ((-.35, -.38, .30, 62), (.18, -.42, .20, 58), (.38, -.18, .20, 56), (-.52, .02, .30, 50), (-.18, .02, .22, 34), (.58, .06, .15, 44), (-.25, .38, .18, 40), (.66, -.32, .10, 50)):
        q = np.sqrt((X - x) ** 2 + ((Y - y) * 1.15) ** 2) + .10 * noise(14); tex -= k / (1 + np.exp((q - r) * 26))
    for _ in range(70):
        x, y, r = rnd.uniform(-.9, .9), rnd.uniform(-.9, .9), rnd.choice([.018, .026, .04, .06]); q = np.sqrt((X - x) ** 2 + (Y - y) ** 2) / r
        tex += np.where(q < 1, -16 * (1 - q * .4), 0) + 9 * np.exp(-((q - 1.05) / .16) ** 2)
    for x, y in ((-.12, .74), (-.28, -.12)):
        q = np.sqrt((X - x) ** 2 + (Y - y) ** 2); tex += 46 * np.exp(-q / .12) + 12 * np.exp(-q / .4)
    tex *= .62 + .38 * np.sqrt(np.clip(1 - rr ** 2, 0, 1)); al = np.clip((1 - rr) * R * 2, 0, 1) * 255; t = np.clip(tex, 0, 255)
    moon = Image.fromarray(np.dstack([t, t * .985, t * .95, al]).astype("uint8"), "RGBA").resize((R * 2 * SS, R * 2 * SS), Image.LANCZOS)
    f.big.alpha_composite(moon, ((cx - R) * SS, (cy - R) * SS))
    # l'ombra: 30 disegni, da luna nuova a luna nuova
    sh, half = {}, np.sqrt(np.clip(1 - Y * Y, 0, 1))
    for i in range(30):
        c = math.cos(2 * math.pi * i / 30); edge = c * half; lit = (X - edge) if i <= 15 else (-edge - X)
        a = np.clip(.5 - lit * 9, 0, 1) * (rr < 1.012) * (238 if i else 244)
        if i == 15: a *= 0
        sh[i] = f.add(tint(Image.fromarray(a.astype("uint8")).resize((R * 2 + 4, R * 2 + 4), Image.LANCZOS), 0x03050A))
    f.pics("moon", cx - R - 2, cy - R - 2, sh)
    names = ("LUNA NUOVA", "LUNA CRESCENTE", "PRIMO QUARTO", "GIBBOSA CRESCENTE", "LUNA PIENA", "GIBBOSA CALANTE", "ULTIMO QUARTO", "LUNA CALANTE")
    f.run(cx, 256, "c", dict(f="phase", words={i: f.word(s, S, 22, ICE) for i, s in enumerate(names)}))
    f.style("t", L, 104, WHITE, "0123456789"); f.run(cx, 312, "c", f.num("t", "hh", 2), dict(file=f.word(":", L, 90, ICE)), f.num("t", "mm", 2))
    f.style("d", M, 28, WHITE); f.run(cx, 374, "c", f.weekday(S, 28, ICE), f.num("d", "dd", 2, 8), f.month(M, 28, WHITE, 7))
    f.style("v", S, 24, WHITE); f.style("r", M, 23, SOFT, "0123456789-:")
    for x, ic, fld in ((62, "rise", "rise"), (370, "set", "set")): f.icon(ic, x - 13, 122, 26, ICE); f.run(x, 150, "c", f.num("r", fld, 5))
    def cell(x, y, ic, fld, u=None, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 18, ICE))), f.num("v", fld, 6, 5, sep), *([f.unit(u, M, 18, SOFT, 1)] if u else []))
    for i, a in enumerate((("walk", "steps", None, True), ("heart", "hr"), ("flame", "kcal", None, True), ("bed", "sleep"))): cell((64, 161, 253, 361)[i], 416, *a)
    f.weather(40, 437, 30); f.run(74, 453, "l", f.num("v", "temp"), f.unit("°", S, 24, WHITE, 0))
    for i, a in enumerate((("o2", "spo2", "%"), ("stress", "stress"), ("bolt", "bat", "%"))): cell((178, 266, 358)[i], 453, *a)
    f.style("g", M, 22, SOFT); f.run(cx, 486, "c", dict(file=f.sprite(icon("clock", 17, ICE))), f.num("g", "active", 4, 5), f.unit("min", M, 20, SOFT, 3), dict(file=f.sprite(icon("stand", 17, ICE)), gap=16), f.num("g", "stand", 2, 5))
    return f

def onda():
    f = Face("onda", "Walkly Onda", "167990211"); SEA = 0x1476D2; h = 560
    def water(top, bottom, amp, ph, k):
        g = Image.new("RGB", (1, h * 2)); 
        for y in range(h * 2): t = min(1, y / (460 * 2)); g.putpixel((0, y), tuple(round(a + (b - a) * t) for a, b in zip(rgb(top), rgb(bottom))))
        im = g.resize((W * 2, h * 2)).convert("RGBA"); m = Image.new("L", (W * 4, h * 4), 0)
        ImageDraw.Draw(m).polygon([(0, h * 4)] + [(x * 4, (22 + amp * math.sin(x / W * 2 * math.pi * k + ph) + amp * .35 * math.sin(x / W * 2 * math.pi * k * 2 + ph)) * 4) for x in range(0, W + 1)] + [(W * 4, h * 4)], fill=255)
        im.putalpha(m.resize((W * 2, h * 2), Image.LANCZOS)); return f.add(im.convert("RGBa").resize((W, h), Image.LANCZOS).convert("RGBA"))
    a, b = water(0x0E5FB0, 0x062A55, 13, 2.4, 1), water(SEA, 0x05366F, 11, .3, 1)
    f.box(0, 0, W, H, 0, 0x02070D)
    f.early = f'img("bg.png", 0, 0)\nlocal far, near = img("{a}", 0, 470), img("{b}", 0, 482)'
    # il livello del mare è l'obiettivo dei passi
    f.custom = """
local tide = { go = function()
    local y = 470 - (FIELDS.steppct[2]() or 0) * 42 // 10
    prop(far, "y", y); prop(near, "y", y + 12)
end }
for _, k in ipairs(FIELDS.steppct[1]) do deps[k] = deps[k] or {}; deps[k][tide] = true end
pcall(tide.go)"""
    PALE = 0xCFE6FF; f.style("t", B, 136, WHITE, "0123456789", .98); f.style("d", S, 29, WHITE)
    f.run(216, 58, "c", f.weekday(B, 29, WHITE), f.num("d", "dd", 2, 8), f.month(S, 29, WHITE, 7))
    f.run(216, 146, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 116, WHITE)), f.num("t", "mm", 2))
    f.style("n", B, 50, WHITE); f.style("p", S, 27, WHITE); f.run(216, 244, "c", dict(file=f.sprite(icon("walk", 38, WHITE))), f.num("n", "steps", 6, 8, True)); f.run(216, 286, "c", f.num("p", "steppct"), f.unit("% dell'obiettivo", M, 26, PALE, 1))
    f.style("v", B, 31, WHITE)
    def cell(x, y, ic, fld, u=None, n=3, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 25, WHITE))), f.num("v", fld, n, 7, sep), *([f.unit(u, S, 21, PALE, 2)] if u else []))
    cell(78, 342, "heart", "hr"); cell(216, 342, "flame", "kcal", None, 5, True); cell(352, 342, "o2", "spo2", "%")
    cell(78, 392, "stress", "stress"); cell(216, 392, "bed", "sleep", None, 5); cell(353, 392, "clock", "active", "min", 4)
    f.weather(92, 420, 42, WHITE); f.run(140, 441, "l", f.num("v", "temp"), f.unit("°", B, 31, WHITE, 0)); cell(302, 441, "bolt", "bat", "%")
    f.style("r", S, 24, PALE, "0123456789-:"); f.run(204, 483, "r", dict(file=f.sprite(icon("rise", 22, PALE))), f.num("r", "rise", 5, 5)); f.run(228, 483, "l", dict(file=f.sprite(icon("set", 22, PALE))), f.num("r", "set", 5, 5))
    return f

def romana():
    f = Face("romana", "Walkly Romana", "167990212"); cx, cy = 216, 257; GOLD, PALE, IVORY = 0xE2B45C, 0xB9AE98, 0xFFFFFF; SB, SR = "LiberationSerif-Bold", "LiberationSerif-Regular"
    def edge(a, inset):
        hw, hh, r = 216 - inset, 257 - inset, max(20, 80 - inset * .6); dx, dy = math.sin(a), -math.cos(a); lo, hi = 0, 400
        for _ in range(40):
            t = (lo + hi) / 2; x, y = abs(dx * t), abs(dy * t); qx, qy = x - hw + r, y - hh + r
            ok = x <= hw and y <= hh and not (qx > 0 and qy > 0 and qx * qx + qy * qy > r * r); lo, hi = (t, hi) if ok else (lo, t)
        return cx + dx * lo, cy + dy * lo
    # raggi sottili al centro, come un quadrante inciso
    for i in range(120):
        a = math.radians(i * 3); p = edge(a, 84); f.d.line([(cx * SS, cy * SS), (p[0] * SS, p[1] * SS)], fill=(20, 20, 21, 255) if i % 2 else (12, 12, 13, 255), width=3 * SS)
    ring = lambda inset, w, c: f.d.line([tuple(v * SS for v in edge(math.radians(k / 4), inset)) for k in range(1441)], fill=rgb(c) + (255,), width=round(w * SS), joint="curve")
    ring(9, 2, GOLD); ring(24, 1.4, GOLD); ring(84, 1.2, 0x5B4A28)
    for i in range(60):
        a = math.radians(i * 6); p, q = edge(a, 9), edge(a, 24); w = 5 if i % 5 == 0 else 1.6
        f.d.line([(p[0] * SS, p[1] * SS), (q[0] * SS, q[1] * SS)], fill=rgb(GOLD) + (255,), width=round(w * SS))
    for i, n in enumerate(("XII", "I", "II", "III", "IIII", "V", "VI", "VII", "VIII", "IX", "X", "XI")):
        x, y = edge(math.radians(i * 30), 53); f.text(n, x, y, SB, 42 if i % 3 == 0 else 31, IVORY, "c")
    f.style("d", SB, 30, IVORY); f.run(cx, 114, "c", f.weekday(SB, 30, GOLD)); f.run(cx, 148, "c", f.num("d", "dd", 2), f.month(SB, 30, IVORY, 8, short=True))
    f.style("v", SB, 25, IVORY); f.weather(116, 166, 32); f.run(152, 183, "l", f.num("v", "temp"), f.unit("°", SB, 25, IVORY, 0)); f.run(316, 183, "r", dict(file=f.sprite(icon("bolt", 18, GOLD))), f.num("v", "bat", 3, 3), f.unit("%", SR, 22, PALE, 1))
    def cell(x, y, ic, fld, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 19, GOLD))), f.num("v", fld, 6, 4, sep))
    cell(138, 338, "walk", "steps", True); cell(222, 338, "heart", "hr"); cell(300, 338, "flame", "kcal", True)
    cell(131, 372, "o2", "spo2"); cell(207, 372, "stress", "stress"); cell(293, 372, "bed", "sleep"); f.run(cx, 404, "c", dict(file=f.sprite(icon("clock", 17, GOLD))), f.num("v", "active", 4, 4), f.unit("min", SR, 21, PALE, 3))
    # lancette classiche a losanga, con l'anello vicino alla punta
    def leaf(top, w, ring_at=0):
        def go(m, c, s):
            d = ImageDraw.Draw(m); X = lambda *ps: [(c + x * s, c + y * s) for x, y in ps]; G, D = rgb(GOLD) + (255,), rgb(0x9A7430) + (255,)
            d.polygon(X((-w * .28, 0), (-w / 2, -top * .55), (0, -top), (0, 0)), fill=G); d.polygon(X((w * .28, 0), (w / 2, -top * .55), (0, -top), (0, 0)), fill=D)
            if ring_at:
                r = w * .72; d.ellipse(X((-r, -ring_at - r), (r, -ring_at + r)), fill=G); r *= .55; d.ellipse(X((-r, -ring_at - r), (r, -ring_at + r)), fill=(0, 0, 0, 255))
        return go
    def needle(m, c, s):
        d = ImageDraw.Draw(m); d.polygon([(c - 1.6 * s, c + 40 * s), (c + 1.6 * s, c + 40 * s), (c + .8 * s, c - 184 * s), (c - .8 * s, c - 184 * s)], fill=rgb(IVORY) + (255,)); d.ellipse([c - 5 * s, c + 30 * s, c + 5 * s, c + 40 * s], fill=rgb(IVORY) + (255,))
    f.hand("hours", cx, cy, leaf(112, 19, 74)); f.hand("mins", cx, cy, leaf(172, 15, 122)); f.hand("secs", cx, cy, needle)
    m = Image.new("RGBA", (22 * SS, 22 * SS)); d = ImageDraw.Draw(m); d.ellipse([0, 0, 22 * SS - 1, 22 * SS - 1], fill=rgb(GOLD) + (255,)); d.ellipse([7 * SS, 7 * SS, 15 * SS, 15 * SS], fill=(0, 0, 0, 255))
    f.custom = f'img("{f.add(m.convert("RGBa").resize((22, 22), Image.LANCZOS).convert("RGBA"))}", {cx - 11}, {cy - 11})\n'
    return f

ALL = (tutto, cerchi, sport, lancette, cielo, parole, terminale, tabellone, retro, luna, onda, romana)
if __name__ == "__main__":
    out, want = sys.argv[1], sys.argv[2:]
    for make in ALL:
        if want and make.__name__ not in want: continue
        f = make(); p = f"{out}/{f.key}.png"
        d = f.build(Image.open(p).convert("RGB") if os.path.exists(p) else None)
        open(f"{out}/{f.key}_redmiwatch6.face", "wb").write(d); print(f.key, len(f.files), "file", len(d) // 1024, "KB")
