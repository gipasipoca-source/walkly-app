"""Crea app/src/main/assets/places.bin, l'elenco con cui Walkly dà un nome alla posizione senza usare Internet.

Dati: GeoNames (https://www.geonames.org), licenza CC BY 4.0, dal pacchetto Python geonamescache 3.0.2.
Uso: python3 tools/places.py cities500.json app/src/main/assets/places.bin

Ogni luogo: latitudine e longitudine in millesimi di grado (3 byte ciascuna, con segno), abitanti
(1 byte: 8 * log2), lunghezza del nome (1 byte), nome in UTF-8.
"""
import json
import math
import re
import sys

# GeoNames dà in inglese il nome di alcune città italiane.
ITALIAN = {
    "Rome": "Roma", "Milan": "Milano", "Naples": "Napoli", "Turin": "Torino", "Genoa": "Genova", "Florence": "Firenze",
    "Venice": "Venezia", "Padua": "Padova", "Mantua": "Mantova", "Syracuse": "Siracusa", "Leghorn": "Livorno",
}
# Parti di una città con un numero al posto del nome.
PART = re.compile(r"^(Circoi?scrizione|Municipio|Arrondissement|Zona) ", re.I)

source, target = sys.argv[1:]
with open(source, encoding="utf-8") as f:
    places = list(json.load(f).values())
places.sort(key=lambda p: p["geonameid"])
count = 0
with open(target, "wb") as out:
    for p in places:
        name = ITALIAN.get(p["name"], p["name"]) if p["countrycode"] == "IT" else p["name"]
        data = name.encode()
        if PART.match(name) or len(data) > 255:
            continue
        for value in (p["latitude"], p["longitude"]):
            out.write(round(value * 1000).to_bytes(3, "big", signed=True))
        out.write(bytes([round(8 * math.log2(max(p["population"], 1))), len(data)]) + data)
        count += 1
print(count, "luoghi")
