#!/usr/bin/env python3
"""Generate the Muse Duo launcher icon (B1 design) as a PNG.

Draws a 512x512 icon: dark rounded square, two overlapping circles
(gray left, orange right) and the word "MUSE" below them.
The PNG is a build artifact (listed in .gitignore); run this before
aapt2 compile - build.sh does it automatically.

Requires: Pillow (pip install Pillow) and the DejaVu Sans Bold font.
"""
import os
from PIL import Image, ImageDraw, ImageFont

S = 512
BG = (31, 31, 46, 255)        # #1F1F2E
LEFT = (140, 140, 165, 255)   # #8C8CA5
RIGHT = (217, 119, 87, 255)   # #D97757
WHITE = (255, 255, 255, 255)

FONT_CANDIDATES = [
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    "/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf",
    "DejaVuSans-Bold.ttf",
]


def load_font(size):
    for path in FONT_CANDIDATES:
        try:
            return ImageFont.truetype(path, size)
        except Exception:
            continue
    return ImageFont.load_default()


def main():
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([16, 16, 496, 496], radius=96, fill=BG)
    d.ellipse([96, 84, 268, 256], fill=LEFT)
    d.ellipse([244, 84, 416, 256], fill=RIGHT)
    d.text((256, 356), "MUSE", font=load_font(92), fill=WHITE, anchor="mm")

    out = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                       "..", "res", "drawable", "ic_launcher.png")
    out = os.path.normpath(out)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    img.save(out)
    print(f"wrote {out}")


if __name__ == "__main__":
    main()
