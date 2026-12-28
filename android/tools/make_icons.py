#!/usr/bin/env python3
"""Genera l'icona dell'app TeraD5100 (mipmap Android) in android/res/mipmap-*/ic_launcher.png."""
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(os.path.dirname(HERE), 'res')

SIZES = {
    'mipmap-mdpi': 48,
    'mipmap-hdpi': 72,
    'mipmap-xhdpi': 96,
    'mipmap-xxhdpi': 144,
    'mipmap-xxxhdpi': 192,
}

ORANGE = (242, 106, 46, 255)
ORANGE_LIGHT = (255, 156, 92, 255)
BG_TOP = (18, 27, 48, 255)
BG_BOTTOM = (8, 13, 26, 255)
WHITE = (240, 244, 252, 255)


def render(size=1024):
    s = size
    img = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    # sfondo con gradiente verticale dentro un quadrato arrotondato
    grad = Image.new('RGBA', (s, s), BG_TOP)
    gd = ImageDraw.Draw(grad)
    for y in range(s):
        t = y / float(s - 1)
        c = tuple(int(BG_TOP[i] * (1 - t) + BG_BOTTOM[i] * t) for i in range(3)) + (255,)
        gd.line([(0, y), (s, y)], fill=c)
    mask = Image.new('L', (s, s), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.22), fill=255)
    img.paste(grad, (0, 0), mask)

    d = ImageDraw.Draw(img)
    cx = cy = s // 2
    # alone arancione tenue
    for i, a in enumerate((26, 40, 60)):
        r = int(s * (0.47 - i * 0.035))
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(242, 106, 46, a))
    # anello "grilletto"
    r_out = int(s * 0.40)
    r_in = int(s * 0.335)
    d.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=ORANGE)
    d.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=(11, 18, 32, 255))
    # leggero riflesso superiore
    d.arc([cx - r_in + 8, cy - r_in + 8, cx + r_in - 8, cy + r_in - 8], 200, 320, fill=ORANGE_LIGHT, width=max(3, s // 150))

    # codice a barre bianco al centro
    bars = [0.040, 0.018, 0.030, 0.016, 0.044, 0.020, 0.028, 0.036, 0.018, 0.030]
    total = sum(bars) + 0.014 * (len(bars) - 1)
    x = cx - int(total * s) / 2.0
    top = cy - int(s * 0.125)
    bottom = cy + int(s * 0.035)
    for i, w in enumerate(bars):
        bw = int(w * s)
        d.rectangle([x, top, x + bw, bottom], fill=WHITE if i not in (4,) else ORANGE_LIGHT)
        x += bw + int(0.014 * s)
    # linea di scansione arancione
    ly = cy + int(s * 0.085)
    d.rounded_rectangle([cx - int(s * 0.20), ly - int(s * 0.012), cx + int(s * 0.20), ly + int(s * 0.012)], radius=int(s * 0.012), fill=ORANGE)
    # "2D" stilizzato: tre quadratini in basso
    q = int(s * 0.032)
    gap = int(s * 0.018)
    qx = cx - (3 * q + 2 * gap) // 2
    qy = cy + int(s * 0.135)
    for i in range(3):
        d.rounded_rectangle([qx + i * (q + gap), qy, qx + i * (q + gap) + q, qy + q], radius=int(q * 0.25),
                            fill=ORANGE if i == 1 else (255, 255, 255, 230))
    return img


def main():
    master = render(1024)
    for folder, size in SIZES.items():
        out_dir = os.path.join(RES, folder)
        os.makedirs(out_dir, exist_ok=True)
        master.resize((size, size), Image.LANCZOS).save(os.path.join(out_dir, 'ic_launcher.png'))
    # copia master per documentazione / EXE
    master.save(os.path.join(os.path.dirname(HERE), 'res', 'icon-1024.png'))
    print('Icone generate in', RES)


if __name__ == '__main__':
    main()
