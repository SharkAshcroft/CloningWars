#!/usr/bin/env python3
"""Genetic Sampler (syringe) texture, Remote Controller 3D model and its texture. Run from the project root:  python3 tools/generate_item_art.py
Requires Pillow. Original art. Writes textures/item/genetic_sampler.png, textures/item/remote_controller.png and models/item/remote_controller.json."""
from PIL import Image
import json, os, random

RES = "src/main/resources/assets/clonewars"
os.makedirs(f"{RES}/textures/item", exist_ok=True)
os.makedirs(f"{RES}/models/item", exist_ok=True)

def hexc(h, a=255):
    h = h.lstrip("#"); return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)

# ------------------------------------------------------------------ syringe (16x16, drawn along the bottom-left -> top-right diagonal)
def syringe(filled=True):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    OUT, MID, LIGHT, PALE = hexc("#585858"), hexc("#808080"), hexc("#a8a8a8"), hexc("#d8d8d8")
    GLASS_E, GLASS_H = hexc("#b8d0ec"), hexc("#e4effa")
    LIQ, LIQ_D, LIQ_L = hexc("#6698c8"), hexc("#4c7eb0"), hexc("#8dbbe8")
    RUBBER = hexc("#3a3a42")
    # s = x - y runs along the syringe (toward the needle), q = x + y runs across it; the axis is q = 16 (one pixel right and one down of
    # the first version). Two units are cut out of the rod and two out of the barrel, so it is shorter; the shift keeps the parity of s.
    for y in range(16):
        for x in range(16):
            s, q, p = x - y, x + y, x + y - 16
            if s < -6:
                s -= 2
            elif s > 3:
                s += 2
            c = None
            if -13 <= s <= -9 and abs(p) <= 1:                       # thumb ring
                c = OUT if (abs(p) == 1 and s in (-13, -9)) or (abs(p) == 1 and s == -11) else MID
                if s == -11 and p == 0:
                    c = None
                if s == -12 and p == 0:
                    c = LIGHT
            if -9 < s <= -5 and p == 0:                               # plunger rod
                c = LIGHT if s % 2 else MID
            if s in (-5, -4) and abs(p) <= 3 and c is None:           # finger flange
                c = OUT if abs(p) == 3 else (LIGHT if p < 0 else MID)
            if -3 <= s <= 8 and abs(p) <= 2:                          # barrel
                edge = abs(p) == 2
                if edge:
                    c = GLASS_E if p == -2 else OUT
                    if s == -3 or s == 8:
                        c = OUT
                elif not filled:
                    # empty: the plunger is pushed all the way in, so the stopper sits at the needle end and the rod runs through the barrel
                    if s in (6, 7):
                        c = RUBBER
                    elif p == 0 and s < 6:
                        c = LIGHT if s % 4 == 0 else MID
                    else:
                        c = GLASS_H if p == -1 else (0, 0, 0, 0)
                elif s in (-3, -2):
                    c = RUBBER                                        # the plunger's rubber stopper
                elif s <= 5:
                    c = LIQ_L if p == -1 else (LIQ_D if p == 1 else LIQ)   # the sample
                else:
                    c = GLASS_H if p == -1 else None                  # empty glass at the tip end
                    if c is None:
                        c = (0, 0, 0, 0)
            if 9 <= s <= 10 and abs(p) <= 1:                          # hub
                c = LIGHT if p <= 0 else MID
                if abs(p) == 1 and s == 10:
                    c = OUT
            if 11 <= s <= 14 and p == 0:                              # needle
                c = PALE if s >= 13 else LIGHT
            if c is not None and c[3] > 0:
                im.putpixel((x, y), c)
    return im

