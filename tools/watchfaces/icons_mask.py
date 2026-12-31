"""Quali parti di ogni watchface sono icone: quando si cambia colore tengono il loro.

python3 icons_mask.py <cartella> [chiave ...], con dentro i file .face già fatti (<chiave>.face).
Scrive <chiave>.txt (le immagini che sono icone) e <chiave>.bg.png (dove stanno le icone nello sfondo), più in <cartella>/solo
una copia di ogni watchface con le sole icone, bianche: sim.js la disegna e il risultato dice dove sono nell'anteprima.
"""
import io, os, re, struct, sys
import kit, faces
from PIL import Image

plain, runs = kit.Face.icon, lambda f: getattr(f, "split", False)
def baked(self, name, x, y, size, color=None):
    if runs(self): return plain(self, name, x, y, size, color)
    im = kit.icon(name, size * kit.SS, color); at = (round(x * kit.SS), round((y - size / 2) * kit.SS))
    self.big.alpha_composite(im, at)
    if not hasattr(self, "stain"): self.stain = Image.new("L", self.big.size, 0)
    self.stain.paste(255, at, im.getchannel("A"))
kit.Face.icon = baked

def two(d):
    """i file lua/* della schermata normale, quando c'è anche l'always-on"""
    u = lambda a: struct.unpack("<I", d[a:a + 4])[0]; o = {}
    for r in range(u(0xD8 + 4), u(0xD8 + 4) + 16 * u(0xD8), 16):
        at = u(r + 8); n = u(at) >> 24; o[d[at + 20:at + 20 + n].decode()] = d[at + 20 + n:at + 20 + n + (u(at) & 0xFFFFFF)]
    return o

def files(d):
    if d[0x1C] == 2: return two(d)
    u = lambda a: struct.unpack("<I", d[a:a + 4])[0]; o = {}
    for r in range(0x110, u(0x108), 16):
        at = u(r + 8); n = u(at) >> 24; o[d[at + 20:at + 20 + n].decode()] = d[at + 20 + n:at + 20 + n + (u(at) & 0xFFFFFF)]
    return o

out, want = sys.argv[1], sys.argv[2:]
os.makedirs(out + "/solo", exist_ok=True)
for make in faces.ALL:
    if want and make.__name__ not in want: continue
    f = make(); d = open(f"{out}/{f.key}.face", "rb").read(); old = files(d)
    names = sorted(n for n in f.marks if "lua/" + n in old)
    spots = getattr(f, "stain", Image.new("L", f.big.size, 0)).resize((kit.W, kit.H), Image.LANCZOS)
    open(f"{out}/{f.key}.txt", "w").write("\n".join(names)); spots.save(f"{out}/{f.key}.bg.png", optimize=True)
    solo = {}
    for n, b in old.items():
        if n.endswith(".png"):
            im = Image.open(io.BytesIO(b)).convert("RGBA")
            if n == "lua/bg.png": im = Image.merge("RGBA", (spots,) * 3 + (Image.new("L", im.size, 255),)) if im.size == spots.size else Image.new("RGBA", im.size, (0, 0, 0, 255))
            else: im = kit.tint(im.getchannel("A"), 0xFFFFFF) if n[4:] in names else Image.new("RGBA", im.size)
            b = kit.png(im)
        elif n == "lua/main.lua":
            t = b.decode()
            # La carica nel disegno della batteria fa parte dell'icona; le altre barre no.
            def ink(l):
                c = "0xFFFFFF" if '["k"] = "b", ["f"] = "bat"' in l else "0x000000"
                return re.sub(r'(\["color"\] = )\d+\b(?!x)', lambda m: m[1] + c, re.sub(r'\b0x[0-9A-Fa-f]{6}\b', c, l))
            t = "\n".join(map(ink, t.split("\n")))
            b = t.encode()
        solo[n] = b
    open(f"{out}/solo/{f.key}_redmiwatch6.face", "wb").write(kit.pack(f.title, f.id, solo, Image.new("RGB", (kit.W, kit.H))))
    print(f.key, len(names), "icone di", len(f.marks), "·", "sfondo" if spots.getbbox() else "sfondo senza icone")
