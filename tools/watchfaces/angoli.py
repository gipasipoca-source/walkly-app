# angoli veri dello schermo misurati su tre foto vere: raggio fino a 116. Conta i punti chiari tagliati e fa vedere il taglio
from PIL import Image, ImageDraw, ImageChops
import sys, numpy as np
R=116
def mask(i): m=Image.new("L",(1728,2056),0); ImageDraw.Draw(m).rounded_rectangle([i*4,i*4,1727-i*4,2055-i*4],(R-i)*4,fill=255); return m.resize((432,514))
a,b=mask(0),mask(3); D,ks=sys.argv[2],sys.argv[3:]  # uso: angoli.py uscita.png cartella-immagini chiavi
o=Image.new('RGB',(5*440,522*((len(ks)+4)//5)),(120,0,60))
for n,k in enumerate(ks):
    r=[]
    for p in ("","x_max_"):
        im=Image.open(f"{D}/{p}{k}.png").convert("RGB"); g=np.array(im).max(2)
        for m in (a,b):
            q=(np.array(m)<128)&(g>60); r.append([int(q[y:y+257,x:x+216].sum()) for y in (0,257) for x in (0,216)])
    print(k,r); im=Image.open(f"{D}/x_max_{k}.png").convert("RGB"); o.paste(im,(n%5*440,n//5*522)); red=Image.new('RGB',im.size,(120,0,60)); o.paste(Image.blend(im,red,.6),(n%5*440,n//5*522),ImageChops.invert(a))
o.save(sys.argv[1])
