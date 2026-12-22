"""Paints the Research Lab's category icons: textures/gui/research_icons.png (192 x 64).

Row 0: four 48x48 icons for the category buttons. Row 48: the same four at 16x16 for the tabs.
Order: controller, wrights, wrightports, power (ResearchLabScreen.Category).

Run:  py -3 tools/gen_lab_icons.py [preview.png]
"""
import math
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageFilter

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/wrights/textures/gui/research_icons.png"

INK = (9, 11, 14)
S0, S1, S2, S3, S4, S5 = (24, 27, 32), (38, 42, 48), (58, 63, 70), (80, 86, 94), (108, 115, 122), (150, 157, 163)
CYAN, CYAN_L, CYAN_D, CYAN_DD = (63, 224, 240), (190, 250, 255), (29, 127, 140), (14, 52, 62)
ORANGE, ORANGE_L, ORANGE_D = (224, 138, 60), (255, 184, 108), (138, 74, 30)
COPPER, COPPER_L, COPPER_D = (190, 110, 58), (232, 156, 96), (116, 62, 32)
GREEN, GREEN_L, GREEN_D = (68, 212, 84), (170, 255, 170), (22, 74, 34)
YELLOW, YELLOW_L, YELLOW_D = (255, 208, 64), (255, 244, 176), (168, 112, 20)
GLASS = (8, 18, 26)


