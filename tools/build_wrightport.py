"""Builds the Wrightport game assets from the Blockbench model.

Input (local, under art/, not in the repo):
  art/models/block/wrightport_quantum_java.json   Java block export of wrightport_quantum.bbmodel
  art/models/block/wrightport_core.png            core wrap and shaft wall
  art/models/block/wrightport_frame.png           pillars, console, gauges, floor, swatches
  art/models/block/wrightport_iris.png            14 iris frames stacked vertically, closed to open
  art/models/block/wrightport_light_green.png     antenna light, used as a white mask for the status tint

Output:
  textures/block/wrightport/{core,frame,lamp,iris_0..13}.png
  models/block/wrightport.json                   static body (no iris, lights or lit bars)
  models/part/wrightport_iris_0..13.json          roof iris, one model per frame, picked by hatch progress
  models/part/wrightport_lamps.json               antenna light, tintindex 0 for the status colour
  models/part/wrightport_bars.json, _0.._6        energy bars on both gauges
  models/item/wrightport.json, wrightport_energy_1..6
"""
import json
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ART = ROOT / "art" / "models" / "block"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "wrights"
TEX_DIR = ASSETS / "textures" / "block" / "wrightport"
MODELS = ASSETS / "models"

IRIS_FRAMES = 14
BARS = 6
BLOCK_TEX = {"#1": "#core", "#2": "#frame"}
DROP = {"iris"}  # drawn by WrightportRenderer
LAMP_PREFIX = "pillar_"
LAMP_SUFFIX = "_antlight"


def tex(name):
    return f"wrights:block/wrightport/{name}"


def energy_tex(name):
    return f"wrights:item/part/{name}"


def bar_color(lit):
    return "red" if lit <= 2 else ("yellow" if lit <= 4 else "green")


def energy_textures(lit):
    color = bar_color(lit)
    return {f"e{i}": energy_tex(f"energy_{color}" if i < lit else "energy_off") for i in range(BARS)}


def energy_overrides(prefix):
    return [{"predicate": {"wrights:energy": round((lit - 0.5) / BARS, 4)}, "model": f"{prefix}_energy_{lit}"}
            for lit in range(1, BARS + 1)]


def write(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1) + "\n", encoding="utf-8")


