"""Erzeugt pocketdesk.ico (16-256 px) im Stil des App-Icons: Verlauf Nachtblau -> #387AFF, weisser Monitor, Handy davor.
Aufruf: python -I make_icon.py"""
import os

from PIL import Image, ImageDraw

S = 512  # Arbeitsgroesse, Koordinaten im 72er-Raster des App-Icons (Ausschnitt 18..90) * k
k = S / 72.0


def p(v):
    return (v - 18) * k


def gradient():
    img = Image.new("RGBA", (S, S))
    a, b, c = (0x0E, 0x15, 0x30), (0x1B, 0x3A, 0x8A), (0x38, 0x7A, 0xFF)
    px = img.load()
    for y in range(S):
        for x in range(S):
            t = (x + y) / (2 * S)
            if t < 0.55:
                u = t / 0.55
                col = tuple(int(a[i] + (b[i] - a[i]) * u) for i in range(3))
            else:
                u = (t - 0.55) / 0.45
                col = tuple(int(b[i] + (c[i] - b[i]) * u) for i in range(3))
            px[x, y] = col + (255,)
    return img


img = gradient()
d = ImageDraw.Draw(img)
w = int(4 * k)
# Monitor (Rahmen), Taskleiste, Fuss
d.rounded_rectangle([p(29), p(35), p(79), p(67)], radius=int(4 * k), outline="white", width=w)
d.rectangle([p(35), p(58), p(59), p(61)], fill=(255, 255, 255, 180))
d.rectangle([p(50), p(67), p(58), p(73)], fill="white")
d.rounded_rectangle([p(40), p(72.5), p(68), p(76.5)], radius=int(2 * k), fill="white")
# Handy davor, blauer Rand trennt es vom Monitor
d.rounded_rectangle([p(62.5) - 1.5 * k, p(44) - 1.5 * k, p(80.5) + 1.5 * k, p(76) + 1.5 * k], radius=int(5 * k), fill=(0x1B, 0x3A, 0x8A))
d.rounded_rectangle([p(62.5), p(44), p(80.5), p(76)], radius=int(3.5 * k), fill="white")
d.rectangle([p(66.5), p(48), p(76.5), p(68)], fill=(0x38, 0x7A, 0xFF))

# Abgerundete Kachel als Maske
mask = Image.new("L", (S, S), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
img.putalpha(mask)

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "pocketdesk.ico")
img.save(out, sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
print(out)
