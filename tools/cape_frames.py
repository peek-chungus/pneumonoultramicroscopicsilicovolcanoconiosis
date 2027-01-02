#!/usr/bin/env python3
"""Paints the moving capes. Usage: python3 tools/cape_frames.py  (needs Pillow)

Reads the six still pictures in textures/cape and writes FRAMES pictures for each into textures/cape/<name>/, which Capes.java shows
one after the other. The last one leads back to the first. Run it again after changing a still picture.
"""
from pathlib import Path
import math
from PIL import Image

FRAMES = 32  # as in Capes.java
FOLDER = Path(__file__).parent.parent / 'common/src/main/resources/assets/pneumono/textures/cape'
TAU = 2 * math.pi


def mix(a, b, t):
    t = max(0, min(1, t))
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def chance(*seed):
    """Always the same number from 0 to 1 for the same place."""
    x = math.sin(sum(s * k for s, k in zip(seed, (12.9898, 78.233, 37.719)))) * 43758.5453
    return x - math.floor(x)


def near(a, b):
    return max(abs(a[i] - b[i]) for i in range(3)) < 40


# Each painter gets the color of the still picture, the place (h: how far from the middle, v: from the top, both in cells), the cell
# itself, the time from 0 to 1, and whether it is the wing of the elytra. Wings are mirrored, so h is never negative there.

def volcano(c, h, v, x, y, t, wing):
    top = 7.5 if wing else 5
    if near(c, (255, 166, 40)) or near(c, (255, 120, 30)):
        wave = 0.5 + 0.5 * math.sin(TAU * (v / 6 - 2 * t) + 0.5 * math.sin(x * 2.1))
        return mix((236, 78, 20), (255, 214, 92), wave)
    if v < top:
        sky = mix((30, 18, 34), (74, 24, 42), v / 9)
        for i in range(4):  # smoke
            age = (t + i / 4) % 1
            cy, cx = top - 0.5 - age * (top + 1), 0.9 * math.sin(TAU * (age + i / 4)) * age
            if wing:
                cx = abs(cx)
            size = 0.8 + 1.2 * age
            if math.hypot(h - cx, v - cy) < size:
                sky = mix(sky, (142, 126, 150), 0.75 * (1 - age))
        for i in range(5):  # sparks
            age = (t * 2 + i / 5) % 1
            way = (chance(i, 3) * 2 - 1) * 5
            if wing:
                way = abs(way)
            if abs(h - way * age) < 0.55 and abs(v - (top - 9 * age + 7 * age * age - 0.5)) < 0.55:
                return mix((255, 206, 90), (214, 66, 24), age)
        return sky
    return c


def midnight(c, h, v, x, y, t, wing):
    if near(c, (170, 160, 230)) and c[2] > c[0] + 30:
        light = 0.5 + 0.5 * math.sin(TAU * ((1 + int(chance(x, y) * 2)) * t + chance(y, x)))
        return mix((66, 56, 122), (240, 236, 255), light)
    if c[0] < 90:  # a shooting star, in one part of the loop
        way = (t - 0.55) / 0.3
        if 0 < way < 1:
            along = (8 - 16 * way) if not wing else 11 - 14 * way
            line = v - (10 if wing else 11.5) + h * 0.5
            behind = h - along
            if abs(line) < 0.6 and 0 <= behind < 4:
                return mix((255, 255, 255), c, behind / 4)
    return c


def crystal(c, h, v, x, y, t, wing):
    if c[2] > 180 and c[1] > 130:
        band = (h * 0.7 + v) - (-6 + 34 * t)
        shine = math.exp(-band * band / 3)
        pulse = 0.12 * (0.5 + 0.5 * math.sin(TAU * t))
        return mix(c, (255, 255, 255), 0.85 * shine + pulse)
    for i in range(6):  # glints next to the crystals
        cx, cy = chance(i, 5) * 10 - (0 if wing else 5), 1 + chance(i, 8) * 15
        light = max(0, math.sin(TAU * (t + i / 6))) ** 6
        if abs(h - cx) < 0.55 and abs(v - cy) < 0.55:
            return mix(c, (190, 240, 255), light)
    return c


