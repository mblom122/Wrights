"""Builds the game models of the Coal Generator, the Energy Cable, the five Solar Panels, the Crystal Generator and the Beam Link from their Blockbench models.

Input (local, under art/, not in the repo; another folder can be given as the first argument):
  art/models/block/coal_generator.bbmodel
  art/models/block/energy_cable.bbmodel, resonance_cable.bbmodel
  art/models/block/{scout,ranger,vector,tempest,apex}_solar_panel.bbmodel
  art/models/block/crystal_generator.bbmodel
  art/models/block/beam_link.bbmodel
Output:
  models/block/coal_generator.json                    the machine at rest
  models/block/coal_generator_fire.json               the fire, drawn over it while it burns
  models/block/coal_generator_lamp_{1..3}.json        a lit lamp, one for each level of Hotter Burn
  models/block/energy_cable_core.json, _arm.json      the knuckle, and an arm to the north that the block state turns
  models/block/energy_cable_arm_on.json               the lit line of an arm
  textures/block/coal_generator/body.png, fire.png (+ .mcmeta)
  textures/block/energy_cable/cable.png, line.png (+ .mcmeta)
  blockstates and models/item for both
  models/block/<tier>_solar_panel.json, _on.json   a panel at rest, and what glows on it while it makes power
  textures/block/solar_panel/<tier>.png, <tier>_glow.png (+ .mcmeta), blockstates and models/item for the five
"""
import base64
import io
import json
import math
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
# After --only come the names of the models to build; without it all of them are built.
ONLY = sys.argv[sys.argv.index("--only") + 1:] if "--only" in sys.argv else []
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 and sys.argv[1] != "--only" else ROOT / "art" / "models" / "block"
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "wrights"
GLOW = {"block_light": 15, "sky_light": 15}
FACINGS = (("south", 0), ("west", 90), ("north", 180), ("east", 270))


def r4(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def element(el, textures, glow):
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
        out["faces"][side] = {"uv": [r4(v) for v in face["uv"]], "texture": textures[face["texture"]]}
        if face.get("rotation"):
            out["faces"][side]["rotation"] = face["rotation"]
        if face.get("tint", -1) is not None and face.get("tint", -1) >= 0:
            out["faces"][side]["tintindex"] = face["tint"]
        if glow:
            out["faces"][side]["neoforge_data"] = dict(GLOW)
    if not out["faces"]:
        sys.exit(f"{el['name']} has no face with a texture")
    return out


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1) + "\n", encoding="utf-8", newline="\r\n")


def load(name):
    source = SOURCE / f"{name}.bbmodel"
    if not source.exists():
        sys.exit(f"missing {source}")
    model = json.loads(source.read_text(encoding="utf-8"))
    for el in model["elements"]:
        if not el["name"].startswith(name + "_"):
            sys.exit(f"{el['name']} in {source.name} does not start with {name}_")
    return model


def picture(model, name):
    texture = next(t for t in model["textures"] if t["name"] == name)
    return Image.open(io.BytesIO(base64.b64decode(texture["source"].split(",")[1]))).convert("RGBA")


def save(image, folder, name, frametime=0):
    path = ASSETS / "textures" / "block" / folder / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)
    if frametime:
        if image.height % image.width:
            sys.exit(f"{name}.png is not a strip of square frames")
        write(path.with_name(path.name + ".mcmeta"), {"animation": {"frametime": frametime, "interpolate": True}})


def model(textures, elements, parent="minecraft:block/block", **more):
    data = {"parent": parent, "render_type": "minecraft:cutout", "ambientocclusion": False, "textures": textures, "elements": elements}
    if parent is None:
        del data["parent"]
    data.update(more)
    return data


