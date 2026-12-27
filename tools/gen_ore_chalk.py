#!/usr/bin/env python3
"""The chalk drawings on the Basic Research Lab for Ore Ping, the Metals Lens and Head Boost: eleven pictures each, drawn line by line.

    py -3 tools/gen_ore_chalk.py

The row of boxes at the top is copied from the drawing for Scanning.
"""
import math
from pathlib import Path

from PIL import Image

DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/wrights/textures/entity/research_chalk"
WIDTH, HEIGHT, FRAMES = 116, 68, 11
CHALK, ORANGE = (242, 245, 238), (255, 181, 106)


def ring(cx, cy, rx, ry, start=90, turn=360):
    steps = int(max(rx, ry) * 7)
    return [(cx + rx * math.cos(math.radians(start + turn * i / steps)), cy + ry * math.sin(math.radians(start + turn * i / steps))) for i in range(steps + 1)]


def line(x0, y0, x1, y1):
    steps = max(abs(x1 - x0), abs(y1 - y0)) or 1
    return [(x0 + (x1 - x0) * i / steps, y0 + (y1 - y0) * i / steps) for i in range(int(steps) + 1)]


def path(*points):
    return [p for a, b in zip(points, points[1:]) for p in line(*a, *b)]


def cube(x, y):
    return path((x, y - 7), (x + 7, y - 4), (x + 7, y + 4), (x, y + 7), (x - 7, y + 4), (x - 7, y - 4), (x, y - 7)) \
        + path((x - 7, y - 4), (x, y - 1), (x + 7, y - 4)) + line(x, y - 1, x, y + 7)


# A dot for the player, one wave, and blocks nobody can tell apart: they have only a question mark's dot.
PING = [(ORANGE, ring(34, 42, 2, 2)), (CHALK, ring(34, 42, 10, 6)), (CHALK, ring(34, 42, 20, 12)),
        (CHALK, cube(80, 28)), (CHALK, cube(94, 48)), (ORANGE, path((68, 50), (68, 46), (72, 46), (72, 50), (70, 52), (70, 54)) + [(70, 57)])]
# A lens on a handle with an ore in it.
LENS = [(CHALK, ring(46, 36, 17, 17)), (CHALK, ring(46, 36, 14, 14)), (CHALK, path((59, 48), (74, 62)) + path((57, 50), (72, 64)) + line(72, 64, 74, 62)),
        (ORANGE, cube(46, 36)), (ORANGE, line(84, 24, 90, 24) + line(82, 34, 92, 34) + line(84, 44, 90, 44))]


def box(x, y, w=6):
    return path((x, y - 3), (x + w, y), (x, y + 3), (x - w, y), (x, y - 3)) + path((x - w, y), (x - w, y + 6), (x, y + 9), (x + w, y + 6), (x + w, y)) + line(x, y + 3, x, y + 9)


def boost(blocks, arrows):
    """A build head with a beam to each block it does at a time, and an arrow up for each step."""
    head = path((30, 19), (54, 19), (54, 27), (30, 27), (30, 19)) + path((34, 27), (38, 33), (46, 33), (50, 27)) + line(20, 23, 30, 23) + line(54, 23, 64, 23)
    strokes = [(CHALK, head)]
    for i in range(blocks):
        x = round(42 + (i - (blocks - 1) / 2) * 16)
        strokes += [(ORANGE, line(42 + round((x - 42) / 8), 36, x, 46)), (CHALK, box(x, 52))]
    for i in range(arrows):
        x = 86 + 14 * i
        strokes.append((ORANGE, line(x, 58, x, 28) + path((x - 5, 34), (x, 28), (x + 5, 34))))
    return strokes


def draw(name, strokes):
    boxes = Image.open(DIR / "scanning.png").convert("RGBA")
    sheet = Image.new("RGBA", (WIDTH, HEIGHT * FRAMES), (0, 0, 0, 0))
    total = sum(len(points) for _, points in strokes)
    for frame in range(FRAMES):
        top = frame * HEIGHT
        sheet.paste(boxes.crop((0, top, WIDTH, top + 14)), (0, top))
        left = total * frame // (FRAMES - 1)
        for color, points in strokes:
            for x, y in points[:max(0, left)]:
                x, y = round(x), round(y)
                # Chalk is uneven: the same pixel always gets the same strength.
                sheet.putpixel((x, top + y), color + (215 + (x * 7 + y * 13) % 40,))
            left -= len(points)
    sheet.save(DIR / f"{name}.png")


draw("ore_ping", PING)
draw("metals_lens", LENS)
draw("work_scout_1", boost(2, 1))
draw("work_ranger_1", boost(3, 1))
draw("work_ranger_2", boost(4, 2))
