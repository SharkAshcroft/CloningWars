#!/usr/bin/env python3
"""Generates the Stage 3 item texture (the clone embryo). Run from the project root: python3 tools/generate_stage3_textures.py
Requires Pillow. Original art; replace the PNG with hand-drawn work if you like (the file name matters)."""
from PIL import Image, ImageDraw
import os

OUT = "src/main/resources/assets/clonewars/textures/item"
os.makedirs(OUT, exist_ok=True)

im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
d = ImageDraw.Draw(im)
# glass capsule
glass = (150, 215, 225, 255); glass_d = (70, 130, 150, 255); fluid = (60, 200, 190, 200); core = (235, 255, 250, 255)
d.rounded_rectangle((4, 1, 11, 14), radius=3, fill=fluid, outline=glass_d)
d.line((5, 3, 5, 11), fill=glass)                   # highlight
d.rectangle((5, 1, 10, 2), fill=(88, 98, 112, 255)) # metal cap
d.rectangle((5, 13, 10, 14), fill=(88, 98, 112, 255))
# the embryo: a small curled shape with a bright core
d.ellipse((6, 5, 9, 8), fill=core)
d.ellipse((6, 8, 9, 11), fill=(190, 240, 232, 255))
d.point((7, 6), fill=(30, 90, 100, 255))
im.save(f"{OUT}/clone_embryo.png")
print("wrote", f"{OUT}/clone_embryo.png")
