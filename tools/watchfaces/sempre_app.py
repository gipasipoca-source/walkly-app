"""Per l'app, dai .face: l'anteprima dell'always-on (<nome>.always.webp) e dove ci sono le icone (<nome>.always.png, bianco = icona).
python3 sempre_app.py <cartella delle watchface dell'app>   (i codici delle icone si leggono dalle righe # di <nome>.txt)"""
import glob, os, struct, subprocess, sys, tempfile
import numpy as np
from PIL import Image
HERE = os.path.dirname(os.path.abspath(__file__))
def draw(path, tmp): out = os.path.join(tmp, "o.png"); subprocess.run([sys.executable, os.path.join(HERE, "sempre.py"), path, out], check=True, stdout=subprocess.DEVNULL); return Image.open(out).convert("RGB")
def flat(data, icons, value):
    """le icone tutte di un colore, con la loro trasparenza"""
    d = bytearray(data); u = lambda o: struct.unpack_from("<I", d, o)[0]
    for kind in (2, 3):
        n, o = u(0xA8 + 88 + 8 + 8 * kind), u(0xA8 + 88 + 12 + 8 * kind)
        for r in range(o, o + 16 * n, 16):
            if u(r) not in icons: continue
            at = u(r + 8); many = d[at + 2] == 4; c = d[at + 1] if many else 1
            sizes = [u(at + 12 + 4 * i) for i in range(c)] if many else [u(at + 8)]; at += 12 + (4 * c if many else 0)
            for z in sizes:
                i, end = at + 8, at + z
                while i < end:
                    q = d[i]; i += 1
                    for _ in range(q & 127 if q & 128 else 1): d[i:i + 3] = bytes([value] * 3); i += 4
                at = end
    return bytes(d)
for f in sorted(glob.glob(os.path.join(sys.argv[1], "*.face"))):
    with tempfile.TemporaryDirectory() as tmp:
        base = f[:-5]; icons = {int(l[1:]) for l in open(base + ".txt") if l.startswith("#")}; data = open(f, "rb").read(); shots = []
        draw(f, tmp).save(base + ".always.webp", lossless=True, quality=100, method=6)
        for v in (0, 255): p = os.path.join(tmp, "x.face"); open(p, "wb").write(flat(data, icons, v)); shots.append(np.asarray(draw(p, tmp)).astype(int)[..., 0])
        m = np.clip(shots[1] - shots[0], 0, 255).astype("uint8"); Image.fromarray(m).save(base + ".always.png", optimize=True); print(os.path.basename(base), len(icons), int((m > 0).sum()))