def r4(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def clean(el, texmap):
    out = {"from": [r4(v) for v in el["from"]], "to": [r4(v) for v in el["to"]]}
    rot = el.get("rotation")
    if rot and rot.get("angle", 0) != 0:
        out["rotation"] = {"angle": rot["angle"], "axis": rot["axis"], "origin": [r4(v) for v in rot["origin"]]}
    faces = {}
    for name, face in el["faces"].items():
        if face.get("texture") is None:
            continue
        f = {"uv": [r4(v) for v in face["uv"]], "texture": texmap.get(face["texture"], face["texture"])}
        if "rotation" in face:
            f["rotation"] = face["rotation"]
        faces[name] = f
    out["faces"] = faces
    return out


# ---------------------------------------------------------------- textures

GAUGE = (96, 0, 32, 80)  # frame texture region drawn on the east and west gauge faces
SLOT_TOP, SLOT_PITCH, SLOT_H, SLOT_X0, SLOT_X1 = 14, 10, 7, 7, 25


def gauge_slots(frame):
    """Six unlit slots (the lit bars are separate quads drawn by the renderer) under the charge bolt."""
    x0, y0, w, h = GAUGE
    px = frame.load()
    for y in range(SLOT_TOP - 1, h - 4):
        for x in range(4, w - 4):
            px[x0 + x, y0 + y] = (16, 20, 26, 255)
    for i in range(BARS):
        top = SLOT_TOP + i * SLOT_PITCH
        for y in range(top, top + SLOT_H):
            for x in range(SLOT_X0, SLOT_X1):
                edge = y in (top, top + SLOT_H - 1) or x in (SLOT_X0, SLOT_X1 - 1)
                px[x0 + x, y0 + y] = (34, 46, 50, 255) if edge else (20, 34, 38, 255)


def lamp_mask(green):
    """Greyscale copy of the green light, so the tint gives green, yellow, amber or red."""
    out = Image.new("RGBA", green.size)
    src, dst = green.load(), out.load()
    for y in range(green.size[1]):
        for x in range(green.size[0]):
            r, g, b, a = src[x, y]
            v = min(255, round(g * 1.02 + (r + b) * 0.08))
            dst[x, y] = (v, v, v, a)
    return out


def build_textures():
    TEX_DIR.mkdir(parents=True, exist_ok=True)
    Image.open(ART / "wrightport_core.png").convert("RGBA").save(TEX_DIR / "core.png")
    frame = Image.open(ART / "wrightport_frame.png").convert("RGBA")
    gauge_slots(frame)
    frame.save(TEX_DIR / "frame.png")
    lamp_mask(Image.open(ART / "wrightport_light_green.png").convert("RGBA")).save(TEX_DIR / "lamp.png")
    iris = Image.open(ART / "wrightport_iris.png").convert("RGBA")
    size = iris.size[0]
    if iris.size[1] != size * IRIS_FRAMES:
        sys.exit(f"iris strip is {iris.size}, expected {size}x{size * IRIS_FRAMES}")
    for i in range(IRIS_FRAMES):
        iris.crop((0, i * size, size, (i + 1) * size)).save(TEX_DIR / f"iris_{i}.png")


# ---------------------------------------------------------------- models

def bars(gauge):
    """Slot i counts from the top of the gauge; bar e0 is the bottom one so the gauge fills upward.
    {gauge} is the exported east gauge element; the west one mirrors it."""
    x0, y0, w, h = GAUGE
    top_y, bottom_y = gauge["to"][1], gauge["from"][1]
    gz0, gz1 = gauge["from"][2], gauge["to"][2]
    per_px = (top_y - bottom_y) / h
    per_u = (gz1 - gz0) / w
    z0, z1 = gz1 - SLOT_X1 * per_u, gz1 - SLOT_X0 * per_u
    els = []
    for i in range(BARS):
        hi = top_y - (SLOT_TOP + i * SLOT_PITCH + 1) * per_px
        lo = top_y - (SLOT_TOP + i * SLOT_PITCH + SLOT_H - 1) * per_px
        key = f"#e{BARS - 1 - i}"
        glow = {"block_light": 15, "sky_light": 15}
        els.append({"from": [14.15, r4(lo), r4(z0 + 0.125)], "to": [14.2, r4(hi), r4(z1 - 0.125)],
                    "faces": {"east": {"uv": [0, 0, 16, 16], "texture": key}}, "neoforge_data": glow})
        els.append({"from": [1.8, r4(lo), r4(z0 + 0.125)], "to": [1.85, r4(hi), r4(z1 - 0.125)],
                    "faces": {"west": {"uv": [0, 0, 16, 16], "texture": key}}, "neoforge_data": glow})
    return els


def main():
    src = json.loads((ART / "wrightport_quantum_java.json").read_text(encoding="utf-8"))
    build_textures()

    body, lamps, iris = [], [], None
    gauge = next((el for el in src["elements"] if el.get("name") == "gauge_e"), None)
    if gauge is None:
        sys.exit("export is missing the east gauge (gauge_e)")
    for el in src["elements"]:
        name = el.get("name", "")
        if name in DROP:
            iris = el
        elif name.startswith(LAMP_PREFIX) and name.endswith(LAMP_SUFFIX):
            lamp = clean(el, {})
            for face in lamp["faces"].values():
                face.update({"uv": [0, 0, 16, 16], "texture": "#lamp", "tintindex": 0})
            lamp["neoforge_data"] = {"block_light": 15, "sky_light": 15}
            lamps.append(lamp)
        else:
            body.append(clean(el, BLOCK_TEX))
    if iris is None or not lamps:
        sys.exit(f"export is missing the iris or the antenna light (lamps: {len(lamps)})")

    iris_el = clean(iris, {})
    iris_el["faces"] = {"up": {"uv": [0, 0, 16, 16], "texture": "#iris"}}
    body_tex = {"core": tex("core"), "frame": tex("frame"), "particle": tex("frame")}

    write(MODELS / "block" / "wrightport.json", {"ambientocclusion": False, "textures": body_tex, "elements": body})
    for i in range(IRIS_FRAMES):
        write(MODELS / "part" / f"wrightport_iris_{i}.json",
              {"ambientocclusion": False, "textures": {"iris": tex(f"iris_{i}"), "particle": tex("frame")},
               "elements": [iris_el]})
    write(MODELS / "part" / "wrightport_lamps.json",
          {"ambientocclusion": False, "textures": {"lamp": tex("lamp"), "particle": tex("frame")}, "elements": lamps})
    bar_els = bars(gauge)
    write(MODELS / "part" / "wrightport_bars.json",
          {"textures": {**energy_textures(0), "particle": tex("frame")}, "elements": bar_els})
    for lit in range(BARS + 1):
        write(MODELS / "part" / f"wrightport_bars_{lit}.json",
              {"parent": "wrights:part/wrightport_bars", "textures": energy_textures(lit)})

    display = {
        "gui": {"rotation": [30, 225, 0], "translation": [0, -1.25, 0], "scale": [0.56, 0.56, 0.56]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, -1, 0], "scale": [0.5, 0.5, 0.5]},
        "head": {"rotation": [0, 0, 0], "translation": [0, 6, 0], "scale": [0.6, 0.6, 0.6]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
        "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    }
    item_iris = dict(iris_el, faces={"up": {"uv": [0, 0, 16, 16], "texture": "#iris"}})
    write(MODELS / "item" / "wrightport.json", {
        "ambientocclusion": False, "gui_light": "side",
        "textures": {**body_tex, "iris": tex("iris_0"), "lamp": tex("lamp"), **energy_textures(0)},
        "elements": body + [item_iris] + lamps + bar_els,
        "display": display,
        "overrides": energy_overrides("wrights:item/wrightport"),
    })
    for lit in range(1, BARS + 1):
        write(MODELS / "item" / f"wrightport_energy_{lit}.json",
              {"parent": "wrights:item/wrightport", "textures": energy_textures(lit)})
    print(f"body {len(body)} elements, {len(lamps)} lamps, {IRIS_FRAMES} iris frames, {len(bar_els)} bar quads")


if __name__ == "__main__":
    main()
