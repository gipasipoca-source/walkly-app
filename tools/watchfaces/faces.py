"""Le venti watchface. python3 faces.py <cartella> [chiave ...]"""
import math, os, struct, sys
from PIL import Image, ImageDraw, ImageFilter
from kit import *
from duo import *

LIME, WHITE, GREY, DIM, CARD = 0xC8FF2E, 0xFFFFFF, 0x9AA3AB, 0x2A3036, 0x101317
STEPS, KCAL, BLUE, HEART, STRESS, SLEEP = 0x7FD13B, 0xFF6A33, 0x45B5E8, 0xFF5560, 0xFFC247, 0xA588FF
B, S, M = "InterDisplay-Bold", "InterDisplay-SemiBold", "InterDisplay-Medium"

def battery(f, x, y, st, size=19, color=GREY, a="c"):
    """numero e icona della batteria, con il fulmine in carica"""
    f.run(x, y, a, f.num(st, "bat"), f.unit("%", S, size, color, 1))


def tutto():
    # la schermata normale e l'always-on nascono insieme, con gli stessi punti: passando dall'una all'altra niente si sposta
    f = Face("tutto", "Walkly Tutto 11", "167992001"); t = Twin(f); a = t.a; BACK = t.dim(CARD)
    # stato
    for q, im, c in ((f, f.big, 0x59626B), (a, a.top, t.dim(0x59626B))): keep, q.big = q.big, im; q.box(158, 19, 38, 19, 6, c); q.box(160, 21, 34, 15, 4.5, 0); q.box(197.5, 25, 3, 7, 1.5, c); q.big = keep
    f.spots.append([158, 19, 43, 19]); f.keep = ["bat"]; t.bar("bat", 0x4108, 162, 23, 30, 11, STEPS, True)
    t.num("bat", 0x4108, 3, 270, 29, "r", S, 24, WHITE, ("%", S, 21, GREY, 1))
    t.flag("bt", 0x4120, "bt", 128, 18, 22, BLUE); t.flag("charging", 0x4110, "bolt", 280, 18, 22, STRESS, (1, 2)); t.flag("dnd", 0x4118, "dnd", 306, 19, 20, SLEEP)
    # ora: i secondi solo nella schermata normale
    w, c = round(digit_width(B, 118)), letters(":", B, 98)[1]; x = 188 - (4 * w + c) // 2
    t.num("hh", 0x1108, 2, x, 99, "l", B, 118, WHITE, zeros=True); t.num("mm", 0x1110, 2, x + 2 * w + c, 99, "l", B, 118, LIME, zeros=True)
    f.run(x + 2 * w, 99, "l", dict(file=f.word(":", B, 98, 0x59626B))); a.word(x + 2 * w, 99, ":", B, 98, t.dim(0x59626B)); f.style("s", S, 36, GREY, "0123456789"); f.run(402, 129, "r", f.num("s", "ss", 2))
    z = 34; a.pins.append((trefoil(z, WHITE), 402 - f.styles["s"]["0"][1] - z // 2, 129 - z // 2))  # al posto dei secondi: bianco, senza fondo, anche quando si cambia colore
    # giorno e data
    # la riga va sempre da bordo a bordo, con il numero al centro esatto: così è centrata con qualunque data
    wide = max(letters(q, *k)[1] for k, l in (((B, 29), WEEK), ((S, 29), MONTHS)) for q in l); E1 = 216 - 25 - wide
    t.words("wk", 0x1220, E1, 171, "l", B, 29, LIME, dict(enumerate(WEEK)), wide); t.num("dd", 0x1218, 2, 216, 171, "c", S, 29, WHITE); t.words("mon", 0x1210, 432 - E1, 171, "r", S, 29, WHITE, {i + 1: m for i, m in enumerate(MONTHS)}, wide)
    # meteo: sole o luna sotto, a seconda dell'ora e del tramonto; sopra il tempo che fa. Sereno è trasparente, poco nuvoloso è una nuvola davanti
    t.box(16, 194, 400, 64, 24, CARD)
    def sky(name, back=None, veil=False, z=54):
        im = Image.new("RGBA", (z, z), (0, 0, 0, 0) if back is None else rgb(back) + (255,)); im.alpha_composite(icon("wx_" + name, z)); return cloudy(im, CARD if back is None else back, z) if veil else im
    def cloudy(im, back, z=54):
        c = icon("wx_cloud", 42); m = c.getchannel("A").filter(ImageFilter.MaxFilter(5)); b = rgb(back) + (255,)
        im.paste(b, (39, 25, z, z)); im.paste(b, (15, 44, z, z)); im.paste(b, (12, 15), m); im.alpha_composite(c, (12, 15)); return im
    def dark(im): return Image.merge("RGBA", [q.point(lambda v: round(v * t.light)) for q in im.split()[:3]] + [im.getchannel("A")])
    f.weather(25, 199, 54); fs = f.layout[-1]["files"]
    for n, base in (("partly", "sun"), ("pmoon", "moon")): fs[n] = f.add(mark(sky(base, None, True)))
    def light(h, s):
        # l'alba si ricava dal tramonto: d'estate le giornate si allungano dai due lati; senza meteo vale il tramonto delle 18
        s = s if 14 <= s <= 22 else 18; return {14: 8, 15: 8, 16: 7, 17: 7, 18: 6, 19: 6, 20: 5, 21: 5, 22: 4}[s] < h <= s
    solid = lambda n: dark(sky(n, CARD)); clear = Image.new("RGBA", (54, 54)); a.stack((0x1108, range(24)), (0x31C0, range(24)), 25, 199, light, solid("sun"), solid("moon"))
    a.pick(0x3130, 25, 199, {k: clear if k == 0 else dark(cloudy(Image.new("RGBA", (54, 54)), CARD)) if k == 1 else solid(WX.get(k, "cloud")) for k in range(59)}, icon=True)
    t.num("temp", 0x3120, 3, 159, 226, "r", B, 40, WHITE, ("°", B, 40, WHITE, 0), minus=True)
    t.num("hi", 0x3218, 3, 222, 211, "r", S, 24, KCAL, ("°", S, 24, KCAL, 0), minus=True); t.num("lo", 0x3220, 3, 222, 241, "r", S, 24, BLUE, ("°", S, 24, BLUE, 0), minus=True)
    t.icon("drop", 231, 226, 18, BLUE); t.num("hum", 0x3128, 3, 306, 226, "r", S, 22, WHITE, ("%", S, 18, GREY, 1))
    w, c = round(digit_width(S, 24)), letters(":", S, 24)[1]
    for y, ic, col, fld, h, m in ((211, "rise", STRESS, "rise", 0x31B0, 0x31B8), (241, "set", KCAL, "set", 0x31C0, 0x31C8)):
        t.icon(ic, 316, y, 21, col); f.run(340, y, "l", f.num(t.style(S, 24, WHITE), fld, 5)); q = t.dim(WHITE)
        a.num(h, 2, 340, y, "l", S, 24, q, zeros=True); a.word(340 + 2 * w, y, ":", S, 24, q); a.num(m, 2, 340 + 2 * w + c, y, "l", S, 24, q, zeros=True)
    # schede: l'unità sta accanto al nome, così il numero può crescere senza spostare niente
    def card(x, y, w, h, ic, label, color, fld, src, n, unit="", none=0):
        t.box(x, y, w, h, 22, CARD); top = y + (17 if n > 4 else h // 4 + 1); t.icon(ic, x + 14, top, 20, color); q = t.text(label, x + 38, top, S, 21, GREY); unit and t.text(unit, x + 43 + q, top, S, 17, 0x737B83)
        v = y + (45 if n > 4 else h * 7 // 10); t.num(fld, src, n, x + 14, v, "l", B, 37, WHITE); none and t.absent(src, none, x + 14, v, B, 37, WHITE, BACK)
    card(16, 264, 264, 82, "walk", "Passi", STEPS, "steps", 0x2108, 5); t.num("steppct", 0x2110, 3, 264, 281, "r", B, 21, STEPS, ("%", B, 21, STEPS, 1))
    # chilometri e obiettivo solo nella normale: di qua il formato dà solo chilometri interi e nessun obiettivo
    f.style("g", S, 21, GREY); f.run(264, 310, "r", dict(file=f.word("/", S, 21, GREY)), f.num("g", "goal", 6, 3, True)); f.style("km", S, 20, GREY); f.run(200, 281, "r", f.num("km", "km", 5), f.unit("km", S, 20, GREY, 3), need="km")
    t.box(31, 331, 234, 6, 3, DIM); t.bar("steppct", 0x2110, 31, 331, 234, 6, STEPS)
    card(288, 264, 128, 82, "heart", "Cuore", HEART, "hr", 0x2208, 3, "", 220); card(16, 352, 128, 68, "flame", "Calorie", KCAL, "kcal", 0x2308, 4); card(152, 352, 128, 68, "o2", "SpO2", BLUE, "spo2", 0x2508, 3, "%", 100); card(288, 352, 128, 68, "stress", "Stress", STRESS, "stress", 0x2608, 3, "", 100)
    # ultima riga più stretta: i riquadri restano interi dentro gli angoli tondi dello schermo
    for x, ic, label, c in ((38, "bed", "Sonno", SLEEP), (159, "clock", "Attività", LIME), (280, "stand", "In piedi", BLUE)): t.box(x, 426, 114, 66, 22, CARD, (22, 22, 30 if x == 280 else 22, 30 if x == 38 else 22)); t.icon(ic, x + 10, 443, 19, c); t.text(label, x + 32, 443, S, 20, GREY)
    t.num("active", 0x2908, 3, 171, 470, "l", B, 32, WHITE); t.text("min", 263, 473, S, 18, 0x737B83, "r"); t.num("stand", 0x2408, 2, 294, 470, "l", B, 32, WHITE)
    # sonno: di giorno ore e minuti; nell'always-on solo le ore, perché i minuti lì arrivano sempre a zero
    f.run(45, 470, "l", f.num(t.style(B, 32, WHITE), "sleep", 5)); w = round(digit_width(B, 32)); hs = {}
    for k in range(25):
        parts = [letters(ch, B, 32, digit_width(B, 32) if ch.isdigit() else None) for ch in (f"{k}h" if k else "--")]; _, _, pad, h = parts[0]; im = Image.new("RGBA", (3 * w + 2 * pad, h)); at = 0
        for m, v, _, _ in parts: im.alpha_composite(tint(few(m), t.dim(WHITE)), (at, 0)); at += v
        hs[k] = im
    a.pick(0x2808, 45 - pad, 470 - h // 2, hs)
    return f

def cerchi():
    f = Duo("cerchi", "Walkly Cerchi 5", "167991002")
    cx, cy = 216, 206
    for r, c, fld in ((190, KCAL, "kcalpct"), (164, STEPS, "steppct"), (138, BLUE, "standpct")):
        f.track(cx, cy, r, 22, sum((v * 22 // 100) << s for v, s in zip(rgb(c), (16, 8, 0)))); f.ring(fld, cx, cy, r, 22, c)
    for r, ic in ((190, "flame"), (164, "walk"), (138, "stand")):
        f.put(f.add(icon(ic, 16, 0x0A0A0A)), cx - 8, cy - r + 3)
    f.style("t", B, 76, WHITE, "0123456789"); f.style("d", S, 26, WHITE)
    f.run(cx, 150, "c", f.weekday(B, 26, LIME, short=True), f.num("d", "dd", 2, 7), f.month(S, 26, WHITE, 6, short=True))
    f.run(cx, cy - 1, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 62, GREY)), f.num("t", "mm", 2))
    f.style("h", S, 28, WHITE); f.icon("heart", 178, 259, 24, HEART); f.run(208, 259, "l", f.num("h", "hr"))
    f.style("w", S, 26, WHITE); f.weather(178, 278, 30); f.run(213, 294, "l", f.num("w", "temp"), f.unit("°", S, 26, WHITE, 0))
    # i valori dei tre cerchi, poi il resto
    for x, st, c, fld, ic, sep in ((84, "a", KCAL, "kcal", "flame", True), (226, "b", STEPS, "steps", "walk", True), (362, "c", BLUE, "stand", "stand", False)):
        f.style(st, B, 34, c); f.run(x, 426, "c", dict(file=f.sprite(icon(ic, 24, c))), f.num(st, fld, 6, 6, sep))
    f.box(66, 449, 300, 2, 1, DIM); f.style("z", S, 24, WHITE)
    for x, ic, c, fld, u in ((79, "o2", BLUE, "spo2", "%"), (158, "stress", STRESS, "stress", ""), (257, "bed", SLEEP, "sleep", ""), (347, "bolt", LIME, "bat", "%")):
        f.run(x, 472, "c", dict(file=f.sprite(icon(ic, 18, c))), f.num("z", fld, 5, 5), *([f.unit(u, S, 17, GREY, 1)] if u else []))
    return f

def sport():
    f = Duo("sport", "Walkly Sport 5", "167991003"); BI, SI = "InterDisplay-BlackItalic", "InterDisplay-SemiBoldItalic"
    f.style("h", BI, 184, LIME, "0123456789", 1.1); f.style("m", BI, 184, WHITE, "0123456789", 1.1)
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
    fs = [f.add(notch(i, LIME)) for i in range(1, 21)]; f.fill("steppct", 30, 408, fs)
    f.style("d", SI, 28, WHITE); f.run(216, 446, "c", f.weekday("InterDisplay-BoldItalic", 28, LIME), f.num("d", "dd", 2, 8), f.month(SI, 28, WHITE, 7))
    f.style("z", SI, 25, WHITE); f.weather(56, 465, 30)
    f.run(91, 481, "l", f.num("z", "temp"), f.unit("°", SI, 25, WHITE, 0))
    f.run(214, 481, "c", dict(file=f.sprite(icon("bed", 19, SLEEP))), f.num("z", "sleep", 5, 5))
    f.run(374, 481, "r", dict(file=f.sprite(icon("bolt", 19, LIME))), f.num("z", "bat", 3, 4), f.unit("%", SI, 20, GREY, 1))
    return f

def lancette():
    f = Duo("lancette", "Walkly Lancette 7", "167992004"); cx, cy = 216, 257
    # tacche lungo il bordo dello schermo: rettangolo con angoli tondi, percorso per angolo
    def edge(a, inset):
        hw, hh, r = 216 - inset, 257 - inset, EDGE - inset; dx, dy = math.sin(a), -math.cos(a); lo, hi = 0, 400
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
    for x, ic, c, fld in ((126, "o2", BLUE, "spo2"), (200, "stress", STRESS, "stress"), (297, "bed", SLEEP, "sleep")): f.run(x, 436, "c", dict(file=f.sprite(icon(ic, 18, c))), f.num("z", fld, 5, 4))
    def stick(top, w, color, tail=0, core=None):
        def go(m, c, s):
            d = ImageDraw.Draw(m); d.rounded_rectangle([c - w * s / 2, c - top * s, c + w * s / 2, c + tail * s], w * s / 2, fill=rgb(color) + (255,))
            if core: d.rounded_rectangle([c - w * s / 5, c - (top - w * .3) * s, c + w * s / 5, c - 44 * s], w * s / 5, fill=rgb(core) + (255,))
        return go
    f.hand("hours", cx, cy, stick(112, 15, WHITE, 0, 0x15191D)); f.hand("mins", cx, cy, stick(172, 12, WHITE, 0, 0x15191D)); f.hand("secs", cx, cy, stick(188, 4, LIME, 34))
    m = Image.new("RGBA", (26 * SS, 26 * SS)); d = ImageDraw.Draw(m); d.ellipse([0, 0, 26 * SS - 1, 26 * SS - 1], fill=rgb(LIME) + (255,)); d.ellipse([8 * SS, 8 * SS, 18 * SS, 18 * SS], fill=(0, 0, 0, 255))
    f.put(f.add(m.convert("RGBa").resize((26, 26), Image.LANCZOS).convert("RGBA")), cx - 13, cy - 13)
    return f

def cielo():
    import random
    f = Duo("cielo", "Walkly Cielo 5", "167991005", editable=False); rnd = random.Random(6)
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
    s, mo = f.add(mark(ball(0xFFF1B8, 0xFFC04A)), "sun.png"), f.add(mark(ball(0xE6ECFF, 0x8FA8FF, bite=True)), "moon.png")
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
    # il tempo sta su una targhetta: nell'always-on il cielo dietro cambia con l'ora e serve un fondo certo per passare dal sole alla luna
    m = Image.new("L", (56 * SS, 56 * SS), 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, 56 * SS - 1, 56 * SS - 1], 18 * SS, fill=255); chip = f.add(tint(few(m.resize((56, 56), Image.LANCZOS)), 0x101A3C)); f.raw(92, 264, "l", dict(file=(chip, 56, 0, 56))); f.stamp(chip, 92, 236)
    # sfondo dell'always-on: 24 cieli, uno per ora; nelle ore che d'estate e d'inverno sono diverse il cielo è quello del crepuscolo
    def skyline(a):
        ims = {}
        for h in range(24):
            w = "night" if h < 5 or h > 21 else "dawn" if h < 8 else "day" if h < 17 else "dusk"; im = f.look(back[w]).copy(); day = 7 <= h < 19; t = (h + .5 - 6.5) / 12 if 5 <= h < 19 else ((h + .5 - 19) % 24) / 11; day = 5 <= h < 19; t = min(1, max(0, t))
            o = f.look(s if day else mo); im.alpha_composite(Image.new("RGBA", im.size)); p = (round(8 + 416 * t - 55), round(300 - 262 * math.sin(math.pi * t) ** .2 - 55)); c = Image.new("RGBA", im.size); c.paste(o, p); im.alpha_composite(c); im.alpha_composite(f.look(front[w]), (0, 254)); ims[h] = im
        a.pick(0x1108, 0, 0, ims)
    f.live = skyline
    f.weather(96, 240, 48); f.style("w", B, 40, WHITE); f.style("x", S, 25, WHITE, "0123456789-:.")
    f.run(150, 264, "l", f.num("w", "temp"), f.unit("°", B, 40, WHITE, 0), f.num("x", "lo", 3, 16), f.unit("°", S, 25, WHITE, 0), f.unit("/", S, 25, WHITE, 5), f.num("x", "hi", 3, 5), f.unit("°", S, 25, WHITE, 0))
    f.style("v", B, 28, WHITE)
    def cell(x, y, ic, c, fld, u=None, n=3, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 23, c))), f.num("v", fld, n, 6, sep), *([f.unit(u, S, 20, 0xC9D2DC, 2)] if u else []))
    cell(80, 400, "walk", STEPS, "steps", None, 6, True); cell(216, 400, "heart", HEART, "hr"); cell(352, 400, "flame", KCAL, "kcal", None, 5, True)
    cell(80, 440, "o2", BLUE, "spo2", "%"); cell(216, 440, "stress", STRESS, "stress"); cell(352, 440, "bed", SLEEP, "sleep", None, 5)
    f.style("r", S, 24, 0xC9D2DC, "0123456789-:")
    f.run(56, 481, "l", dict(file=f.sprite(icon("rise", 21, STRESS))), f.num("r", "rise", 5, 6)); f.run(376, 481, "r", f.num("r", "set", 5, 0), dict(file=f.sprite(icon("set", 21, KCAL)), gap=6))
    f.run(216, 481, "c", dict(file=f.sprite(icon("bolt", 19, LIME))), f.num("r", "bat", 3, 3), f.unit("%", S, 18, 0xC9D2DC, 1))
    return f

def parole():
    f = Duo("parole", "Walkly Parole 6", "167992006")
    grid = ["SONORLEBORE", "ÈRLUNASDUEZ", "TREOTTONOVE", "DIECIUNDICI", "DODICISETTE", "QUATTROCSEI", "CINQUEREBUN", "QUARTOVENTI", "TRENTADIECI", "QUARANTASOL", "PCINQUANTAR", "CINQUEMEZZA"]
    x0, y0, dx, dy = 51, 40, 33, 27; fnt = font(S, 26 * SS); cap = -fnt.getbbox("H", anchor="ls")[1]
    for r, row in enumerate(grid):
        assert len(row) == 11, row
        for c, ch in enumerate(row): f.d.text(((x0 + c * dx) * SS, (y0 + r * dy) * SS + cap / 2), ch, font=fnt, fill=rgb(0x30363C) + (255,), anchor="ms")
    def lit(r, c, n, color=LIME):
        w, h = n * dx, 40; m = Image.new("L", (w * SS, h * SS), 0); d = ImageDraw.Draw(m)
        for i in range(n): d.text(((i + .5) * dx * SS, 23 * SS + cap / 2), grid[r][c + i], font=fnt, fill=255, anchor="ms")
        return (f.add(tint(m.resize((w, h), Image.LANCZOS), color)), x0 + c * dx - dx // 2, y0 + r * dy - 23)
    words = dict(sono=lit(0, 0, 4), le=lit(0, 5, 2), ore=lit(0, 8, 3), e=lit(1, 0, 1), et=lit(6, 7, 1), un=lit(6, 9, 2), quarto=lit(7, 0, 6), venti=lit(7, 6, 5), trenta=lit(8, 0, 6), dieci=lit(8, 6, 5), quaranta=lit(9, 0, 8), cinquanta=lit(10, 1, 9), cinque=lit(11, 0, 6), mezza=lit(11, 6, 5))
    hours = [lit(4, 0, 6, WHITE), lit(1, 2, 4, WHITE), lit(1, 7, 3, WHITE), lit(2, 0, 3, WHITE), lit(5, 0, 7, WHITE), lit(6, 0, 6, WHITE), lit(5, 8, 3, WHITE), lit(4, 6, 5, WHITE), lit(2, 3, 4, WHITE), lit(2, 7, 4, WHITE), lit(3, 0, 5, WHITE), lit(3, 5, 6, WHITE)]
    dot = Image.new("L", (12 * SS, 12 * SS), 0); ImageDraw.Draw(dot).ellipse([0, 0, 12 * SS - 1, 12 * SS - 1], fill=255); dot = dot.resize((12, 12), Image.LANCZOS)
    # sempre "e", mai "meno": così l'ora dipende solo dall'ora e i minuti solo dai minuti, come serve ai pezzi dell'always-on
    def spoken(a):
        def page(ws, dots=0):
            im = Image.new("RGBA", (W, H))
            for n, x, y in ws: im.alpha_composite(f.look(n), (x, y))
            for i in range(dots): im.alpha_composite(f.look(dotn), (162 + i * 32, 355))
            return im
        step = ["", "et cinque", "et dieci", "et un quarto", "et venti", "et venti cinque", "et mezza", "et trenta cinque", "et quaranta", "et quaranta cinque", "et cinquanta", "et cinquanta cinque"]
        f.table(0x1108, 0, 0, {h: page([words[w] for w in (["e"] if h % 12 == 1 else ["sono", "le"])] + [hours[h % 12]]) for h in range(24)})
        f.table(0x1110, 0, 0, {m: page([words[w] for w in step[m // 5].split()], m % 5) for m in range(60)})
    f.later(spoken)
    for i in range(4): f.box(162 + i * 32, 355, 12, 12, 6, 0x30363C)
    f.custom = "local WORDS = " + lua(words) + "\nlocal HOURS = " + lua(hours) + f'\nlocal DOT = "{(dotn := f.add(tint(dot, LIME)))}"' + '''
local on = {}
for k, w in pairs(WORDS) do on[k] = img(w[1], w[2], w[3]); show(on[k], false) end
local hr, dotv = img(HOURS[1][1], 0, 0), {}
for i = 1, 4 do dotv[i] = img(DOT, 130 + i * 32, 355); show(dotv[i], false) end
-- cinque minuti alla volta, i puntini dicono quelli in più
local STEP = { [0] = "", "et cinque", "et dieci", "et un quarto", "et venti", "et venti cinque", "et mezza", "et trenta cinque", "et quaranta", "et quaranta cinque", "et cinquanta", "et cinquanta cinque" }
local function say()
    local m = (V.timeMinute or 0) % 60
    local k = m // 5
    local h = hour() % 12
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
    for i, a in enumerate((("stress", STRESS, "stress"), ("bed", SLEEP, "sleep", None, 5), ("bolt", LIME, "bat", "%"))): cell((165, 264, 356)[i], 462, *a)
    return f

AMBER, CREAM = 0xFFB020, 0xFFF1D2

def terminale():
    f = Duo("terminale", "Walkly Terminale 3", "167990807"); XB, MB, MM = "JetBrainsMono-ExtraBold", "JetBrainsMono-Bold", "JetBrainsMono-Medium"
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
            n = [f.add(blocks(k, HI)) for k in range(1, 11)]; f.fill(pct, 268, y - 8, n)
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
    f = Duo("tabellone", "Walkly Tabellone 5", "167992008"); X = "InterDisplay-ExtraBold"; TOP, BOT = 0x26282C, 0x1B1D20
    def flap(x, y, w, h, r):
        f.box(x, y, w, h, r, BOT); f.box(x, y, w, h / 2, r, TOP, (r, r, 0, 0)) if r else None
    for x in (20, 220): flap(x, 58, 192, 160, 18)
    f.style("h", X, 140, CREAM, "0123456789"); f.run(116, 138, "c", f.num("h", "hh", 2)); f.run(316, 138, "c", f.num("h", "mm", 2))
    cut = Image.new("RGBA", (392, 12), (0, 0, 0, 0)); d = ImageDraw.Draw(cut); d.rectangle([0, 4, 391, 7], fill=(0, 0, 0, 255))
    for x in (4, 180, 204, 380): d.rounded_rectangle([x, 0, x + 7, 11], 2, fill=rgb(0x4A4D52) + (255,))
    f.put(f.add(cut), 20, 132)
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
        if i == 6: c[3] = 48
        if i == 8: c[2] = 48
        f.box(x, y, 128, 52, 14, BOT, c); f.box(x, y, 128, 26, 14, TOP, (14, 14, 0, 0)); f.box(x, y + 25.4, 128, 1.2, .1, 0)
        f.icon(ic, x + 10 + 8 * (i == 6) - 2 * (i == 8), y + 26, 20, AMBER); f.run(x + 78 - 7 * (i == 8), y + 26, "c", f.num("c" if i > 6 else "v", fld, 6, 0, sep))  # icona ferma a sinistra, numero al centro del resto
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
    f = Duo("retro", "Walkly Retro 5", "167992009"); LCD, INK, GHOST = 0xA8CC6C, 0x18210F, 0x9BBD62; J = "JetBrainsMono-ExtraBold"
    f.box(6, 6, 420, 502, EDGE - 6, 0x2B3320); f.box(10, 10, 412, 494, EDGE - 10, LCD)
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
    f.put(f.styles["t"][":"][0], 168, 97); f.rad = INK; f.blank.append((338, 160, 68, 54, LCD))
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
    n = [cells20(k) for k in range(1, 21)]; f.fill("steppct", 76, 468, n)
    return f

def luna():
    import numpy as np
    f = Duo("luna", "Walkly Luna 3", "167991010"); ICE, SOFT = 0x9DBBFF, 0xAEB6C6; L = "InterDisplay-Light"; cx, cy, R = 216, 134, 100; rnd = np.random.default_rng(12)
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
    # età della luna dal giorno del mese lunare (1 = luna nuova); 0 = l'orologio non lo sa: luna piena, senza scritta
    f.maps = dict(moon=(0x1238, {0: 15, **{d: round((d - .35) * 30 / 29.53) % 30 for d in range(1, 31)}}), phase=(0x1238, {0: None, **{d: int((d - .35) * 8 / 29.53 + .5) % 8 for d in range(1, 31)}}))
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
    f = Duo("onda", "Walkly Onda 3", "167991011"); SEA = 0x1476D2; h = 560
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
    def sea(a_):
        ims = {}
        for v in range(101):
            im = Image.new("RGBA", (W, H), f.dark(Image.new("RGBA", (1, 1), rgb(0x02070D) + (255,))).getpixel((0, 0))); y = 470 - v * 42 // 10
            for n, q in ((a, y), (b, y + 12)): im.alpha_composite(f.look(n), (0, max(0, q)), (0, max(0, -q)))
            ims[v] = im
        a_.pick(0x2110, 0, 0, ims)
    f.live = sea
    m = Image.new("L", (50 * SS, 50 * SS), 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, 50 * SS - 1, 50 * SS - 1], 16 * SS, fill=255); chip = f.add(tint(few(m.resize((50, 50), Image.LANCZOS)), 0x0A3A6E)); f.raw(88, 441, "l", dict(file=(chip, 50, 0, 50))); f.stamp(chip, 88, 416)
    PALE = 0xCFE6FF; f.style("t", B, 136, WHITE, "0123456789", .98); f.style("d", S, 29, WHITE)
    f.run(216, 58, "c", f.weekday(B, 29, WHITE), f.num("d", "dd", 2, 8), f.month(S, 29, WHITE, 7))
    f.run(216, 146, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 116, WHITE)), f.num("t", "mm", 2))
    f.style("n", B, 50, WHITE); f.style("p", S, 27, WHITE); f.run(216, 244, "c", dict(file=f.sprite(icon("walk", 38, WHITE))), f.num("n", "steps", 6, 8, True)); f.run(216, 286, "c", f.num("p", "steppct"), f.unit("% dell'obiettivo", M, 26, PALE, 1))
    f.style("v", B, 31, WHITE)
    def cell(x, y, ic, fld, u=None, n=3, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 25, WHITE))), f.num("v", fld, n, 7, sep), *([f.unit(u, S, 21, PALE, 2)] if u else []))
    cell(78, 342, "heart", "hr"); cell(216, 342, "flame", "kcal", None, 5, True); cell(352, 342, "o2", "spo2", "%")
    cell(78, 392, "stress", "stress"); cell(216, 392, "bed", "sleep", None, 5); cell(353, 392, "clock", "active", None, 4)
    f.weather(92, 420, 42, WHITE); f.run(140, 441, "l", f.num("v", "temp"), f.unit("°", B, 31, WHITE, 0)); cell(302, 441, "bolt", "bat", "%")
    f.style("r", S, 24, PALE, "0123456789-:"); f.run(204, 483, "r", dict(file=f.sprite(icon("rise", 22, PALE))), f.num("r", "rise", 5, 5)); f.run(228, 483, "l", dict(file=f.sprite(icon("set", 22, PALE))), f.num("r", "set", 5, 5))
    return f

# raggio degli angoli dello schermo, misurato su tre foto dell'orologio vero: alto sx al massimo 105, alto dx 108, basso sx 110, basso dx 116. Si usa il peggiore dappertutto
EDGE = 116

def romana():
    f = Duo("romana", "Walkly Romana 4", "167992012"); cx, cy = 216, 257; GOLD, PALE, IVORY = 0xE2B45C, 0xB9AE98, 0xFFFFFF; SB, SR = "LiberationSerif-Bold", "LiberationSerif-Regular"
    def edge(a, inset):
        hw, hh, r = 216 - inset, 257 - inset, max(28, EDGE - inset); dx, dy = math.sin(a), -math.cos(a); lo, hi = 0, 400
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
        x, y = edge(math.radians(i * 30), 53); f.text(n, x, y, SB, 42 if i % 3 == 0 else 28, IVORY, "c")
    f.style("d", SB, 30, IVORY); f.run(cx, 114, "c", f.weekday(SB, 30, GOLD)); f.run(cx, 148, "c", f.num("d", "dd", 2), f.month(SB, 30, IVORY, 8, short=True))
    f.style("v", SB, 25, IVORY); f.weather(116, 166, 32); f.run(152, 183, "l", f.num("v", "temp"), f.unit("°", SB, 25, IVORY, 0)); f.whole(316, 183, "r", icon("bolt", 18, GOLD), "v", "bat", 3, f.unit("%", SR, 22, PALE, 1))
    # icona sopra e numero sotto, in tre colonne simmetriche: il numero cresce dai due lati e resta centrato con qualsiasi lunghezza
    for k, (ic, fld, sep) in enumerate((("walk", "steps", True), ("heart", "hr", False), ("flame", "kcal", True), ("o2", "spo2", False), ("stress", "stress", False), ("bed", "sleep", False))):
        x, y = (134, 216, 298)[k % 3], (300, 350)[k // 3]; f.icon(ic, x - 10, y, 20, GOLD); f.run(x, y + 22, "c", f.num("v", fld, 6, 0, sep))
    f.whole(cx, 405, "c", icon("clock", 18, GOLD), "v", "active", 4, f.unit("min", SR, 21, PALE, 3))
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
    f.put(f.add(m.convert("RGBa").resize((22, 22), Image.LANCZOS).convert("RGBA")), cx - 11, cy - 11)
    return f

def seven(f, name, w, h, t, ink, chars="0123456789-h:."):
    """cifre a sette segmenti; restituisce lo stile pronto"""
    st = {}
    for c in chars:
        if c in SEG:
            m = segments(SEG[c], w * SS, h * SS, t * SS); st[c] = (f.add(tint(m.resize((round(m.width / SS), h), Image.LANCZOS), ink)), round(w + t * .75), 0, h); continue
        m = Image.new("L", (round((t + h * .08) * SS), h * SS), 0); d = ImageDraw.Draw(m)
        for q in {":": (.3, .7), ".": (.95,)}[c]: a = h * SS * q; x = (h * SS - a) * .08; d.rectangle([x, a - t * SS / 2, x + t * SS, min(h * SS - 1, a + t * SS / 2)], fill=255)
        st[c] = (f.add(tint(m.resize((round(t + h * .08), h), Image.LANCZOS), ink)), round(t * 1.75), 0, h)
    f.styles[name] = st
def ghosts(f, x, y, n, w, h, t, color):
    """i segmenti spenti, appena visibili sul fondo"""
    m = segments("abcdefg", w * SS, h * SS, t * SS)
    for k in range(n): f.big.paste(rgb(color) + (255,), (round((x + k * round(w + t * .75)) * SS), round((y - h / 2) * SS)), m)
def dotword(f, s, u, color):
    """parola a punti, come sui display a cristalli liquidi"""
    m = Image.new("RGBA", (len(s) * 6 * u, 13 * u)); d = ImageDraw.Draw(m)
    def put(code, x0, y0):
        for y in range(len(code) // 2):
            for x in range(5):
                if int(code[y * 2:y * 2 + 2], 16) >> (4 - x) & 1: d.rectangle([x0 + x * u, y0 + y * u, x0 + x * u + u - 2, y0 + y * u + u - 2], fill=rgb(color) + (255,))
    for i, ch in enumerate(s):
        put(BITS["I" if ch == "Ì" else ch], i * 6 * u, 3 * u)
        if ch == "Ì": put("0804", i * 6 * u, 0)
    return (f.add(m), m.width - u, 0, 13 * u)
def fill20(f, field, x, y, w, h, ink, ghost):
    """barra di venti tacche"""
    q = w / 20; fs = []
    for k in range(20): f.box(x + k * q, y, q - 3, h, .1, ghost)
    for n in range(1, 21):
        m = Image.new("L", (w * SS, h * SS), 0); d = ImageDraw.Draw(m)
        for k in range(n): d.rectangle([k * q * SS, 0, (k * q + q - 3) * SS - 1, h * SS], fill=255)
        fs.append(f.add(tint(m.resize((w, h), Image.LANCZOS), ink)))
    f.fill(field, x, y, fs)

def quarzo():
    f = Duo("quarzo", "Walkly Quarzo 4", "167992013"); BODY, LINE, LCD, INK, GHOST = 0x1A1C20, 0x3D9BFF, 0xC5CDC0, 0x15181A, 0xB8C1B3
    f.box(7, 7, 418, 500, EDGE - 7, LINE); f.box(10, 10, 412, 494, EDGE - 10, BODY); f.text("WALKLY", 216, 36, "InterDisplay-ExtraBold", 27, WHITE, "c")
    def glass(x, y, w, h, r, edge=0x000000, cs=None): f.box(x - 4, y - 4, w + 8, h + 8, r + 4, edge, cs and [c + 4 for c in cs]); f.box(x, y, w, h, r, LCD, cs)
    f.box(20, 56, 392, 216, 24, LINE, (40, 40, 24, 24)); glass(27, 63, 378, 202, 17, cs=(33, 33, 17, 17))
    seven(f, "t", 58, 112, 13, INK, "0123456789:"); seven(f, "s", 25, 48, 6, INK, "0123456789"); seven(f, "v", 18, 34, 4, INK)
    f.run(42, 90, "l", dict(f="wk", words={i: dotword(f, w, 4, INK) for i, w in enumerate(WEEK)})); f.run(392, 96, "r", f.num("v", "dd", 2), dict(file=f.styles["v"]["-"]), f.num("v", "mon", 2))
    for x, fld in ((40, "hh"), (194, "mm")): ghosts(f, x, 179, 2, 58, 112, 13, GHOST); f.run(x, 179, "l", f.num("t", fld, 2))
    f.run(171, 179, "l", dict(file=f.styles["t"][":"])); f.styles["t"].pop(":"); ghosts(f, 335, 211, 2, 25, 48, 6, GHOST); f.rad = INK; f.blank.append((332, 184, 66, 54, LCD)); f.run(335, 211, "l", f.num("s", "ss", 2))
    fill20(f, "steppct", 42, 244, 350, 11, INK, GHOST)
    cells = (("PASSI", "steps", 6, True), ("CUORE", "hr", 3, False), ("KCAL", "kcal", 5, True), ("OSSIGENO", "spo2", 3, False), ("STRESS", "stress", 3, False), ("SONNO", "sleep", 5, False), ("ATTIVITÀ", "active", 4, False), ("METEO", "temp", 3, False), ("BATTERIA", "bat", 3, False))
    for i, (lab, fld, n, sep) in enumerate(cells):
        c, r = i % 3, i // 3; x, y = 25 + c * 130 + 16 * (i == 6), 304 + r * 68; w = 122 - 16 * (i in (6, 8)); glass(x, y, w, 42, 8, cs=(8, 8, 34 if i == 8 else 8, 34 if i == 6 else 8)); f.text(lab, x + w // 2, y - 15, B, 19, WHITE, "c")
        if fld == "temp": f.weather(x + 6, y + 6, 30, INK); f.run(x + 39, y + 21, "l", f.num("v", "temp"), f.unit("°", B, 30, INK, 1))
        else: f.run(x + w // 2, y + 21, "c", f.num("v", fld, n, 0, sep))
    return f

def resina():
    f = Duo("resina", "Walkly Resina 3", "167992014"); BODY, LINE, LCD, INK, GHOST = 0x3A3F46, 0xFF7A1A, 0x081013, 0xDDF6FF, 0x142126
    def octagon(i, cut, color): f.d.polygon([(x * SS, y * SS) for x, y in ((i + cut, i), (W - i - cut, i), (W - i, i + cut), (W - i, H - i - cut), (W - i - cut, H - i), (i + cut, H - i), (i, H - i - cut), (i, i + cut))], fill=rgb(color) + (255,))
    octagon(5, 90, BODY); octagon(12, 86, LINE); octagon(15, 84, LCD)
    # quadranti a tacche: secondi a sinistra, obiettivo dei passi a destra
    def ticks(n, tot, color, r=60, long=11, wide=4):
        m = Image.new("L", (2 * r * SS,) * 2, 0); d = ImageDraw.Draw(m)
        for k in range(n):
            a = math.radians(360 * k / tot); q = [(r + math.sin(a) * z, r - math.cos(a) * z) for z in (r - long, r - 1)]; d.line([(x * SS, y * SS) for x, y in q], fill=255, width=round(wide * SS))
        return tint(few(m.resize((2 * r, 2 * r), Image.LANCZOS)), color), m
    for cx, tot, wide in ((103, 60, 3), (329, 24, 9)): f.big.paste(rgb(GHOST) + (255,), ((cx - 60) * SS, 42 * SS), ticks(tot, tot, INK, wide=wide)[1])
    f.pics("secs", 43, 42, {n: f.add(ticks(n + 1, 60, INK, wide=3)[0]) for n in range(60)})
    fs = [f.add(ticks(n, 24, LINE, wide=9)[0]) for n in range(1, 25)]; f.fill("steppct", 269, 42, fs)
    seven(f, "t", 73, 116, 15, INK, "0123456789:"); seven(f, "s", 27, 50, 6, INK, "0123456789"); seven(f, "v", 17, 34, 4, INK)
    ghosts(f, 72, 102, 2, 27, 50, 6, GHOST); f.blank.append((68, 74, 70, 56, LCD)); f.run(72, 102, "l", f.num("s", "ss", 2))
    f.icon("walk", 316, 78, 26, LINE); f.run(329, 114, "c", f.num("v", "steppct", 3))
    f.weather(192, 44, 48); f.run(216, 124, "c", f.num("v", "temp"), f.unit("°", B, 30, INK, 1))
    f.box(30, 165, 372, 2, .1, 0x2A3A41); f.box(30, 340, 372, 2, .1, 0x2A3A41)
    f.run(34, 194, "l", dict(f="wk", words={i: dotword(f, w, 4, LINE) for i, w in enumerate(WEEK)})); f.run(399, 200, "r", f.num("v", "dd", 2), dict(file=f.styles["v"]["-"]), f.num("v", "mon", 2))
    for x, fld in ((33, "hh"), (231, "mm")): ghosts(f, x, 278, 2, 73, 116, 15, GHOST); f.run(x, 278, "l", f.num("t", fld, 2))
    f.run(205, 278, "l", dict(file=f.styles["t"][":"])); f.styles["t"].pop(":")
    def cell(x, y, a, ic, fld, n=3, sep=False): f.run(x, y, a, dict(file=f.sprite(icon(ic, 25, LINE))), f.num("v", fld, n, 5, sep))
    cell(32, 369, "l", "walk", "steps", 6, True); cell(222, 369, "c", "heart", "hr"); cell(400, 369, "r", "flame", "kcal", 5, True)
    cell(32, 416, "l", "o2", "spo2"); cell(208, 416, "c", "stress", "stress"); cell(400, 416, "r", "bed", "sleep", 5)
    cell(140, 463, "c", "clock", "active", 4); cell(288, 463, "c", "bolt", "bat")
    return f

def giornata():
    f = Duo("giornata", "Walkly Giornata 4", "167991015"); SUN, NIGHT, SOFT = 0xFFC83D, 0x34415C, 0xB4BCCB; cx, cy, r = 216, 208, 184
    # 48 punti, uno ogni mezz'ora: mezzanotte in basso, mezzogiorno in alto
    pts = [[round(cx - math.sin(math.radians((i + .5) * 7.5)) * r) - 6, round(cy + math.cos(math.radians((i + .5) * 7.5)) * r) - 6] for i in range(48)]
    now = lambda core, halo: f.add(mark(orb(core, halo)))
    a, b = now(0xFFE9A8, SUN), now(0xE6ECFF, 0x5B78C8)
    m = Image.new("L", (96, 96), 0); ImageDraw.Draw(m).ellipse([0, 0, 95, 95], fill=255); m = few(m.resize((12, 12), Image.LANCZOS)); on, off = f.add(tint(m, SUN)), f.add(tint(m, NIGHT))
    f.custom = "local PTS = " + lua(pts) + f"""
local dot = {{}}
for i, p in ipairs(PTS) do dot[i] = img("{off}", p[1], p[2]) end
local now = img("{a}", 0, 0)
local ring = {{ go = function()
    local day, n, a, b = daytime()
    for i, o in ipairs(dot) do
        local m = i * 30 - 15
        prop(o, "src", DIR .. (m >= a and m < b and "{on}" or "{off}"))
    end
    local t = n * math.pi / 720
    put(now, day and "{a}" or "{b}", {cx} - math.sin(t) * {r} - 26, {cy} + math.cos(t) * {r} - 26)
end }}
for _, k in ipairs(join(TIME, SUN)) do deps[k] = deps[k] or {{}}; deps[k][ring] = true end
pcall(ring.go)"""
    def dial(a_):
        # i punti della mattina dipendono solo dall'alba, quelli del pomeriggio solo dal tramonto; il punto di adesso gira come una lancetta di 24 ore
        def half(ids, day):
            im = Image.new("RGBA", (W * 2, H * 2)); d = ImageDraw.Draw(im)
            for i in ids: x, y = pts[i]; d.ellipse([x * 2, y * 2, x * 2 + 23, y * 2 + 23], fill=rgb(SUN if day(i * 30 + 15) else NIGHT) + (255,))
            return f.dark(im.convert("RGBa").resize((W, H), Image.LANCZOS).convert("RGBA"))
        fix = lambda k, a, b: min(b, max(a, k)) if k else 0
        a_.still(half([*range(8), *range(20, 30), *range(46, 48)], lambda m: 600 <= m < 900), 0, 0)
        f.table(0x31B0, 0, 0, {k: half(range(8, 20), lambda m, k=fix(k, 4, 9): m >= (k or 7) * 60 + 30 * (k > 0)) for k in range(24)}); f.table(0x31C0, 0, 0, {k: half(range(30, 46), lambda m, k=fix(k, 15, 22): m < (k or 19) * 60 + 30 * (k > 0)) for k in range(24)})
        o = f.dark(orb(0xFFF6DC, 0xC9B98A)); im = Image.new("RGBA", (52, r + 26)); im.alpha_composite(o, (0, r - 26)); a_.fixed.append(im)
        a_.add(struct.pack("<HBBHHIIIHHHHI", 0x1108, 0, 0x30, 0, 1000, 0x02000002 + len(a_.fixed) - 1, 0, 24 << 8, 26, 0, 0, 3600, 0), cx - 26, cy); a_.marks.add(0x02000002 + len(a_.fixed) - 1)
    f.later(dial)
    for h, x, y in (("0", cx, cy + r - 27), ("6", cx - r + 24, cy), ("12", cx, cy - r + 27), ("18", cx + r - 27, cy)): f.text(h, x, y, S, 21, 0x7E8798, "c")
    f.style("t", B, 100, WHITE, "0123456789"); f.style("d", S, 26, WHITE); f.run(cx, 98, "c", f.weekday(B, 28, SUN)); f.run(cx, 130, "c", f.num("d", "dd", 2), f.month(S, 26, WHITE, 7))
    f.run(cx, 197, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 86, SUN)), f.num("t", "mm", 2))
    f.style("w", B, 38, WHITE); f.weather(142, 246, 48); f.run(198, 271, "l", f.num("w", "temp"), f.unit("°", B, 38, WHITE, 0))
    f.style("x", S, 24, SOFT, "0123456789-:"); f.run(cx, 318, "c", dict(file=f.sprite(icon("rise", 22, SUN))), f.num("x", "rise", 5, 5), dict(file=f.sprite(icon("set", 22, SUN)), gap=14), f.num("x", "set", 5, 5))
    f.style("v", B, 29, WHITE)
    def cell(x, y, ic, fld, u=None, n=5, sep=False): f.run(x, y, "c", dict(file=f.sprite(icon(ic, 23, SUN))), f.num("v", fld, n, 5, sep), *([f.unit(u, S, 20, SOFT, 1)] if u else []))
    cell(78, 429, "walk", "steps", None, 6, True); cell(212, 429, "heart", "hr"); cell(352, 429, "flame", "kcal", None, 5, True)
    cell(82, 463, "o2", "spo2", "%"); cell(207, 463, "stress", "stress"); cell(336, 463, "bed", "sleep")
    f.style("g", S, 23, SOFT); f.run(204, 495, "r", dict(file=f.sprite(icon("clock", 20, SUN))), f.num("g", "active", 4, 5), f.unit("min", S, 20, SOFT, 2)); f.run(236, 495, "l", dict(file=f.sprite(icon("bolt", 20, SUN))), f.num("g", "bat", 3, 4), f.unit("%", S, 20, SOFT, 1))
    return f

def orb(core, halo):
    m = Image.new("L", (208, 208), 0); ImageDraw.Draw(m).ellipse([56, 56, 151, 151], fill=230); im = tint(m.filter(ImageFilter.GaussianBlur(18)), halo)
    b = Image.new("L", (208, 208), 0); ImageDraw.Draw(b).ellipse([64, 64, 143, 143], fill=255); im.alpha_composite(tint(b, core)); return im.convert("RGBa").resize((52, 52), Image.LANCZOS).convert("RGBA")

def neon():
    f = Duo("neon", "Walkly Neon 4", "167992016"); f.calm = 10; PINK, CYAN = 0xFF2E93, 0x22D3FF; T = "InterDisplay-Medium"
    # muro scuro e cornice accesa
    m = Image.new("L", (W * 2, H * 2), 0); d = ImageDraw.Draw(m); d.rounded_rectangle([26, 26, W * 2 - 27, H * 2 - 27], (EDGE - 13) * 2, outline=255, width=9); m = m.resize((W, H), Image.LANCZOS); fr = glow(m, PINK, 95)
    f.big.paste((7, 4, 14, 255), (0, 0, W * SS, H * SS)); f.big.alpha_composite(fr.resize((W * SS, H * SS), Image.BICUBIC))
    line = Image.new("L", (W, H), 0); ImageDraw.Draw(line).rounded_rectangle([70, 268, 361, 270], 1, fill=255); f.big.alpha_composite(glow(line, CYAN, 60).resize((W * SS, H * SS), Image.BICUBIC))
    def ic(name, size, c):
        p = 9; q = Image.new("L", (size + 2 * p,) * 2, 0); q.paste(icon(name, size, WHITE).getchannel("A"), (p, p)); return (f.add(mark(glow(q, c, 34))), size, p, size + 2 * p)
    f.neons("t", T, 126, PINK, "0123456789"); f.neons("d", S, 28, WHITE, "0123456789-")
    f.run(216, 70, "c", dict(f="wk", words={i: f.neon(w, S, 38, CYAN) for i, w in enumerate(WEEK)}))
    f.run(216, 150, "c", f.num("t", "hh", 2), dict(file=f.neon(":", T, 108, PINK)), f.num("t", "mm", 2))
    f.run(216, 236, "c", f.num("d", "dd", 2), dict(f="mon", gap=8, mk=lambda s, tr: f.neon(s, S, 28, 0xFFFFFF, tr=tr), words={i + 1: f.neon(w, S, 28, 0xFFFFFF) for i, w in enumerate(MONTHS)}))
    f.neons("v", S, 31, 0xE9E4FF)
    def cell(x, y, name, fld, c, n=5, sep=False): f.run(x, y, "c", dict(file=ic(name, 25, c)), f.num("v", fld, n, 6, sep))
    cell(94, 306, "walk", "steps", CYAN, 6, True); cell(218, 306, "heart", "hr", PINK); cell(334, 306, "flame", "kcal", PINK, 5, True)
    cell(88, 354, "o2", "spo2", CYAN); cell(210, 354, "stress", "stress", PINK); cell(332, 354, "bed", "sleep", CYAN)
    cell(88, 402, "clock", "active", CYAN); cell(216, 402, "rise", "rise", PINK)
    f.run(340, 402, "c", dict(file=ic("bolt", 25, CYAN)), f.num("v", "bat", 3, 4), dict(file=f.neon("%", S, 22, 0xE9E4FF), gap=2))
    f.neons("w", S, 38, WHITE, "0123456789-"); f.weather(146, 432, 46); f.run(200, 455, "l", f.num("w", "temp"), dict(file=f.neon("°", S, 38, WHITE)))
    return f

def classica(dark=False, roman=False):
    f = Duo("classicaromana", "Walkly Classica romana 2", "167993123") if roman else Duo("classicanera", "Walkly Classica nera 4", "167991020") if dark else Duo("classica", "Walkly Classica 4", "167991017")
    PAPER, INK, SOFT, RED, EDGE, DIAL, THIN = (0, WHITE, 0x9AA0A8, 0xFF5238, 0x33373D, 0, 0x70767E) if dark else (0xF3F1EC, 0x17181A, 0x6B6D72, 0xE8452C, 0xD9D6CE, 0xFFFFFF, 0x9B9CA0); cx, cy, r = 216, 257, 196
    f.big.paste(rgb(PAPER) + (255,), (0, 0, W * SS, H * SS)); f.box(cx - r - 2, cy - r - 2, 2 * r + 4, 2 * r + 4, r + 2, EDGE); f.box(cx - r, cy - r, 2 * r, 2 * r, r, DIAL)
    for i in range(60):
        a = math.radians(i * 6); big = i % 5 == 0; k = (r - 6, r - (20 if big else 14))
        f.d.line([((cx + math.sin(a) * q) * SS, (cy - math.cos(a) * q) * SS) for q in k], fill=rgb(INK if big else THIN) + (255,), width=round((5 if big else 2) * SS))
    # numeri romani girati verso il centro, come sui quadranti classici
    for i, n in enumerate(("XII", "I", "II", "III", "IIII", "V", "VI", "VII", "VIII", "IX", "X", "XI") if roman else ()):
        ft = font("LiberationSerif-Bold", 39 * SS); z = 110 * SS; m = Image.new("L", (z, z), 0); cap = -ft.getbbox("X", anchor="ls")[1]; ImageDraw.Draw(m).text((z / 2, z / 2 + cap / 2), n, font=ft, fill=255, anchor="ms"); m = m.rotate(-30 * i, Image.BICUBIC); a = math.radians(i * 30)
        f.big.paste(rgb(INK) + (255,), (round((cx + math.sin(a) * 157) * SS - z / 2), round((cy - math.cos(a) * 157) * SS - z / 2)), m)
    for i in range(0 if roman else 12): a = math.radians(i * 30); f.text(str(i or 12), cx + math.sin(a) * 153, cy - math.cos(a) * 153, B, 46, INK, "c")
    f.style("v", B, 25, INK); f.style("d", S, 25, INK); f.run(cx, 158, "c", f.weekday(B, 25, RED)); f.run(cx, 188, "c", f.num("d", "dd", 2), f.month(S, 25, INK, 6, short=True))
    f.weather(172, 297, 34, None if dark else INK); f.run(210, 315, "l", f.num("v", "temp"), f.unit("°", B, 25, INK, 0))
    f.run(158, 346, "c", dict(file=f.sprite(icon("stress", 19, RED))), f.num("v", "stress", 3, 4)); f.run(263, 346, "c", dict(file=f.sprite(icon("bed", 19, RED))), f.num("v", "sleep", 5, 4))
    def corner(x, y, ic, fld, u=None, n=5, sep=False, up=True):
        f.icon(ic, x - 13, y - 15 if up else y + 15, 26, RED); f.run(x, y + 15 if up else y - 15, "c", f.num("v", fld, n, 0, sep), *([f.unit(u, S, 19, SOFT, 1)] if u else []))
    corner(64, 60, "walk", "steps", None, 6, True); corner(370, 60, "heart", "hr"); corner(64, 454, "flame", "kcal", None, 5, True, False); corner(370, 454, "bolt", "bat", "%", 3, False, False)
    f.run(cx, 30, "c", dict(file=f.sprite(icon("clock", 20, RED))), f.num("v", "active", 4, 5), f.unit("min", S, 20, SOFT, 2)); f.run(cx, 485, "c", dict(file=f.sprite(icon("o2", 20, RED))), f.num("v", "spo2", 3, 5), f.unit("%", S, 20, SOFT, 1))
    def stick(top, w, color, tail):
        return lambda m, c, s: ImageDraw.Draw(m).rounded_rectangle([c - w * s / 2, c - top * s, c + w * s / 2, c + tail * s], w * s / 2, fill=rgb(color) + (255,))
    def rim(top, w, tail):
        # sul nero le lancette bianche hanno un filo scuro, per staccarsi da numeri e scritte
        def go(m, c, s): stick(top + 3, w + 6, 0, tail + 3)(m, c, s); stick(top, w, INK, tail)(m, c, s)
        return go
    if dark: f.hand("hours", cx, cy, rim(106, 14, 24), coarse=True); f.hand("mins", cx, cy, rim(166, 10, 28), coarse=True); f.hand("secs", cx, cy, stick(176, 4, RED, 38), RED)
    else: f.hand("hours", cx, cy, stick(106, 14, INK, 24), INK); f.hand("mins", cx, cy, stick(166, 10, INK, 28), INK); f.hand("secs", cx, cy, stick(176, 4, RED, 38), RED)
    m = Image.new("RGBA", (24 * SS, 24 * SS)); d = ImageDraw.Draw(m); d.ellipse([0, 0, 24 * SS - 1, 24 * SS - 1], fill=rgb(RED) + (255,)); d.ellipse([8 * SS, 8 * SS, 16 * SS, 16 * SS], fill=rgb(DIAL) + (255,))
    f.put(f.add(m.convert("RGBa").resize((24, 24), Image.LANCZOS).convert("RGBA")), cx - 12, cy - 12)
    return f

# caratteri e icone a quadretti disegnati a mano: una riga per numero, 5 o 8 quadretti
BITS = {"A": "0E11111F111111", "B": "1E11111E11111E", "C": "0E11101010110E", "D": "1E11111111111E", "E": "1F10101E10101F", "F": "1F10101E101010", "G": "0E11101711110F", "H": "1111111F111111", "I": "0E04040404040E", "L": "1010101010101F", "M": "111B1515111111", "N": "11191513111111", "O": "0E11111111110E", "P": "1E11111E101010", "R": "1E11111E141211", "S": "0F10100E01011E", "T": "1F040404040404", "U": "1111111111110E", "V": "11111111110A04", "Z": "1F01020408101F",
    "0": "0E11111111110E", "1": "040C040404040E", "2": "0E11010204081F", "3": "1F02040201110E", "4": "02060A121F0202", "5": "1F101E0101110E", "6": "0608101E11110E", "7": "1F010204080808", "8": "0E11110E11110E", "9": "0E11110F01020C", "-": "0000000F000000", "h": "10101619111111", "%": "18190204081303", ".": "00000000000202", "°": "0609090600", " ": ""}
TILES = {"heart": "66FFFFFF7E3C1800", "walk": "7070707C7E7F7F00", "flame": "1018383C7E7E7E3C", "o2": "1010387C7C7C3800", "bolt": "0C18307E0C183020", "bed": "1E3870707038 1E00".replace(" ", ""), "stress": "0033CC0033CC0000", "clock": "3C4291919D81423C"}
def bitmap(code, wide, u, color, shadow=None):
    rows = [int(code[i:i + 2], 16) for i in range(0, len(code), 2)]; m = Image.new("RGBA", (wide * u + (u if shadow else 0), (len(rows) + (1 if shadow else 0)) * u)); d = ImageDraw.Draw(m)
    for off, c in ((u // 2, shadow), (0, color)):
        if c is None: continue
        for y, row in enumerate(rows):
            for x in range(wide):
                if row >> (wide - 1 - x) & 1: d.rectangle([x * u + off, y * u + off, x * u + u - 1 + off, y * u + u - 1 + off], fill=rgb(c) + (255,))
    return m

def pixel():
    import random
    f = Duo("pixel", "Walkly Pixel 3", "167991018"); GOLD, PALE = 0xFFD23F, 0xE9DDFF; rnd = random.Random(4); d = f.d; Q = 6 * SS
    bands = (0x150E33, 0x1A1140, 0x21164E, 0x2A1B5E, 0x35216F, 0x43287F)
    for y in range(86): f.d.rectangle([0, y * Q, W * SS, y * Q + Q], fill=rgb(bands[min(5, y // 12)]) + (255,))
    for _ in range(46): x, y = rnd.randrange(72), rnd.randrange(62); d.rectangle([x * Q + Q // 4, y * Q + Q // 4, x * Q + Q * 3 // 4, y * Q + Q * 3 // 4], fill=rgb(rnd.choice((0x8D7BD0, 0x5B4A9A, 0xCFC4FF))) + (255,))
    for x in range(72):
        h1 = 73 + round(2.4 * math.sin(x / 7) + 1.3 * math.sin(x / 3.1)); d.rectangle([x * Q, h1 * Q, x * Q + Q, 86 * Q], fill=rgb(0x2C1A57) + (255,))
        d.rectangle([x * Q, 79 * Q, x * Q + Q, 86 * Q], fill=rgb(0x5B3A2E if (x // 3) % 2 else 0x664234) + (255,)); d.rectangle([x * Q, 78 * Q, x * Q + Q, (79 + (x * 7 % 5 == 0) + (x % 3 == 0)) * Q], fill=rgb(0x55B84A) + (255,))
    def style(name, u, color, shadow=None, chars="0123456789-.h%°:"):
        st = {}
        for c in chars:
            if c == ":": im, w = bitmap("00020000000200", 3, u, color, shadow), 3 * u
            elif c == ".": im, w = bitmap("00000000000202", 3, u, color, shadow), 3 * u
            else: im, w = bitmap(BITS[c].ljust(14, "0"), 5, u, color, shadow), 6 * u
            full = Image.new("RGBA", (im.width, 7 * u + 2 * u)); full.paste(im, (0, u)); st[c] = (f.add(full), w, 0, full.height)
        f.styles[name] = st
    def words(s, u, color, shadow=None, more=0):
        q = 6 * u + more; m = Image.new("RGBA", (len(s) * q, 13 * u))
        for i, ch in enumerate(s):
            m.alpha_composite(bitmap(BITS["I" if ch == "Ì" else ch], 5, u, color, shadow), (i * q, 3 * u))
            if ch == "Ì": m.alpha_composite(bitmap("0804", 5, u, color), (i * q, 0))
        return (f.add(m), m.width - u - more, 0, 13 * u)
    ics = {k: (lambda c, k=k: (f.add(mark(bitmap(TILES[k], 8, 3, c, 0x0D0822))), 24, 0, 24)) for k in TILES}
    # la batteria sono dieci cuori, l'obiettivo dei passi è la barra dell'esperienza
    full, none = bitmap(TILES["heart"], 8, 3, 0xFF4D6D, 0x0D0822), bitmap(TILES["heart"], 8, 3, 0x3A2A66, 0x0D0822); fs = []
    for n in range(1, 11):
        m = Image.new("RGBA", (10 * 28, 27))
        for i in range(10): m.alpha_composite(full if i < n else none, (i * 28, 0))
        fs.append(f.add(mark(m)))
    empty = Image.new("RGBA", (280, 27)); [empty.alpha_composite(none, (i * 28, 0)) for i in range(10)]
    e = f.add(mark(empty)); f.fill("bat", 77, 27, fs); f.pins.append((e, 77, 27)); f.early = f'img("bg.png", 0, 0)\nimg("{e}", 77, 27)'
    style("t", 13, WHITE, 0x0D0822, "0123456789"); style("c", 13, GOLD, 0x0D0822, ":"); style("d", 4, WHITE, 0x0D0822, "0123456789-"); style("v", 4, WHITE, 0x0D0822)
    f.run(218, 83, "c", dict(f="wk", mk=lambda s, tr: words(s, 4, GOLD, 0x0D0822, int(tr)), words={i: words(w, 4, GOLD, 0x0D0822) for i, w in enumerate(WEEK)}), f.num("d", "dd", 2, 16), dict(f="mon", gap=12, words={i + 1: words(w[:3], 4, WHITE, 0x0D0822) for i, w in enumerate(MONTHS)}))
    f.run(222, 156, "c", f.num("t", "hh", 2), dict(file=f.styles["c"][":"]), f.num("t", "mm", 2)); f.styles.pop("c")
    f.box(39, 222, 354, 24, .1, 0x0D0822); f.box(42, 225, 348, 18, .1, 0x3A2A66); fs = []
    for n in range(1, 30):
        m = Image.new("RGBA", (348, 18)); q = ImageDraw.Draw(m); q.rectangle([0, 0, n * 12 - 1, 17], fill=rgb(GOLD) + (255,)); q.rectangle([0, 0, n * 12 - 1, 5], fill=rgb(0xFFE88A) + (255,)); fs.append(f.add(m))
    f.fill("steppct", 42, 225, fs)
    pct, deg = f.styles["v"]["%"], f.styles["v"]["°"]
    def cell(x, y, k, c, fld, u=None, n=5, sep=False): f.run(x, y, "l", dict(file=ics[k](c)), f.num("v", fld, n, 8, sep), *([dict(file=u, gap=2)] if u else []))
    cell(34, 278, "walk", GOLD, "steps", None, 6, True); cell(250, 278, "heart", 0xFF4D6D, "hr")
    cell(34, 322, "flame", 0xFF8A3D, "kcal", None, 5, True); cell(250, 322, "o2", 0x5AD1FF, "spo2", pct)
    cell(34, 366, "bed", 0xB79BFF, "sleep"); cell(250, 366, "stress", 0xFFD23F, "stress")
    cell(34, 410, "clock", 0x7BE07B, "active"); f.weather(246, 393, 32); f.run(282, 410, "l", f.num("v", "temp"), dict(file=deg))
    return f

def scala():
    f = Duo("scala", "Walkly Scala 8", "167992019"); ORANGE, GREEN, PANEL, OFF = 0xFF8A2A, 0x4ADE80, 0x15181C, 0x4A5058
    # le scritte girano intorno allo stesso centro dell'angolo dello schermo (80, 80), centrate a 45 gradi (3 più in alto quelle fisse, lontano dalle tacche), larghe uguali; gli altri tre angoli sono specchi
    SOFT, FAR = 170, 52  # CALORIE, BATTERIA e percentuali: raggio della curva (dolce, richiesta di Simone; 9000 = dritte) e distanza del centro della scritta da (80, 80)
    def turn(k, tot, R, up=0, far=None):
        a = math.pi / 4 + math.radians(up); q = a + (k - tot / 2) / R; o = R - (far or R); return 80 + o * math.cos(a) - R * math.cos(q), 80 + o * math.sin(a) - R * math.sin(q), 90 - math.degrees(q)
    def bend(s, size, color, right, low, fnt=B, wide=0):
        """scritta curva in un angolo, sempre leggibile da sinistra a destra"""
        F = font(fnt, size * SS); cap = -F.getbbox("H", anchor="ls")[1]; adv = [F.getlength(c) / SS + .8 for c in s]; gap = (wide - sum(adv)) / len(s) if wide else 0; adv = [v + gap for v in adv]; tot, at = sum(adv), 0
        m = Image.new("L", (W * SS // 2, 150 * SS), 0); N = size * 2 * SS
        for c, w in zip(s, adv):
            k = at + w / 2; at += w; x, y, rot = turn(tot - k if right else k, tot, SOFT, 0 if low else 2, FAR); g = Image.new("L", (N, N), 0)
            ImageDraw.Draw(g).text((N / 2, N / 2 + cap / 2), c, font=F, fill=255, anchor="ms"); g = g.rotate(-rot if right != low else rot, Image.BICUBIC)
            x = 216 - x if right else x; y = 150 - y if low else y; p = (round(x * SS - N / 2), round(y * SS - N / 2)); m.paste(ImageChops.lighter(g, m.crop(p + (p[0] + N, p[1] + N))), p)
        return tint(few(m.resize((216, 150), Image.LANCZOS)), color)
    # scale: sessanta tacche per lato, da sotto a sopra
    def tick(i):
        return 16, 434 - 346 * i / 60, 1, 0  # solo il tratto dritto: gli angoli sono delle scritte
    def scale(ids, right, marker=False):
        m = Image.new("L", (70 * SS, H * SS), 0); d = ImageDraw.Draw(m)
        for i in ids:
            x, y, u, v = tick(i); q = 21 if marker else 17 if i % 10 == 0 else 10; d.line([(x * SS, y * SS), ((x + u * q) * SS, (y + v * q) * SS)], fill=255, width=round((5 if marker else 3) * SS))
        return m.transpose(Image.FLIP_LEFT_RIGHT) if right else m
    for right, fld, name, c in ((False, "kcalp", "CALORIE", KCAL), (True, "bat", "BATTERIA", GREEN)):
        x0 = W - 70 if right else 0; f.big.paste(rgb(OFF) + (255,), (x0 * SS, 0), scale(range(61), right)); fs = []
        for n in range(2, 62, 2):
            im = tint(few(scale(range(n), right).resize((70, H), Image.LANCZOS)), c); im.alpha_composite(tint(few(scale([n], right, True).resize((70, H), Image.LANCZOS)), WHITE)); fs.append(f.add(steps(im)))
        f.fill(fld, x0, 0, fs)
        f.big.alpha_composite(bend(name, 17, 0xB4BBC3, right, False, wide=86).resize((216 * SS, 150 * SS), Image.BICUBIC), ((216 if right else 0) * SS, 0))
        cut = (86, 50, 216, 150) if right else (0, 50, 130, 150); fs = {v: f.add(bend(f"{v}%", 27, c, right, True).crop(cut)) for v in range(101)}; f.pics(fld, 301 if right else 1, 413, fs)  # un pixel più all'interno (Simone)
    f.weather(162, 12, 36); f.style("w", B, 28, WHITE); f.run(203, 30, "l", f.num("w", "temp"), f.unit("°", B, 28, WHITE, 0))
    f.style("d", S, 28, WHITE); f.run(216, 71, "c", f.weekday(B, 28, ORANGE), f.num("d", "dd", 2, 8), f.month(S, 28, WHITE, 7, short=True))
    f.style("t", B, 122, WHITE, "0123456789"); f.run(216, 138, "c", f.num("t", "hh", 2), dict(file=f.word(":", B, 102, ORANGE)), f.num("t", "mm", 2))
    # scheda dei passi, con l'arco dell'obiettivo
    f.box(44, 200, 344, 126, 30, PANEL); f.track(108, 266, 50, 12, 0x333940, 150, 240); f.ring("steppct", 108, 266, 50, 12, ORANGE, 40, 150, 240)
    f.icon("walk", 92, 254, 32, ORANGE); f.style("p", B, 24, WHITE); f.run(108, 299, "c", f.num("p", "steppct"), f.unit("%", S, 19, GREY, 1))
    f.style("n", B, 50, WHITE); f.run(176, 232, "l", f.num("n", "steps", 6, 0, True)); f.style("g", S, 23, 0xC3C9D0)
    f.run(176, 270, "l", f.unit("di", S, 23, GREY, 0), f.num("g", "goal", 6, 6, True), f.num("g", "km", 5, 14), f.unit("km", S, 20, GREY, 3))
    f.run(176, 302, "l", dict(file=f.sprite(icon("flame", 23, KCAL))), f.num("g", "kcal", 5, 5, True))
    # tre cerchi: cuore, sonno, stress con la scala dal verde al rosso
    for x in (99, 216, 333): f.box(x - 51, 336, 102, 102, 51, PANEL)
    f.style("v", B, 37, WHITE); f.style("z", B, 29, WHITE)
    f.icon("heart", 87, 358, 24, HEART); f.run(99, 389, "c", f.num("v", "hr")); f.text("BPM", 99, 419, B, 17, HEART, "c")
    f.icon("bed", 204, 358, 24, SLEEP); f.run(216, 389, "c", f.num("z", "sleep", 5)); f.text("SONNO", 216, 418, B, 16, SLEEP, "c")
    def hue(t):
        st = ((0, 0x4ADE80), (.5, 0xFFC247), (1, 0xFF5560)); i = 0 if t < .5 else 1; u = (t - st[i][0]) * 2; return tuple(round(p + (q - p) * u) for p, q in zip(rgb(st[i][1]), rgb(st[i + 1][1])))
    for k in range(271):
        a = math.radians(135 + k); x, y = 333 + 43 * math.cos(a), 387 + 43 * math.sin(a); f.d.ellipse([(x - 4) * SS, (y - 4) * SS, (x + 4) * SS, (y + 4) * SS], fill=hue(k / 270) + (255,))
    m = Image.new("L", (18 * SS, 18 * SS), 0); d = ImageDraw.Draw(m); d.ellipse([0, 0, 18 * SS - 1, 18 * SS - 1], fill=255); dot = tint(m, 0x15181C); m = Image.new("L", m.size, 0); ImageDraw.Draw(m).ellipse([3 * SS, 3 * SS, 15 * SS - 1, 15 * SS - 1], fill=255); dot.alpha_composite(tint(m, WHITE)); dot = f.add(dot.resize((18, 18), Image.LANCZOS))
    spots = [[round(333 + 43 * math.cos(math.radians(135 + 2.7 * v))) - 9, round(387 + 43 * math.sin(math.radians(135 + 2.7 * v))) - 9] for v in range(101)]
    f.custom = "local SPOTS = " + lua(spots) + f"""
local dot = img("{dot}", 0, 0)
local move = {{ go = function()
    local v = FIELDS.stress[2]()
    if v then local p = SPOTS[clamp(v, 0, 100) + 1]; put(dot, "{dot}", p[1], p[2]) else show(dot, false) end
end }}
for _, k in ipairs(FIELDS.stress[1]) do deps[k] = deps[k] or {{}}; deps[k][move] = true end
pcall(move.go)"""
    def needle(a_):
        ims = {0: Image.new("RGBA", (W, H))}
        for v in range(1, 101): ims[v] = Image.new("RGBA", (W, H)); ims[v].paste(f.look(dot), tuple(spots[v]))
        f.table(0x2608, 0, 0, ims)
    f.later(needle); f.run(333, 383, "c", f.num("v", "stress")); f.icon("stress", 321, 414, 24, STRESS)
    f.style("o", B, 25, WHITE); f.run(204, 463, "r", dict(file=f.sprite(icon("o2", 23, BLUE))), f.num("o", "spo2", 3, 5), f.unit("%", S, 19, GREY, 1)); f.run(222, 463, "l", dict(file=f.sprite(icon("clock", 23, GREEN))), f.num("o", "active", 4, 5), f.unit("min", S, 19, GREY, 2))
    return f

def cracks(ix, iy, seed):
    """vetro crepato: raggi spezzati dal punto d'urto, qualche ramo, una ragnatela vicino all'urto e schegge appena più chiare. Linee sottili, così ora e dati restano leggibili"""
    import random
    rnd = random.Random(seed); n = 13; m = Image.new("RGBA", (W * SS, H * SS)); light, dark, glare = (Image.new("L", m.size, 0) for _ in range(3)); dl, dd, dg = map(ImageDraw.Draw, (light, dark, glare)); rays = []
    def seg(p, q, t, a):
        o = .9; dd.line([((p[0] + o) * SS, (p[1] + o) * SS), ((q[0] + o) * SS, (q[1] + o) * SS)], fill=round(a * .8), width=round((t + .5) * SS)); dl.line([(p[0] * SS, p[1] * SS), (q[0] * SS, q[1] * SS)], fill=round(a), width=max(1, round(t * SS)))
    def run(x, y, a, left, t, al, depth):
        pts = [(x, y)]; full = left
        while left > 0:
            s_ = min(left, rnd.uniform(10, 34)); a += rnd.gauss(0, .13); q = (x + math.cos(a) * s_, y + math.sin(a) * s_); k = .35 + .65 * left / full; seg((x, y), q, max(.5, t * k), al * k); x, y = q; pts.append(q); left -= s_
            if depth and rnd.random() < .2: run(x, y, a + rnd.choice((-1, 1)) * rnd.uniform(.35, .8), left * rnd.uniform(.25, .5), t * .7, al * .75, depth - 1)
        return pts
    for i in range(n):
        a = 2 * math.pi * (i + rnd.uniform(-.28, .28)) / n; rays.append(run(ix, iy, a, rnd.choice((90, 150, 230, 330)), 1.7, 235, 1))
    for k in range(5): seg((ix + 15 * k / 5, iy - 7 * k / 5 + (k % 2) * .5), (ix + 15 * (k + 1) / 5, iy - 7 * (k + 1) / 5 + ((k + 1) % 2) * .5), 2., 245)  # questa arriva al bordo e diventa il graffio
    at = lambda ray, d: next(((p[0] + (q[0] - p[0]) * k, p[1] + (q[1] - p[1]) * k) for p, q in zip(ray, ray[1:]) for L0, L1 in [(math.dist(p, (ix, iy)), math.dist(q, (ix, iy)))] if L0 <= d <= L1 for k in [(d - L0) / max(L1 - L0, 1e-6)]), ray[-1])
    for d, keep in ((9, 1), (19, .9), (33, .7), (54, .45), (84, .22)):
        for i in range(n):
            if rnd.random() < keep: seg(at(rays[i], d * rnd.uniform(.9, 1.1)), at(rays[(i + 1) % n], d * rnd.uniform(.9, 1.1)), 1.1, 190 - d)
    for i in range(n):
        if rnd.random() < .5: dg.polygon([(x * SS, y * SS) for x, y in [(ix, iy), at(rays[i], 84), at(rays[(i + 1) % n], 84)]], fill=rnd.randint(12, 26))
    dl.ellipse([(ix - 3.2) * SS, (iy - 3.2) * SS, (ix + 3.2) * SS, (iy + 3.2) * SS], fill=255)
    glass = Image.new("L", light.size, 0); k = 47; ImageDraw.Draw(glass).rounded_rectangle([k * SS, k * SS, (W - k) * SS - 1, (H - k) * SS - 1], (EDGE - k) * SS, fill=255)  # solo il vetro: la cornice di metallo non si crepa
    out = Image.new("RGBA", (W, H))
    for c, q in ((0xFFFFFF, glare), (0, dark), (0xF2F5F7, light)): out.alpha_composite(tint(few(ImageChops.multiply(q, glass).resize((W, H), Image.LANCZOS)), c))
    return out

def rugged(label="OUTDOOR", broken=False):  # scritta in basso scelta da Simone, tra le strisce; vuota = una striscia sola
    import numpy as np
    f = Duo("ruggedcrepe", "Walkly Rugged crepe 3", "167993222") if broken else Duo("rugged", "Walkly Rugged 2", "167993121"); ORANGE, SAND, PLATE, RIM, DARK = 0xFF8A1F, 0xF4EFE2, 0x1B1E20, 0x3A3F43, 0x0B0C0D
    n = 2; w, h = W * n, H * n; yy, xx = np.mgrid[0:h, 0:w]; X, Y = (xx + .5) / n, (yy + .5) / n
    # ghiera resa in 3D (render/ghiera.py): metallo, viti, tacche e ombre vengono da lì; il fondo di gomma prende solo la sua ombra
    G = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "render", "ghiera.png")).convert("RGB")
    if broken:  # il graffio nel metallo prosegue la crepa del vetro
        q = Image.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "render", "ghiera-graffio.png")); b = q.getbbox(); m = Image.new("L", G.size, 0); ImageDraw.Draw(m).rectangle([b[0] + 14, b[1] + 14, G.width, b[3] - 14], fill=255); G.paste(q.convert("RGB"), (0, 0), m.filter(ImageFilter.GaussianBlur(5)))
    G = G.resize((w, h), Image.LANCZOS); a = np.asarray(G).astype(float); g = a @ (.3, .59, .11)
    qx, qy = np.abs(X - W / 2) - (W / 2 - EDGE), np.abs(Y - H / 2) - (H / 2 - EDGE); dist = EDGE - np.where((qx > 0) & (qy > 0), np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)), np.maximum(qx, qy))
    hue = ((a.max(2) - a.min(2)) > 60)[..., None]; a = np.where(hue, a, g[..., None] * (.98, 1, 1.02))  # grigio puro, tranne le tacche arancioni: così Walkly ricolora solo quelle
    a[dist < 3.5] = 0; soft = np.asarray(G.convert("L").resize((W // 4, H // 4), Image.BOX).resize((w, h), Image.BICUBIC)).astype(float); shade = np.clip(soft / np.median(soft[dist > 90]), .1, 1.25)
    rub = (17 + 5 * (((X + Y) % 9 < 1.2) | ((X - Y) % 9 < 1.2)))[..., None] * (.97, 1, 1.03) * shade[..., None]; a = np.where((dist >= 48.5)[..., None], np.round(rub / 2) * 2, a)
    f.big.paste(Image.fromarray(a.clip(0, 255).astype("uint8")).resize((W * SS, H * SS), Image.BICUBIC)); d = f.d
    # blocchi luminosi nella ghiera: a sinistra i passi verso l'obiettivo, a destra la batteria
    Y0, BH, GAP = 128, 22, 4
    def block(m, k, x, full=True):
        y = Y0 + (9 - k) * (BH + GAP) - 128; ImageDraw.Draw(m).rounded_rectangle([x * SS, y * SS, (x + 15) * SS - 1, (y + BH) * SS - 1], 3 * SS, fill=255)
    for x, fld, c in ((19, "steppct", ORANGE), (W - 34, "bat", STEPS)):
        fs = []
        for n_ in range(1, 11):
            m = Image.new("L", (15 * SS, 260 * SS), 0)
            for k in range(n_): block(m, k, 0)
            m = m.resize((15, 260), Image.LANCZOS); px = np.zeros((260, 15, 4)); v_ = ((np.arange(260) % (BH + GAP) + .5) / BH)
            e_ = np.minimum(v_, 1 - v_).clip(0, .12) / .12; k_ = np.repeat(((.62 + .38 * e_) * (1.06 - .26 * v_))[:, None], 15, 1); k_[:, [0, 14]] *= .72; px[..., :3] = np.array(rgb(c)) * k_[..., None]; px[:, 2:13, :3] += (60 * np.exp(-((v_ - .17) / .07) ** 2))[:, None, None]; px[..., 3] = np.asarray(few(m))  # vetrino bombato acceso
            fs.append(f.add(Image.fromarray(px.clip(0, 255).astype("uint8"), "RGBA")))
        f.fill(fld, x, Y0, fs)
    # data
    f.style("d", B, 25, SAND); f.run(216, 72, "c", f.weekday(B, 25, ORANGE), f.num("d", "dd", 2, 9), f.month(B, 25, SAND, 8, short=True))
    # ora: cifre a stampino, con i ponticelli
    K = "InterDisplay-Black"
    def stencil(name, size, color):
        f.style(name, K, size, color, "0123456789"); st = f.styles[name]
        for ch, (fn, adv, pad, hh) in list(st.items()):
            im = Image.open(io.BytesIO(f.files["lua/" + fn])).convert("RGBA"); A = im.getchannel("A"); z = Image.new("L", (A.width * 4, A.height * 4), 255); g = ImageDraw.Draw(z); cx = A.width * 2; top, bot = A.getbbox()[1] * 4, A.getbbox()[3] * 4; my = (top + bot) / 2; t = size * .2
            slots = {"0": "tb", "1": "", "2": "t", "3": "tb", "4": "", "5": "b", "6": "b", "7": "", "8": "tb", "9": "t"}[ch]
            if "t" in slots: g.rectangle([cx - t / 2, top - 4, cx + t / 2, my - size * .5], fill=0)
            if "b" in slots: g.rectangle([cx - t / 2, my + size * .5, cx + t / 2, bot + 4], fill=0)
            im.putalpha(ImageChops.multiply(A, z.resize(A.size, Image.LANCZOS))); f.files.pop("lua/" + fn, None); st[ch] = (f.add(im), adv, pad, hh)
    stencil("t", 108, SAND); stencil("u", 108, ORANGE); f.run(216, 138, "c", f.num("t", "hh", 2), dict(file=f.word(":", K, 88, 0x8B9196)), f.num("u", "mm", 2))
    # fila di mezzo: meteo, batteria, secondi
    f.weather(62, 190, 38); f.style("m", B, 28, SAND); f.run(104, 210, "l", f.num("m", "temp"), f.unit("°", B, 28, SAND, 0))
    f.whole(216, 210, "c", icon("bolt", 22, STEPS), "m", "bat", 4, f.unit("%", S, 21, GREY, 1))
    f.box(316, 190, 58, 40, 8, RIM); f.box(318, 192, 54, 36, 6, DARK); f.style("s", B, 30, ORANGE, "0123456789"); f.run(345 - round(f.styles["s"]["0"][1]), 210, "l", f.num("s", "ss", 2)); f.blank.append((322, 193, 46, 34, DARK))
    # piastre imbullonate
    def plate(x, y, w, h, cut=9):
        for o, c in ((0, 0x060707), (1.5, RIM), (3.5, PLATE)): d.polygon([(a * SS, b * SS) for a, b in ((x + cut, y + o), (x + w - cut, y + o), (x + w - o, y + cut), (x + w - o, y + h - cut), (x + w - cut, y + h - o), (x + cut, y + h - o), (x + o, y + h - cut), (x + o, y + cut))], fill=rgb(c) + (255,))
        for a in (x + 9, x + w - 9):
            for b in (y + (12 if h > 60 else h / 2),): f.box(a - 2, b - 2, 4, 4, 2, 0x555B60)
    f.style("v", B, 30, SAND); cells = (("heart", HEART, "hr"), ("flame", KCAL, "kcal"), ("o2", BLUE, "spo2"), ("stress", STRESS, "stress"), ("bed", SLEEP, "sleep"), ("clock", LIME, "active"))
    for i, (ic, c, fld) in enumerate(cells):
        x, y = 52 + i % 3 * 111, 238 + i // 3 * 66; plate(x, y, 106, 62); f.icon(ic, x + 43, y + 17, 20, c); f.run(x + 53, y + 42, "c", f.num("v", fld, 5, 0, fld == "kcal"))
    plate(52, 370, 328, 52, 12); f.icon("walk", 76, 396, 30, STEPS); f.style("p", B, 40, SAND); f.run(216, 396, "c", f.num("p", "steps", 6, 0, True)); f.style("q", B, 23, ORANGE); f.run(358, 396, "r", f.num("q", "steppct"), f.unit("%", S, 19, GREY, 1))
    # strisce di sicurezza e nome inciso
    m = Image.new("L", (W * SS, 14 * SS), 0); g = ImageDraw.Draw(m)
    for k in range(-2, 40): g.polygon([((k * 16 + 8) * SS, 0), ((k * 16 + 16) * SS, 0), ((k * 16 + 8) * SS, 14 * SS), (k * 16 * SS, 14 * SS)], fill=255)
    half = round(font("InterDisplay-ExtraBold", 20 * SS).getlength(label) / SS / 2) + 14 if label else 0
    for x0, x1 in ((98, 216 - half), (216 + half, 334)) if label else ((98, 334),): f.box(x0, 436, x1 - x0, 12, 2, 0x0A0B0C); f.big.paste(rgb(ORANGE) + (255,), (x0 * SS, 436 * SS), m.crop((0, 0, (x1 - x0) * SS, 12 * SS)))
    label and f.text(label, 216, 442, "InterDisplay-ExtraBold", 20, 0xA9AFB4, "c")
    if broken: f.put(f.add(cracks(366, 92, 5)), 0, 0)  # sta sopra a tutto, uguale nelle due schermate
    return f

def around(f, cx, cy, s, size, fnt, color, r, mid, low=False, box=None):
    """scritta lungo un cerchio, lettere con il piede a raggio r; mid = angolo del centro in gradi da mezzogiorno. low = letta da sotto, in senso antiorario. box = zona da ritagliare"""
    F = font(fnt, size * SS); cap = -F.getbbox("H", anchor="ls")[1] / SS; adv = [F.getlength(c) / SS + 1 for c in s]; tot, at = sum(adv), 0; x0, y0, x1, y1 = box; m = Image.new("L", ((x1 - x0) * SS, (y1 - y0) * SS), 0); N = size * 2 * SS
    for c, w in zip(s, adv):
        k = at + w / 2 - tot / 2; at += w; q = math.radians(mid) + (-1 if low else 1) * k / (r + cap / 2); R = r + cap / 2; x, y = cx + R * math.sin(q), cy - R * math.cos(q); g = Image.new("L", (N, N), 0)
        ImageDraw.Draw(g).text((N / 2, N / 2 + cap * SS / 2), c, font=F, fill=255, anchor="ms"); g = g.rotate(180 - math.degrees(q) if low else -math.degrees(q), Image.BICUBIC)
        p = (round((x - x0) * SS - N / 2), round((y - y0) * SS - N / 2)); m.paste(ImageChops.lighter(g, m.crop(p + (p[0] + N, p[1] + N))), p)
    return tint(few(m.resize((x1 - x0, y1 - y0), Image.LANCZOS)), color)

def gauge(f, cx, cy, right, low, fld, ic, icol, color, track, R, size=32, text=WHITE, half=25):
    """angolo dello schermo: arco che si riempie con il pallino in punta, percentuale curva e icona, tutto intorno al centro del quadrante"""
    a = math.degrees(math.atan2(216 - EDGE, 257 - EDGE)); mid = (180 - a if low else a) * (1 if right else -1); d = -1 if low else 1; r, t = R + 15, 10
    box = (216 if right else 0, 340 if low else 0, 432 if right else 216, 514 if low else 174); w, h = box[2] - box[0], box[3] - box[1]
    def bow(u, c, dot):
        m = Image.new("RGBA", (w * SS, h * SS)); g = ImageDraw.Draw(m); n = max(1, round(160 * u))
        for z, col in ((t / 2, c),):
            for k in range(n + 1): q = math.radians(mid + d * (-half + 2 * half * k / 160)); x, y = (cx + r * math.sin(q) - box[0]) * SS, (cy - r * math.cos(q) - box[1]) * SS; g.ellipse([x - z * SS, y - z * SS, x + z * SS, y + z * SS], fill=rgb(col) + (255,))
        if dot:
            for z, col in ((9, 0), (6, WHITE)): g.ellipse([x - z * SS, y - z * SS, x + z * SS, y + z * SS], fill=rgb(col) + (255,))
        return m
    f.big.alpha_composite(bow(1, track, False), (box[0] * SS, box[1] * SS)); F = font(B, size * SS); cap = -F.getbbox("H", anchor="ls")[1] / SS; foot = r + t / 2 + 7; ims = {}
    for v in range(101):
        im = Image.new("RGBA", (w, h))
        if v: q = bow(v / 100, color, True); im = steps(q.convert("RGBa").resize((w, h), Image.LANCZOS).convert("RGBA")); im.putalpha(im.getchannel("A").point(lambda v: (v + 25) // 51 * 51))
        im.alpha_composite(around(f, cx, cy, f"{v}%" if fld not in MISS else str(v) if v else "--", size, B, text, foot, mid, low, box)); ims[v] = im
    bs = [im.getbbox() for im in ims.values()]; b = (min(q[0] for q in bs), min(q[1] for q in bs), max(q[2] for q in bs), max(q[3] for q in bs)); f.pics(fld, box[0] + b[0], box[1] + b[1], {v: f.add(im.crop(b)) for v, im in ims.items()})
    if fld in MISS: f.layout[-1]["miss"] = f.layout[-1]["files"][0]  # dato mancante: trattini
    z = 26; q = math.radians(mid); R2 = foot + cap + 8 + z / 2; f.icon(ic, round(cx + R2 * math.sin(q) - z / 2), round(cy - R2 * math.cos(q)), z, icol)

def radar():
    # anelli arancioni (Simone: "invece di rosa fallo arancione") con il quadrantino del cuore in basso a destra; l'anello esterno è l'obiettivo dei passi
    f = Duo("radar", "Walkly Radar 1", "167993024"); TINT, ROSE, OFF, TRACK = 0xFF8A1F, 0xC06A1E, 0x4D5158, 0x3D2814; cx, cy, mx, my, mr = 216, 257, 320, 394, 84
    def ticks(ids, r0, r1, wd, n, keep=8):
        m = Image.new("L", (W * SS, H * SS), 0); d = ImageDraw.Draw(m)
        for i in ids:
            q = math.radians(i * 360 / n); far = math.hypot(cx + r0 * math.sin(q) - mx, cy - r0 * math.cos(q) - my)
            if far > mr + keep: d.line([((cx + e * math.sin(q)) * SS, (cy - e * math.cos(q)) * SS) for e in (r0, r1)], fill=255, width=round(wd * SS))
        return m
    N = 72; free = [i % N for i in range(N // 2, N // 2 + N) if math.hypot(cx + 180 * math.sin(math.radians(i * 360 / N)) - mx, cy - 180 * math.cos(math.radians(i * 360 / N)) - my) > mr + 8]  # parte accanto al quadrantino e gira fino all'altro lato
    f.big.paste(rgb(OFF) + (255,), (0, 0), ticks(free, 182, 165, 4, N)); fs = []
    for k in range(1, 31): m = ticks(free[:round(len(free) * k / 30)], 182, 165, 4, N).resize((W, H), Image.LANCZOS); fs.append(f.add(tint(m.crop((30, 70, 402, 444)).point(lambda v: (v + 42) // 85 * 85), TINT)))  # pochi livelli: il file pesa molto meno
    f.fill("steppct", 30, 70, fs)
    for r in (157,):
        m = Image.new("L", (W * SS, H * SS), 0); d = ImageDraw.Draw(m); d.ellipse([(cx - r) * SS, (cy - r) * SS, (cx + r) * SS, (cy + r) * SS], outline=255, width=round(1.8 * SS))
        d.ellipse([(mx - mr - 8) * SS, (my - mr - 8) * SS, (mx + mr + 8) * SS, (my + mr + 8) * SS], fill=0)
        f.big.paste(rgb(ROSE) + (255,), (0, 0), m)
    # spicchio pieno in alto, con i secondi (nell'always-on il trifoglio)
    m = Image.new("L", (W * SS, H * SS), 0); d = ImageDraw.Draw(m); d.pieslice([(cx - 158) * SS, (cy - 158) * SS, (cx + 158) * SS, (cy + 158) * SS], -108, -72, fill=255); d.ellipse([(cx - 123) * SS, (cy - 123) * SS, (cx + 123) * SS, (cy + 123) * SS], fill=0); f.big.paste(rgb(TINT) + (255,), (0, 0), m)
    f.d.polygon([((cx - 8) * SS, 52 * SS), ((cx + 8) * SS, 52 * SS), (cx * SS, 66 * SS)], fill=rgb(TINT) + (255,))
    f.style("s", B, 27, 0x0C0A0C); f.run(cx, 116, "c", f.num("s", "ss", 2))
    gauge(f, cx, cy, False, False, "kcalp", "flame", KCAL, TINT, TRACK, 182); gauge(f, cx, cy, True, False, "bat", "bolt", 0x4ADE80, TINT, TRACK, 182); gauge(f, cx, cy, False, True, "stress", "stress", STRESS, TINT, TRACK, 182)
    f.style("w", B, 26, WHITE); f.weather(174, 138, 32); f.run(212, 155, "l", f.num("w", "temp"), f.unit("°", B, 26, WHITE, 0))
    f.style("d", S, 25, WHITE); f.run(cx, 186, "c", f.weekday(B, 25, TINT), f.num("d", "dd", 2, 7), f.month(S, 25, WHITE, 6, short=True))
    f.style("t", B, 98, WHITE, "0123456789:"); f.run(cx, 243, "c", f.num("t", "time", 5))
    f.style("p", B, 34, WHITE); f.icon("walk", 82, 303, 30, STEPS); f.run(118, 303, "l", f.num("p", "steps", 6, 0, True))
    f.style("v", B, 27, WHITE); f.icon("bed", 102, 338, 25, SLEEP); f.run(133, 338, "l", f.num("v", "sleep", 5)); f.whole(122, 371, "l", icon("o2", 25, BLUE), "v", "spo2", 6, f.unit("%", S, 20, GREY, 1))
    # quadrantino: battito, con le tacche intorno
    for i in range(48):
        q = math.radians(i * 7.5); big = i % 12 == 0; f.d.line([((mx + e * math.sin(q)) * SS, (my - e * math.cos(q)) * SS) for e in (mr, mr - (17 if big else 12))], fill=rgb(TINT if big else OFF) + (255,), width=round((5 if big else 3) * SS))
    f.style("h", B, 50, WHITE); f.icon("heart", mx - 14, my - 37, 28, HEART); f.run(mx, my + 3, "c", f.num("h", "hr")); f.text("BPM", mx, my + 40, B, 20, TINT, "c")
    return f

def ghiera():
    # analogica con la ghiera graduata, l'anello blu con il giorno e il mese e quattro dati nel quadrante
    f = Duo("ghiera", "Walkly Ghiera 1", "167993025"); SKY, NAVY, TRACK, RED, INK = 0x3FA2F0, 0x161C26, 0x1E2C3B, 0xFF4B3E, 0x06101A; cx, cy = 216, 257
    disc = lambda r, c: f.box(cx - r, cy - r, 2 * r, 2 * r, r, c)
    disc(184, 0x39424E); disc(182.4, NAVY)
    for i in range(180):
        q = math.radians(i * 2); big = i % 15 == 0; mid = i % 3 == 0; f.d.line([((cx + e * math.sin(q)) * SS, (cy - e * math.cos(q)) * SS) for e in (181, 167 if big else 171 if mid else 174)], fill=rgb(WHITE if big else SKY) + (255,), width=round((3.4 if big else 2) * SS))
    for i in range(12):
        if i != 3: f.big.alpha_composite(around(f, cx, cy, str(i * 5 or 60), 24, B, WHITE, 146, i * 30, 3 < i < 9, (0, 0, W, H)).resize((W * SS, H * SS), Image.BICUBIC))
    disc(141, SKY); disc(114, 0)
    for i in range(60):
        q = math.radians(i * 6); big = i % 5 == 0; f.d.line([((cx + e * math.sin(q)) * SS, (cy - e * math.cos(q)) * SS) for e in (112, 101 if big else 106)], fill=rgb(WHITE if big else 0x8B939C) + (255,), width=round((3.4 if big else 1.8) * SS))
    # giorno in alto e mese in basso, scritti nell'anello
    f.maps["wk"] = (0x1220, {k: k for k in range(7)}); bx = (100, 112, 332, 190); f.pics("wk", bx[0], bx[1], {k: f.add(around(f, cx, cy, n, 24, B, INK, 119, 0, False, bx)) for k, n in enumerate(WEEK)})
    bx = (100, 324, 332, 402); f.pics("mon", bx[0], bx[1], {k + 1: f.add(around(f, cx, cy, n, 24, B, INK, 119, 180, True, bx)) for k, n in enumerate(MONTHS)})
    # finestrella della data alle tre
    f.box(327, 238, 46, 38, 9, INK); f.box(329, 240, 42, 34, 7, WHITE); f.style("d", B, 28, INK); f.run(350, 257, "c", f.num("d", "dd", 2))
    gauge(f, cx, cy, False, False, "kcalp", "flame", KCAL, SKY, TRACK, 184); gauge(f, cx, cy, True, False, "bat", "bolt", 0x4ADE80, SKY, TRACK, 184)
    f.style("c", B, 29, WHITE); f.run(66, 452, "c", f.num("c", "spo2", 3), f.unit("%", S, 22, GREY, 1)); f.icon("o2", 53, 481, 26, BLUE); f.run(366, 452, "c", f.num("c", "sleep", 5)); f.icon("bed", 353, 481, 26, SLEEP)
    # dati nel quadrante
    f.style("v", B, 27, WHITE); f.weather(176, 168, 32); f.run(211, 185, "l", f.num("v", "temp"), f.unit("°", B, 27, WHITE, 0))
    for x, ic, c, fld in ((154, "heart", HEART, "hr"), (278, "stress", STRESS, "stress")): f.icon(ic, x - 12, 242, 24, c); f.run(x, 270, "c", f.num("v", fld))
    f.icon("walk", cx - 13, 308, 26, STEPS); f.run(cx, 336, "c", f.num("v", "steps", 6, 0, True))
    def baton(top, w):
        """lancetta a contorno bianco con l'interno nero e il gambo sottile"""
        def go(m, c, s):
            d = ImageDraw.Draw(m); R = lambda a, b, k, col: d.rounded_rectangle([c - k * s / 2, c - b * s, c + k * s / 2, c - a * s], k * s / 2, fill=rgb(col) + (255,)); R(-3, 34, 11, 0); R(21, top + 3, w + 6, 0); R(0, 30, 6, WHITE); R(24, top, w, WHITE); R(28, top - 4, w - 8, 0x10151C)
        return go
    def needle(m, c, s): d = ImageDraw.Draw(m); d.rounded_rectangle([c - 1.8 * s, c - 138 * s, c + 1.8 * s, c + 34 * s], 1.8 * s, fill=rgb(RED) + (255,))
    f.hand("hours", cx, cy, baton(78, 18), coarse=True); f.hand("mins", cx, cy, baton(112, 18), coarse=True); f.hand("secs", cx, cy, needle, RED)
    m = Image.new("RGBA", (20 * SS, 20 * SS)); d = ImageDraw.Draw(m); d.ellipse([0, 0, 20 * SS - 1, 20 * SS - 1], fill=rgb(RED) + (255,)); d.ellipse([6 * SS, 6 * SS, 14 * SS, 14 * SS], fill=(0, 0, 0, 255)); f.put(f.add(m.convert("RGBa").resize((20, 20), Image.LANCZOS).convert("RGBA")), cx - 10, cy - 10)
    return f

def classicanera(): return classica(True)

def classicaromana(): return classica(True, True)

def ruggedcrepe(): return rugged(broken=True)

ALL = (tutto, cerchi, sport, lancette, cielo, parole, terminale, tabellone, retro, luna, onda, romana, quarzo, resina, giornata, neon, classica, pixel, scala, classicanera, rugged, ruggedcrepe, classicaromana, radar, ghiera)
if __name__ == "__main__":
    out, want = sys.argv[1], sys.argv[2:]
    for make in ALL:
        if want and make.__name__ not in want: continue
        f = make(); p = f"{out}/{f.key}.png"
        d = f.build(Image.open(p).convert("RGB") if os.path.exists(p) else None)
        open(f"{out}/{f.key}_redmiwatch6.face", "wb").write(d); print(f.key, len(f.files), "file", len(d) // 1024, "KB")
