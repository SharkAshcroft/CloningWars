#!/usr/bin/env python3
"""Generates CloneWars' original textures. Run from the project root:  python3 tools/generate_textures.py
Requires Pillow. Everything here is original art; replace any PNG with hand-drawn work (names matter)."""
from PIL import Image, ImageDraw, ImageFilter
import os, random

OUT = "src/main/resources/assets/clonewars/textures"
os.makedirs(f"{OUT}/block", exist_ok=True)
os.makedirs(f"{OUT}/item", exist_ok=True)

def clamp(v): return max(0, min(255, int(v)))
def shade(c, f): return (clamp(c[0]*f), clamp(c[1]*f), clamp(c[2]*f), c[3] if len(c) > 3 else 255)

def brushed(size, base, seed, grain=10):
    """Horizontally brushed steel with fine noise."""
    rnd = random.Random(seed)
    im = Image.new("RGBA", (size, size)); px = im.load()
    for y in range(size):
        row = rnd.uniform(-grain, grain)
        for x in range(size):
            n = row + rnd.uniform(-grain/2, grain/2)
            px[x, y] = (clamp(base[0]+n), clamp(base[1]+n), clamp(base[2]+n+2), 255)
    return im

def bevel(im, light=1.35, dark=0.62):
    px = im.load(); s = im.size[0]
    for i in range(s):
        px[i, 0] = shade(px[i, 0], light); px[0, i] = shade(px[0, i], light)
        px[i, s-1] = shade(px[i, s-1], dark); px[s-1, i] = shade(px[s-1, i], dark)
    return im

def rivets(im, pts):
    d = ImageDraw.Draw(im)
    for (x, y) in pts:
        d.point((x, y), fill=(150, 160, 172, 255)); d.point((x+1, y+1), fill=(30, 34, 40, 255))

STEEL = (88, 98, 112); STEEL_D = (46, 52, 62)
TEAL = (70, 235, 220, 255); TEAL_D = (20, 110, 120, 255); ORANGE = (255, 156, 40, 255); RED = (225, 70, 70, 255)

