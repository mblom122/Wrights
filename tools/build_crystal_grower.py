"""Builds the Crystal Grower's game models from its Blockbench model.

Input (local, under art/, not in the repo):
  art/models/block/crystal_grower.bbmodel
Output:
  models/block/crystal_grower.json, _done.json and _dark.json   the machine with dim cyan, violet and dead strips
  models/part/crystal_grower_stage_{0..4}.json                  the crystal, drawn by CrystalGrowerRenderer
  models/part/crystal_grower_lamp_{0..3}.json                   the lit lamps, drawn there too
  textures/block/crystal_grower/body.png, done.png, dark.png
  blockstates/crystal_grower.json and models/item/crystal_grower.json
"""
import base64
import io
import json
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "art" / "models" / "block" / "crystal_grower.bbmodel"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "wrights"
PREFIX = "crystal_grower_"
STAGES = ("0", "25", "50", "75", "100")
LAMPS = ("25", "50", "75", "100")
GLOW = {"block_light": 15, "sky_light": 15}
"""The cyan of the strips and the ring, and what it is in each look. The bright light that moves is drawn on top."""
CYAN = ((64, 205, 232), (184, 246, 255), (28, 128, 160), (104, 220, 242))
LOOKS = {"body": lambda c: tuple(round(v * 0.62) for v in c),
         "done": lambda c: dict(zip(CYAN, ((128, 74, 196), (172, 124, 226), (84, 44, 140), (140, 84, 208))))[c],
         "dark": lambda c: tuple(round(v * 0.16 + 10) for v in c)}


def r4(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def element(el, texture, glow=False):
    out = {"name": el["name"], "from": [r4(v) for v in el["from"]], "to": [r4(v) for v in el["to"]]}
    turned = [(axis, angle) for axis, angle in zip("xyz", el.get("rotation", [0, 0, 0])) if angle]
    if len(turned) > 1 or any(abs(angle) not in (22.5, 45) for _, angle in turned):
        sys.exit(f"{el['name']} is turned in a way a block model cannot be: {turned}")
    if turned:
        out["rotation"] = {"angle": turned[0][1], "axis": turned[0][0], "origin": [r4(v) for v in el["origin"]]}
    out["faces"] = {}
    for side, face in el["faces"].items():
        if face.get("texture") is None:
            continue
        out["faces"][side] = {"uv": [r4(v) for v in face["uv"]], "texture": texture}
        if face.get("rotation"):
            out["faces"][side]["rotation"] = face["rotation"]
        if glow:
            out["faces"][side]["neoforge_data"] = dict(GLOW)
    return out


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1) + "\n", encoding="utf-8", newline="\n")


def main():
    if not SOURCE.exists():
        sys.exit(f"missing {SOURCE.relative_to(ROOT)}")
    model = json.loads(SOURCE.read_text(encoding="utf-8"))
    source = model["elements"]
    sheet = Image.open(io.BytesIO(base64.b64decode(next(t for t in model["textures"] if t["name"] == "crystal_grower.png")["source"].split(",")[1]))).convert("RGBA")
    for look, colour in LOOKS.items():
        out = sheet.copy()
        out.putdata([colour(p[:3]) + (p[3],) if p[:3] in CYAN else p for p in (sheet.getpixel((x, y)) for y in range(sheet.height) for x in range(sheet.width))])
        path = ASSETS / "textures" / "block" / "crystal_grower" / f"{look}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        out.save(path)
    drawn = tuple(PREFIX + n for n in ("stage_", "beam_", "lamp_on_"))
    machine = [e for e in source if not e["name"].startswith(drawn)]
    block = ASSETS / "models" / "block"
    texture = "wrights:block/crystal_grower/"
    write(block / "crystal_grower.json", {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "ambientocclusion": False,
                                          "textures": {"body": texture + "body", "particle": texture + "body"},
                                          "elements": [element(e, "#body", e["name"].startswith((PREFIX + "strip_", PREFIX + "light_"))) for e in machine]})
    for look in ("done", "dark"):
        write(block / f"crystal_grower_{look}.json", {"parent": "wrights:block/crystal_grower", "textures": {"body": texture + look}})
    crystal = "wrights:item/part/resonance_crystal"
    for number, stage in enumerate(STAGES):
        parts = [e for e in source if e["name"].startswith(f"{PREFIX}stage_{stage}_")]
        write(ASSETS / "models" / "part" / f"crystal_grower_stage_{number}.json",
              {"textures": {"crystal": crystal, "particle": crystal}, "elements": [element(e, "#crystal") for e in parts]})
        widest = max(parts, key=lambda e: e["to"][0] - e["from"][0] if e.get("rotation", [0, 0, 0])[1] == 45 else 0)
        print(f"stage {number}: {len(parts)} parts, half {widest['to'][0] - 8:.2f}, body {widest['from'][1]:.2f} to {widest['to'][1]:.2f}, top {max(e['to'][1] for e in parts):.2f}")
    for number, lamp in enumerate(LAMPS):
        lit = [e for e in source if e["name"] == f"{PREFIX}lamp_on_{lamp}"]
        write(ASSETS / "models" / "part" / f"crystal_grower_lamp_{number}.json",
              {"textures": {"body": texture + "body", "particle": texture + "body"}, "elements": [element(e, "#body") for e in lit]})
    variants = {}
    for facing, y in (("south", 0), ("west", 90), ("north", 180), ("east", 270)):
        for glow, look in enumerate(("", "", "_done", "_dark")):
            variants[f"facing={facing},glow={glow}"] = {"model": f"wrights:block/crystal_grower{look}", **({"y": y} if y else {})}
    write(ASSETS / "blockstates" / "crystal_grower.json", {"variants": variants})
    write(ASSETS / "models" / "item" / "crystal_grower.json", {"parent": "wrights:block/crystal_grower"})
    print(f"machine: {len(machine)} parts")


if __name__ == "__main__":
    main()