def coal_generator():
    source = load("coal_generator")
    P = "coal_generator_"
    save(picture(source, "coal_generator.png"), "coal_generator", "body")
    save(picture(source, "coal_generator_fire.png"), "coal_generator", "fire", frametime=2)
    path = "wrights:block/coal_generator/"
    keys = {0: "#body", 1: "#fire"}
    lit = (P + "fire_", P + "lamp_on_")
    glows = (P + "strip_", P + "outlet_lit_") + lit
    block = ASSETS / "models" / "block"
    rest = [e for e in source["elements"] if not e["name"].startswith(lit)]
    write(block / "coal_generator.json", model({"body": path + "body", "particle": path + "body"},
                                               [element(e, keys, e["name"].startswith(glows)) for e in rest]))
    fire = [e for e in source["elements"] if e["name"].startswith(P + "fire_")]
    write(block / "coal_generator_fire.json", model({"fire": path + "fire", "particle": path + "fire"}, [element(e, keys, True) for e in fire], parent=None))
    for level in (1, 2, 3):
        lamp = [e for e in source["elements"] if e["name"] == f"{P}lamp_on_{level}"]
        if len(lamp) != 1:
            sys.exit(f"lamp {level} is missing")
        write(block / f"coal_generator_lamp_{level}.json", model({"body": path + "body", "particle": path + "body"}, [element(e, keys, True) for e in lamp], parent=None))
    parts = []
    for facing, y in FACINGS:
        turn = {"y": y} if y else {}
        parts.append({"when": {"facing": facing}, "apply": {"model": "wrights:block/coal_generator", **turn}})
        parts.append({"when": {"facing": facing, "lit": "true"}, "apply": {"model": "wrights:block/coal_generator_fire", **turn}})
        for level, levels in ((1, "1|2|3"), (2, "2|3"), (3, "3")):
            parts.append({"when": {"facing": facing, "level": levels}, "apply": {"model": f"wrights:block/coal_generator_lamp_{level}", **turn}})
    write(ASSETS / "blockstates" / "coal_generator.json", {"multipart": parts})
    write(ASSETS / "models" / "item" / "coal_generator.json", {"parent": "wrights:block/coal_generator"})
    print(f"coal generator: {len(rest)} parts at rest, {len(fire)} of fire, 3 lamps")


def cable_state(name, core_on=False):
    """The block state of a cable: its knuckle, and an arm to each side it joins, with its lit line over it while power goes through."""
    turns = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    parts = [{"apply": {"model": f"wrights:block/{name}_core"}}]
    if core_on:
        parts.append({"when": {"powered": "true"}, "apply": {"model": f"wrights:block/{name}_core_on"}})
    for side, turn in turns.items():
        parts.append({"when": {side: "true"}, "apply": {"model": f"wrights:block/{name}_arm", **turn}})
        parts.append({"when": {side: "true", "powered": "true"}, "apply": {"model": f"wrights:block/{name}_arm_on", **turn}})
    write(ASSETS / "blockstates" / f"{name}.json", {"multipart": parts})


def cable_item(big=1.6, hand=0.9):
    """In the hand and in a slot a cable is a straight piece, drawn larger than a block would be: it is thin."""
    return {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [big] * 3},
        "fixed": {"rotation": [0, 90, 0], "translation": [0, 0, 0], "scale": [big] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [0.6, 0.6, 0.6]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.7, 0.7, 0.7]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [hand] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 3, 0], "scale": [hand] * 3}}


def energy_cable():
    name = "energy_cable"
    source = load(name)
    P = name + "_"
    save(picture(source, name + ".png"), name, "cable")
    save(picture(source, name + "_line.png"), name, "line", frametime=2)
    path = f"wrights:block/{name}/"
    keys = {0: "#cable", 1: "#line"}
    plain = {"cable": path + "cable", "particle": path + "cable"}
    block = ASSETS / "models" / "block"
    by = lambda test: [e for e in source["elements"] if test(e["name"])]
    core = by(lambda n: n == P + "core")
    arm = by(lambda n: n.endswith("_north") and "_line_on_" not in n)
    arm_on = by(lambda n: n == P + "line_on_north")
    whole = by(lambda n: "_line_on_" not in n)
    if len(core) != 1 or len(arm) != 3 or len(arm_on) != 1:
        sys.exit("the cable needs a core, three parts of the north arm and its lit line")
    glow = lambda e: e["name"].startswith(P + "line_")
    write(block / f"{name}_core.json", model(plain, [element(e, keys, False) for e in core]))
    write(block / f"{name}_arm.json", model(plain, [element(e, keys, glow(e)) for e in arm], parent=None))
    write(block / f"{name}_arm_on.json", model({"line": path + "line", "particle": path + "line"}, [element(e, keys, True) for e in arm_on], parent=None))
    cable_state(name)
    write(ASSETS / "models" / "item" / f"{name}.json", model(plain, [element(e, keys, False) for e in whole], display=cable_item()))
    print(f"{name}: core, arm of {len(arm)} parts, item of {len(whole)}")


