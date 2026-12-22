"""Builds the Research Lab (Holo-Forge) and Research Sample (Data-Core Sample Canister) game assets.

Input (local, under art/, not in the repo):
  art/models/block/research_lab_java.json       Java block export of research_lab.bbmodel
  art/models/block/research_lab.png             body, screens, projector (8 px per model unit on a 256 sheet)
  art/models/block/research_lab_beam.png        light cone and scan ring (alpha = how strong it shines)
  art/models/block/research_lab_regions.json    where each painted part sits on research_lab.png
  art/models/item/research_sample_java.json     Java block export of research_sample.bbmodel
  art/models/item/research_sample.png           caps, bands, clamps, data core
  art/models/item/research_sample_glass.png     the translucent tube

Output:
  textures/block/research_lab/{body,beam}.png
  textures/item/research_sample/{body,glass}.png
  models/block/research_lab.json                 the lab, bay to the south; screens and lens glow
  models/part/research_lab_beam.json             light cone, drawn by ResearchLabRenderer
  models/part/research_lab_scan.json             scan ring, turned by ResearchLabRenderer
  models/part/research_lab_cell_{0,1,2}.json     the small hologram blocks in the side window, floated by ResearchLabRenderer
  blockstates/research_lab.json                  facing = side with the Analysis Bay
  models/item/research_lab.json, research_sample.json
"""
import json
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ART = ROOT / "art" / "models"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "wrights"
MODELS = ASSETS / "models"

# Painted parts of research_lab.png that give their own light: screens, lens, status light, cyan strips.
GLOW_REGIONS = ("bks", "bigs", "bed", "rdo", "cpad", "eastp", "strip", "lens", "ind", "C", "W")
GLOW = {"block_light": 15, "sky_light": 15}
CELLS = 3


def write(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1) + "\n", encoding="utf-8")


