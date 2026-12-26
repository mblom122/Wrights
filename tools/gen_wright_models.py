"""Generate the item models that hand over to the Blockbench meshes (wright, controller, modules, blueprint, folder,
personal wrightport), the shell texture and the energy bar colours. The placed Wrightport comes from tools/build_wrightport.py.

Run from the repo root: python tools/gen_wright_models.py
Textures land in textures/item/part next to the frame texture.
"""
from __future__ import annotations

import json
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from gen_drone_parts import (  # noqa: E402
    MODELS, S, add, bevel, bolt, image, mix, mul, noisy, put, save,
    PARENT,
    WIDE_GUI,
)

ASSETS = MODELS.parent.parent
BLOCK_MODELS = ASSETS / "models" / "block"
BLOCKSTATES = ASSETS / "blockstates"


def T(name):
    return f"wrights:item/part/{name}"


# ---------------------------------------------------------------- textures


def tex_shell():
    rng = random.Random(21)
    img = image()
    base = (192, 197, 204)
    for y in range(S):
        for x in range(S):
            put(img, x, y, noisy(rng, add(base, (S - y) // 5), 3))
    bevel(img, 30, -60)
    for x in range(2, 30):
        put(img, x, 10, (122, 128, 138))
        put(img, x, 11, (226, 230, 236))
        put(img, x, 21, (122, 128, 138))
        put(img, x, 22, (226, 230, 236))
    for y in range(11, 21):
        put(img, 16, y, (122, 128, 138))
        put(img, 17, y, (226, 230, 236))
    for sx in (5, 22):
        for x in range(sx, sx + 6):
            put(img, x, 15, (40, 44, 52))
            put(img, x, 17, (40, 44, 52))
    for cx, cy in ((4, 4), (27, 4), (4, 27), (27, 27)):
        bolt(img, cx, cy)
    save(img, "shell")


# Lit colour of the energy bars, by how many of the six are lit. See EnergyBars.java.
ENERGY = dict(off=(34, 37, 42), red=(226, 52, 40), yellow=(246, 196, 44), green=(60, 220, 92))


def tex_energy():
    for name, c in ENERGY.items():
        img = image()
        lit = name != "off"
        for y in range(S):
            for x in range(S):
                t = 1 - abs(y - 15.5) / 15.5
                v = mix(mul(c, 0.62), mix(c, (255, 255, 255), 0.35 if lit else 0.12), t ** 0.8)
                if x in (0, S - 1) or y in (0, S - 1):
                    v = mul(c, 0.45)
                put(img, x, y, v)
        save(img, f"energy_{name}")


# ---------------------------------------------------------------- model helpers

def write(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


# ---------------------------------------------------------------- displays

CONTROLLER_DISPLAY = {
    # Flat with the antennas north; a positive x rotation tips the screen towards the viewer.
    "gui": {"rotation": [55, -24, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 1, 0], "scale": [0.45, 0.45, 0.45]},
    "fixed": {"rotation": [-90, 180, 0], "translation": [0, 0, -1], "scale": [0.8, 0.8, 0.8]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 0], "scale": [0.8, 0.8, 0.8]},
    "thirdperson_righthand": {"rotation": [70, 0, 0], "translation": [0, 3, 1], "scale": [0.5, 0.5, 0.5]},
    "firstperson_righthand": {"rotation": [38, 10, 0], "translation": [-3, 3.5, 0], "scale": [0.5, 0.5, 0.5]},
}

GEAR = {
    "module": ("fuel_module", "solar_module", "kinetic_module", "scanning_module"),
    "blueprint": ("blueprint",),
    "folder": ("blueprint_folder",),
    "upgrade": ("energy_upgrade", "bay_upgrade"),
}
# Per kind: icon angle and size, the hand poses, and whether a frame shows the item from above.
GEAR_DISPLAY = {
    "module": dict(gui=[32, -35, 0], size=0.86, hand=[22, -25, 0], held=0.36, flat=True),
    "blueprint": dict(gui=[10, -12, 0], size=1.05, hand=[5, -20, 0], held=0.4, flat=False),
    "folder": dict(gui=[15, -28, 0], size=0.95, hand=[5, -20, 0], held=0.4, flat=False),
    # Flat: the mesh sits low in the item box, so the icon is lifted to the middle of the slot.
    "upgrade": dict(gui=[32, -35, 0], size=0.92, hand=[22, -25, 0], held=0.36, flat=True, lift=2.5),
}


def gear_display(gui, size, hand, held, flat, lift=0.0):
    def pose(rotation, translation, scale):
        return {"rotation": rotation, "translation": translation, "scale": [scale] * 3}
    return {
        "gui": pose(gui, [0, lift, 0], size),
        "ground": pose([0, 0, 0], [0, 2, 0], 0.4),
        "fixed": pose([-90 if flat else 0, 180, 0], [0, 0, -3.5 if flat else -2], 0.85),
        "head": pose([0, 180, 0], [0, 13, 0], 0.8),
        "thirdperson_righthand": pose([75, 0, 0], [0, 2.5, 1], 0.38),
        "firstperson_righthand": pose(hand, [-1, 3.5, 0], held),
    }


PACK_DISPLAY = {
    # The renderer centres the pack in the item box; its ring faces north.
    "gui": {"rotation": [20, 160, 0], "translation": [0, 0, 0], "scale": [0.95, 0.95, 0.95]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.45, 0.45, 0.45]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.85, 0.85, 0.85]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 0], "scale": [0.8, 0.8, 0.8]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.45, 0.45, 0.45]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.45, 0.45, 0.45]},
    "firstperson_righthand": {"rotation": [0, 135, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
    "firstperson_lefthand": {"rotation": [0, 315, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
}


def main():
    tex_shell()
    tex_energy()

    # Wright: drawn from the Blockbench meshes in assets/wrights/drone by the entity renderer in the world and
    # by the item renderer for the icon (art/tools/export_drone_models.py).
    write(MODELS / "wright.json", {"parent": "minecraft:builtin/entity", "gui_light": "side",
                                   "textures": {"particle": T("shell")},
                                   "display": {**PARENT["display"], "gui": {**WIDE_GUI, "translation": [0, 0.4, 0]}}})

    # Controller: drawn from the Blockbench mesh by ControllerItemRenderer (art/tools/export_controller.py).
    write(MODELS / "controller.json", {"parent": "minecraft:builtin/entity", "gui_light": "side",
                                       "textures": {"particle": T("shell")}, "display": CONTROLLER_DISPLAY})
    write(MODELS / "creative_controller.json", {"parent": "wrights:item/controller"})

    # Modules, upgrades, blueprint and folder: Blockbench meshes, drawn by GearItemRenderer (art/tools/export_items.py).
    for kind, names in GEAR.items():
        for name in names:
            write(MODELS / f"{name}.json", {"parent": "minecraft:builtin/entity", "gui_light": "side",
                                            "textures": {"particle": T("shell")}, "display": gear_display(**GEAR_DISPLAY[kind])})

    # Personal wrightport: worn and as an item it is drawn from the Blockbench mesh (art/tools/export_personal_port.py).
    write(MODELS / "personal_wrightport.json", {"parent": "minecraft:builtin/entity", "gui_light": "side",
                                                "textures": {"particle": T("frame")}, "display": PACK_DISPLAY})

    # Wrightport: the block, item, iris, lamp and bar models come from the Blockbench model through
    # tools/build_wrightport.py. The upper half is collision only.
    write(BLOCK_MODELS / "wrightport_upper.json", {"textures": {"particle": T("frame")}, "elements": []})
    write(BLOCKSTATES / "wrightport.json", {"variants": {
        "half=lower": {"model": "wrights:block/wrightport"},
        "half=upper": {"model": "wrights:block/wrightport_upper"},
    }})


if __name__ == "__main__":
    main()