def resonance_cable():
    """The Resonance Cable: a knuckle with a crystal in each face, and arms with a line of light on all four sides. Its parts are
    named as the Energy Cable's; what ends in _on, or has _on_ in its name, is drawn only while power goes through it."""
    name = "resonance_cable"
    source = load(name)
    P = name + "_"
    save(picture(source, name + ".png"), name, "cable")
    save(picture(source, name + "_line.png"), name, "line", frametime=2)
    save(picture(source, name + "_gem.png"), name, "gem", frametime=3)
    path = f"wrights:block/{name}/"
    keys = {0: "#cable", 1: "#line", 2: "#gem"}
    plain = {"cable": path + "cable", "particle": path + "cable"}
    block = ASSETS / "models" / "block"
    by = lambda test: [e for e in source["elements"] if test(e["name"][len(P):])]
    core = by(lambda n: n in ("core", "core_gem"))
    core_on = by(lambda n: n == "core_on")
    arm = by(lambda n: n.endswith("_north") and "_on_" not in n)
    arm_on = by(lambda n: n.endswith("_north") and "_on_" in n)
    if (len(core), len(core_on), len(arm), len(arm_on)) != (2, 1, 4, 2):
        sys.exit(f"{name}: {len(core)} parts of the knuckle, {len(core_on)} lit, {len(arm)} parts of the north arm, {len(arm_on)} lit")
    glow = lambda e: e["name"].startswith((P + "line_", P + "core_gem"))
    write(block / f"{name}_core.json", model(plain, [element(e, keys, glow(e)) for e in core]))
    write(block / f"{name}_core_on.json", model({"gem": path + "gem", "particle": path + "gem"}, [element(e, keys, True) for e in core_on], parent=None))
    write(block / f"{name}_arm.json", model(plain, [element(e, keys, glow(e)) for e in arm], parent=None))
    write(block / f"{name}_arm_on.json", model({"line": path + "line", "particle": path + "line"}, [element(e, keys, True) for e in arm_on], parent=None))
    cable_state(name, core_on=True)
    # In a slot it is shown lit, so its light can be told from the Energy Cable's.
    lit = by(lambda n: "line_" not in n and n != "core_gem" or "_on_" in n)
    write(ASSETS / "models" / "item" / f"{name}.json", model({**plain, "line": path + "line", "gem": path + "gem"},
            [element(e, keys, e["name"].startswith((P + "line_", P + "core_on"))) for e in lit], display=cable_item(1.4, 0.65)))
    print(f"{name}: core of {len(core)}, arm of {len(arm)} parts, item of {len(lit)}")


def solar_panel(tier):
    name = f"{tier}_solar_panel"
    source = load(name)
    P = name + "_"
    save(picture(source, name + ".png"), "solar_panel", tier)
    save(picture(source, name + "_glow.png"), "solar_panel", tier + "_glow", frametime=3)
    path = "wrights:block/solar_panel/" + tier
    keys = {0: "#panel", 1: "#glow"}
    glows = (P + "strip", P + "stud_", P + "cells_on")
    block = ASSETS / "models" / "block"
    rest = [e for e in source["elements"] if e["name"] != P + "cells_on"]
    on = [e for e in source["elements"] if e["name"] == P + "cells_on"]
    if len(on) != 1:
        sys.exit(f"{name} needs one {P}cells_on")
    write(block / f"{name}.json", model({"panel": path, "particle": path}, [element(e, keys, e["name"].startswith(glows)) for e in rest]))
    write(block / f"{name}_on.json", model({"glow": path + "_glow", "particle": path + "_glow"}, [element(e, keys, True) for e in on], parent=None))
    parts = []
    for facing, y in FACINGS:
        turn = {"y": y} if y else {}
        parts.append({"when": {"facing": facing}, "apply": {"model": f"wrights:block/{name}", **turn}})
        parts.append({"when": {"facing": facing, "lit": "true"}, "apply": {"model": f"wrights:block/{name}_on", **turn}})
    write(ASSETS / "blockstates" / f"{name}.json", {"multipart": parts})
    write(ASSETS / "models" / "item" / f"{name}.json", {"parent": f"wrights:block/{name}"})
    print(f"{name}: {len(rest)} parts at rest")


