"""Draws the four role chests (Dump, Storage, Supply, Request) and writes their models, blockstates,
item models, loot tables and recipes.

    py -3 tools/gen_role_chests.py                 -> the mod's resources
    py -3 tools/gen_role_chests.py --art FOLDER    -> also one Blockbench file per chest into FOLDER (never overwrites)

One shared model, one 64 by 64 texture per chest. 4 texture pixels are 1 model pixel, so the chest is drawn at the
game's usual 16 pixels to a block.
"""
import base64, io, json, os, random, sys, uuid
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'src', 'main', 'resources')
ROLES = {
    'dump': ((0xD9, 0x8B, 0xFF), 'minecraft:amethyst_shard'),
    'storage': ((0xF5, 0xD0, 0x4A), 'minecraft:gold_ingot'),
    'supply': ((0x5F, 0xE0, 0x8A), 'minecraft:emerald'),
    'request': ((0x39, 0xD5, 0xF0), 'minecraft:lapis_lazuli'),
}
BODY = (0x15, 0x17, 0x1C)
DARK = (0x0C, 0x0D, 0x11)
EDGE = (0x24, 0x28, 0x31)
TRACE = (0x1C, 0x6E, 0x80)
NODE = (0x39, 0xD5, 0xF0)
LATCH = (0xDC, 0xE1, 0xE8)
LATCH_SHADE = (0x98, 0xA1, 0xAE)

# Where each face lies in the texture: x, y, width, height in pixels.
TOP, BOTTOM = (0, 0, 14, 14), (14, 0, 14, 14)
LID = {'south': (0, 14, 14, 4), 'north': (14, 14, 14, 4), 'west': (28, 14, 14, 4), 'east': (42, 14, 14, 4)}
SIDE = {'south': (0, 18, 14, 10), 'north': (14, 18, 14, 10), 'west': (28, 18, 14, 10), 'east': (42, 18, 14, 10)}
BAND, BAND_FLAT = (0, 28, 16, 1), (0, 29, 1, 1)
LATCH_AT, GEM = (28, 0, 2, 4), (32, 0, 4, 4)


def shade(color, by):
    return tuple(max(0, min(255, part + by)) for part in color)


def panel(image, box, rng, frame=True):
    x0, y0, w, h = box
    for y in range(h):
        for x in range(w):
            color = shade(BODY, rng.choice((-2, 0, 0, 0, 2)))
            if frame and (x in (0, w - 1) or y in (0, h - 1)):
                color = DARK
            elif frame and y == 1:
                color = EDGE
            image.putpixel((x0 + x, y0 + y), color + (255,))


def trace(image, box, points):
    """A thin circuit line through the points, with a bright node at its first one."""
    x0, y0 = box[0], box[1]
    for (ax, ay), (bx, by) in zip(points, points[1:]):
        for x in range(min(ax, bx), max(ax, bx) + 1):
            for y in range(min(ay, by), max(ay, by) + 1):
                image.putpixel((x0 + x, y0 + y), TRACE + (255,))
    image.putpixel((x0 + points[0][0], y0 + points[0][1]), NODE + (255,))


def texture(role):
    color = ROLES[role][0]
    rng = random.Random('wrights role chest')
    image = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    panel(image, TOP, rng)
    panel(image, BOTTOM, rng)
    for box in LID.values():
        panel(image, box, rng, frame=False)
        for x in range(box[2]):
            image.putpixel((box[0] + x, box[1]), EDGE + (255,))
            if x in (0, box[2] - 1):
                for y in range(box[3]):
                    image.putpixel((box[0] + x, box[1] + y), DARK + (255,))
    for box in SIDE.values():
        panel(image, box, rng)
    # The lid: lines from two corners in to the diamond in the middle.
    trace(image, TOP, [(2, 2), (2, 5), (4, 5)])
    trace(image, TOP, [(11, 11), (11, 8), (9, 8)])
    trace(image, TOP, [(11, 2), (9, 2), (9, 4)])
    trace(image, TOP, [(2, 11), (4, 11), (4, 9)])
    # The front keeps clear of the latch in the middle; the other sides have a longer run.
    trace(image, SIDE['south'], [(2, 3), (4, 3), (4, 6), (2, 6)])
    trace(image, SIDE['south'], [(11, 7), (9, 7), (9, 4), (11, 4)])
    for side in ('north', 'west', 'east'):
        trace(image, SIDE[side], [(2, 3), (5, 3), (5, 6), (8, 6)])
        trace(image, SIDE[side], [(11, 7), (10, 7), (10, 4), (8, 4)])
    for x in range(BAND[2]):
        image.putpixel((BAND[0] + x, BAND[1]), (shade(color, 30) if x % 4 == 1 else color) + (255,))
    image.putpixel(BAND_FLAT[:2], color + (255,))
    for y in range(4):
        image.putpixel((LATCH_AT[0], LATCH_AT[1] + y), LATCH + (255,))
        image.putpixel((LATCH_AT[0] + 1, LATCH_AT[1] + y), (LATCH_SHADE if y else LATCH) + (255,))
    gem = ['.XX.', 'XLXX', 'XXXD', '.DD.']
    for y, row in enumerate(gem):
        for x, mark in enumerate(row):
            image.putpixel((GEM[0] + x, GEM[1] + y), {'.': BODY, 'X': color, 'L': shade(color, 45), 'D': shade(color, -40)}[mark] + (255,))
    return image


