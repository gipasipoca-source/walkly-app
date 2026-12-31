"""Crea app/src/main/assets/faces.tsv, l'elenco della galleria di watchface.

Uso: python3 tools/faces.py <copia di github.com/hassan-xsf/watchfaces> <watchfaces_redmiwatch6.zip della versione v1.0.0>

Ogni riga: nome della cartella, titolo, categoria, inizio dei dati nello zip, lunghezza compressa, lunghezza vera, SHA-256, codice sull'orologio.
Walkly chiede a GitHub solo il pezzo di zip della watchface scelta, e lo scarta se l'impronta è diversa.
"""
import hashlib, json, os, struct, sys, zipfile

SKIP = {
    "flappy-bird",  # disegni di altri, solo per uso personale
    "expenses",     # solo in rupie
}
GROUPS = {"Scenic": "scenic", "Retro": "retro", "Modern": "modern", "Analog": "modern", "Fitness": "fitness", "Gaming": "gaming", "Apps & Games": "modern"}

repo, archive = sys.argv[1:]
rows = []
with zipfile.ZipFile(archive) as z, open(archive, "rb") as raw:
    for i in z.infolist():
        key = i.filename.removesuffix("_redmiwatch6.face")
        if key in SKIP:
            continue
        info = json.load(open(os.path.join(repo, "faces", key, "face.json"), encoding="utf-8"))
        assert info["author"] == "Hassan Shakil", key
        assert i.compress_type == zipfile.ZIP_DEFLATED, key
        raw.seek(i.header_offset + 26)
        name, extra = struct.unpack("<HH", raw.read(4))
        start = i.header_offset + 30 + name + extra
        rows.append((GROUPS[info["category"]], info["order"], (key, info["name"], GROUPS[info["category"]], start, i.compress_size, i.file_size, hashlib.sha256(z.read(i)).hexdigest(), z.read(i)[0x28:0x40].split(b"\0")[0].decode())))
rows.sort()
out = os.path.join(os.path.dirname(__file__), "../app/src/main/assets/faces.tsv")
with open(out, "w", encoding="utf-8", newline="\n") as f:
    for _, _, r in rows:
        f.write("\t".join(map(str, r)) + "\n")
print(len(rows), "watchface")
