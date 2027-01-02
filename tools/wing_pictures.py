#!/usr/bin/env python3
"""Draws the wings of the client: one wing for each design, its root at the left edge. Needs Pillow.

python3 tools/wing_pictures.py common/src/main/resources/assets/pneumono/textures/wings
"""
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw

SIZE = 64
ROOT = (0, 26)  # Where it grows out of the back


def start():
    image = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    return image, ImageDraw.Draw(image)


def along(a, b, t):
    return a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t


def curve(a, control, b, steps=10):
    """From a to b, pulled towards the point between them."""
    return [along(along(a, control, t / steps), along(control, b, t / steps), t / steps) for t in range(steps + 1)]


def turned(root, length, angle, points):
    """Points given as how far along and how far to the side, both as a part of the length."""
    c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    return [(root[0] + length * (x * c - y * s), root[1] + length * (x * s + y * c)) for x, y in points]


def magma():
    image, d = start()
    wrist, tips = (21, 7), [(61, 9), (59, 32), (47, 48), (29, 57)]
    low = (0, 40)
    skin, light, bone, hot = "#8c2312", "#b5331a", "#211a24", "#ff8a1f"
    corners = tips + [low]
    edge = [wrist]
    for a, b in zip(corners, corners[1:]):
        middle = along(a, b, 0.5)
        edge += curve(a, along(middle, wrist, 0.42), b)
    d.polygon([ROOT, *edge], fill=skin)
    # Every second piece of skin is lighter
    for i in (0, 2):
        a, b = corners[i], corners[i + 1]
        d.polygon([wrist, *curve(a, along(along(a, b, 0.5), wrist, 0.42), b)], fill=light)
    for tip in tips:
        d.line([wrist, tip], fill=bone, width=3)
    d.line([(0, 27), (9, 19), wrist], fill=bone, width=6)
    d.polygon([(18, 9), (19, 0), (25, 8)], fill=bone)
    # Lava in the cracks of the bones
    d.line([(1, 27), (5, 23), (8, 21), (12, 15), (17, 11)], fill=hot, width=1)
    for tip, until in zip(tips, (0.75, 0.6, 0.5, 0.4)):
        d.line([along(wrist, tip, 0.12), along(wrist, tip, until)], fill=hot, width=1)
    return image


FEATHER = [(0, -0.07), (0.3, -0.105), (0.8, -0.095), (0.95, -0.05), (1, 0.01), (0.93, 0.07), (0.75, 0.1), (0.3, 0.095), (0, 0.07)]


def angel():
    image, d = start()
    arm = [(1, 27), (8, 16), (18, 9), (29, 8)]

    def at(t):
        t *= len(arm) - 1
        i = min(int(t), len(arm) - 2)
        return along(arm[i], arm[i + 1], t - i)

    for count, long_, short, tone, line in ((10, 37, 25, "#dcdbe6", "#a9a8bd"), (9, 25, 17, "#eceaf1", "#bbbacb"), (8, 14, 10, "#fbfaf6", "#c9c8d6")):
        for i in range(count):
            t = i / (count - 1)
            d.polygon(turned(at(t), short + (long_ - short) * t, 88 - 74 * t, FEATHER), fill=tone, outline=line)
    d.line(arm, fill="#fbfaf6", width=6, joint="curve")
    d.line([(x, y - 3) for x, y in arm], fill="#c9c8d6", width=1)
    return image


def crystal():
    image, d = start()
    #      from the root, its turn, its length, how wide
    for far, angle, length, wide in ((5, -52, 30, 0.13), (9, -30, 46, 0.12), (8, -8, 50, 0.11), (8, 13, 44, 0.12), (7, 34, 36, 0.13), (5, 58, 26, 0.15)):
        root = turned((1, 28), far, angle, [(1, 0)])[0]
        top, low, left, right = (1, 0), (0, 0), (0.34, -wide), (0.34, wide)
        d.polygon(turned(root, length, angle, [low, left, top]), fill="#b98aff")
        d.polygon(turned(root, length, angle, [low, right, top]), fill="#6d35d6")
        d.polygon(turned(root, length, angle, [low, left, (0.34, 0)]), fill="#e3d0ff")
        d.polygon(turned(root, length, angle, [low, right, (0.34, 0)]), fill="#8f57f0")
    d.polygon([(0, 22), (4, 28), (0, 34)], fill="#e3d0ff")
    return image


def butterfly():
    image, d = start()
    dark, blue, light, spot = "#17162b", "#2674f0", "#79c2ff", "#f5f7ff"
    upper = curve((0, 27), (16, 2), (50, 2), 14) + curve((50, 2), (64, 4), (58, 20), 8) + curve((58, 20), (50, 36), (26, 34), 10) + [(0, 30)]
    lower = curve((0, 29), (30, 30), (41, 40), 8) + curve((41, 40), (46, 52), (33, 54), 8) + curve((33, 54), (29, 54), (27, 62), 5) + curve((27, 62), (22, 56), (18, 52), 5) + curve((18, 52), (8, 44), (0, 32), 8)
    for shape, middle in ((lower, (22, 42)), (upper, (34, 17))):
        d.polygon(shape, fill=dark)
        d.polygon([along(p, middle, 0.17) for p in shape], fill=blue)
    d.polygon(curve((9, 24), (18, 9), (38, 9)) + curve((38, 9), (40, 15), (34, 19)), fill=light)
    d.polygon(curve((13, 27), (28, 28), (42, 20)) + curve((42, 20), (36, 30), (26, 30)), fill=light)
    d.polygon(curve((10, 34), (20, 34), (30, 42)) + curve((30, 42), (22, 46), (17, 43)), fill=light)
    for end in ((46, 5), (54, 13), (48, 25), (36, 29)):
        d.line([(3, 27), end], fill=dark, width=1)
    for end in ((36, 44), (28, 50), (20, 48)):
        d.line([(3, 31), end], fill=dark, width=1)
    for x, y in ((55, 7), (57, 13), (54, 20), (48, 27), (39, 43), (38, 49), (31, 52)):
        d.rectangle([x, y, x + 1, y + 1], fill=spot)
    return image


if __name__ == "__main__":
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    for make in (magma, angel, crystal, butterfly):
        make().save(folder / f"{make.__name__}.png", optimize=True)
