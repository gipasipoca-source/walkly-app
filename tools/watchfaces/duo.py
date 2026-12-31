"""Duo: una Face che, mentre si disegna, prepara anche l'always-on con gli stessi punti, le stesse misure e lo stesso sfondo, solo meno luminoso.
Ogni riga (run) viene ancorata: icone e scritte stanno ferme, i numeri crescono senza spostare niente. Vale per tutte le watchface, anche future."""
import io, math, struct
from PIL import Image, ImageDraw, ImageFilter, ImageChops
from kit import *
from kit import W, H, SS

# campo -> (codice nativo, cifre di solito, cifre al massimo, valore più alto da prevedere)
SRC = dict(dd=(0x1218, 2, 2, 31), mon=(0x1210, 2, 2, 12), steps=(0x2108, 5, 5, 0), steppct=(0x2110, 2, 3, 100), hr=(0x2208, 2, 3, 220), kcal=(0x2308, 3, 4, 0), kcalpct=(0x2310, 2, 3, 100), kcalp=(0x2310, 2, 3, 100),
           spo2=(0x2508, 2, 3, 100), stress=(0x2608, 2, 3, 100), active=(0x2908, 2, 3, 250), stand=(0x2408, 1, 2, 24), standpct=(0x2410, 2, 3, 100), bat=(0x4108, 2, 3, 100), temp=(0x3120, 2, 2, 0), hi=(0x3218, 2, 2, 0), lo=(0x3220, 2, 2, 0), hum=(0x3128, 2, 3, 100))
CLOCK = dict(time=(0x1108, 0x1110), rise=(0x31B0, 0x31B8), set=(0x31C0, 0x31C8))
WORDS = dict(wk=0x1220, mon=0x1210)
# codici del tempo mandati dall'orologio
WX = {0: "sun", 1: "partly", 2: "cloud", 4: "storm", 5: "storm", 18: "fog", 20: "fog", 49: "fog", **{k: "rain" for k in (3, 7, 8, 9, 10, 11, 12, 19, 21, 22, 23, 24, 25)}, **{k: "snow" for k in (6, 13, 14, 15, 16, 17, 26, 27, 28)}, **{k: "fog" for k in (29, 30, 31, 32, 53, 54, 55, 56, 57, 58)}}
MISS, MINUS = ("hr", "spo2", "stress"), ("temp", "hi", "lo")

WHITE = 0xFFFFFF
def trefoil(size, color):
    """il trifoglio della radioattività: tre pale, una in basso, e il disco al centro"""
    z = size * SS; c, R = z / 2, z / 2 - 1; m = Image.new("L", (z, z), 0); d = ImageDraw.Draw(m)
    for a in (90, 210, 330): d.pieslice([c - R, c - R, c + R, c + R], a - 30, a + 30, fill=255)
    for r, v in ((R * .3, 0), (R * .2, 255)): d.ellipse([c - r, c - r, c + r, c + r], fill=v)
    return tint(few(m.resize((size, size), Image.LANCZOS)), color)

