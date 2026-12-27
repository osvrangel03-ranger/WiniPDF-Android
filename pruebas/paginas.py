# paginas de comic y PDF sinteticos, sin material de nadie
import sys
from PIL import Image,ImageDraw,ImageFont
d=sys.argv[1]; F=ImageFont.truetype("arial.ttf",300); f=ImageFont.truetype("arial.ttf",60); L=[]
for i in range(1,25):
    im=Image.new("RGB",(1400,2100),(250,245,232)); g=ImageDraw.Draw(im)
    for k in range(6):
        x,y=60+(k%2)*650,60+(k//2)*670; g.rectangle((x,y,x+620,y+640),fill=((i*37+k*50)%200+40,(i*71+k*30)%200+40,(k*90+i*13)%200+40),outline="black",width=8)
        g.text((x+20,y+20),f"pag {i} cuadro {k+1}",font=f,fill="black")
    g.text((700,1050),str(i),font=F,fill="white",stroke_width=14,stroke_fill="black",anchor="mm")
    im.save(f"{d}/pag/pagina {i}.jpg",quality=88); L.append(im)
L[0].save(f"{d}/prueba.pdf",save_all=True,append_images=L[1:],resolution=170)
