#!/usr/bin/env python3
"""Generates the clone tank models. Run from the project root:  python3 tools/generate_models.py

The tank is a 2 (x) by 3 (y) by 2 (z) block multiblock, about 2.85 blocks tall. It is defined once in
WORLD pixel coordinates (16 px = 1 block, x/z 0..32, y 0..45.6) and then SLICED into one model per
cell. A face is only kept in a cell if it lies on the original element's outer surface, so cut planes
never show up as stray panes inside the glass.

  base plate  y 0-2     (x/z 1..31)      glass column  y 4-40.6  (x/z 4..28 = 1.5 blocks wide)
  base step   y 2-4     (x/z 3..29)      cap step      y 40.6-42.6
  corner posts 2x2 px                    top plate     y 42.6-45.6 (light panel on top)
Clear interior is about 36.6 px (2.3 blocks) high and 22 px (1.4 blocks) wide: room for a clone to bob."""
import json

A = "src/main/resources/assets/clonewars"
SIDES = ("north", "east", "south", "west")
ALL = SIDES + ("up", "down")
TOP = 45.6

def el(frm, to, tex, faces=ALL, up_tex=None):
    return {"from": frm, "to": to, "tex": tex, "faces": faces, "up_tex": up_tex}

ELEMENTS = [
    el([1, 0, 1], [31, 2, 31], "dark"),
    el([3, 2, 3], [29, 4, 29], "metal"),
    el([5, 4, 5], [27, 40.6, 27], "fluid", SIDES),
    el([4.2, 4, 4.2], [27.8, 40.6, 27.8], "glass", SIDES),   # inset 0.2 px: the posts' outer faces are at 4 / 28, so nothing is coplanar (z-fighting)
    el([3, 40.6, 3], [29, 42.6, 29], "metal"),
    el([1, 42.6, 1], [31, TOP, 31], "dark", ALL, up_tex="top"),
]
for (x, z) in ((4, 4), (26, 4), (4, 26), (26, 26)):
    ELEMENTS.append(el([x, 4, z], [x + 2, 40.6, z + 2], "metal"))

TEX = {"metal": "clonewars:block/lab_metal", "dark": "clonewars:block/lab_metal_dark",
       "glass": "clonewars:block/tank_glass", "fluid": "clonewars:block/tank_fluid",
       "top": "clonewars:block/tank_top", "particle": "clonewars:block/lab_metal"}

def r(v):
    return round(v, 3)

def slice_element(e, cx, cy, cz):
    lo = [max(e["from"][i], c * 16) for i, c in enumerate((cx, cy, cz))]
    hi = [min(e["to"][i], (c + 1) * 16) for i, c in enumerate((cx, cy, cz))]
    if any(hi[i] - lo[i] <= 1e-6 for i in range(3)):
        return None
    f, t = e["from"], e["to"]
    keep = {"west": lo[0] == f[0], "east": hi[0] == t[0], "down": lo[1] == f[1],
            "up": hi[1] == t[1], "north": lo[2] == f[2], "south": hi[2] == t[2]}
    faces = {}
    for name in e["faces"]:
        if not keep[name]:
            continue
        tex = e["up_tex"] if (name == "up" and e["up_tex"]) else e["tex"]
        face = {"texture": "#" + tex}
        if name == "up" and e["up_tex"]:       # one big light panel across the whole 2x2 top plate
            face["uv"] = [r(lo[0] / 2), r(lo[2] / 2), r(hi[0] / 2), r(hi[2] / 2)]
        faces[name] = face
    if not faces:
        return None
    return {"from": [r(lo[0] - cx * 16), r(lo[1] - cy * 16), r(lo[2] - cz * 16)],
            "to": [r(hi[0] - cx * 16), r(hi[1] - cy * 16), r(hi[2] - cz * 16)], "faces": faces}

blockstate = {"variants": {}}
for cx in range(2):
    for cy in range(3):
        for cz in range(2):
            els = [s for s in (slice_element(e, cx, cy, cz) for e in ELEMENTS) if s]
            assert els, f"empty cell {cx},{cy},{cz}"
            name = f"clone_tank_{cx}_{cy}_{cz}"
            json.dump({"render_type": "minecraft:translucent", "textures": TEX, "elements": els},
                      open(f"{A}/models/block/{name}.json", "w"), indent=1)
            blockstate["variants"][f"px={cx},py={cy},pz={cz}"] = {"model": f"clonewars:block/{name}"}
json.dump(blockstate, open(f"{A}/blockstates/clone_tank.json", "w"), indent=1)

# Item model: the whole tank in ONE model. Models may only span -16..32 on every axis, so the tank is
# scaled by S to fit and centred; the display transforms below make up for the scale.
S = 0.62
off = (16 - 32 * S) / 2
item_els = []
for e in ELEMENTS:
    faces = {}
    for name in e["faces"]:
        tex = e["up_tex"] if (name == "up" and e["up_tex"]) else e["tex"]
        faces[name] = {"texture": "#" + tex}
    item_els.append({"from": [r(e["from"][0] * S + off), r(e["from"][1] * S), r(e["from"][2] * S + off)],
                     "to": [r(e["to"][0] * S + off), r(e["to"][1] * S), r(e["to"][2] * S + off)], "faces": faces})
item = {"render_type": "minecraft:translucent", "textures": TEX, "elements": item_els, "display": {
    "gui": {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.55, 0.55, 0.55]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, -5, 0], "scale": [0.5, 0.5, 0.5]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3, 0.3, 0.3]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 3.5, 0], "scale": [0.35, 0.35, 0.35]}}}
json.dump(item, open(f"{A}/models/item/clone_tank.json", "w"), indent=1)

# Loot: only the master cell (0,0,0) drops the tank.
json.dump({"type": "minecraft:block", "pools": [{"rolls": 1.0, "bonus_rolls": 0.0, "conditions": [
    {"condition": "minecraft:block_state_property", "block": "clonewars:clone_tank",
     "properties": {"px": "0", "py": "0", "pz": "0"}},
    {"condition": "minecraft:survives_explosion"}],
    "entries": [{"type": "minecraft:item", "name": "clonewars:clone_tank"}]}],
    "random_sequence": "clonewars:blocks/clone_tank"},
    open("src/main/resources/data/clonewars/loot_table/blocks/clone_tank.json", "w"), indent=2)

# sanity: every coordinate within Minecraft's allowed -16..32
for path in [f"{A}/models/item/clone_tank.json"] + [f"{A}/models/block/clone_tank_{x}_{y}_{z}.json" for x in range(2) for y in range(3) for z in range(2)]:
    for e in json.load(open(path))["elements"]:
        assert all(-16 <= v <= 32 for v in e["from"] + e["to"]), path
print("tank models written: 12 cells + item")