def cubes():
    """The shared model: name, from, to, the texture box of each face, and whether it glows."""
    body = dict(SIDE, up=BOTTOM, down=BOTTOM)
    lid = dict(LID, up=TOP, down=BOTTOM)
    band = {face: BAND for face in ('north', 'south', 'east', 'west')} | {'up': BAND_FLAT, 'down': BAND_FLAT}
    latch = {face: LATCH_AT for face in ('north', 'south', 'east', 'west')} | {'up': (28, 0, 2, 1), 'down': (29, 3, 1, 1)}
    gem = {face: BAND_FLAT for face in ('north', 'south', 'east', 'west', 'down')} | {'up': GEM}
    return [
        ('body', [1, 0, 1], [15, 10, 15], body, False),
        ('lid', [1, 10, 1], [15, 14, 15], lid, False),
        ('band', [0.75, 9.5, 0.75], [15.25, 10.5, 15.25], band, True),
        ('latch', [7, 7, 15], [9, 11, 15.75], latch, False),
        ('diamond', [6, 14, 6], [10, 14.25, 10], gem, True),
    ]


def write(path, value):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as out:
        json.dump(value, out, indent=1)
        out.write('\n')


def model():
    elements = []
    for name, start, end, faces, glows in cubes():
        made = {}
        for face, (x, y, w, h) in faces.items():
            made[face] = {'uv': [x / 4, y / 4, (x + w) / 4, (y + h) / 4], 'texture': '#chest'}
            if glows:
                made[face]['neoforge_data'] = {'block_light': 15, 'sky_light': 15}
        elements.append({'name': name, 'from': start, 'to': end, 'faces': made})
    return {'parent': 'minecraft:block/block', 'textures': {'particle': '#chest'}, 'elements': elements}


def blockbench(role, image):
    data = io.BytesIO()
    image.save(data, 'PNG')
    elements, order = [], []
    for name, start, end, faces, glows in cubes():
        key = str(uuid.uuid5(uuid.NAMESPACE_URL, 'wrights/' + role + '/' + name))
        order.append(key)
        elements.append({'name': name, 'type': 'cube', 'uuid': key, 'from': start, 'to': end, 'origin': [8, 0, 8], 'box_uv': False,
                         'faces': {face: {'uv': [x, y, x + w, y + h], 'texture': 0} for face, (x, y, w, h) in faces.items()}})
    return {'meta': {'format_version': '4.10', 'model_format': 'java_block', 'box_uv': False}, 'name': role + '_chest',
            'resolution': {'width': 64, 'height': 64}, 'elements': elements, 'outliner': order,
            'textures': [{'name': role + '.png', 'id': '0', 'particle': True, 'uuid': str(uuid.uuid5(uuid.NAMESPACE_URL, 'wrights/' + role + '/texture')),
                          'source': 'data:image/png;base64,' + base64.b64encode(data.getvalue()).decode('ascii')}]}


def main():
    art = sys.argv[sys.argv.index('--art') + 1] if '--art' in sys.argv else None
    write(os.path.join(RES, 'assets/wrights/models/block/role_chest.json'), model())
    values = []
    for role, (color, marker) in ROLES.items():
        name = role + '_chest'
        image = texture(role)
        path = os.path.join(RES, 'assets/wrights/textures/block/role_chest', role + '.png')
        os.makedirs(os.path.dirname(path), exist_ok=True)
        image.save(path)
        write(os.path.join(RES, 'assets/wrights/models/block', name + '.json'),
              {'parent': 'wrights:block/role_chest', 'textures': {'chest': 'wrights:block/role_chest/' + role}})
        write(os.path.join(RES, 'assets/wrights/models/item', name + '.json'), {'parent': 'wrights:block/' + name})
        write(os.path.join(RES, 'assets/wrights/blockstates', name + '.json'), {'variants': {
            'facing=south': {'model': 'wrights:block/' + name},
            'facing=west': {'model': 'wrights:block/' + name, 'y': 90},
            'facing=north': {'model': 'wrights:block/' + name, 'y': 180},
            'facing=east': {'model': 'wrights:block/' + name, 'y': 270}}})
        write(os.path.join(RES, 'data/wrights/loot_table/blocks', name + '.json'), {'type': 'minecraft:block', 'pools': [{
            'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'wrights:' + name}],
            'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
        write(os.path.join(RES, 'data/wrights/recipe', name + '.json'), {
            'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['MP ', 'PCP', ' P '],
            'key': {'P': {'item': 'wrights:copper_plating'}, 'C': {'item': 'minecraft:chest'}, 'M': {'item': marker}},
            'result': {'id': 'wrights:' + name, 'count': 1}})
        values.append('wrights:' + name)
        if art:
            os.makedirs(art, exist_ok=True)
            target = os.path.join(art, 'wrights_' + name + '.bbmodel')
            if os.path.exists(target):
                print('kept, exists already:', target)
            else:
                write(target, blockbench(role, image))
                print('wrote', target)
    tag = os.path.join(RES, 'data/minecraft/tags/block/mineable/pickaxe.json')
    listed = json.load(open(tag, encoding='utf-8'))
    listed['values'] += [value for value in values if value not in listed['values']]
    with open(tag, 'w', encoding='utf-8', newline='\n') as out:
        json.dump(listed, out, indent=2)
        out.write('\n')


main()