def r4(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def clean(el, texmap, glow_face=None, glow_all=False, keep=None):
    out = {"from": [r4(v) for v in el["from"]], "to": [r4(v) for v in el["to"]]}
    rot = el.get("rotation")
    if rot and rot.get("angle", 0) != 0:
        out["rotation"] = {"angle": rot["angle"], "axis": rot["axis"], "origin": [r4(v) for v in rot["origin"]]}
    if glow_all:
        out["neoforge_data"] = dict(GLOW)
    faces = {}
    for name, face in el["faces"].items():
        if face.get("texture") is None or (keep and name not in keep):
            continue
        f = {"uv": [r4(v) for v in face["uv"]], "texture": texmap[face["texture"]]}
        if "rotation" in face:
            f["rotation"] = face["rotation"]
        if glow_face and glow_face(face):
            f["neoforge_data"] = dict(GLOW)
        faces[name] = f
    out["faces"] = faces
    return out


def load(path: Path):
    if not path.exists():
        sys.exit(f"missing {path.relative_to(ROOT)}: export it from Blockbench first")
    return json.loads(path.read_text(encoding="utf-8"))


def lab():
    src = load(ART / "block" / "research_lab_java.json")
    regions = load(ART / "block" / "research_lab_regions.json")
    sheet = 256 / 16  # texels per UV unit

    def glowing(face):
        if face["texture"] != "#0":
            return False
        u0, v0, u1, v1 = face["uv"]
        x0, x1 = sorted((u0 * sheet, u1 * sheet))
        y0, y1 = sorted((v0 * sheet, v1 * sheet))
        for k in GLOW_REGIONS:
            rx0, ry0, rx1, ry1 = regions[k]
            if x0 >= rx0 - 0.01 and x1 <= rx1 + 0.01 and y0 >= ry0 - 0.01 and y1 <= ry1 + 0.01:
                return True
        return False

    tex_dir = ASSETS / "textures" / "block" / "research_lab"
    tex_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ART / "block" / "research_lab.png", tex_dir / "body.png")
    shutil.copyfile(ART / "block" / "research_lab_beam.png", tex_dir / "beam.png")

    texmap = {"#0": "#body", "#1": "#beam"}
    body, beam, scan = [], [], []
    cells = [[] for _ in range(CELLS)]
    for el in src["elements"]:
        name = el.get("name", "")
        if name.startswith("beam_"):
            # drawn without back-face culling, so one face per plane
            beam.append(clean(el, texmap, keep=("north", "east")))
        elif name.startswith("scan_"):
            scan.append(clean(el, texmap, keep=("up",)))
        elif name.startswith("cell") and name[4:5].isdigit():
            # a see-through block: all six faces; its glyph reads from outside (west), its light cone needs one face a plane
            keep = ("west",) if name.endswith("_glyph") else ("north", "east") if "_cone" in name else None
            cells[int(name[4])].append(clean(el, texmap, keep=keep))
        else:
            body.append(clean(el, texmap, glow_face=glowing))
    if not beam or not scan or not all(cells) or len(body) < 50:
        sys.exit(f"unexpected export: {len(body)} body, {len(beam)} beam, {len(scan)} scan, {[len(c) for c in cells]} cell elements")

    write(MODELS / "block" / "research_lab.json", {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {"body": "wrights:block/research_lab/body", "particle": "wrights:block/research_lab/body"},
        "elements": body,
    })
    part = {"textures": {"beam": "wrights:block/research_lab/beam", "particle": "wrights:block/research_lab/beam"}}
    write(MODELS / "part" / "research_lab_beam.json", dict(part, elements=beam))
    write(MODELS / "part" / "research_lab_scan.json", dict(part, elements=scan))
    for i, cell in enumerate(cells):
        write(MODELS / "part" / f"research_lab_cell_{i}.json", dict(part, elements=cell))
    write(ASSETS / "blockstates" / "research_lab.json", {"variants": {
        "facing=south": {"model": "wrights:block/research_lab"},
        "facing=west": {"model": "wrights:block/research_lab", "y": 90},
        "facing=north": {"model": "wrights:block/research_lab", "y": 180},
        "facing=east": {"model": "wrights:block/research_lab", "y": 270},
    }})
    write(MODELS / "item" / "research_lab.json", {
        "parent": "wrights:block/research_lab",
        "display": {
            "gui": {"rotation": [30, 45, 0], "translation": [0, -0.5, 0], "scale": [0.625, 0.625, 0.625]},
            "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
            "ground": {"translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "thirdperson_righthand": {"rotation": [75, 225, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4, 0.4, 0.4]},
            "firstperson_lefthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
        },
    })
    return len(body), len(beam), len(scan), sum(1 for e in body for f in e["faces"].values() if "neoforge_data" in f), sum(map(len, cells))


def sample():
    src = load(ART / "item" / "research_sample_java.json")
    tex_dir = ASSETS / "textures" / "item" / "research_sample"
    tex_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ART / "item" / "research_sample.png", tex_dir / "body.png")
    shutil.copyfile(ART / "item" / "research_sample_glass.png", tex_dir / "glass.png")
    texmap = {"#0": "#body", "#1": "#glass"}
    solid, glass = [], []
    for el in src["elements"]:
        name = el.get("name", "")
        # the data crystal and the tube around it give their own light
        cleaned = clean(el, texmap, glow_all=name.startswith(("core", "glass")))
        (glass if name.startswith("glass") else solid).append(cleaned)
    # the tube goes last so it blends over the core
    write(MODELS / "item" / "research_sample.json", {
        "render_type": "minecraft:translucent",
        "gui_light": "side",
        "textures": {"body": "wrights:item/research_sample/body", "glass": "wrights:item/research_sample/glass",
                     "particle": "wrights:item/research_sample/body"},
        "elements": solid + glass,
        "display": {
            "gui": {"rotation": [18, -30, 0], "translation": [0, 0, 0], "scale": [0.92, 0.92, 0.92]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
            "ground": {"translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
            "head": {"translation": [0, 13, 0], "scale": [0.8, 0.8, 0.8]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.42, 0.42, 0.42]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.42, 0.42, 0.42]},
            "firstperson_righthand": {"rotation": [0, -30, 0], "translation": [1.1, 2.5, 0.7], "scale": [0.5, 0.5, 0.5]},
            "firstperson_lefthand": {"rotation": [0, -30, 0], "translation": [1.1, 2.5, 0.7], "scale": [0.5, 0.5, 0.5]},
        },
    })
    return len(solid), len(glass)


def main():
    b, beam, scan, glow, cells = lab()
    solid, glass = sample()
    print(f"research lab: {b} body elements ({glow} glowing faces), {beam} beam planes, {scan} scan ring, {cells} cell elements")
    print(f"research sample: {solid} solid elements, {glass} glass")


if __name__ == "__main__":
    main()
