"""Elenco delle icone di ogni watchface, da lasciare del loro colore. python3 icone.py <viewer> <cartella di prova> <icone.json>
images = file in lua/ che sono icone; background = rettangoli [x, y, w, h] di bg.png; preview = rettangoli dell'anteprima; lua = righe di main.lua da non toccare"""
import io, json, os, subprocess, sys
from PIL import Image, ImageChops
import faces
from kit import Face, png, lua
viewer, tmp, out, *only = sys.argv[1:]; os.makedirs(tmp, exist_ok=True); res, keys = {}, []
for make in faces.ALL:  # con delle chiavi in fondo rifà solo quelle e tiene le altre voci
    if only and make.__name__ not in only: continue
    f = make(); keys.append(f.key)
    res[f.id] = dict(name=f.title, images=sorted(f.marks), background=f.spots, preview=[], lua=[lua(e) for e in f.layout if e.get("f") in getattr(f, "keep", ()) and "color" in e])
    if hasattr(f, "todo"): f.build()  # le Duo preparano l'always-on solo qui
    if f.aod: res[f.id]["always"] = sorted(f.aod.marks)  # numeri di riga delle icone dell'always-on, coppie 2 e 3
    # si rifà la watchface con le sole icone, tutte viola, e si guarda dove finiscono
    f.files["lua/bg.png"] = f.files.get("lua/bg.png") or png(f.ground())
    for n in list(f.files):
        im = f.marks.get(n[4:]); size = Image.open(io.BytesIO(f.files[n])).size; new = Image.new("RGBA", size, (0, 0, 0, 0))
        if im is not None: b = im.convert("RGBA").getchannel("A").point(lambda v: 255 if v > 40 else 0).getbbox(); b and new.paste((255, 0, 255, 255), b)
        f.files[n] = png(new)
    f.aod = None; open(f"{tmp}/{f.key}_redmiwatch6.face", "wb").write(Face.build(f))
here = os.path.dirname(os.path.abspath(__file__)); third = -(-len(keys) // 3)
for p in [subprocess.Popen(["node", here + "/sim.js", viewer, tmp, "base", *keys[i:i + third]], stdout=subprocess.DEVNULL) for i in range(0, len(keys), third)]: assert p.wait() == 0
for r, k in zip(res.values(), keys):
    im = Image.open(f"{tmp}/{k}.png").convert("RGB"); W, H = im.size; px = im.load()
    left = {(x, y) for y in range(H) for x in range(W) if px[x, y][0] > 200 and px[x, y][1] < 60 and px[x, y][2] > 200}
    boxes = list(r["background"])
    while left:
        todo = [left.pop()]; xs, ys = [], []
        while todo:
            x, y = todo.pop(); xs.append(x); ys.append(y)
            for q in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                if q in left: left.remove(q); todo.append(q)
        if len(xs) > 9: boxes.append([min(xs), min(ys), max(xs) - min(xs) + 1, max(ys) - min(ys) + 1])
    r["preview"] = sorted(boxes, key=lambda b: (b[1], b[0]))
if os.path.exists(out): res = {**json.load(open(out)), **res}
json.dump(res, open(out, "w"), ensure_ascii=False, indent=1)
print({r["name"]: (len(r["images"]), len(r["background"]), len(r["preview"])) for r in res.values() if r["name"]})