def ember(c, h, v, x, y, t, wing):
    end = 21 if wing else 16
    side = h if wing else abs(h + 1.5)
    tall = 13 - 1.15 * side if wing else 9 - 0.75 * side
    tall += 1.5 * math.sin(TAU * (2 * t + h * 0.31)) + 1.1 * math.sin(TAU * (3 * t - h * 0.47)) + 0.8 * math.sin(h * 2.6 + TAU * t)
    tall = max(2, tall)
    if v > end - tall:
        q = (v - end + tall) / tall + 0.07 * math.sin(TAU * (v / 5 + 2 * t) + h * 1.7)
        for limit, color in ((.16, (168, 30, 24)), (.38, (214, 66, 24)), (.62, (244, 120, 34)), (.86, (255, 178, 60))):
            if q < limit:
                return color
        return 255, 238, 150
    for i in range(7):  # embers fly up
        age = (t + chance(i, 1)) % 1
        cx = (chance(i, 2) * 10 - (0 if wing else 5)) + 0.9 * math.sin(TAU * (age * 2 + chance(i, 7)))
        cy = (end - 5) * (1 - age)
        if abs(h - cx) < 0.5 and abs(v - cy) < 0.5:
            return mix((255, 178, 60), (120, 34, 24), age)
    return mix((22, 16, 22), (38, 22, 26), v / 18)


def frost(c, h, v, x, y, t, wing):
    if c[0] > 200:
        ring = math.hypot(h, v - (11.5 if wing else 8)) - 13 * t + 1.5
        return mix((226, 241, 253), (150, 226, 255), 1.1 * math.exp(-ring * ring / 2))
    for i in range(9):  # snow
        rows = 24 if wing else 18
        cy = (chance(i, 4) * rows + rows * t) % rows - 1
        cx = chance(i, 6) * 10 - (0 if wing else 5) + 0.8 * math.sin(TAU * (t + chance(i, 9)))
        if abs(h - cx) < 0.5 and abs(v - cy) < 0.5:
            return mix(c, (244, 250, 255), 0.75)
    return c


def aurora(c, h, v, x, y, t, wing):
    if near(c, (222, 238, 255)):
        return mix((70, 92, 128), (236, 246, 255), 0.5 + 0.5 * math.sin(TAU * (t + chance(x, y))))
    end = 19.4 if wing else 14
    sky = mix((6, 14, 34), (12, 30, 52), v / 17) if v <= end else (10, 26, 30)
    base = 7 if wing else 4.2
    top = base + 1.5 * math.sin(h * 0.75 + TAU * t) + 0.7 * math.sin(h * 1.4 - TAU * t)
    low = top + 4.6 + 0.9 * math.sin(h * 0.6 - TAU * t)
    glow = 0.8 + 0.2 * math.sin(h * 1.9 + TAU * 2 * t)
    if v <= end:
        if 0 <= v - low < 5:
            return mix(sky, mix((168, 92, 226), (48, 34, 96), (v - low) / 5), glow)
        if 0 <= v - top < 5:
            return mix(sky, mix((74, 240, 160), (30, 90, 110), (v - top) / 5), glow)
    return sky


for paint in volcano, midnight, crystal, ember, frost, aurora:
    still = Image.open(FOLDER / f'{paint.__name__}.png').convert('RGBA')
    folder = FOLDER / paint.__name__
    folder.mkdir(exist_ok=True)
    for frame in range(FRAMES):
        t = frame / FRAMES
        new = still.copy()
        for y in range(16):
            for x in range(10):
                was = still.getpixel((1 + x, 1 + y))[:3]
                color = paint(was, x - 4.5, y + 0.5, x, y, t, False)
                new.putpixel((1 + x, 1 + y), (*color, 255))
                # The side towards the player is a dark copy
                new.putpixel((12 + x, 1 + y), (*mix(still.getpixel((0, 1 + y))[:3], color, 0.25), 255))
        for y in range(32):
            for x in range(22, 64):
                if still.getpixel((x, y))[3] == 0:
                    continue
                # Sides and the top edge take the color of the nearest part of the wing
                px, py = x if x >= 36 and y >= 2 else 37 if x < 24 else 42 if x < 36 else 40, max(y, 2)
                d = 42.2 + 0.22 * (py - 7) - px - 0.5
                was = still.getpixel((x, y))[:3]
                new.putpixel((x, y), (*paint(was, d, 0.966 * (py + .5) - 0.259 * d, px, py, t, True), 255))
        new.save(folder / f'{frame}.png', optimize=True)
