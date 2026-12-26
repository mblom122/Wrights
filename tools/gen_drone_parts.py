"""Generate the frame texture and the item models of the wright parts (chassis, rotor, fabricator, core), mk1..5.
Run from the repo root: python tools/gen_drone_parts.py
"""
from __future__ import annotations

import json
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "wrights"
TEX = ASSETS / "textures" / "item" / "part"
MODELS = ASSETS / "models" / "item"

S = 32

GUN = (64, 69, 80)


def clamp(v: float) -> int:
    return max(0, min(255, int(round(v))))


def add(c, d):
    return tuple(clamp(x + d) for x in c[:3])


def mul(c, k):
    return tuple(clamp(x * k) for x in c[:3])


def mix(a, b, t):
    return tuple(clamp(a[i] + (b[i] - a[i]) * t) for i in range(3))


def image():
    return Image.new("RGBA", (S, S), (0, 0, 0, 0))


def put(img, x, y, c, a=255):
    if 0 <= x < S and 0 <= y < S:
        img.putpixel((x, y), (*c[:3], a))


def get(img, x, y):
    return img.getpixel((x, y))[:3]


def noisy(rng, c, amt):
    return add(c, rng.randint(-amt, amt))


def bevel(img, light=36, dark=-34):
    for i in range(S):
        put(img, i, 0, add(get(img, i, 0), light))
        put(img, 0, i, add(get(img, 0, i), light))
        put(img, i, 1, add(get(img, i, 1), light // 2))
        put(img, 1, i, add(get(img, 1, i), light // 2))
        put(img, i, S - 1, add(get(img, i, S - 1), dark))
        put(img, S - 1, i, add(get(img, S - 1, i), dark))
        put(img, i, S - 2, add(get(img, i, S - 2), dark // 2))
        put(img, S - 2, i, add(get(img, S - 2, i), dark // 2))


def bolt(img, cx, cy):
    ring = [(-1, -1, 30), (0, -1, 40), (1, -1, 10), (-1, 0, 40), (1, 0, -30),
            (-1, 1, 10), (0, 1, -30), (1, 1, -40)]
    for dx, dy, d in ring:
        put(img, cx + dx, cy + dy, add((112, 118, 130), d))
    put(img, cx, cy, (196, 202, 212))
    put(img, cx - 2, cy, add(get(img, cx - 2, cy), -18))
    put(img, cx, cy + 2, add(get(img, cx, cy + 2), -18))


def save(img, name):
    TEX.mkdir(parents=True, exist_ok=True)
    img.save(TEX / f"{name}.png")


# ---------------------------------------------------------------- textures

def tex_frame():
    rng = random.Random(11)
    img = image()
    for y in range(S):
        for x in range(S):
            put(img, x, y, noisy(rng, add(GUN, (S - y) // 6), 4))
    bevel(img)
    for i in range(5, 27):
        put(img, i, 5, add(GUN, -26))
        put(img, 5, i, add(GUN, -26))
        put(img, i, 26, add(GUN, 16))
        put(img, 26, i, add(GUN, 16))
    for sy in (11, 15, 19):
        for x in range(9, 23):
            put(img, x, sy, (18, 20, 24))
            put(img, x, sy + 1, (30, 33, 38))
            put(img, x, sy + 2, add(GUN, 18))
        put(img, 8, sy, add(GUN, -10))
        put(img, 23, sy + 1, add(GUN, 10))
    for x in range(8, 14):
        for y in range(22, 25):
            put(img, x, y, (96, 102, 112) if (x + y) % 3 else (70, 74, 82))
    put(img, 20, 23, (255, 176, 48))
    put(img, 21, 23, (255, 210, 120))
    for cx, cy in ((3, 3), (28, 3), (3, 28), (28, 28)):
        bolt(img, cx, cy)
    save(img, "frame")


# ---------------------------------------------------------------- models


PARENT = {
    "gui_light": "side",
    "display": {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 0.5, 0], "scale": [0.66, 0.66, 0.66]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
        "fixed": {"rotation": [-90, 0, 0], "translation": [0, 0, -2], "scale": [0.6, 0.6, 0.6]},
        "head": {"rotation": [0, 0, 0], "translation": [0, 13, 0], "scale": [0.6, 0.6, 0.6]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
    },
}

# A whole wright or its chassis is wide and flat: tipped further towards the viewer and larger, it fills its slot.
WIDE_GUI = {"rotation": [42, 225, 0], "translation": [0, 0, 0], "scale": [0.93, 0.93, 0.93]}


def write_model(name, data):
    (MODELS / f"{name}.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def main():
    tex_frame()
    # The wright and its part items (chassis, rotor, fabricator, core) are drawn in 3D from the Blockbench meshes in
    # assets/wrights/drone (art/tools/export_drone_models.py) by the item renderer; their item models only hand over
    # to it.
    for mark in range(1, 6):
        for part in ("chassis", "rotor", "fabricator", "core"):
            display = {**PARENT["display"], "gui": WIDE_GUI} if part == "chassis" else PARENT["display"]
            write_model(f"{part}_mk{mark}", {"parent": "minecraft:builtin/entity", **PARENT, "display": display,
                                             "textures": {"particle": "wrights:item/part/frame"}})


if __name__ == "__main__":
    main()
