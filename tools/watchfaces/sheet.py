"""Anteprima di tutte le watchface. python3 sheet.py <cartella> <file.png> chiave ..."""
import sys
from PIL import Image, ImageDraw, ImageFont
d, out, *ks = sys.argv[1:]; f = ImageFont.truetype("/usr/share/fonts/opentype/inter/InterDisplay-SemiBold.otf", 30)
m = Image.new("L", (1728, 2056), 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, 1727, 2055], 320, fill=255); m = m.resize((432, 514))
o = Image.new("RGB", (3 * 482 + 50, 2 * 624 + 30), (38, 40, 46)); g = ImageDraw.Draw(o)
for i, k in enumerate(ks):
    x, y = 50 + i % 3 * 482, 40 + i // 3 * 624
    g.rounded_rectangle([x - 10, y - 10, x + 441, y + 523], 90, fill=(12, 13, 15), outline=(90, 94, 102), width=2)
    o.paste(Image.open(f"{d}/{k}.png").convert("RGB"), (x, y), m); g.text((x + 216, y + 556), k.capitalize(), font=f, fill=(255, 255, 255), anchor="mm")
o.save(out)
