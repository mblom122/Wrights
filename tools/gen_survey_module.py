#!/usr/bin/env python3
"""The Survey Module: the shape of the old Scanning Module, in blue-green instead of orange.

    py -3 tools/gen_survey_module.py
"""
import colorsys
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/wrights"
OLD, NEW = "scanning_module", "survey_module"

for end in ("", "_glow"):
    picture = Image.open(ASSETS / f"textures/drone/{OLD}{end}.png").convert("RGBA")
    pixels = picture.load()
    for y in range(picture.height):
        for x in range(picture.width):
            r, g, b, a = pixels[x, y]
            hue, light, full = colorsys.rgb_to_hls(r / 255, g / 255, b / 255)
            if a and full > 0.3 and (r - b) > 40:
                r, g, b = (round(c * 255) for c in colorsys.hls_to_rgb(0.47, light * 0.9, full * 0.85))
                pixels[x, y] = r, g, b, a
    picture.save(ASSETS / f"textures/drone/{NEW}{end}.png")
for path in (f"drone/{{}}.json", f"models/item/{{}}.json"):
    text = (ASSETS / path.format(OLD)).read_text(encoding="utf-8")
    (ASSETS / path.format(NEW)).write_text(text.replace(OLD, NEW), encoding="utf-8", newline="\n")
