"""Rilegge l'always-on da un .face e lo disegna con dati di prova. python3 sempre.py <file.face> <immagine.png> [base|max|empty]"""
import struct, sys
from PIL import Image
SC = {"base": dict(h=10, m=9, dw=4, dd=31, mo=12, bat=76, st=6420, pc=80, km=4, hr=72, kc=312, o2=98, p=32, sh=6, sm=52, ex=42, sd=7, t=11, hi=16, lo=5, hu=55, wx=1, r=(7, 41, 16, 48), ch=0, dn=0),
      "max": dict(h=23, m=58, dw=3, dd=30, mo=9, bat=100, st=28888, pc=100, km=20, hr=188, kc=2888, o2=100, p=100, sh=10, sm=54, ex=142, sd=12, t=-10, hi=-5, lo=-16, hu=100, wx=8, r=(7, 41, 16, 48), ch=1, dn=1),
      "dusk": dict(h=16, m=35, dw=3, dd=4, mo=2, bat=40, st=9000, pc=100, km=6, hr=61, kc=200, o2=97, p=32, sh=7, sm=5, ex=42, sd=7, t=7, hi=16, lo=5, hu=55, wx=14, r=(7, 41, 16, 48), ch=0, dn=0, lu=17),
      "empty": dict(h=1, m=1, dw=0, dd=3, mo=5, bat=5, st=0, pc=0, km=0, hr=0, kc=0, o2=0, p=0, sh=0, sm=0, ex=0, sd=0, t=0, hi=0, lo=0, hu=0, wx=0, r=(0, 0, 0, 0), ch=0, dn=0)}
import json
SC["gen"], SC["lun"] = dict(SC["base"], dw=5, dd=1, mo=1), dict(SC["base"], dw=1, dd=4, mo=5)  # date miste e corte
d = open(sys.argv[1], "rb").read(); v = {**SC[(sys.argv + ["base"])[3]], **json.loads((sys.argv[4:] or ["{}"])[0])}  # quarto argomento: valori da cambiare, in JSON
VAL = {0x1108: v["h"], 0x1110: v["m"], 0x1220: v["dw"], 0x1218: v["dd"], 0x1210: v["mo"], 0x4108: v["bat"], 0x2108: v["st"], 0x2110: v["pc"], 0x2118: v["km"], 0x2208: v["hr"], 0x2308: v["kc"], 0x2508: v["o2"], 0x2608: v["p"], 0x2808: v["sh"], 0x2800: v["sm"],
       0x2908: v["ex"], 0x2408: v["sd"], 0x3120: v["t"], 0x3218: v["hi"], 0x3220: v["lo"], 0x3128: v["hu"], 0x3130: v["wx"], 0x31B0: v["r"][0], 0x31B8: v["r"][1], 0x31C0: v["r"][2], 0x31C8: v["r"][3], 0x2310: min(100, v["kc"] // 4), 0x2410: v["pc"], 0x1238: v.get("lu", 23), 0x4110: v["ch"], 0x4118: v["dn"], 0x4120: 1}
u = lambda o: struct.unpack_from("<I", d, o)[0]
assert d[0x1C] == 2 and d[0x1E] == 4 and u(0x104) == 0xFFFFFFFF and u(0x20) == u(0xAC)
def rows(face, s): n, o = u(0xA8 + 88 * face + 8 + 8 * s), u(0xA8 + 88 * face + 12 + 8 * s); return {u(o + 16 * i): d[u(o + 16 * i + 8):u(o + 16 * i + 8) + u(o + 16 * i + 12)] for i in range(n)}
def unrle(b, w, h):
    assert b[:4] == b"\xe0\x21\xa5\x5a" and struct.unpack_from("<I", b, 4)[0] == w * h * 4 << 4 | 4; o, i = bytearray(), 8
    while i < len(b):
        n = b[i]; i += 1
        if n & 128: n &= 127; o += b[i:i + 4 * n]; i += 4 * n
        else: o += b[i:i + 4] * n; i += 4
    assert len(o) == w * h * 4; return Image.frombytes("RGBA", (w, h), bytes(o), "raw", "BGRA")
def single(b): _, _, _, w, h, n = struct.unpack_from("<BBHHHI", b); assert len(b) == 12 + n; return unrle(b[12:], w, h)
def many(b):
    _, c, _, w, h, n = struct.unpack_from("<BBHHHI", b); sz = struct.unpack_from(f"<{c}I", b, 12); at = 12 + 4 * c; out = []
    assert sum(sz) == n and len(b) == at + n
    for z in sz: out.append(unrle(b[at:at + z], w, h)); at += z
    return out
pics, lists, items = rows(1, 2), {k: many(b) for k, b in rows(1, 3).items()}, rows(1, 7); out = Image.new("RGBA", (432, 514), (0, 0, 0, 255)); lit = 0
for e in rows(1, 0).values():
    t, x, y = struct.unpack_from("<Ihh", e)
    if t >> 24 == 2: out.alpha_composite(single(pics[t]), (x, y)); continue
    if d[0:0] + items[t][3:4] == b"\x30":  # lancetta: immagine verso l'alto, girata intorno al suo perno
        src, _, _, _, _, im, _, top, px, py, _, turn, _ = struct.unpack("<HBBHHIIIHHHHI", items[t]); im = single(pics[im]); top >>= 8; a = VAL[src] + (v["m"] / 60 if src == 0x1108 else 0); big = Image.new("RGBA", out.size); big.paste(im, (x, y)); out.alpha_composite(big.rotate(-a / top * turn / 10, Image.BICUBIC, center=(x + px, y + py))); continue
    b = items[t]; src, n, fl = struct.unpack_from("<HBB", b); ims = lists[u32] if (u32 := struct.unpack_from("<I", b, 8)[0]) in lists else None; val = VAL[src]
    if fl == 0x20: keys = struct.unpack(f"<{(len(b) - 16) // 4}I", b[16:]); assert len(keys) == len(ims); out.alpha_composite(ims[max(i for i, k in enumerate(keys) if k <= val)], (x, y)); continue
    s = str(abs(val)).zfill(n) if fl & 4 else str(abs(val)); s = s[-n:]; s = "-" + s if val < 0 else s; w = ims[0].width; x -= {0: w * len(s), 1: 0, 2: w * len(s) // 2}[fl & 3]
    for i, c in enumerate(s): out.alpha_composite(ims[10 if c == "-" else int(c)], (x + i * w, y))
out.convert("RGB").save(sys.argv[2]); g = out.convert("L").histogram(); print("luce media", round(sum(i * n for i, n in enumerate(g)) / sum(g) / 2.55, 1), "%")