def crystal_generator():
    """Two blocks high. The lower block draws all that stands still; the upper block is there to keep the room. The game turns
    the ring and the crystal, and draws the plasma, the lasers and the lit faces of the ring."""
    name = "crystal_generator"
    source = load(name)
    P = name + "_"
    save(picture(source, name + ".png"), name, "body")
    save(picture(source, name + "_line.png"), name, "line", frametime=3)
    save(picture(source, name + "_over.png"), name, "over", frametime=2)
    path = f"wrights:block/{name}/"
    keys = {0: "#body", 1: "#line", 2: "#over", 3: "#crystal"}
    glows = (P + "line_", P + "post_strip_", P + "claw_strip_", P + "outlet_lit_")
    lit = [e for e in source["elements"] if e["name"].startswith(P + "lines_lit_")]
    over = [e for e in source["elements"] if e["name"].startswith(P + "lines_over_")]
    crystal = [e for e in source["elements"] if e["name"].startswith(P + "crystal_")]
    ring = [e for e in source["elements"] if e["name"].startswith((P + "ring_", P + "panel_"))]
    # What stands on it only while an Overdrive Core is fitted: the four capsules, and the halo that turns.
    drive = [e for e in source["elements"] if e["name"].startswith((P + "drive_", P + "halo_"))]
    rest = [e for e in source["elements"] if e not in lit and e not in over and e not in crystal and e not in ring and e not in drive]
    # Lit: the inner face of each of the ring's sixteen pieces, and its four panels.
    if len(lit) != 20 or len(over) != 20 or len(crystal) != 22 or len(ring) != 20:
        sys.exit(f"{name}: {len(lit)} lit lines, {len(over)} overdrive lines, {len(crystal)} crystal parts and {len(ring)} of the ring")
    body = {"body": path + "body", "particle": path + "body"}
    still = [element(e, keys, e["name"].startswith(glows)) for e in rest]
    turning = [element(e, keys, False) for e in ring]
    block = ASSETS / "models" / "block"
    part = ASSETS / "models" / "part"
    write(block / f"{name}.json", model(body, still))
    # The ring turns, so the game draws it and what is lit on it: three parts for the renderer.
    write(part / f"{name}_ring.json", {"textures": body, "elements": turning})
    write(part / f"{name}_ring_on.json", {"textures": {"line": path + "line", "particle": path + "line"}, "elements": [element(e, keys, True) for e in lit]})
    write(part / f"{name}_ring_over.json", {"textures": {"over": path + "over", "particle": path + "over"}, "elements": [element(e, keys, True) for e in over]})
    # Their violet parts are parts of their own, tinted, so the renderer can let them breathe.
    for kind, count in (("drive", 24), ("halo", 12)):
        for lights in (False, True):
            some = [e for e in drive if e["name"].startswith(f"{P}{kind}_") and ("_lit_" in e["name"]) == lights]
            if len(some) != (count if not lights else 4 if kind == "drive" else 16):
                sys.exit(f"{name}: {len(some)} parts of the {kind}, lights: {lights}")
            write(part / f"{name}_{kind}{'_lit' if lights else ''}.json", {"textures": body, "elements": [element(e, keys, lights) for e in some]})
    for gone in ("_on", "_over"):
        (block / f"{name}{gone}.json").unlink(missing_ok=True)
    # The crystal by itself, for the renderer, and with the rest for the item. It has the shape of the Crystal Grower's finished
    # crystal, the mod's own crystal shape, and the Resonance Crystal's picture, which the game already has.
    if source["textures"][3]["name"] != "resonance_crystal.png":
        sys.exit(f"{name}: the fourth picture is not the Resonance Crystal's")
    shards = [element(e, keys, False) for e in crystal]
    gem = "wrights:item/part/resonance_crystal"
    write(part / f"{name}_crystal.json", {"textures": {"crystal": gem, "particle": gem}, "elements": shards})
    small = lambda scale, y=0, turn=(0, 0, 0): {"rotation": list(turn), "translation": [0, y, 0], "scale": [scale] * 3}
    write(ASSETS / "models" / "item" / f"{name}.json", model({**body, "crystal": gem}, still + turning + shards, display={
        "gui": small(0.4, -3.75, (30, 225, 0)), "ground": small(0.2, 1), "fixed": small(0.36, -3.5), "head": small(0.5, 4),
        "thirdperson_righthand": small(0.25, 0.5, (75, 45, 0)), "thirdperson_lefthand": small(0.25, 0.5, (75, 45, 0)),
        "firstperson_righthand": small(0.3, 0, (0, 45, 0)), "firstperson_lefthand": small(0.3, 0, (0, 225, 0))}))
    parts = []
    for facing, y in FACINGS:
        turn = {"y": y} if y else {}
        parts.append({"when": {"facing": facing, "half": "lower"}, "apply": {"model": f"wrights:block/{name}", **turn}})
    write(ASSETS / "blockstates" / f"{name}.json", {"multipart": parts})
    print(f"{name}: {len(still)} parts at rest, {len(ring)} of the ring, {len(lit)} lines, {len(crystal)} of the crystal")


