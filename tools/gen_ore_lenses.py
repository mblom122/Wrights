#!/usr/bin/env python3
"""Everything about the four ore lenses that is a file: textures, models, recipes and the lists of ores for each.

    py -3 tools/gen_ore_lenses.py
"""
import json
from pathlib import Path

from PIL import Image

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
GLASS = "minecraft:glass"
CRYSTAL = "wrights:resonance_crystal"
LENSES = {
    "metals": ((216, 175, 147), ["ICI", "AGA", "ICI"],
               {"I": "minecraft:iron_ingot", "C": "minecraft:copper_ingot", "A": "minecraft:gold_ingot", "G": GLASS},
               ["iron", "copper", "gold"]),
    "minerals": ((255, 74, 74), ["RLR", "QGQ", "CLC"],
                 {"R": "minecraft:redstone", "L": "minecraft:lapis_lazuli", "Q": "minecraft:quartz", "C": "minecraft:coal", "G": GLASS},
                 ["redstone", "lapis", "coal", "quartz"]),
    "gems": ((74, 237, 217), ["DED", "GXG", "DED"],
             {"D": "minecraft:diamond", "E": "minecraft:emerald", "X": CRYSTAL, "G": GLASS},
             ["diamond", "emerald"]),
    "deep": ((176, 98, 240), ["NGN", "GXG", "NGN"],
             {"N": "minecraft:netherite_scrap", "X": CRYSTAL, "G": GLASS},
             ["netherite_scrap"]),
}


def shade(color, part):
    return tuple(max(0, min(255, round(c * part))) for c in color) + (255,)


def texture(color):
    """A round lens in a dark steel ring, lit from the top left, with four small clamps."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            far = (dx * dx + dy * dy) ** 0.5
            light = -(dx + dy)
            if far > 7.3:
                continue
            if far > 6.3:
                img.putpixel((x, y), (30, 36, 44, 255))
            elif far > 5.0:
                img.putpixel((x, y), (134, 146, 160, 255) if light > 3 else (92, 102, 116, 255) if light > -4 else (60, 68, 80, 255))
            elif far > 4.2:
                img.putpixel((x, y), shade(color, 0.45))
            else:
                img.putpixel((x, y), shade(color, 1.0 if light > 1 else 0.82 if light > -4 else 0.66))
    for x, y in ((5, 5), (6, 5), (5, 6), (7, 5), (5, 7)):
        img.putpixel((x, y), (255, 255, 255, 255))
    for x, y in ((7, 1), (8, 1), (7, 14), (8, 14), (1, 7), (1, 8), (14, 7), (14, 8)):
        img.putpixel((x, y), (240, 138, 60, 255))
    return img


def write(path, data):
    file = RES / path
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


for lens, (color, pattern, key, ores) in LENSES.items():
    name = lens + "_lens"
    texture(color).save(RES / f"assets/wrights/textures/item/{name}.png")
    write(f"assets/wrights/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"wrights:item/{name}"}})
    write(f"data/wrights/recipe/{name}.json", {
        "type": "minecraft:crafting_shaped", "category": "equipment", "pattern": pattern,
        "key": {letter: {"item": item} for letter, item in key.items()}, "result": {"id": f"wrights:{name}", "count": 1}})
    write(f"data/wrights/tags/block/ore_lens/{lens}.json", {"values": [{"id": f"#c:ores/{ore}", "required": False} for ore in ores]})