class Native(Always):
    """i pezzi nativi, con lo sfondo e gli strati già pronti"""
    def __init__(self): super().__init__(); self.under, self.fixed, self.base, self.over, self.keepfixed = 0, [], None, None, []
    def add(self, b, x, y): self.items.append((b, round(x), round(y)))
    def still(self, im, x, y, icon=False):
        """immagine ferma sopra i pezzi già messi"""
        self.fixed.append(im); n = 0x02000002 + len(self.fixed) - 1; icon and self.marks.add(n); self.items.append((n, round(x), round(y)))
    def blocks(self):
        raw = lambda im: (lambda c: struct.pack("<BBHHHI", 0, 4, 0, *im.size, len(c)) + c)(rle(im)); lists = []
        for ims in self.arrays:
            assert len({i.size for i in ims}) == 1 and len(ims) < 256; cs = [rle(im) for im in ims]; lists.append(struct.pack("<BBHHHI", 0, len(ims), 4, *ims[0].size, sum(map(len, cs))) + b"".join(struct.pack("<I", len(c)) for c in cs) + b"".join(cs))
        pics = [self.base, self.over] + self.fixed; wid, els = [], [(0x02000000, 0, 0)]
        for i, (b, x, y) in enumerate(self.items):
            if i == self.under: els.append((0x02000001, 0, 0))
            if isinstance(b, int): els.append((b, x, y))
            else: els.append((0x07000000 + len(wid), x, y)); wid.append(b)
        return ([(i, struct.pack("<IhhII", t, x, y, 0, 0)) for i, (t, x, y) in enumerate(els)], [(0x02000000 + i, raw(p)) for i, p in enumerate(pics)], [(0x03000000 + i, b) for i, b in enumerate(lists)], [(0x07000000 + i, b) for i, b in enumerate(wid)])