# ------------------------------------------------------------------ remote controller: 16x16 texture atlas + 3D model
# Atlas layout (1 pixel = 1 model unit): rows 0-9 top view of the base (14x10), rows 10-12 side strip (14x3),
# rows 13-15: flat swatches in the first four columns, then the four 3x3 key tops (W, A, S, D arrows) in columns 4-15.
SW = {}   # name -> (x, y)
ARROWS = {   # 3x3 carets, (x, y) pixels: W is ^, A is <, S is v, D is >
    "w": [(1, 0), (0, 1), (2, 1)],
    "a": [(1, 0), (0, 1), (1, 2)],
    "s": [(0, 1), (2, 1), (1, 2)],
    "d": [(1, 0), (2, 1), (1, 2)],
}
KEY_TILE = {"w": 4, "a": 7, "s": 10, "d": 13}   # first column of each key top in rows 13-15
def remote_texture():
    rnd = random.Random(7)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 255))
    px = im.putpixel
    def jitter(base, amt=5):
        d = rnd.randint(-amt, amt); return (max(0, min(255, base[0] + d)), max(0, min(255, base[1] + d)), max(0, min(255, base[2] + d)), 255)
    top, top_d = hexc("#34383e"), hexc("#202328")
    inlay, inlay_d = hexc("#6f7a86"), hexc("#4a535d")
    glass, trace, trace_d = hexc("#0a2428"), hexc("#46e0d4"), hexc("#1f8f8a")
    for y in range(10):                                    # top view of the base
        for x in range(14):
            px((x, y), jitter(top_d, 3) if x in (0, 13) or y in (0, 9) else jitter(top))
    for x in range(1, 5):                                  # grey inlay strips at the front corners
        px((x, 8), inlay if x % 2 else inlay_d)
    for x in range(9, 13):
        px((x, 8), inlay if x % 2 else inlay_d)
    px((3, 5), hexc("#46e0d4")); px((3, 6), hexc("#e0a040"))   # two little lights left of the W key
    # the screen: 8x3 pixels at (3..10, 1..3) on the top view
    for y in range(1, 4):
        for x in range(3, 11):
            px((x, y), glass)
    for x, y in [(3, 2), (4, 2), (5, 1), (6, 3), (7, 2), (8, 2), (9, 1), (10, 2)]:   # a little signal trace
        px((x, y), trace)
    for x, y in [(3, 3), (10, 3)]:
        px((x, y), trace_d)
    for y in range(10, 13):                                # side strip
        for x in range(14):
            px((x, y), jitter(hexc("#4b5058") if y == 10 else (hexc("#3a3e44") if y == 11 else hexc("#272a2f")), 3))
    sw = ["#9097a0", "#b9bfc7", "#5d636b", "#3a3e44",      # steel, steel light, steel dark, key side
          "#2a2d31", "#3a3e44", "#17191c", "#2e9c95",      # stick, collar, bezel / underside, tip
          "#46e0d4", "#202328", "#2a2d31", "#2a2d31"]      # tip light, dark, spare, spare
    names = ["steel", "steel_l", "steel_d", "key_d", "stick", "collar", "bezel", "tip", "tip_l", "base_d", "spare1", "spare2"]
    for i, (name, col) in enumerate(zip(names, sw)):
        SW[name] = (i % 4, 13 + i // 4); px(SW[name], hexc(col))
    keybg, glyph = hexc("#4c525a"), hexc("#c4ccd6")
    for k, x0 in KEY_TILE.items():
        for y in range(3):
            for x in range(3):
                px((x0 + x, 13 + y), glyph if (x, y) in ARROWS[k] else jitter(keybg, 4))
    return im

def uvf(name):
    x, y = SW[name]; return [x, y, x + 1, y + 1]

def face(uv, **extra):
    d = {"uv": uv, "texture": "#0"}; d.update(extra); return d

def cube(frm, to, up, side, down, **kw):
    """A cuboid whose four sides use one uv, the top and bottom their own."""
    return {"from": frm, "to": to, "faces": {"north": face(side), "east": face(side), "south": face(side), "west": face(side), "up": face(up), "down": face(down)}, **kw}

def remote_model():
    SL, S, SD = uvf("steel_l"), uvf("steel"), uvf("steel_d")
    els = []
    # the base: top view painted on the atlas
    els.append({"from": [1, 0, 3], "to": [15, 3, 13], "faces": {
        "up": face([0, 0, 14, 10]), "down": face(uvf("base_d")),
        "north": face([0, 10, 14, 13]), "south": face([0, 10, 14, 13]), "east": face([0, 10, 10, 13]), "west": face([0, 10, 10, 13])}})
    # steel corner caps
    for (x0, z0, x1, z1) in [(0.75, 2.75, 3.0, 5.0), (13.0, 2.75, 15.25, 5.0), (0.75, 11.0, 3.0, 13.25), (13.0, 11.0, 15.25, 13.25)]:
        els.append(cube([x0, 1, z0], [x1, 3.35, z1], SL, S, SD))
    # the screen: a dark frame with the glass set into it
    els.append(cube([3.6, 3, 3.4], [12.4, 3.6, 6.6], uvf("bezel"), uvf("bezel"), uvf("bezel")))
    els.append({"from": [4, 3.6, 3.8], "to": [12, 3.9, 6.2], "faces": {"up": face([3, 1, 11, 4]), "north": face(uvf("bezel")), "south": face(uvf("bezel")),
                                                                         "east": face(uvf("bezel")), "west": face(uvf("bezel"))}})
    # the keys in a WASD formation: W above S, A and D either side of S
    def key(x0, z0, k):
        u = KEY_TILE[k]
        els.append(cube([x0, 3, z0], [x0 + 2.7, 4.2, z0 + 2.7], [u, 13, u + 3, 16], uvf("key_d"), uvf("key_d")))
    key(6.6, 6.5, "w")
    key(3.4, 9.5, "a"); key(6.6, 9.5, "s"); key(9.8, 9.5, "d")
    # the stick on the right: a collar, the shaft and a teal tip
    els.append(cube([10.9, 3, 6.2], [13.4, 4, 8.7], uvf("collar"), uvf("collar"), uvf("collar")))
    els.append(cube([11.65, 4, 6.95], [12.65, 10.5, 7.95], uvf("stick"), uvf("stick"), uvf("stick")))
    els.append(cube([11.65, 10.5, 6.95], [12.65, 11.8, 7.95], uvf("tip_l"), uvf("tip"), uvf("tip")))
    return {"textures": {"0": "clonewars:item/remote_controller", "particle": "clonewars:item/remote_controller"}, "elements": els,
            "display": {
                "gui": {"rotation": [40, 20, 0], "translation": [0, 1.5, 0], "scale": [0.68, 0.68, 0.68]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
                "fixed": {"rotation": [0, 180, 0], "translation": [0, -1, 0], "scale": [0.9, 0.9, 0.9]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1.5, 0], "scale": [0.38, 0.38, 0.38]},
                "thirdperson_lefthand": {"rotation": [75, 225, 0], "translation": [0, 1.5, 0], "scale": [0.38, 0.38, 0.38]},
                "firstperson_righthand": {"rotation": [40, 20, 0], "translation": [-1, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
                "firstperson_lefthand": {"rotation": [40, 340, 0], "translation": [1, 2.5, 0], "scale": [0.4, 0.4, 0.4]}}}

if __name__ == "__main__":
    syringe(False).save(f"{RES}/textures/item/genetic_sampler.png")           # empty
    syringe(True).save(f"{RES}/textures/item/genetic_sampler_filled.png")     # holding a sample
    with open(f"{RES}/models/item/genetic_sampler.json", "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "clonewars:item/genetic_sampler"},
                   "overrides": [{"predicate": {"clonewars:filled": 1}, "model": "clonewars:item/genetic_sampler_filled"}]}, f, indent=1)
    with open(f"{RES}/models/item/genetic_sampler_filled.json", "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "clonewars:item/genetic_sampler_filled"}}, f, indent=1)
    remote_texture().save(f"{RES}/textures/item/remote_controller.png")
    with open(f"{RES}/models/item/remote_controller.json", "w") as f:
        json.dump(remote_model(), f, indent=1)
    print("item art written")
