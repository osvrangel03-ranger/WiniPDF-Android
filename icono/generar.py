"""Icono de WiniPDF para Android: el mismo de la version de escritorio (documento dentro de un cubo de ambar).

Mismo dibujo y colores que diseno/icono-capsula/generar.py de WiniPDF para Windows.
Uso: python generar.py -> icono-512.png, vista-previa.png y los recursos de ../app/src/main/res
Requiere Pillow. Android recorta el icono a su gusto: por eso el ambar llena todo el fondo y el
canto biselado del cubo solo va en icono-512.png, donde el recorte es nuestro.
"""
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

AQUI = Path(__file__).resolve().parent
RES = AQUI.parent / "app" / "src" / "main" / "res" / "drawable-xxxhdpi"
K = 4                       # pixeles por unidad
M = 64                      # margen que Android no muestra: 384 unidades = 108 dp, 256 = los 72 visibles
L = 256 + 2 * M
N = L * K
CAFE = (70, 45, 5)
VENTANA = (M * K, M * K, (M + 256) * K, (M + 256) * K)


def e(*v):
    return [round((q + M) * K) for q in v]


def vacia():
    return Image.new("L", (N, N), 0)


def vertical():
    """0 arriba y 255 abajo de la parte visible; fuera de ella se mantiene el extremo."""
    g = vacia()
    g.paste(255, (0, VENTANA[3], N, N))
    g.paste(Image.linear_gradient("L").resize((N, 256 * K)), (0, M * K))
    return g


def redondo(caja, r):
    m = vacia()
    ImageDraw.Draw(m).rounded_rectangle(e(*caja), r * K, fill=255)
    return m


def poligono(*v):
    m = vacia()
    ImageDraw.Draw(m).polygon(e(*v), fill=255)
    return m


def capa(base, color, mask, op=1.0):
    c = Image.new("RGBA", (N, N), color + (0,))
    c.putalpha(mask.point(lambda v: round(v * op)))
    return Image.alpha_composite(base, c)


def sombra(m, baja, radio):
    return ImageChops.offset(m, 0, baja * K).filter(ImageFilter.GaussianBlur(radio * K))


V = vertical()
DOC = ImageChops.subtract(redondo((68, 38, 188, 218), 14), poligono(146, 36, 190, 36, 190, 80))
DOBLEZ = poligono(146, 38, 188, 80, 146, 80)
RENGLONES = ImageChops.lighter(redondo((86, 98, 168, 105), 3), redondo((86, 116, 168, 123), 3))
ETIQUETA = redondo((40, 140, 216, 200), 13)


def letras():
    t = vacia()
    f = ImageFont.truetype("C:/Windows/Fonts/seguibl.ttf", 50 * K)
    ImageDraw.Draw(t).text(e(128, 170), "WINI", font=f, fill=255, anchor="mm")
    b = t.getbbox()
    return ImageChops.offset(t, 0, e(170)[0] - (b[1] + b[3]) // 2)


TEXTO = letras()


def fondo():
    d = Image.blend(V, V.rotate(90), 0.4)
    return Image.composite(Image.new("RGB", (N, N), (219, 130, 6)), Image.new("RGB", (N, N), (252, 196, 60)), d).convert("RGBA")


def documento(im):
    im = capa(im, (110, 55, 0), sombra(DOC, 7, 8), 0.6)
    im = capa(im, (255, 246, 222), DOC)
    im = capa(im, (228, 178, 92), DOBLEZ)
    im = capa(im, (205, 150, 62), RENGLONES, 0.75)
    im = capa(im, (247, 170, 30), DOC, 0.17)
    im = capa(im, (90, 45, 0), sombra(ETIQUETA, 4, 5), 0.55)
    im = capa(im, CAFE, ETIQUETA)
    return capa(im, (255, 206, 84), TEXTO)


def reflejo(im, borde=None):
    b = poligono(-64, -64, 180, -64, 30, 320, -64, 320)   # la diagonal de escritorio, prolongada
    b = ImageChops.multiply(b, ImageChops.invert(V))
    return capa(im, (255, 255, 255), ImageChops.multiply(b, borde) if borde else b, 0.26)


def escritorio():
    """El icono completo, con el canto del cubo, como en Windows."""
    baldosa, frente = redondo((0, 0, 256, 256), 56), redondo((13, 13, 243, 243), 45)
    canto = ImageChops.subtract(baldosa, frente)
    im = capa(fondo(), (255, 232, 160), ImageChops.multiply(canto, ImageChops.invert(V)), 0.75)
    im = capa(im, (140, 72, 0), ImageChops.multiply(canto, V), 0.55)
    im = reflejo(documento(im), frente)
    im.putalpha(baldosa)
    return im.crop(VENTANA)


def mono():
    """Silueta para los iconos con tema: Android solo usa la transparencia."""
    aire = 6
    m = ImageChops.subtract(DOC, poligono(146 - aire, 36, 190, 36, 190, 80 + aire, 146 - aire, 80 + aire))
    m = ImageChops.lighter(m, DOBLEZ)
    m = ImageChops.subtract(m, RENGLONES)
    m = ImageChops.subtract(m, redondo((40 - aire, 140 - aire, 216 + aire, 200 + aire), 13 + aire))
    m = ImageChops.subtract(ImageChops.lighter(m, ETIQUETA), TEXTO)
    im = Image.new("RGBA", (N, N), (255, 255, 255, 0))
    im.putalpha(m)
    return im


if __name__ == "__main__":
    capas = {"fondo": fondo().convert("RGB"), "frente": reflejo(documento(Image.new("RGBA", (N, N), (0, 0, 0, 0)))), "mono": mono()}
    for nombre, c in capas.items():
        c.resize((432, 432), Image.LANCZOS).save(RES / f"icono_{nombre}.png", optimize=True)
    pc = escritorio()
    pc.resize((512, 512), Image.LANCZOS).save(AQUI / "icono-512.png", optimize=True)

    # Vista previa desde los recursos ya guardados: escritorio, circulo, Samsung y con tema
    a, f, t = (Image.open(RES / f"icono_{n}.png").convert("RGBA") for n in ("fondo", "frente", "mono"))
    junto = Image.alpha_composite(a, f)
    tema = Image.alpha_composite(Image.new("RGBA", a.size, (207, 228, 215, 255)),
                                 Image.composite(Image.new("RGBA", a.size, (32, 77, 56, 255)), Image.new("RGBA", a.size, (0, 0, 0, 0)), t.getchannel("A")))
    v = Image.new("RGB", (1260, 430), (222, 225, 230))
    for i, (im, radio) in enumerate(((pc, 0), (junto, .5), (junto, .3), (tema, .3))):
        if radio:
            im = im.crop((72, 72, 360, 360))
            r = Image.new("L", (1152, 1152), 0)
            ImageDraw.Draw(r).rounded_rectangle((0, 0, 1151, 1151), 1152 * radio, fill=255)
            im.putalpha(r.resize(im.size, Image.LANCZOS))
        for lado, y in ((288, 20), (72, 335)):
            q = im.resize((lado, lado), Image.LANCZOS)
            v.paste(q, (20 + i * 310 + (288 - lado) // 2, y), q)
    v.save(AQUI / "vista-previa.png", optimize=True)