def beam_link():
    """A small link that sits on any face. It has slopes a block model cannot have (its prongs and its crystal), so it is written as
    OBJ. The model stands on the floor and points up; the block state turns it."""
    name = "beam_link"
    source = load(name)
    P = name + "_"
    save(picture(source, name + ".png"), name, "body")
    save(picture(source, name + "_send.png"), name, "send", frametime=2)
    save(picture(source, name + "_receive.png"), name, "receive", frametime=2)
    path = f"wrights:block/{name}/"
    block = ASSETS / "models" / "block"
    width = source["resolution"]["width"]
    foot = [e for e in source["elements"] if not e["name"].startswith((P + "send_", P + "receive_"))]
    tips = {mode: [e for e in source["elements"] if e["name"].startswith(f"{P}{mode}_")] for mode in ("send", "receive")}
    lights = {mode: [e for e in tip if "_light_" in e["name"]] for mode, tip in tips.items()}
    if len(foot) != 8 or any(len(tip) != 6 for tip in tips.values()) or any(len(light) != 2 for light in lights.values()):
        sys.exit(f"{name}: unexpected parts: {[e['name'] for e in source['elements']]}")

    def obj(file, parts, grow=0.0, pulse=False):
        """What shines uses the material light, which the game draws at full light and without shade. What pulses uses pulse for the
        crystal and pulse_line for the line round the foot, as the two have colours of their own."""
        lines = [f"# {file}: made by tools/build_power_blocks.py", f"mtllib wrights:models/block/{name}.mtl"]
        points = 0
        for part in parts:
            if part["type"] != "mesh" or any(part["rotation"]) or any(part["origin"]):
                sys.exit(f"{part['name']} must be a mesh that is not turned")
            corners = part["vertices"].values()
            middle = [(min(c[k] for c in corners) + max(c[k] for c in corners)) / 2 for k in range(3)]
            lines += [f"g {part['name']}", "usemtl " + (("pulse_line" if part["name"].endswith("_line") else "pulse") if pulse else "light" if "_light_" in part["name"] else "body")]
            for face in part["faces"].values():
                for corner in face["vertices"]:
                    at = part["vertices"][corner]
                    at = [(v + (grow if v > m + 0.01 else -grow if v < m - 0.01 else 0)) / 16 for v, m in zip(at, middle)]
                    u, v = (0.5, 0.5) if pulse else (face["uv"][corner][0] / width, face["uv"][corner][1] / width)
                    lines += ["v " + " ".join(f"{n:.6f}" for n in at), f"vt {u:.6f} {v:.6f}"]
                n = len(face["vertices"])
                lines.append("f " + " ".join(f"{points + k}/{points + k}" for k in range(1, n + 1)))
                points += n
        (block / f"{file}.obj").write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")

    def use(file, **textures):
        return {"parent": "minecraft:block/block", "loader": "neoforge:obj", "model": f"wrights:models/block/{file}.obj", "automatic_culling": False, "shade_quads": False,
                "render_type": "minecraft:cutout", "ambientocclusion": False, "textures": {k: path + v for k, v in textures.items()}}

    (block / f"{name}.mtl").write_text("\n".join(["newmtl body", "Ka 0 0 0", "Kd 1 1 1", "map_Kd #body", "newmtl light", "Ka 1 1 1", "Kd 1 1 1", "map_Kd #body",
                                                  "newmtl pulse", "Ka 1 1 1", "Kd 1 1 1", "map_Kd #pulse",
                                                  "newmtl pulse_line", "Ka 1 1 1", "Kd 1 1 1", "map_Kd #line"]) + "\n", encoding="utf-8", newline="\n")
    obj(name, foot)
    write(block / f"{name}.json", use(name, body="body", particle="body"))
    for mode in ("send", "receive"):
        obj(f"{name}_{mode}", lights[mode])
        write(block / f"{name}_{mode}.json", use(f"{name}_{mode}", body="body", particle="body"))
        # While power goes through it, its lights are drawn a hair larger with a colour that pulses: the crystal blue on both, the
        # line cyan on a Send link and amber on a Receive link.
        obj(f"{name}_{mode}_on", lights[mode], grow=0.02, pulse=True)
        write(block / f"{name}_{mode}_on.json", use(f"{name}_{mode}_on", pulse="send", line=mode, particle="body"))
    turns = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "east": {"x": 90, "y": 90}, "south": {"x": 90, "y": 180}, "west": {"x": 90, "y": 270}}
    parts = []
    for facing, turn in turns.items():
        parts.append({"when": {"facing": facing}, "apply": {"model": f"wrights:block/{name}", **turn}})
        for mode in ("send", "receive"):
            parts.append({"when": {"facing": facing, "mode": mode}, "apply": {"model": f"wrights:block/{name}_{mode}", **turn}})
            parts.append({"when": {"facing": facing, "mode": mode, "active": "true"}, "apply": {"model": f"wrights:block/{name}_{mode}_on", **turn}})
    write(ASSETS / "blockstates" / f"{name}.json", {"multipart": parts})
    # In the hand and in a slot it is a Send link, drawn larger than a block would be: it is small.
    show = lambda scale, y=0, turn=(0, 0, 0), z=0: {"rotation": list(turn), "translation": [0, y, z], "scale": [scale] * 3}
    # One arm, turned back upright: BeamLinkRenderer leans the four of them in (Send) or out (Receive).
    arm = next(e for e in tips["receive"] if e["name"] == f"{P}receive_prong_1")
    turn, x0, y0 = 0.5, 9.95, 3.85
    upright = {k: [x0 + (v[0] - x0) * math.cos(turn) - (v[1] - y0) * math.sin(turn), y0 + (v[0] - x0) * math.sin(turn) + (v[1] - y0) * math.cos(turn), v[2]]
               for k, v in arm["vertices"].items()}
    if min(v[0] for v in upright.values()) < 9.64 or max(v[0] for v in upright.values()) > 10.26:
        sys.exit(f"{name}: the arm does not lean {turn} rad out")
    obj(f"{name}_arm", [dict(arm, vertices=upright)])
    (block / f"{name}_arm.obj").replace(ASSETS / "models" / "part" / f"{name}_arm.obj")
    write(ASSETS / "models" / "part" / f"{name}_arm.json", use(f"{name}_arm", body="body", particle="body") | {"model": f"wrights:models/part/{name}_arm.obj"})
    obj(f"{name}_item", foot + tips["send"])
    write(ASSETS / "models" / "item" / f"{name}.json", use(f"{name}_item", body="body", particle="body") | {"display": {
        "gui": show(1.35, 4.5, (30, 225, 0)), "ground": show(0.7, 3), "fixed": show(1.3, 4.5, (0, 0, 0)), "head": show(1.2, 12),
        "thirdperson_righthand": show(0.8, 3.2, (75, 45, 0), 2.7), "thirdperson_lefthand": show(0.8, 3.2, (75, 45, 0), 2.7),
        "firstperson_righthand": show(0.9, 6, (0, 45, 0)), "firstperson_lefthand": show(0.9, 6, (0, 225, 0))}})
    print(f"{name}: {len(foot)} parts of the foot, 2 tips")