class Duo(Face):
    def __init__(self, key, title, ident, editable=True, light=.72):
        super().__init__(key, title, ident, editable); self.split = True; self.rad, self.extra, self.maps, self.light, self.todo, self.pins, self.late, self.blank, self.live, self.aod, self.seen, self.sheets = WHITE, [], {}, light, [], [], [], [], None, Native(), {}, {}
    # -- immagini
    def dark(self, im): return Image.merge("RGBA", [q.point(lambda v: round(v * self.light)) for q in im.convert("RGBA").split()[:3]] + [im.convert("RGBA").getchannel("A")])
    def look(self, name):
        """immagine già disegnata, con la luce dell'always-on"""
        if name not in self.seen: self.seen[name] = self.dark(Image.open(io.BytesIO(self.files["lua/" + name])))
        return self.seen[name]
    def patch(self, x, y, w, h):
        """pezzo di sfondo, per coprire quello che sta sotto"""
        return self.back.crop((round(x), round(y), round(x) + w, round(y) + h))
    def later(self, fn): self.todo.append(fn)
    def stamp(self, name, x, y): (self.pins if name in self.marks else self.late).append((name, x, y))
    def put(self, name, x, y):
        """immagine ferma sopra ai numeri o alle lancette, in tutte e due le schermate"""
        self.custom += f'img("{name}", {x}, {y})\n'; self.later(lambda a: a.still(self.look(name), x, y, name in self.marks))
    # -- righe
    raw = Face.run
    def text_im(self, st, s, w=None, a="l"):
        """scritta composta con le cifre di uno stile; origine come draw.r"""
        gs = [self.styles[st][c] for c in s]; pad = max(g[2] for g in gs); n = w or sum(g[1] for g in gs); im = Image.new("RGBA", (n + 2 * pad, gs[0][3])); at = pad + (0 if a == "l" else n - sum(g[1] for g in gs) if a == "r" else (n - sum(g[1] for g in gs)) // 2)
        for g in gs: im.alpha_composite(self.look(g[0]), (at - g[2], 0)) if at >= g[2] else im.alpha_composite(self.look(g[0]).crop((g[2] - at, 0, *self.look(g[0]).size)), (0, 0)); at += g[1]
        return im, pad
    def cells(self, st, minus):
        """le cifre di uno stile come caselle uguali"""
        k = (st, minus)
        if k not in self.sheets:
            g = self.styles[st]; w, h = g["0"][1], g["0"][3]; full = {c: self.look(g[c][0]) for c in "0123456789" + ("-" if minus else "")}
            box = None
            for im in full.values(): b = im.getchannel("A").point(lambda v: 255 if v > 12 else 0).getbbox(); box = (min(b[1], box[0]), max(b[3], box[1])) if box else (b[1], b[3])
            ims, lost = [], 0
            for c in "0123456789" + ("-" if minus else "0"):
                n, gw, pad, _ = g[c]; src = full[c]; al = src.getchannel("A"); q = Image.new("RGBA", (w, box[1] - box[0])); part = src.crop((pad, box[0], pad + gw, box[1])); q.paste(part, (w - gw, 0))
                lost = max(lost, max(al.crop((0, 0, pad, h)).getextrema()[1] if pad else 0, al.crop((pad + gw, 0, max(pad + gw + 1, src.width), h)).getextrema()[1] if src.width > pad + gw else 0))
                if pad > 9:  # alone: si spegne verso il bordo della casella, così tra due cifre non si vede il taglio
                    A = q.getchannel("A"); core = A.point(lambda v: 255 if v > 200 else 0); r = pad // 2; win = Image.new("L", q.size, 255)
                    for i in range(r):
                        for X in (i, w - 1 - i): win.paste(255 * i // r, (X, 0, X + 1, q.height))
                    q.putalpha(ImageChops.lighter(ImageChops.multiply(A, win), ImageChops.darker(A, core)))
                ims.append(q)
            if lost > 90: print("   !", self.key, st, "cifre più larghe della casella:", lost, st, w)
            self.aod.arrays.append(ims); self.sheets[k] = (len(self.aod.arrays) - 1, w, box, h)
        return self.sheets[k]
    def native(self, st, src, n, x, y, a, zeros=False, minus=False):
        i, w, box, h = self.cells(st, minus); self.aod.add(struct.pack("<HBBIII4x", src, n, 0x10 | {"l": 1, "c": 2, "r": 0}[a] | (4 if zeros else 0), 0, 0x03000000 + i, 0), x, y - h // 2 + box[0])
    def table(self, src, x, y, ims, icon=False):
        """un disegno per valore, ritagliato a quello che serve"""
        bs = [b for b in (im.getchannel("A").getbbox() for im in ims.values()) if b]
        if not bs: return
        b = (min(q[0] for q in bs), min(q[1] for q in bs), max(q[2] for q in bs), max(q[3] for q in bs)); self.aod.pick(src, round(x) + b[0], round(y) + b[1], {k: im.crop(b) for k, im in ims.items()}, icon)
    def value(self, p, x, y, a):
        """un numero nell'always-on, con i trattini quando il dato manca"""
        fld, st = p["f"], p["s"]; src, _, big, top = SRC[fld]; w, h = self.styles[st]["0"][1], self.styles[st]["0"][3]; W1 = big * w
        if fld in MISS and self.live is not None:
            ims = {}
            for v in range(top + 1): ims[v], pad = self.text_im(st, str(v) if v else "--", W1, a)
            return self.table(src, x - {"l": 0, "c": W1 // 2, "r": W1}[a] - pad, y - h // 2, ims)
        self.native(st, src, big, x, y, a, minus=fld in MINUS)
        if fld in MISS:
            im, pad = self.text_im(st, "--", W1, a); X, Y = x - {"l": 0, "c": W1 // 2, "r": W1}[a], y - h // 2; b = self.cells(st, False)[2]; im = im.crop((pad, b[0], pad + W1, b[1])); q = self.patch(X, Y + b[0], *im.size).convert("RGBA"); q.alpha_composite(im); off = Image.new("RGBA", q.size)
            self.aod.pick(src, X, Y + b[0], {v: off if v else q for v in range(top + 1)})
    def run(self, x, y, a, *parts, need=None):
        ps = [dict(p) for p in parts]
        make, short = [p.pop("mk", None) for p in ps], [p.pop("short", False) for p in ps]
        for p in ps: p.pop("sep", None)
        if any(p.get("f") in ("km", "goal") for p in ps): return self.raw(x, y, a, *parts, need=need)
        adv = lambda p: self.styles[p["s"]]["0"][1]; ws = lambda p: [g[1] for g in p["words"].values()]
        def num(p, X, mode):
            f, st = p["f"], p["s"]; q = {**p, "gap": 0}
            if f in CLOCK or f in ("hh", "mm"):
                self.raw(X, y, "l", q); d, c = adv(p), self.styles[st].get(":")
                def go(a_):
                    if f in ("hh", "mm"): return self.native(st, dict(hh=0x1108, mm=0x1110)[f], 2, X, y, "l", True)
                    self.native(st, CLOCK[f][0], 2, X, y, "l", True); self.native(st, CLOCK[f][1], 2, X + 2 * d + c[1], y, "l", True)
                if f in CLOCK: self.stamp(c[0], X + 2 * d - c[2], y - c[3] // 2)
                return self.later(go)
            if f == "ss":
                self.raw(X, y, "l", q); h = round(self.look(self.styles[st]["0"][0]).getchannel("A").point(lambda v: 255 if v > 99 else 0).getbbox()[3] - self.look(self.styles[st]["0"][0]).getchannel("A").point(lambda v: 255 if v > 99 else 0).getbbox()[1]); z = max(26, round(h * 1.12)); self.extra.append((trefoil(z, self.rad), round(X + adv(p) - z / 2), y - z // 2)); return  # al posto dei secondi, che di qua non ci sono: bianco pieno, anche quando si cambia colore
            if f == "sleep":
                self.raw(X, y, "l", q)
                def go(a_):
                    ims = {}
                    for v in range(25): ims[v], pad = self.text_im(st, f"{v}h" if v else "--", 3 * adv(p) + 9)
                    self.table(0x2808, X - pad, y - self.styles[st]["0"][3] // 2, ims)
                return self.later(go)
            self.raw(X, y, mode, q); self.later(lambda a_: self.value(p, X, y, mode))
        def words(p, X, mode):
            self.raw(X, y, mode, {**p, "gap": 0})
            def go(a_):
                gs = p["words"]; m = max(ws(p)); pad = max(g[2] for g in gs.values()); h = max(g[3] for g in gs.values()); ims = {}
                for k, g in gs.items(): im = Image.new("RGBA", (m + 2 * pad, h)); im.paste(self.look(g[0]), (pad - g[2] + {"l": 0, "c": (m - g[1]) // 2 + (m // 2 - g[1] // 2 - (m - g[1]) // 2), "r": m - g[1]}[mode], 0)); ims[k] = im
                if p["f"] in self.maps: no = Image.new("RGBA", next(iter(ims.values())).size); ims = {v: ims.get(k, no) for v, k in self.maps[p["f"]][1].items()}
                self.table(WORDS.get(p["f"]) or self.maps[p["f"]][0], X - {"l": 0, "c": m // 2, "r": m}[mode] - pad, y - h // 2, ims)
            self.later(go)
        def width(p, i):
            if "file" in p: return p["file"][1]
            if "words" in p: return max(ws(p)) if a != "c" else round(sum(ws(p)) / len(ws(p)))
            f, d = p["f"], adv(p); c = lambda k: self.styles[p["s"]][k][1]
            if f in ("hh", "mm", "ss"): return 2 * d
            if f in CLOCK: return 4 * d + c(":")
            if f == "sleep": return (3 if a == "r" and len(ps) == 1 else 4) * d + c("h")  # anche una notte da dieci ore
            n = SRC[f][2] if a == "r" or (i + 2 < len(ps) and f not in ("dd",)) else SRC[f][1] if not (f == "steps" and a == "c") else 4.5
            return round(n * d) + (round(.45 * d) if f in MINUS and (i or a != "c") else 0)
        if len(ps) == 1 and ps[0].get("f") == "sleep" and a != "l":
            # sonno da solo: centrato (o a destra) in tutte e due le schermate, qualunque sia la lunghezza
            p = ps[0]; self.raw(x, y, a, {**p, "gap": 0}); st, W1 = p["s"], 5 * adv(p)
            def go(a_):
                ims = {}
                for v in range(25): ims[v], pad = self.text_im(st, f"{v}h" if v else "--", W1, a)
                self.table(0x2808, x - (W1 // 2 if a == "c" else W1) - pad, y - self.styles[st]["0"][3] // 2, ims)
            return self.later(go)
        if a == "c" and len(ps) == 2 and "s" in ps[0] and SRC.get(ps[0]["f"], (0, 0, 0, 0))[3] and "file" in ps[1] and ps[1]["file"][0] not in self.marks and ps[1]["file"][1] < 60:
            # numero e unità al centro: un disegno intero per ogni valore, così resta centrato con una, due o tre cifre
            p, u = ps[0], ps[1]["file"]; G = ps[1].get("gap", 0); f, st, d = p["f"], p["s"], adv(p); self.raw(x, y, "c", {**p, "gap": 0}, ps[1]); big = SRC[f][2] * d + G + u[1]
            def go(a_):
                ims, h = {}, max(self.styles[st]["0"][3], u[3])
                for v in range(SRC[f][3] + 1):
                    t, pad = self.text_im(st, str(v) if v or f not in MISS else "--"); n = t.width - 2 * pad; tot = n + G + u[1]; X = big // 2 - tot // 2 + 12; im = Image.new("RGBA", (big + 24, h)); im.alpha_composite(t, (X - pad, h // 2 - t.height // 2)); k = Image.new("RGBA", im.size); k.paste(self.look(u[0]), (X + n + G - u[2], h // 2 - u[3] // 2)); im.alpha_composite(k); ims[v] = im
                self.table(SRC[f][0], x - big // 2 - 12, y - h // 2, ims)
            return self.later(go)
        def fit(i, cap):
            # parole più corte con le lettere un po' distanziate, verso la larghezza della più lunga
            names, off = (WEEK, 0) if ps[i]["f"] == "wk" else (MONTHS, 1); wide = max(ws(ps[i])); old = ps[i]["words"]; new = {}
            for k, g in old.items():
                s = names[k - off]; t = air(g[1], 3 if short[i] else len(s), wide, cap)
                if t and make[i]: self.files.pop("lua/" + g[0], None); g = make[i](s, t)
                new[k] = g
            for g in new.values(): assert "lua/" + g[0] in self.files
            ps[i]["words"] = new; return wide
        date = len(ps) > 1 and a == "c" and ps[-1].get("f") == "mon" and "words" in ps[-1]
        if date and len(ps) == 2 and ps[0].get("f") == "dd":
            # numero e mese: il mese al centro del suo spazio; lo scarto dal centro resta di pochi punti
            d, g, W2 = adv(ps[0]), ps[1].get("gap", 0), fit(1, 5); m = sum(W2 - w for w in ws(ps[1])) / 12 / 4; L0 = round(x - (2 * d + g + W2) / 2 + m - .2 * d); num(ps[0], L0 + d, "c"); return words(ps[1], L0 + 2 * d + g + W2 // 2, "c")
        if date and len(ps) == 3 and ps[0].get("f") == "wk":
            # la riga va sempre da un bordo all'altro: giorno contro il bordo sinistro, mese contro il destro, numero fermo. Così è centrata con ogni data
            d, g1, g2, W1, W2 = adv(ps[1]), ps[1].get("gap", 0), ps[2].get("gap", 0), fit(0, 4), fit(2, 4); T = W1 + g1 + 2 * d + g2 + W2; L0 = x - T // 2; words(ps[0], L0, "l"); num(ps[1], L0 + W1 + g1 + d, "c"); return words(ps[2], L0 + T, "r")
        w = [width(p, i) for i, p in enumerate(ps)]; g = [p.get("gap", 0) for p in ps]; tot = sum(w) + sum(g); at = {"l": x, "c": x - tot // 2, "r": x - tot}[a]; i = 0
        while i < len(ps):
            p = ps[i]; at += g[i]; nx = ps[i + 1] if i + 1 < len(ps) else None
            if "file" in p: f = p["file"]; self.raw(at, y, "l", {**p, "gap": 0}); self.stamp(f[0], at - f[2], y - f[3] // 2)
            elif "words" in p: words(p, *((x, a) if len(ps) == 1 else (at, "l")))
            else:
                f = p["f"]; fix = f in ("hh", "mm", "ss", "sleep") or f in CLOCK
                if fix: num(p, at, "l")
                elif len(ps) == 1: num(p, x, a)
                elif f in MINUS or (i == 0 and nx): num(p, at + w[i], "r")
                elif nx and "file" in nx and nx["file"][0] not in self.marks and SRC[f][3]:
                    # l'unità segue il numero: un disegno per ogni valore, con l'unità più a destra quando le cifre crescono
                    u = nx["file"]; X, G = at, g[i + 1]; self.raw(at, y, "l", {**p, "gap": 0}, nx); st = p["s"]; big = SRC[f][2] * adv(p); dash = 2 * self.styles[st]["-"][1]
                    def go(a_, p=p, X=X, G=G, u=u, f=f, st=st, big=big, dash=dash):
                        self.value(p, X, y, "l"); ims = {}
                        for v in range(SRC[f][3] + 1): im = Image.new("RGBA", (big + G + u[1] + 2 * u[2], u[3])); im.alpha_composite(self.look(u[0]), ((len(str(v)) * adv(p) if v or f not in MISS else dash) + G, 0)); ims[v] = im
                        self.table(SRC[f][0], X - u[2], y - u[3] // 2, ims)
                    self.later(go); at += w[i] + g[i + 1] + w[i + 1]; i += 2; continue
                else: num(p, at, "l")
            at += w[i]; i += 1
    def whole(self, x, y, a, ic, st, fld, gap, unit=None):
        """icona, numero e unità come un pezzo solo, allineato intero (anche al centro) con qualunque numero di cifre: un disegno per valore"""
        i = self.sprite(ic); self.raw(x, y, a, dict(file=i), self.num(st, fld, 4, gap), *([unit] if unit else [])); src, _, big, top = SRC[fld]; u, G = (unit["file"], unit.get("gap", 0)) if unit else (None, 0)
        def go(a_):
            full = i[1] + gap + big * self.styles[st]["0"][1] + G + (u[1] if u else 0); ims = {}; h = max(self.styles[st]["0"][3], i[3], u[3] if u else 0)
            for v in range(top + 1):
                t, pad = self.text_im(st, str(v) if v or fld not in MISS else "--"); n = t.width - 2 * pad; tot = i[1] + gap + n + G + (u[1] if u else 0); X = 12 + {"l": 0, "c": full // 2 - tot // 2, "r": full - tot}[a]; im = Image.new("RGBA", (full + 24, h))
                for q, at in ((self.look(i[0]), X), (t, X + i[1] + gap - pad)) + (((self.look(u[0]), X + i[1] + gap + n + G - u[2]),) if u else ()): k = Image.new("RGBA", im.size); k.paste(q, (at, h // 2 - q.height // 2)); im.alpha_composite(k)
                ims[v] = im
            self.table(src, x - {"l": 0, "c": full // 2, "r": full}[a] - 12, y - h // 2, ims, True)
        self.later(go)
    # -- disegni che cambiano
    def ring(self, f, cx, cy, r, t, color, n=40, a0=-90, span=360):
        """nell'always-on servono 101 archi: si tengono a bordi netti, molto più leggeri, e sopra sta fermo un contorno del fondo che li rifila"""
        super().ring(f, cx, cy, r, t, color, n, a0, span); c = Image.new("RGB", (1, 1), rgb(color)); c = self.dark(c).getpixel((0, 0))[:3]
        def go(a):
            s, ims = 2 * r + 2, {}; full = Image.new("L", (s, s), 0); full.paste(arc(2 * r, r, t, a0, span), (1, 1)); wide = full.filter(ImageFilter.MaxFilter(3)).point(lambda v: 255 if v > 8 else 0)
            for v in range(101):
                im = Image.new("RGBA", (s, s))
                if v:
                    k = max(1, int(v * n / 100 + .5)); m = Image.new("L", (s, s), 0); m.paste(arc(2 * r, r, t, a0, span * k / n), (1, 1)); hard = m.filter(ImageFilter.MaxFilter(3)).point(lambda q: 255 if q > 8 else 0)
                    # la punta tonda tiene i suoi bordi morbidi
                    e = math.radians(a0 + span * k / n); x, y = r + 1 + (r - t / 2) * math.cos(e), r + 1 + (r - t / 2) * math.sin(e); z = t // 2 + 3; box = (max(0, round(x - z)), max(0, round(y - z)), min(s, round(x + z)), min(s, round(y + z)))
                    if k < n: hard.paste(few(m.crop(box)), box)
                    im = Image.new("RGBA", (s, s), c + (0,)); im.putalpha(hard); im.paste((0, 0, 0, 0), (0, 0, s, s), hard.point(lambda q: 0 if q else 255))
                ims[v] = im
            self.table(SRC[f][0], cx - r - 1, cy - r - 1, ims); q = self.patch(cx - r - 1, cy - r - 1, s, s).convert("RGBA"); track = ImageChops.subtract(wide, full); q.putalpha(few(track)); q.paste((0, 0, 0, 0), (0, 0, s, s), track.point(lambda v: 0 if v else 255)); a.still(q, cx - r - 1, cy - r - 1)
        self.later(go)
    def fill(self, f, x, y, files): e = dict(k="p", f=f, x=x, y=y, first=files[0], files=files); self.layout.append(e); self.steps_of(e)
    def steps_of(self, e):
        def go(a):
            n = len(e["files"]); off = Image.new("RGBA", self.look(e["files"][0]).size); self.table(SRC[e["f"]][0], e["x"], e["y"], {v: self.look(e["files"][max(1, int(v * n / 100 + .5)) - 1]) if v else off for v in range(101)}, e["files"][0] in self.marks)
        self.later(go)
    def pics(self, f, x, y, files):
        super().pics(f, x, y, files)
        if f in self.maps: self.later(lambda a: self.table(self.maps[f][0], x, y, {v: self.look(files[k]) for v, k in self.maps[f][1].items()}))
        if f in SRC: self.later(lambda a: self.table(SRC[f][0], x, y, {v: self.look(n) for v, n in files.items()}))
    def weather(self, x, y, size, color=None):
        z = size; one = {n: icon("wx_" + n, z, color) for n in ("sun", "cloud", "rain", "storm", "snow", "fog", "moon")}; c = icon("wx_cloud", round(z * .78), color); at = (round(z * .22), round(z * .28)); gap = Image.new("L", (z, z), 0); d = ImageDraw.Draw(gap)
        d.rectangle([round(z * .72), round(z * .46), z, z], fill=255); d.rectangle([at[0] + 3, round(z * .81), z, z], fill=255); gap.paste(255, at, c.getchannel("A").filter(ImageFilter.MaxFilter(5)))
        def cloudy(base): im = base.copy(); im.putalpha(ImageChops.multiply(im.getchannel("A"), ImageChops.invert(gap))); im.alpha_composite(c, at); return mark(im)
        fs = {n: self.add(im) for n, im in one.items()}; fs["partly"], fs["pmoon"] = self.add(cloudy(one["sun"])), self.add(cloudy(one["moon"])); self.layout.append(dict(k="i", f="wx", x=x, y=y, first=fs["sun"], files=fs))
        def go(a):
            q = self.patch(x, y, z, z).convert("RGBA"); lo, hi = q.convert("RGB").resize((1, 1), Image.BOX).getpixel((0, 0)), 0; tinted = max(lo) - min(lo) > 24; off = Image.new("RGBA", (z, z))
            def solid(im): b = q.copy(); b.alpha_composite(self.dark(im)); return b
            def light(h, s): s = s if 14 <= s <= 22 else 18; return {14: 8, 15: 8, 16: 7, 17: 7, 18: 6, 19: 6, 20: 5, 21: 5, 22: 4}[s] < h <= s
            veil = q.copy(); veil.putalpha(gap); part = veil.copy(); part.alpha_composite(self.dark(c), at); code = lambda k: WX.get(k, "cloud")
            if not tinted:
                a.stack((0x1108, range(24)), (0x31C0, range(24)), x, y, light, solid(one["sun"]), solid(one["moon"])); a.pick(0x3130, x, y, {k: off if k == 0 else part if k == 1 else solid(one[code(k)]) for k in range(59)}, icon=True); return
            # fondo colorato: il fondo sta in pezzi suoi, che Walkly può ricolorare, e l'icona nei suoi, che restano com'è
            n = len(a.items); a.stack((0x1108, range(24)), (0x31C0, range(24)), x, y, light, self.dark(one["sun"]), self.dark(one["moon"])); new = a.items[n:]; del a.items[n:]
            for b, X, Y in new:
                i = struct.unpack_from("<I", b, 8)[0]; ims = a.arrays[i - 0x03000000]; a.arrays.append([q if m.getchannel("A").getbbox() else off for m in ims]); a.items += [(b[:8] + struct.pack("<I", 0x03000000 + len(a.arrays) - 1) + b[12:], X, Y), (b, X, Y)]
            a.pick(0x3130, x, y, {k: off if k == 0 else veil if k == 1 else q for k in range(59)}); w = Image.new("RGBA", (z, z)); w.alpha_composite(self.dark(c), at); a.pick(0x3130, x, y, {k: off if k == 0 else w if k == 1 else self.dark(one[code(k)]) for k in range(59)}, icon=True)
        self.later(go)
    def hand(self, f, cx, cy, painter, color=None, coarse=False):
        super().hand(f, cx, cy, painter, color, coarse)
        if f == "secs": return
        N = 400; m = Image.new("RGBA", (N * SS, N * SS)); painter(m, N * SS // 2, SS); im = m.convert("RGBa").resize((N, N), Image.LANCZOS).convert("RGBA"); b = im.getbbox(); im = im.crop(b); px, py = N // 2 - b[0], N // 2 - b[1]
        if color is not None: im = tint(few(im.getchannel("A")), color)
        src, top, turn = dict(hours=(0x1108, 24, 7200), mins=(0x1110, 60, 3600))[f]
        def go(a): a.fixed.append(self.dark(im)); a.add(struct.pack("<HBBHHIIIHHHHI", src, 0, 0x30, 0, 1000, 0x02000002 + len(a.fixed) - 1, 0, top << 8, px, py, 0, turn, 0), cx - px, cy - py)
        self.later(go)
    # -- file
    def build(self, preview=None):
        a = self.aod = Native(); self.sheets = {}; base = self.dark(self.ground()); g = ImageDraw.Draw(base)
        for x, y, w, h, c in self.blank: g.rectangle([x, y, x + w - 1, y + h - 1], fill=tuple(round(v * self.light) for v in rgb(c)) + (255,))
        over = Image.new("RGBA", (W, H))
        if self.live: self.live(a)
        a.under = len(a.items); top = over if self.live else base
        for n, x, y in self.late: top.alpha_composite(self.look(n), (max(0, round(x)), max(0, round(y))), (max(0, -round(x)), max(0, -round(y))))
        for n, x, y in self.pins: over.alpha_composite(self.look(n), (max(0, round(x)), max(0, round(y))))
        for im, x, y in self.extra: over.alpha_composite(im, (x, y))
        self.back = base.copy(); self.live and self.back.alpha_composite(over); a.base, a.over = base, over
        for fn in self.todo: fn(a)
        return super().build(preview)