# ---- shared metal ----
def metal(size=32, base=STEEL, seed=1):
    im = brushed(size, base, seed)
    d = ImageDraw.Draw(im)
    d.line([(0, size//2), (size, size//2)], fill=shade((*base, 255), 0.55))   # panel seam
    d.line([(size//2, 0), (size//2, size//2)], fill=shade((*base, 255), 0.55))
    bevel(im)
    q = size//4
    rivets(im, [(3, 3), (size-5, 3), (3, size-5), (size-5, size-5)])
    return im

metal(32, STEEL, 1).save(f"{OUT}/block/lab_metal.png")
metal(32, STEEL_D, 2).save(f"{OUT}/block/lab_metal_dark.png")

# ---- tank top (metal with light ring) ----
def tank_top():
    im = metal(32, STEEL_D, 3); d = ImageDraw.Draw(im)
    d.rectangle([8, 8, 23, 23], fill=(18, 22, 28, 255), outline=(120, 130, 142, 255))
    d.rectangle([10, 10, 21, 21], fill=TEAL_D)
    d.rectangle([12, 12, 19, 19], fill=TEAL)
    d.rectangle([14, 14, 17, 17], fill=(220, 255, 250, 255))
    return im
tank_top().save(f"{OUT}/block/tank_top.png")

# ---- glass (translucent) ----
def glass():
    """Very faint glass: only soft diagonal highlights, no borders, so it tiles seamlessly across blocks."""
    im = Image.new("RGBA", (16, 16), (120, 210, 230, 26)); px = im.load()
    for y in range(16):
        px[(3 + y // 2) % 16, y] = (230, 255, 255, 70)
        px[(11 + y // 3) % 16, y] = (200, 250, 255, 45)
    return im
glass().save(f"{OUT}/block/tank_glass.png")

# ---- bacta-style fluid: ANIMATED. 32 frames, bubbles rise and loop. Bubbles live in the texture
# because Minecraft hides particles that sit behind translucent blocks. ----
def fluid_frames(n=32):
    rnd = random.Random(7)
    base = [[None]*16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            g = 0.75 + 0.25*abs(8-x)/8
            nz = rnd.uniform(-8, 8)
            base[y][x] = (clamp(40*g+nz), clamp(190*g+nz), clamp(210*g+nz), 62)
    # (x, y0, size, rise_px_per_2_frames)  size 2 = 2x2 bubble with highlight, 1 = single pixel
    bubbles = [(3, 2, 2, 1), (9, 11, 2, 1), (13, 6, 2, 1), (6, 14, 1, 2), (11, 3, 1, 2), (1, 9, 1, 2)]
    strip = Image.new("RGBA", (16, 16*n)); 
    for f in range(n):
        fr = Image.new("RGBA", (16, 16)); px = fr.load()
        for y in range(16):
            for x in range(16):
                px[x, y] = base[y][x]
        for (bx, by, size, rate) in bubbles:
            y = (by - (f * rate) // 2) % 16          # rises (towards smaller y) and wraps
            sway = 1 if (f // 8) % 2 else 0
            x = (bx + (sway if size == 2 else 0)) % 16
            if size == 2:
                for dx in (0, 1):
                    for dy in (0, 1):
                        px[(x+dx) % 16, (y+dy) % 16] = (150, 235, 245, 150)
                px[x, y] = (255, 255, 255, 215)
            else:
                px[x, y] = (225, 255, 255, 190)
        strip.paste(fr, (0, 16*f))
    return strip
fluid_frames().save(f"{OUT}/block/tank_fluid.png")
with open(f"{OUT}/block/tank_fluid.png.mcmeta", "w") as fh:
    fh.write('{"animation": {"frametime": 1, "interpolate": false}}')

# ---- machine faces ----
def vents(d, x0, y0, x1, step=2):
    for y in range(y0, y0 + 8, step):
        d.line([(x0, y), (x1, y)], fill=(14, 16, 20, 255))

def sequencer_side():
    im = metal(32, STEEL, 11); d = ImageDraw.Draw(im)
    d.rectangle([5, 5, 26, 17], fill=(12, 20, 26, 255), outline=(150, 160, 172, 255))
    for i, h in enumerate((6, 9, 5, 10, 7, 4, 9, 6, 8, 5)):   # sequencing bars
        x = 7 + i*2
        d.line([(x, 16), (x, 16-h)], fill=TEAL if i % 3 else (255, 255, 255, 255))
    vents(d, 6, 21, 25)
    d.rectangle([24, 26, 26, 28], fill=ORANGE)
    return im
sequencer_side().save(f"{OUT}/block/dna_sequencer_side.png")

def fabricator_side():
    im = metal(32, STEEL, 12); d = ImageDraw.Draw(im)
    d.rectangle([4, 4, 27, 8], fill=ORANGE, outline=(110, 60, 10, 255))        # hazard strip
    for x in range(4, 28, 4):
        d.line([(x, 8), (x+3, 4)], fill=(30, 30, 30, 255))
    d.rectangle([7, 12, 24, 25], fill=(14, 18, 24, 255), outline=(150, 160, 172, 255))
    d.rectangle([10, 15, 21, 22], fill=TEAL_D)                                   # shell bay window
    d.ellipse([13, 16, 18, 21], outline=TEAL)
    d.point((26, 27), fill=RED)
    return im
fabricator_side().save(f"{OUT}/block/clone_fabricator_side.png")

def machine_top(seed):
    im = metal(32, STEEL_D, seed); d = ImageDraw.Draw(im)
    d.rectangle([6, 6, 25, 25], outline=(120, 130, 142, 255))
    vents(d, 9, 9, 22)
    return im
machine_top(13).save(f"{OUT}/block/dna_sequencer_top.png")
machine_top(14).save(f"{OUT}/block/clone_fabricator_top.png")

# ---- items ----
def hi(im):  # subtle outline so items read on any background
    return im

# The Genetic Sampler (syringe) and Remote Controller art now come from tools/generate_item_art.py.

print("textures written to", OUT)