class Art:
    def __init__(self, size):
        self.n = size
        self.img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.lit = Image.new("RGBA", (size, size), (0, 0, 0, 0))

    def put(self, x, y, col, glow=False):
        x, y = int(x), int(y)
        if 0 <= x < self.n and 0 <= y < self.n:
            self.img.putpixel((x, y), col + (255,))
            self.lit.putpixel((x, y), col + (255,) if glow else (0, 0, 0, 0))

    def rect(self, x, y, w, h, col, glow=False):
        for j in range(h):
            for i in range(w):
                self.put(x + i, y + j, col, glow)

    def plate(self, x, y, w, h, face, light, dark):
        """A bevelled block: light top and left edge, dark bottom and right edge."""
        self.rect(x, y, w, h, face)
        self.rect(x, y, w, 1, light)
        self.rect(x, y, 1, h, light)
        self.rect(x, y + h - 1, w, 1, dark)
        self.rect(x + w - 1, y, 1, h, dark)

    def line(self, x0, y0, x1, y1, col, glow=False):
        steps = max(math.ceil(max(abs(x1 - x0), abs(y1 - y0))), 1)
        for k in range(steps + 1):
            self.put(round(x0 + (x1 - x0) * k / steps), round(y0 + (y1 - y0) * k / steps), col, glow)

    def ring(self, cx, cy, rx, ry, col, glow=False, inside=None):
        """An ellipse one pixel wide; {@code inside} fills it."""
        def hit(i, j):
            return ((i - cx) / rx) ** 2 + ((j - cy) / ry) ** 2 <= 1.0
        for j in range(self.n):
            for i in range(self.n):
                if hit(i, j):
                    edge = not (hit(i - 1, j) and hit(i + 1, j) and hit(i, j - 1) and hit(i, j + 1))
                    if edge:
                        self.put(i, j, col, glow)
                    elif inside:
                        self.put(i, j, inside)

    def poly(self, pts, col, glow=False):
        for j in range(self.n):
            for i in range(self.n):
                x, y, on = i + 0.5, j + 0.5, False
                for k in range(len(pts)):
                    (xa, ya), (xb, yb) = pts[k], pts[k - 1]
                    if (ya > y) != (yb > y) and x < (xb - xa) * (y - ya) / (yb - ya) + xa:
                        on = not on
                if on:
                    self.put(i, j, col, glow)

    def hazard(self, x, y, w, h):
        for j in range(h):
            for i in range(w):
                self.put(x + i, y + j, YELLOW if (i + j) // 3 % 2 == 0 else S0)

    def done(self, blur, outline=True):
        """Dark outline round the shape, and a soft halo round what shines."""
        base = self.img
        if outline:
            alpha = base.getchannel("A")
            wide = alpha
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                wide = ImageChops.lighter(wide, ImageChops.offset(alpha, dx, dy))
            ink = Image.new("RGBA", base.size, INK + (0,))
            ink.putalpha(wide)
            base = Image.alpha_composite(ink, base)
        halo = self.lit.convert("RGBa").filter(ImageFilter.GaussianBlur(blur)).convert("RGBA")
        halo.putalpha(halo.getchannel("A").point(lambda v: int(v * 0.75)))
        return Image.alpha_composite(halo, base)


# ------------------------------------------------------------------ 48 x 48
def controller():
    a = Art(48)
    # antenna
    a.rect(35, 6, 3, 8, S4)
    a.rect(37, 6, 1, 8, S2)
    a.rect(34, 3, 5, 4, CYAN, True)
    a.rect(35, 3, 2, 1, CYAN_L, True)
    # body
    a.plate(7, 13, 34, 27, S2, S4, S0)
    a.rect(8, 14, 32, 1, S3)
    # grips with orange caps
    for x in (3, 38):
        a.plate(x, 17, 7, 25, S1, S3, INK)
        for y in range(22, 41, 3):
            a.rect(x + 1, y, 5, 1, S0)
        a.plate(x, 15, 7, 4, ORANGE, ORANGE_L, ORANGE_D)
    # screen
    a.rect(11, 17, 26, 18, INK)
    a.rect(12, 18, 24, 16, GLASS)
    for x in range(14, 36, 4):
        a.rect(x, 18, 1, 16, (11, 30, 40))
    for y in range(20, 34, 4):
        a.rect(12, y, 24, 1, (11, 30, 40))
    # a selection box in the world, seen as a cube, and the pick mark in its middle
    fx, fy, s, d = 14, 22, 10, 4
    for (x0, y0, x1, y1) in ((fx + d, fy - d + 1, fx + d + s, fy - d + 1), (fx + d + s, fy - d + 1, fx + d + s, fy + s - d),
                             (fx, fy, fx + d - 1, fy - d + 1), (fx + s, fy, fx + s + d, fy - d + 1), (fx + s, fy + s, fx + s + d, fy + s - d)):
        a.line(x0, y0, x1, y1, CYAN_D, True)
    for (x0, y0, x1, y1) in ((fx, fy, fx + s, fy), (fx, fy + s, fx + s, fy + s), (fx, fy, fx, fy + s), (fx + s, fy, fx + s, fy + s)):
        a.line(x0, y0, x1, y1, CYAN, True)
    a.rect(fx + 4, fy + 4, 3, 3, ORANGE, True)
    a.put(fx + 5, fy + 5, YELLOW_L, True)
    # energy column
    a.rect(31, 20, 4, 12, CYAN_DD)
    a.rect(31, 24, 4, 8, GREEN, True)
    a.rect(31, 24, 4, 1, GREEN_L, True)
    # keys
    for x, col in ((13, ORANGE), (17, ORANGE), (21, CYAN)):
        a.rect(x, 36, 3, 2, col, True)
    a.hazard(27, 36, 9, 2)
    return a.done(1.6)


def wrights():
    a = Art(48)
    mids = ((10, 11), (37, 11), (10, 36), (37, 36))
    for k, (x, y) in enumerate(mids):
        a.ring(x, y, 9.4, 9.4, CYAN, True, (10, 34, 44))
    # arms
    for x, y in mids:
        for off in (-1, 0, 1):
            a.line(23 + off, 24, x + off, y, (S4, S3, S1)[off + 1])
        a.line(24, 25, x, y + 1, S1)
    # blades and hubs
    for k, (x, y) in enumerate(mids):
        turn = math.radians((25, 65, 115, 155)[k])
        for r in range(-7, 8):
            bx, by = x + r * math.cos(turn), y + r * math.sin(turn)
            a.put(round(bx), round(by), S5)
            if abs(r) > 2:
                a.put(round(bx - math.sin(turn)), round(by + math.cos(turn)), S4)
        a.rect(x - 1, y - 1, 3, 3, COPPER)
        a.put(x - 1, y - 1, COPPER_L)
        a.put(x + 1, y + 1, COPPER_D)
    # body: copper shell, dark collar, shining core
    a.poly([(18, 13), (30, 13), (34, 18), (34, 31), (30, 36), (18, 36), (14, 31), (14, 18)], COPPER_D)
    a.poly([(18, 13), (29, 13), (33, 18), (33, 30), (29, 35), (18, 35), (14, 30), (14, 18)], COPPER)
    a.rect(18, 13, 12, 1, COPPER_L)
    a.rect(14, 18, 1, 12, COPPER_L)
    a.line(17, 14, 15, 17, COPPER_L)
    a.plate(18, 18, 12, 13, S1, S0, S3)
    a.ring(23.5, 24, 4.6, 4.6, CYAN_D, True, CYAN)
    a.rect(22, 22, 3, 3, CYAN_L, True)
    for x in (16, 31):
        a.put(x, 17, S0)
        a.put(x, 31, S0)
    # nose light, tail stripe
    a.rect(21, 14, 6, 2, YELLOW, True)
    a.hazard(20, 33, 8, 2)
    return a.done(1.5)


def wrightports():
    a = Art(48)
    # the block: a cube with its hatch on top, seen from the front corner
    left, right, mid, top, half, tall = 5, 42, 23.5, 7, 9.5, 21
    y_side = top + half
    a.poly([(left, y_side), (mid + .5, y_side + half), (mid + .5, y_side + half + tall), (left, y_side + tall)], S2)
    a.poly([(right + 1, y_side), (mid + .5, y_side + half), (mid + .5, y_side + half + tall), (right + 1, y_side + tall)], S1)
    a.poly([(mid + .5, top), (right + 1, y_side), (mid + .5, y_side + half), (left, y_side)], S3)

    def left_face(u, v, w, h, col, glow=False):
        for i in range(u, u + w):
            shift = i // 2
            for j in range(v, v + h):
                a.put(left + i, math.floor(y_side + shift + j), col, glow)

    def right_face(u, v, w, h, col, glow=False):
        for i in range(u, u + w):
            shift = i // 2
            for j in range(v, v + h):
                a.put(24 + i, math.floor(y_side + half - shift + j), col, glow)

    # orange trim round the top, hazard round the foot, corner posts
    left_face(0, 1, 19, 2, ORANGE)
    right_face(0, 1, 19, 2, ORANGE_D)
    for i in range(19):
        left_face(i, 18, 1, 2, YELLOW if i // 3 % 2 == 0 else S0)
        right_face(i, 18, 1, 2, YELLOW_D if i // 3 % 2 == 0 else S0)
    left_face(0, 3, 2, 15, S1)
    left_face(17, 3, 2, 15, S1)
    right_face(0, 3, 2, 15, S0)
    right_face(17, 3, 2, 15, S0)
    # door with its screen on the left, energy louvres on the right
    left_face(5, 5, 9, 12, S0)
    left_face(6, 6, 7, 11, S3)
    left_face(7, 7, 5, 3, GLASS)
    left_face(8, 8, 3, 1, CYAN, True)
    left_face(8, 13, 3, 1, S5)
    right_face(4, 4, 11, 13, INK)
    for k, v in enumerate((5, 8, 11, 14)):  # louvres, the top one dark
        right_face(5, v, 9, 2, CYAN if k else CYAN_DD, bool(k))
    # the iris hatch
    a.ring(23.5, 16, 14.2, 7.0, CYAN, True, S1)
    a.ring(23.5, 16, 11.6, 5.4, S4, False, S3)
    for k in range(6):
        t = math.radians(60 * k + 15)
        a.line(23.5 + 2 * math.cos(t), 16 + math.sin(t), 23.5 + 10 * math.cos(t + .7), 16 + 4.6 * math.sin(t + .7), S1)
    a.rect(22, 15, 4, 2, ORANGE, True)
    # corner lamps
    for x, y in ((3, 11), (42, 11), (22, 2), (22, 21)):
        a.rect(x, y + 3, 3, 3, S1)
        a.rect(x, y, 3, 3, ORANGE_L, True)
        a.put(x, y, YELLOW_L, True)
    return a.done(1.4)


def power():
    a = Art(48)
    # terminal, caps
    a.plate(18, 2, 12, 5, S4, S5, S2)
    a.plate(9, 6, 30, 7, S2, S4, S0)
    a.plate(9, 38, 30, 7, S2, S4, S0)
    a.hazard(12, 8, 24, 3)
    a.hazard(12, 40, 24, 3)
    # glass, with the charge standing in it
    a.rect(11, 13, 26, 25, INK)
    a.rect(12, 13, 24, 25, (10, 30, 24))
    for k, y in enumerate((15, 19, 23, 27, 31, 35)):
        on = k > 0
        a.rect(13, y, 22, 3 if y < 35 else 2, (36, 150, 62) if on else (14, 44, 32), on)
        if on:
            a.rect(13, y, 22, 1, GREEN, True)
    a.rect(13, 14, 1, 23, (120, 220, 170))
    # copper side rails
    for x in (7, 38):
        a.plate(x, 10, 3, 31, COPPER, COPPER_L, COPPER_D)
    # the bolt
    bolt = [(28, 9), (15, 27), (22.5, 27), (19, 42), (34, 21), (26, 21), (31, 9)]
    grown = Art(48)
    grown.poly(bolt, INK)
    for j in range(48):
        for i in range(48):
            if any(0 <= i + dx < 48 and 0 <= j + dy < 48 and grown.img.getpixel((i + dx, j + dy))[3] for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                a.put(i, j, INK)
    a.poly(bolt, YELLOW, True)
    a.poly([(28, 9), (15, 27), (18, 27), (30, 9)], YELLOW_L, True)
    a.poly([(34, 21), (19, 42), (20.5, 36), (31, 21)], ORANGE, True)
    return a.done(1.6)


# ------------------------------------------------------------------ 16 x 16, drawn on their own, not shrunk
def small_controller():
    a = Art(16)
    a.rect(11, 3, 1, 3, S4)
    a.rect(11, 1, 2, 2, CYAN, True)
    a.rect(12, 3, 1, 3, S2)
    a.plate(2, 5, 12, 9, S2, S4, S0)
    a.rect(4, 6, 8, 6, GLASS)
    for x0, y0, x1, y1 in ((4, 7, 8, 7), (4, 11, 8, 11), (4, 7, 4, 11), (8, 7, 8, 11)):
        a.line(x0, y0, x1, y1, CYAN, True)
    a.put(6, 9, ORANGE_L, True)
    a.rect(10, 8, 2, 4, GREEN, True)
    a.rect(10, 7, 2, 1, GREEN_D)
    for x in (1, 13):
        a.rect(x, 6, 2, 2, ORANGE)
        a.rect(x, 8, 2, 6, S1)
        a.rect(x, 10, 2, 1, S0)
        a.rect(x, 12, 2, 1, S0)
    a.rect(4, 13, 2, 1, ORANGE)
    a.rect(7, 13, 2, 1, CYAN)
    return a.done(0.8)


def small_wrights():
    a = Art(16)
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        a.ring(x, y, 2.6, 2.6, CYAN, True, (10, 34, 44))
        a.line(7 if x < 7 else 8, 7 if y < 7 else 8, x, y, S4)
        a.put(x, y, S5)
    a.rect(5, 5, 6, 6, COPPER)
    a.rect(5, 5, 6, 1, COPPER_L)
    a.rect(5, 5, 1, 6, COPPER_L)
    a.rect(5, 10, 6, 1, COPPER_D)
    a.rect(10, 5, 1, 6, COPPER_D)
    a.rect(6, 6, 4, 4, S0)
    a.rect(7, 7, 2, 2, CYAN_L, True)
    return a.done(0.7)


def small_wrightports():
    a = Art(16)
    a.poly([(1, 5), (8, 8.5), (8, 15), (1, 11.5)], S2)
    a.poly([(15, 5), (8, 8.5), (8, 15), (15, 11.5)], S1)
    a.poly([(8, 1.5), (15, 5), (8, 8.5), (1, 5)], S4)
    for i in range(7):
        a.put(1 + i, 5 + (i + 1) // 2 + 1, ORANGE)
        a.put(14 - i, 5 + (i + 1) // 2 + 1, ORANGE_D)
    a.ring(7.5, 5, 4.6, 2.3, CYAN, True, S1)
    a.rect(7, 5, 2, 1, ORANGE_L, True)
    a.rect(3, 9, 2, 3, CYAN_D)
    a.put(3, 9, CYAN_L)
    for i, y in ((10, 9), (10, 11)):
        a.put(i, y + 1, CYAN, True)
        a.put(i + 1, y, CYAN, True)
        a.put(i + 2, y, CYAN, True)
    return a.done(0.7)


def small_power():
    a = Art(16)
    a.rect(6, 1, 4, 2, S4)
    a.plate(3, 2, 10, 13, S2, S5, S0)
    a.rect(4, 4, 8, 9, (10, 30, 24))
    for y in (6, 8, 10, 12):
        a.rect(4, y, 8, 1, GREEN, True)
    for x, y in ((9, 3), (8, 4), (9, 4), (7, 5), (8, 5), (6, 6), (7, 6), (5, 7), (6, 7), (7, 7), (8, 7), (9, 7), (10, 7),
                 (8, 8), (9, 8), (7, 9), (8, 9), (7, 10), (6, 11), (7, 11), (6, 12)):
        for dx in (-1, 1):
            if a.img.getpixel((x + dx, y))[:3] not in (YELLOW,):
                a.put(x + dx, y, INK)
    for x, y in ((9, 3), (8, 4), (9, 4), (7, 5), (8, 5), (6, 6), (7, 6), (5, 7), (6, 7), (7, 7), (8, 7), (9, 7), (10, 7),
                 (8, 8), (9, 8), (7, 9), (8, 9), (7, 10), (6, 11), (7, 11), (6, 12)):
        a.put(x, y, YELLOW, True)
    return a.done(0.7)


def main():
    sheet = Image.new("RGBA", (192, 64), (0, 0, 0, 0))
    for k, paint in enumerate((controller, wrights, wrightports, power)):
        sheet.paste(paint(), (k * 48, 0))
    for k, paint in enumerate((small_controller, small_wrights, small_wrightports, small_power)):
        sheet.paste(paint(), (k * 16, 48))
    sheet.save(OUT)
    print("wrote", OUT, sheet.size)
    if len(sys.argv) > 1:
        back = Image.new("RGBA", sheet.size, (10, 26, 30, 255))
        Image.alpha_composite(back, sheet).resize((sheet.width * 8, sheet.height * 8), Image.NEAREST).save(sys.argv[1])


if __name__ == "__main__":
    main()