def crystal_generator_fuels():
    """What stands on the Crystal Generator's pedestal while it burns amethyst: a cluster of shards, and a small Amethyst Block.
    Both have the game's own Amethyst Block picture. The shards are tinted, so the renderer can draw them darker; the block is
    written upright and the renderer stands it on one corner, as its Blockbench file shows it."""
    amethyst = "minecraft:block/amethyst_block"
    keys = {0: "#amethyst"}
    part = ASSETS / "models" / "part"
    for name, count in (("crystal_generator_shards", 14), ("crystal_generator_amethyst_block", 1)):
        source = load(name)
        if len(source["elements"]) != count or source["textures"][0]["name"] != "amethyst_block.png":
            sys.exit(f"{name}: {len(source['elements'])} parts, and its picture is {source['textures'][0]['name']}")
        write(part / f"{name}.json", {"textures": {"amethyst": amethyst, "particle": amethyst}, "elements": [element(e, keys, False) for e in source["elements"]]})
        print(f"{name}: {count} parts")


def overdrive_core():
    """The Overdrive Core, an item: art/models/item/overdrive_core.bbmodel. Parts whose name ends in _glow give their own light."""
    name = "overdrive_core"
    source = json.loads((SOURCE.parent / "item" / f"{name}.bbmodel").read_text(encoding="utf-8"))
    path = ASSETS / "textures" / "item" / "part" / f"{name}.png"
    picture(source, name + ".png").save(path)
    keys = {0: "#0"}
    gem = f"wrights:item/part/{name}"
    elements = [element(e, keys, e["name"].endswith("_glow")) for e in source["elements"]]
    show = lambda scale, y=0, turn=(0, 0, 0): {"rotation": list(turn), "translation": [0, y, 0], "scale": [scale] * 3}
    write(ASSETS / "models" / "item" / f"{name}.json", {"gui_light": "side", "textures": {"0": gem, "particle": gem}, "elements": elements, "display": {
        "gui": show(1.25, 0, (30, 225, 0)), "ground": show(0.45, 3), "fixed": show(0.9, 0, (0, 180, 0)),
        "thirdperson_righthand": show(0.45, 2.5, (60, 30, 0)), "thirdperson_lefthand": show(0.45, 2.5, (60, 30, 0)),
        "firstperson_righthand": show(0.55, 2.5, (0, -30, 0)), "firstperson_lefthand": show(0.55, 2.5, (0, -30, 0))}})
    print(f"{name}: {len(elements)} parts")


if __name__ == "__main__":
    if ONLY:
        for wanted in ONLY:
            {"resonance_cable": resonance_cable, "crystal_generator": crystal_generator, "crystal_generator_fuels": crystal_generator_fuels, "overdrive_core": overdrive_core}[wanted]()
        sys.exit(0)
    resonance_cable()
    crystal_generator_fuels()
    overdrive_core()
    beam_link()
    crystal_generator()
    coal_generator()
    energy_cable()
    for tier in ("scout", "ranger", "vector", "tempest", "apex"):
        solar_panel(tier)
