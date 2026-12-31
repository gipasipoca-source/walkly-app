"""Disegna i pezzi di una watchface e li impacchetta nel file .face del Redmi Watch 6."""
import io, os, struct, hashlib
from PIL import Image, ImageDraw, ImageFont, ImageChops, ImageFilter

W, H, SS = 432, 514, 4
HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = "/usr/share/fonts/opentype/inter/"
WEEK = ["DOMENICA", "LUNEDÌ", "MARTEDÌ", "MERCOLEDÌ", "GIOVEDÌ", "VENERDÌ", "SABATO"]
MONTHS = ["GENNAIO", "FEBBRAIO", "MARZO", "APRILE", "MAGGIO", "GIUGNO", "LUGLIO", "AGOSTO", "SETTEMBRE", "OTTOBRE", "NOVEMBRE", "DICEMBRE"]

def rgb(c): return (c >> 16 & 255, c >> 8 & 255, c & 255)
def font(name, size): return ImageFont.truetype(f"/usr/share/fonts/truetype/jetbrains-mono/{name}.ttf" if name.startswith("JetBrains") else f"/usr/share/fonts/truetype/liberation/{name}.ttf" if name.startswith("Liberation") else f"{FONTS}{name}.otf", size)

def few(m): return m.point(lambda v: (v + 8) // 17 * 17)  # sedici trasparenze bastano ai bordi e pesano meno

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

class Face:
    def __init__(self, key, title, ident, editable=True):
        self.key, self.title, self.id, self.editable = key, title, ident, editable
        self.files, self.styles, self.layout = {}, {}, []
        self.marks, self.spots = {}, []  # immagini che sono icone; icone disegnate nello sfondo
        self.split = 167990213 <= int(ident) < 167990300  # dalla tredicesima in poi nessuna icona sta nello sfondo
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
    def word(self, s, fnt, size, color, width=None):
        f = font(fnt, size * SS); cap = -f.getbbox("H", anchor="ls")[1] / SS
        half = int(cap * 0.5 + size * 0.36) + 2; pad = 3 + size // 12
        adv = f.getlength(s) / SS; w = round(width or adv)
        m = Image.new("L", ((w + 2 * pad) * SS, 2 * half * SS), 0)
        ImageDraw.Draw(m).text(((pad + (w - adv) / 2) * SS, (half + cap / 2) * SS), s, font=f, fill=255, anchor="ls")
        return (self.add(tint(m.resize((w + 2 * pad, 2 * half), Image.LANCZOS), color)), w, pad, 2 * half)
    def style(self, name, fnt, size, color, chars="0123456789-.,h", tight=1.0):
        f = font(fnt, size * SS); wide = max(f.getlength(c) for c in "0123456789") / SS * tight
        self.styles[name] = {c: self.word(c, fnt, size, color, wide if c.isdigit() else None) for c in chars}
        return name
    def neon(self, s, fnt, size, color, width=None):
        """scritta al neon: tubo chiaro con l'alone del suo colore"""
        f = font(fnt, size * SS); cap = -f.getbbox("H", anchor="ls")[1] / SS; pad = 10 + size // 7; half = int(cap / 2 + size * .3) + pad
        adv = f.getlength(s) / SS; w = round(width or adv); z = (w + 2 * pad, 2 * half); m = Image.new("L", (z[0] * SS, z[1] * SS), 0)
        ImageDraw.Draw(m).text(((pad + (w - adv) / 2) * SS, (half + cap / 2) * SS), s, font=f, fill=255, anchor="ls"); m = m.resize(z, Image.LANCZOS)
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
    def weekday(self, fnt, size, color, gap=0, short=False): return dict(f="wk", gap=gap, words={i: self.word(d[:3] if short else d, fnt, size, color) for i, d in enumerate(WEEK)})
    def month(self, fnt, size, color, gap=0, short=False): return dict(f="mon", gap=gap, words={i + 1: self.word(d[:3] if short else d, fnt, size, color) for i, d in enumerate(MONTHS)})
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
    def hand(self, f, cx, cy, painter, color=None):
        """60 disegni già girati; painter(d, s) disegna la lancetta verso l'alto intorno a (0, 0) con scala s"""
        N = 400; m = Image.new("RGBA", (N * SS, N * SS)); painter(m, N * SS // 2, SS); files = []
        for i in range(60):
            r = m.rotate(-6 * i, Image.BICUBIC).convert("RGBa").resize((N, N), Image.LANCZOS).convert("RGBA"); b = r.getbbox(); r = r.crop(b)
            if color is not None: r = tint(few(r.getchannel("A")), color)  # tinta unica: file molto più piccoli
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
        return pack(self.title, self.id, dict(sorted(files.items())), preview or Image.new("RGB", (W, H)))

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

def pack(title, ident, files, preview):
    """preview: immagine 432x514, oppure i byte del blocco già pronti"""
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
