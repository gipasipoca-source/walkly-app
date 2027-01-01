"""Controlla le watchface dell'app prima di compilare: nessuna anteprima vuota e nessun pezzo mancante. Esce con errore se qualcosa non va.
python3 controlla.py <cartella delle watchface dell'app>"""
import glob, os, struct, sys
def lit(d):
    """quanta parte dell'anteprima non è nera, e quanti colori ha"""
    at = struct.unpack_from("<I", d, 0x20)[0]; w, h, n = struct.unpack_from("<HHI", d, at + 4); i, end, seen, total, on = at + 20, at + 12 + n, set(), 0, 0
    assert (w, h) == (432, 514) and end <= len(d)
    while i < end:
        q = d[i]; i += 1; many = q & 127 if q & 128 else 1
        for _ in range(many):
            p = d[i:i + 3]; i += 4; run = 1 if q & 128 else q; total += run; seen.add(p)
            if max(p) > 40: on += run
    assert total == w * h; return on / total, len(seen)
bad = []; all = sorted(glob.glob(os.path.join(sys.argv[1], "*.face")))
for f in all:
    name = os.path.basename(f)[:-5]
    try: part, colors = lit(open(f, "rb").read())
    except (AssertionError, IndexError, struct.error): bad.append(f"{name}: anteprima illeggibile"); continue
    if part < .03 or colors < 16: bad.append(f"{name}: anteprima vuota ({part:.1%} acceso, {colors} colori)")
    bad += [f"{name}: manca {name}{e}" for e in (".txt", ".always.webp", ".always.png") if not os.path.isfile(f[:-5] + e)]
    print(f"{name}: {part:.1%} acceso, {colors} colori")
if not all: bad.append("nessuna watchface")
for b in bad: print("::error::" + b)
sys.exit(bool(bad))
