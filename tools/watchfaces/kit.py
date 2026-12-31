"""Disegna i pezzi di una watchface e li impacchetta nel file .face del Redmi Watch 6."""
import io, math, os, struct, hashlib
from PIL import Image, ImageDraw, ImageFont, ImageChops, ImageFilter

W, H, SS = 432, 514, 4
HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = "/usr/share/fonts/opentype/inter/"
WEEK = ["DOMENICA", "LUNEDÌ", "MARTEDÌ", "MERCOLEDÌ", "GIOVEDÌ", "VENERDÌ", "SABATO"]
MONTHS = ["GENNAIO", "FEBBRAIO", "MARZO", "APRILE", "MAGGIO", "GIUGNO", "LUGLIO", "AGOSTO", "SETTEMBRE", "OTTOBRE", "NOVEMBRE", "DICEMBRE"]

def rgb(c): return (c >> 16 & 255, c >> 8 & 255, c & 255)
def font(name, size): return ImageFont.truetype(f"/usr/share/fonts/truetype/jetbrains-mono/{name}.ttf" if name.startswith("JetBrains") else f"/usr/share/fonts/truetype/liberation/{name}.ttf" if name.startswith("Liberation") else f"{FONTS}{name}.otf", size)

def few(m): return m.point(lambda v: (v + 8) // 17 * 17)  # sedici trasparenze bastano ai bordi e pesano meno

def steps(im): return Image.merge("RGBA", [few(c) for c in im.split()])

class Hex(int):
    """un colore: nel programma resta scritto 0xRRGGBB, così Walkly lo sa cambiare"""


def png(im):
    b = io.BytesIO(); im.convert("RGBA").save(b, "PNG", optimize=True); return b.getvalue()

def tint(mask, color):
    im = Image.new("RGBA", mask.size, rgb(color) + (0,)); im.putalpha(mask); return im

ICONS = Image.open(os.path.join(HERE, "icons.png")).convert("RGBA")
NAMES = open(os.path.join(HERE, "icons.txt")).read().split()
def mark(im): im.icon = True; return im  # le icone tengono il loro colore quando Walkly ricolora: vedi icone.py

def icon(name, size, color=None): return mark(paint_icon(name, size, color))
def paint_icon(name, size, color):
    i = NAMES.index(name); c = ICONS.crop((i * 256, 0, i * 256 + 256, 256))
    if color is not None: return tint(c.getchannel("A").resize((size, size), Image.LANCZOS), color)
    # senza aloni scuri: si rimpicciolisce con la trasparenza già moltiplicata
    return c.convert("RGBa").resize((size, size), Image.LANCZOS).convert("RGBA")

def lua(v):
    if isinstance(v, Hex): return "0x%06X" % v
    if isinstance(v, bool): return "true" if v else "false"
    if isinstance(v, (int, float)): return str(v)
    if isinstance(v, str): return '"%s"' % v
    if isinstance(v, (list, tuple)): return "{ " + ", ".join(map(lua, v)) + " }"
    return "{ " + ", ".join(f"[{lua(k)}] = {lua(x)}" for k, x in v.items()) + " }"

def spread(d, x, y, s, f, tr):
    """scritta con le lettere distanziate di tr"""
    if not tr: return d.text((x, y), s, font=f, fill=255, anchor="ls")
    for c in s: d.text((x, y), c, font=f, fill=255, anchor="ls"); x += f.getlength(c) + tr
def letters(s, fnt, size, width=None, tr=0):
    """scritta come maschera, con la sua larghezza, il margine e l'altezza; il centro dell'altezza è il centro delle maiuscole"""
    f = font(fnt, size * SS); cap = -f.getbbox("H", anchor="ls")[1] / SS
    half = int(cap * 0.5 + size * 0.36) + 2; pad = 3 + size // 12
    adv = f.getlength(s) / SS if not tr else sum(f.getlength(c) for c in s) / SS + tr * (len(s) - 1); w = round(width or adv)
    m = Image.new("L", ((w + 2 * pad) * SS, 2 * half * SS), 0)
    spread(ImageDraw.Draw(m), (pad + (w - adv) / 2) * SS, (half + cap / 2) * SS, s, f, tr * SS)
    return m.resize((w + 2 * pad, 2 * half), Image.LANCZOS), w, pad, 2 * half
def air(w, n, wide, cap): return max(0, min(cap, (wide - w) / max(1, n - 1)))
def digit_width(fnt, size): f = font(fnt, size * SS); return max(f.getlength(c) for c in "0123456789") / SS

class Face:
    def __init__(self, key, title, ident, editable=True):
        self.key, self.title, self.id, self.editable = key, title, ident, editable
        self.files, self.styles, self.layout = {}, {}, []
        self.marks, self.spots = {}, []  # immagini che sono icone; icone disegnate nello sfondo
        self.aod = None  # schermata always-on (Always), se c'è
        self.split = 167990213 <= int(ident) < 167990300 or int(ident) > 167990400  # dalla tredicesima in poi nessuna icona sta nello sfondo
        self.early = self.custom = ""
        self.calm = 0  # passo dei colori nella sola anteprima, per gli sfondi sfumati che pesano troppo
        self.big = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 255)); self.d = ImageDraw.Draw(self.big)

    # -- sfondo, in misure dello schermo
    def box(self, x, y, w, h, r, color, corners=None):
        """corners: raggi (alto sx, alto dx, basso dx, basso sx) se diversi"""
        m = Image.new("L", (round(w * SS), round(h * SS)), 255); 
        for i, q in enumerate(corners or (r,) * 4):
            q = round(q * SS)
            if q < 1: continue
            t = Image.new("L", (q, q), 0)
            c = [(0, 0), (-q, 0), (-q, -q), (0, -q)][i]
            ImageDraw.Draw(t).ellipse([c[0], c[1], c[0] + 2 * q - 1, c[1] + 2 * q - 1], fill=255)
            at = [(0, 0), (m.width - q, 0), (m.width - q, m.height - q), (0, m.height - q)][i]
            m.paste(ImageChops.darker(t, m.crop(at + (at[0] + q, at[1] + q))), at)
        self.big.paste(rgb(color) + (255,), (round(x * SS), round(y * SS)), m)
    def text(self, s, x, y, fnt, size, color, a="l"):
        """y = centro delle maiuscole"""
        f = font(fnt, size * SS); cap = -f.getbbox("H", anchor="ls")[1]
        self.d.text((x * SS, y * SS + cap / 2), s, font=f, fill=rgb(color) + (255,), anchor={"l": "ls", "c": "ms", "r": "rs"}[a])
        return f.getlength(s) / SS
    def icon(self, name, x, y, size, color=None):
        if self.split: return self.run(x, y, "l", dict(file=self.sprite(icon(name, size, color))))
        self.spots.append([x, round(y - size / 2), size, size + 1]); self.big.alpha_composite(icon(name, size * SS, color), (round((x) * SS), round((y - size / 2) * SS)))
    def ground(self): return self.big.convert("RGB").resize((W, H), Image.LANCZOS)

    # -- pezzi
    def add(self, im, name=None):
        data = im if isinstance(im, bytes) else png(im)
        name = name or "a" + hashlib.sha1(data).hexdigest()[:8] + ".png"
        self.files["lua/" + name] = data
        if getattr(im, "icon", False): self.marks[name] = im
        return name
    def word(self, s, fnt, size, color, width=None, tr=0):
        m, w, pad, h = letters(s, fnt, size, width, tr); return (self.add(tint(m, color)), w, pad, h)
    def style(self, name, fnt, size, color, chars="0123456789-.,h", tight=1.0):
        f = font(fnt, size * SS); wide = max(f.getlength(c) for c in "0123456789") / SS * tight
        self.styles[name] = {c: self.word(c, fnt, size, color, wide if c.isdigit() else None) for c in chars}
        return name
    def neon(self, s, fnt, size, color, width=None, tr=0):
        """scritta al neon: tubo chiaro con l'alone del suo colore"""
        f = font(fnt, size * SS); cap = -f.getbbox("H", anchor="ls")[1] / SS; pad = 10 + size // 7; half = int(cap / 2 + size * .3) + pad
        adv = f.getlength(s) / SS if not tr else sum(f.getlength(c) for c in s) / SS + tr * (len(s) - 1); w = round(width or adv); z = (w + 2 * pad, 2 * half); m = Image.new("L", (z[0] * SS, z[1] * SS), 0)
        spread(ImageDraw.Draw(m), (pad + (w - adv) / 2) * SS, (half + cap / 2) * SS, s, f, tr * SS); m = m.resize(z, Image.LANCZOS)
        return (self.add(glow(m, color, size)), w, pad, z[1])
    def neons(self, name, fnt, size, color, chars="0123456789-.,h:"):
        f = font(fnt, size * SS); wide = max(f.getlength(c) for c in "0123456789") / SS
        self.styles[name] = {c: self.neon(c, fnt, size, color, wide if c.isdigit() else None) for c in chars}
    def sprite(self, im): return (self.add(im), im.width, 0, im.height)
    def run(self, x, y, a, *parts, need=None):
        out, n = [], 0; first = None
        for p in parts:
            p = dict(p); n += p.pop("n", 1); out.append(p)
            first = first or (p.get("file") or (self.styles[p["s"]]["0"] if "s" in p else list(p["words"].values())[0]))[0]
        self.layout.append(dict(k="r", x=x, y=y, a=a, n=n, first=first, parts=out, **({"need": need} if need else {})))
    def num(self, s, f, n=3, gap=0, sep=False): return dict(s=s, f=f, n=n, gap=gap, sep=sep)
    def unit(self, s, fnt, size, color, gap=3): return dict(file=self.word(s, fnt, size, color), gap=gap)
    def weekday(self, fnt, size, color, gap=0, short=False): return dict(f="wk", gap=gap, short=short, mk=lambda s, tr: self.word(s[:3] if short else s, fnt, size, color, tr=tr), words={i: self.word(d[:3] if short else d, fnt, size, color) for i, d in enumerate(WEEK)})
    def month(self, fnt, size, color, gap=0, short=False): return dict(f="mon", gap=gap, short=short, mk=lambda s, tr: self.word(s[:3] if short else s, fnt, size, color, tr=tr), words={i + 1: self.word(d[:3] if short else d, fnt, size, color) for i, d in enumerate(MONTHS)})
    def bar(self, f, x, y, w, h, color, r=None): self.layout.append(dict(k="b", f=f, x=x, y=y, w=w, h=h, color=Hex(color), **({} if r is None else {"r": r})))
    def pillar(self, f, x, y, w, h, color): self.layout.append(dict(k="v", f=f, x=x, y=y, w=w, h=h, color=Hex(color)))
    def pics(self, f, x, y, files): self.layout.append(dict(k="i", f=f, x=x, y=y, first=list(files.values())[0], files=files))
    def flag(self, f, x, y, im): n = self.add(im); self.layout.append(dict(k="s", f=f, x=x, y=y, first=n))
    def weather(self, x, y, size, color=None):
        fs = {n: self.add(icon("wx_" + n, size, color)) for n in ("sun", "partly", "cloud", "rain", "storm", "snow", "fog", "moon", "pmoon")}
        self.layout.append(dict(k="i", f="wx", x=x, y=y, first=fs["sun"], files=fs))
    def ring(self, f, cx, cy, r, t, color, n=40, a0=-90, span=360):
        """arco che si riempie: r = raggio esterno, t = spessore"""
        files, s = [], 2 * r
        for i in range(1, n + 1):
            m = arc(s, r, t, a0, span * i / n); files.append(self.add(tint(m, color)))
        self.layout.append(dict(k="p", f=f, x=cx - r, y=cy - r, first=files[0], files=files))
    def track(self, cx, cy, r, t, color, a0=-90, span=360):
        m = arc(2 * r * SS, r * SS, t * SS, a0, span, 1)
        self.big.paste(rgb(color) + (255,), (round((cx - r) * SS), round((cy - r) * SS)), m)
    def hand(self, f, cx, cy, painter, color=None, coarse=False):
        """60 disegni già girati; painter(d, s) disegna la lancetta verso l'alto intorno a (0, 0) con scala s"""
        N = 400; m = Image.new("RGBA", (N * SS, N * SS)); painter(m, N * SS // 2, SS); files = []
        for i in range(60):
            r = m.rotate(-6 * i, Image.BICUBIC).convert("RGBa").resize((N, N), Image.LANCZOS).convert("RGBA"); b = r.getbbox(); r = r.crop(b)
            if color is not None: r = tint(few(r.getchannel("A")), color)  # tinta unica: file molto più piccoli
            if coarse: r = steps(r)
            files.append((self.add(r), cx - N // 2 + b[0], cy - N // 2 + b[1]))
        self.layout.append(dict(k="h", f=f, first=files[0][0], files=files))

    # -- file
    def build(self, preview=None):
        self.files["lua/bg.png"] = self.files.get("lua/bg.png") or png(self.ground())
        code = open(os.path.join(HERE, "engine.lua"), encoding="utf-8").read()
        place = "local S, OX, OY, SW, SH = 1, 0, 0, 432, 514" if self.editable else "local OX, OY, SW, SH = 0, 0, 432, 514"
        data = "local STYLES = " + lua(self.styles) + "\nlocal LAYOUT = {\n" + "".join("    " + lua(e) + ",\n" for e in self.layout) + "}"
        for k, v in {"TITLE": self.title, "PLACE": place, "DATA": data, "EARLY": self.early or 'img("bg.png", 0, 0)', "CUSTOM": self.custom}.items():
            code = code.replace(f"@{k}@", v)
        if self.calm and preview: preview = preview.convert("RGB").point(lambda v: min(255, (v + self.calm // 2) // self.calm * self.calm))
        files = dict(self.files); files["lua/main.lua"] = code.encode()
        return pack(self.title, self.id, dict(sorted(files.items())), preview or Image.new("RGB", (W, H)), self.aod)

class Always:
    """Schermata always-on con i soli pezzi nativi del formato: lì l'orologio non fa girare il Lua.
    Ogni pezzo legge da sé il suo dato; i codici sono in dataman_dataSrc_list.txt."""
    def __init__(self): self.big = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 255)); self.d = ImageDraw.Draw(self.big); self.arrays, self.items, self.cells = [], [], {}; self.top = Image.new("RGBA", self.big.size); self.late, self.pins = [], []; self.marks = {0x02000001}  # disegno delle sole icone fisse; numeri delle immagini che tengono il loro colore
    box, text = Face.box, Face.text
    def icon(self, name, x, y, size, color): self.pins.append((icon(name, size, color), x, y - size // 2))
    def digits(self, fnt, size, color, minus=False):
        """le dieci cifre tutte larghe uguali, più il segno meno (o uno zero, come fanno le altre watchface)"""
        k = (fnt, size, color, minus)
        if k not in self.cells:
            wide = digit_width(fnt, size); ims = []
            for c in "0123456789" + ("-" if minus else "0"):
                # stessi disegni della schermata normale, ritagliati alla casella; il meno sta attaccato alla cifra che segue
                m, w, pad, h = letters(c, fnt, size, None if c == "-" else wide); W1 = round(wide); cut = max(0, h // 2 - size * 2 // 5 - 3); box = Image.new("L", (W1, h - 2 * cut), 0)
                box.paste(m.crop((pad, cut, pad + w, h - cut)), (W1 - w, 0)); ims.append(tint(few(box), color))
            self.arrays.append(ims); self.cells[k] = (len(self.arrays) - 1, *ims[0].size)
        return self.cells[k]
    def num(self, src, n, x, y, a, fnt, size, color, zeros=False, minus=False):
        """y = centro; x = bordo sinistro, centro o bordo destro secondo a; zeros: anche gli zeri davanti"""
        i, w, h = self.digits(fnt, size, color, minus)
        self.items.append((struct.pack("<HBBIII4x", src, n, 0x10 | {"l": 1, "c": 2, "r": 0}[a] | (4 if zeros else 0), 0, 0x03000000 + i, 0), x, y - h // 2))
        return w
    def pick(self, src, x, y, ims, icon=False):
        """un disegno per ogni valore; tutti grandi uguali"""
        self.arrays.append(list(ims.values())); icon and self.marks.add(0x03000000 + len(self.arrays) - 1); self.items.append((struct.pack("<HBBIII", src, 0, 0x20, 0, 0x03000000 + len(self.arrays) - 1, 0x200) + struct.pack(f"<{len(ims)}I", *ims), x, y))
    def words(self, src, x, y, a, fnt, size, color, table, tr={}):
        """una parola per valore, allineata a sinistra o a destra in x"""
        gs = {k: letters(t, fnt, size, None, tr.get(k, 0)) for k, t in table.items()}; _, _, pad, h = next(iter(gs.values())); w = max(g[1] for g in gs.values()); ims = {}
        for k, (m, v, _, _) in gs.items(): b = Image.new("L", (w + 2 * pad, h), 0); b.paste(m, (0 if a == "l" else w - v, 0)); ims[k] = tint(few(b), color)
        self.pick(src, (x if a == "l" else x - w) - pad, y - h // 2, ims)
    def stack(self, a, b, x, y, test, yes, no):
        """disegno che dipende da due dati insieme: ogni pezzo nativo ne legge uno solo, quindi si sovrappongono strati.
        Lo strato più in alto decide i casi in cui basta il suo dato, quelli sotto i restanti; funziona se test(a, b) è a gradini.
        a e b: (codice, valori)"""
        A, B = set(a[1]), set(b[1]); layers = []; off = Image.new("RGBA", yes.size)
        while A and B:
            one = {i: test(i, min(B)) for i in A if len({test(i, j) for j in B}) == 1}; layers.append((a, one)); A -= set(one)
            if not A: break
            two = {j: test(min(A), j) for j in B if len({test(i, j) for i in A}) == 1}; layers.append((b, two)); B -= set(two); assert one or two, "non a gradini"
        for (src, vals), done in reversed([l for l in layers if l[1]]): self.pick(src, x, y, {v: (yes if done[v] else no) if v in done else off for v in vals}, icon=True)
    def word(self, x, y, s, fnt, size, color):
        """scritta fissa con il bordo sinistro in x, nello stesso punto in cui la mette Face.run"""
        m, w, pad, h = letters(s, fnt, size); self.late.append((tint(m, color), x - pad, y - h // 2)); return w
    def badges(self):
        im = self.top.resize((W, H), Image.LANCZOS)
        for g, x, y in self.pins: im.alpha_composite(g, (x, y))
        return im
    def ground(self):
        im = self.big.resize((W, H), Image.LANCZOS)
        for g, x, y in self.late: im.alpha_composite(g, (x, y))
        return im
    def blocks(self):
        """(elementi, immagini, liste, pezzi) come righe pronte: (numero, dati)"""
        def raw(im, kind, extra): c = rle(im); return struct.pack("<BBHHHI", 0, kind, extra, *im.size, len(c)) + c
        lists = []
        for ims in self.arrays:
            cs = [rle(im) for im in ims]; lists.append(struct.pack("<BBHHHI", 0, len(ims), 4, *ims[0].size, sum(map(len, cs))) + b"".join(struct.pack("<I", len(c)) for c in cs) + b"".join(cs))
        els = [(0x02000000, 0, 0), (0x02000001, 0, 0)] + [(0x07000000 + i, x, y) for i, (_, x, y) in enumerate(self.items)]
        return ([(i, struct.pack("<IhhII", t, x, y, 0, 0)) for i, (t, x, y) in enumerate(els)], [(0x02000000 + i, raw(b, 4, 0)) for i, b in enumerate((self.ground(), self.badges()))],
                [(0x03000000 + i, b) for i, b in enumerate(lists)], [(0x07000000 + i, b) for i, (b, _, _) in enumerate(self.items)])

def glow(m, color, size):
    """m: disegno in scala di grigi con il margine per l'alone"""
    a = max(3, size / 11); far = m.filter(ImageFilter.GaussianBlur(a)).point(lambda v: min(255, int(v * 1.0))); near = m.filter(ImageFilter.GaussianBlur(a / 3)).point(lambda v: min(255, int(v * .9)))
    im = Image.new("RGBA", m.size, rgb(color) + (0,)); im.alpha_composite(tint(far, color)); im.alpha_composite(tint(near, color))
    im.alpha_composite(tint(m, sum(round(c + (255 - c) * .72) << s for c, s in zip(rgb(color), (16, 8, 0))))); return im

def arc(s, r, t, a0, span, q=SS):
    import math
    m = Image.new("L", (s * q, s * q), 0); d = ImageDraw.Draw(m); R, T = r * q, t * q
    if span >= 360: d.ellipse([0, 0, 2 * R - 1, 2 * R - 1], fill=255); d.ellipse([T, T, 2 * R - 1 - T, 2 * R - 1 - T], fill=0)
    else:
        d.pieslice([0, 0, 2 * R - 1, 2 * R - 1], a0, a0 + span, fill=255); d.ellipse([T, T, 2 * R - 1 - T, 2 * R - 1 - T], fill=0)
        for a in (a0, a0 + span):
            x, y = R + (R - T / 2) * math.cos(math.radians(a)), R + (R - T / 2) * math.sin(math.radians(a))
            d.ellipse([x - T / 2, y - T / 2, x + T / 2, y + T / 2], fill=255)
    return m.resize((s, s), Image.LANCZOS) if q > 1 else m

def rle(im):
    raw = im.convert("RGBA").tobytes("raw", "BGRA"); px = [raw[i:i + 4] for i in range(0, len(raw), 4)]
    out, i, n = bytearray(b"\xe0\x21\xa5\x5a" + struct.pack("<I", len(raw) << 4 | 4)), 0, len(px)
    while i < n:
        k = 1
        while i + k < n and k < 127 and px[i + k] == px[i]: k += 1
        if k > 1: out += bytes([k]) + px[i]; i += k; continue
        while i + k < n and k < 127 and (i + k + 1 >= n or px[i + k] != px[i + k + 1]): k += 1
        out += bytes([0x80 | k]) + b"".join(px[i:i + k]); i += k
    return bytes(out)

class Twin:
    """Disegna insieme la schermata normale e l'always-on: stessi punti e stesse misure, nell'always-on cambia solo la luce"""
    def __init__(self, f, light=.72): self.f, self.a, self.light, self.names = f, Always(), light, {}; f.aod = self.a
    def dim(self, c): return sum(round(v * self.light) << s for v, s in zip(rgb(c), (16, 8, 0)))
    def box(self, x, y, w, h, r, c, corners=None): self.f.box(x, y, w, h, r, c, corners); self.a.box(x, y, w, h, r, self.dim(c), corners)
    def text(self, s, x, y, fnt, size, c, a="l"): self.a.text(s, x, y, fnt, size, self.dim(c), a); return self.f.text(s, x, y, fnt, size, c, a)
    def icon(self, name, x, y, size, c): self.f.icon(name, x, y, size, c); self.a.icon(name, x, y, size, self.dim(c))
    def style(self, fnt, size, c):
        k = (fnt, size, c)
        if k not in self.names: self.names[k] = f"s{len(self.names)}"; self.f.style(self.names[k], fnt, size, c, "0123456789-.,h:")
        return self.names[k]
    def num(self, fld, src, n, x, y, a, fnt, size, c, unit=None, zeros=False, minus=False):
        """unit = (testo, carattere, misura, colore, distacco), solo con a = "r": x è il bordo destro di tutto"""
        st = self.style(fnt, size, c); self.f.run(x, y, a, self.f.num(st, fld, n), *([self.f.unit(*unit)] if unit else []))
        if unit: assert a == "r"; x -= letters(*unit[:3])[1]; self.a.word(x, y, *unit[:3], self.dim(unit[3])); x -= unit[4]
        self.a.num(src, n, x, y, a, fnt, size, self.dim(c), zeros=zeros, minus=minus)
    def absent(self, src, top, x, y, fnt, size, c, back):
        """due trattini al posto dello zero quando il dato non è misurato, come nella schermata normale"""
        w = 3 * round(digit_width(fnt, size)); m, v, pad, h = letters("-", fnt, size); cut = max(0, h // 2 - size * 2 // 5 - 3); no = Image.new("RGBA", (w, h - 2 * cut), rgb(back) + (255,))
        for k in range(2): g = tint(m, self.dim(c)).crop((pad, cut, pad + v, h - cut)); no.alpha_composite(g, (k * v, 0))
        off = Image.new("RGBA", no.size); self.a.pick(src, x, y - no.height // 2, {k: off if k else no for k in range(top + 1)})
    def words(self, fld, src, x, y, a, fnt, size, c, table, wide=0, cap=4):
        """wide: larghezza a cui avvicinare ogni parola, distanziando le lettere fino a cap"""
        tr = {k: air(letters(t, fnt, size)[1], len(t), wide, cap) for k, t in table.items()}
        self.f.run(x, y, a, dict(f=fld, words={k: self.f.word(t, fnt, size, c, tr=tr[k]) for k, t in table.items()})); self.a.words(src, x, y, a, fnt, size, self.dim(c), table, tr)
    def bar(self, fld, src, x, y, w, h, c, icon=False):
        # disegni anche nella schermata normale: i rettangoli del programma sull'orologio escono circa 2 punti più in alto e a sinistra
        ims, fs = {}, []
        for v in range(101):
            m = Image.new("L", (w * SS, h * SS), 0); v and ImageDraw.Draw(m).rounded_rectangle([0, 0, max(h, int(w * v / 100 + .5)) * SS - 1, h * SS - 1], h * SS / 2, fill=255); m = few(m.resize((w, h), Image.LANCZOS)); ims[v] = tint(m, self.dim(c)); im = tint(m, c); v and fs.append(self.f.add(mark(im) if icon else im))
        self.f.layout.append(dict(k="p", f=fld, x=x, y=y, first=fs[0], files=fs))
        self.a.pick(src, x, y, ims, icon)
    def flag(self, fld, src, name, x, y, size, c, keys=(1,)):
        self.f.flag(fld, x, y, icon(name, size, c)); off = Image.new("RGBA", (size, size)); self.a.pick(src, x, y, {0: off, **{k: icon(name, size, self.dim(c)) for k in keys}}, icon=True)

def pack(title, ident, files, preview, aod=None):
    """preview: immagine 432x514, oppure i byte del blocco già pronti"""
    if aod: return pack_two(title, ident, files, preview, aod)
    names = list(files); end = 0x110 + 16 * len(names); table, body = b"", bytearray()
    first = end + 16  # dopo la tabella c'è una riga in più, che indica il programma da avviare
    for i, n in enumerate(names):
        while (first + len(body)) % 4: body.append(0)
        table += struct.pack("<IIII", 0x05000000 + i, 0, first + len(body), 20 + len(n) + len(files[n]))
        body += struct.pack("<I16x", len(n) << 24 | len(files[n])) + n.encode() + files[n]
    while (first + len(body)) % 4: body.append(0)
    at = first + len(body); h = bytearray(0x110)
    def put(o, *v): struct.pack_into("<%dI" % len(v), h, o, *v)
    put(0, 0x1234A55A); put(0x10, 0x800); put(0x1C, 1); put(0x20, at); put(0xAC, at, 1, 0x100)
    for o in (0xBC, 0xC4, 0xCC, 0xD4, 0xDC): put(o, 0x110)
    put(0xD8, len(names))
    for o in (0xE4, 0xEC, 0xF4, 0xFC, 0x108): put(o, end)
    put(0x10C, 0x10)
    h[0x28:0x28 + len(ident)] = ident.encode(); t = title.encode(); h[0x68:0x68 + len(t)] = t
    if not isinstance(preview, bytes):
        c = rle(preview); preview = struct.pack("<BBHHHI", 0, 4, 0, W, H, len(c)) + c
    start = struct.pack("<I12x", 0x05000000 + names.index("lua/main.lua"))
    out = bytes(h) + table + start + bytes(body) + preview
    return out + b"\0" * (-len(out) % 4)

def pack_two(title, ident, files, preview, aod):
    """Come pack, con una seconda schermata per l'always-on. Struttura uguale alle watchface con il Lua di giorno e l'always-on nativo:
    0x1C = 2 schermate, 0x1E = 4 (c'è l'always-on), due intestazioni da 88 byte a 0xA8 e 0x100, tutte le tabelle, poi i dati, poi l'anteprima"""
    names = sorted(files)
    entry = lambda n: struct.pack("<I16x", len(n) << 24 | len(files[n])) + n.encode() + files[n]
    els, pics, lists, items = aod.blocks()
    one = {0: [(0, struct.pack("<I12x", 0x05000000 + names.index("lua/main.lua")))], 5: [(0x05000000 + i, entry(n)) for i, n in enumerate(names)]}
    two = {0: els, 2: pics, 3: lists, 7: items}
    at = 0xA8 + 2 * 88; data = at + 16 * sum(len(r) for f in (one, two) for r in f.values()); heads, tables, body = b"", b"", bytearray()
    for f in (one, two):
        dirs = b""
        for s in range(10):
            rows = f.get(s, []); dirs += struct.pack("<II", len(rows), at); at += 16 * len(rows)
            for i, b in rows:
                tables += struct.pack("<IIII", i, 0, data + len(body), len(b)); body += b + b"\0" * (-len(b) % 4)
        heads += struct.pack("<I", 0) + (b"PREV" if f is one else b"\xff" * 4) + dirs
    end = data + len(body); h = bytearray(0xA8); struct.pack_into("<I", h, 0, 0x1234A55A); struct.pack_into("<I", h, 0x10, 0x800); h[0x1C] = 2; h[0x1E] = 4; struct.pack_into("<I", h, 0x20, end)
    h[0x28:0x28 + len(ident)] = ident.encode(); t = title.encode(); h[0x68:0x68 + len(t)] = t
    if not isinstance(preview, bytes): c = rle(preview); preview = struct.pack("<BBHHHI", 0, 4, 0, W, H, len(c)) + c
    out = bytes(h) + heads.replace(b"PREV", struct.pack("<I", end)) + tables + bytes(body) + preview
    return out + b"\0" * (-len(out) % 4)
