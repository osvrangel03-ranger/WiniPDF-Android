"""Icono de WiniPDF para Android: el documento con su etiqueta, en ambar y hundido en un cuadrado blanco.

Mismo tratamiento que la corchea de SimplyMusic (variante "hundido").
Uso: python generar.py -> icono-512.png, vista-previa.png y los recursos de ../app/src/main/res
Requiere Pillow y numpy. De 32 px para abajo la etiqueta dice solo W.
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

AQUI = Path(__file__).resolve().parent
RES = AQUI.parent / "app" / "src" / "main" / "res"
N, K = 1024, 2
S = N * K
Y, X = np.mgrid[0:S, 0:S] / S
ARRIBA, ABAJO = np.array([236, 150, 12]) / 255, np.array([255, 190, 50]) / 255


def difuminar(m, r):
    return np.asarray(Image.fromarray((m * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(r * K)), float) / 255


def simbolo(z, chico):
    """Silueta en 0..1. Coordenadas en 256, como el icono de Windows; z es la escala alrededor del centro."""
    m = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(m)
    e = lambda *v: [(128 + (q - 128) * z) * S / 256 for q in v]
    r = lambda q: q * z * S / 256
    x0, y0, x1, y1, p = (54, 20, 202, 236, 62) if chico else (66, 34, 190, 222, 44)
    aire = 9 if chico else 5.5                       # separacion blanca entre piezas
    d.rounded_rectangle(e(x0, y0, x1, y1), r(13), fill=255)
    d.polygon(e(x1 - p, y0 - 3, x1 + 3, y0 - 3, x1 + 3, y0 + p), fill=0)
    # doblez: triangulo propio, separado del papel por un corte en L
    d.polygon(e(x1 - p - aire, y0 - 3, x1 + 3, y0 - 3, x1 + 3, y0 + p + aire, x1 - p - aire, y0 + p + aire), fill=0)
    d.polygon(e(x1 - p, y0 + 3, x1 - 3, y0 + p, x1 - p, y0 + p), fill=255)
    c = (26, 104, 230, 212) if chico else (36, 136, 220, 202)
    d.rounded_rectangle(e(c[0] - aire, c[1] - aire, c[2] + aire, c[3] + aire), r(14 + aire), fill=0)
    d.rounded_rectangle(e(*c), r(14), fill=255)
    m = m.filter(ImageFilter.GaussianBlur(3 * K)).point(lambda q: 255 if q > 127 else 0)   # esquinas suaves
    t = Image.new("L", (S, S), 0)
    f = ImageFont.truetype("C:/Windows/Fonts/seguibl.ttf", r(122 if chico else 55))
    ImageDraw.Draw(t).text((S / 2, S / 2), "W" if chico else "WINI", font=f, fill=255, anchor="mm")
    b = t.getbbox()
    t = ImageChops.offset(t, S // 2 - (b[0] + b[2]) // 2, int(e((c[1] + c[3]) / 2)[0]) - (b[1] + b[3]) // 2)
    return np.asarray(ImageChops.subtract(m, t), float) / 255


def mover(n, dx, dy, r):
    return np.roll(difuminar(n, r), (dy * K, dx * K), (0, 1))


def fondo():
    return np.repeat((1 - .13 * (X * .35 + Y * .65))[..., None], 3, 2)


def tinta(n, chico):
    c = ARRIBA + (ABAJO - ARRIBA) * Y[..., None]
    if chico:
        return c
    dentro = np.clip(1 - mover(n, 5, 8, 7), 0, 1)    # sombra que cae dentro del hueco
    return c * (1 - np.array([.42, .62, .8]) * dentro[..., None])


def icono(tam):
    chico = tam <= 32
    n = simbolo(.98 if chico else .96, chico)
    q = Image.new("L", (S, S), 0)
    g = (16 if chico else 40) * K
    ImageDraw.Draw(q).rounded_rectangle((g, g, S - g, S - g), radius=224 * K, fill=255)
    q = np.asarray(q, float) / 255
    f = fondo() - (np.clip(q - difuminar(q, 9), 0, 1) * (.15 + .55 * Y))[..., None] * .5
    if chico:
        f -= (np.clip(q - difuminar(q, 14), 0, 1) * .35)[..., None]
    else:
        f += (np.clip(mover(n, 4, 6, 3) - n, 0, 1) * .4)[..., None]   # filo iluminado abajo
    f = f * (1 - n[..., None]) + tinta(n, chico) * n[..., None]
    return imagen(np.dstack([f, q]), tam)


def imagen(a, tam):
    return Image.fromarray((np.clip(a, 0, 1) * 255).astype("uint8"), "RGBA").resize((tam, tam), Image.LANCZOS)


def capas():
    """Adaptable de 108 dp: solo se ven los 72 del centro y el simbolo cabe en el circulo seguro de 66."""
    n = simbolo(.60, False)
    filo = np.clip(mover(n, 3, 4, 2) - n, 0, 1) * .95
    alfa = n + filo * (1 - n)
    color = np.where(n[..., None] > .5, tinta(n, False), 1.0)
    frente = imagen(np.dstack([color, alfa]), 432)
    mono = imagen(np.dstack([np.ones((S, S, 3)), n]), 432)
    atras = imagen(np.dstack([fondo(), np.ones((S, S))]), 432)
    return atras, frente, mono


if __name__ == "__main__":
    tams = (380, 128, 96, 64, 48, 32, 24)
    im = {t: icono(t) for t in tams}
    icono(512).save(AQUI / "icono-512.png")
    atras, frente, mono = capas()
    for nombre, capa in (("fondo", atras), ("frente", frente), ("mono", mono)):
        d = RES / "drawable-xxxhdpi"; d.mkdir(parents=True, exist_ok=True)
        capa.save(d / f"icono_{nombre}.png")

    v = Image.new("RGB", (1180, 860), (32, 32, 34))
    ImageDraw.Draw(v).rectangle((0, 430, 1180, 860), fill=(238, 238, 238))
    junto = Image.alpha_composite(atras, frente).crop((72, 72, 360, 360)).resize((190, 190), Image.LANCZOS)
    for fila in (0, 430):
        v.paste(im[380], (20, fila + 25), im[380])
        x = 430
        for t in tams[1:]:
            v.paste(im[t], (x, fila + 40), im[t]); x += t + 22
        for i, radio in enumerate((95, 62)):          # recortes del adaptable: circulo y Samsung
            m = Image.new("L", (760, 760), 0)
            ImageDraw.Draw(m).rounded_rectangle((0, 0, 759, 759), radio * 4, fill=255)
            v.paste(junto, (430 + i * 215, fila + 205), m.resize((190, 190), Image.LANCZOS))
    v.save(AQUI / "vista-previa.png")
