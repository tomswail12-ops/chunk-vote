"""Draws the nuke: a 16-sided rocket, nose down, as a Minecraft item model plus one texture."""
import json, math, os
from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../mod/src/main/resources/assets/tiktokchaos')
S = 256  # texture size; model UVs run 0..16, so 16 px per UV unit
WHITE, RED, DARK, CYAN, YELLOW = (236, 232, 218), (196, 38, 44), (44, 46, 52), (70, 225, 245), (250, 200, 30)

img = Image.new('RGBA', (S, S))
d = ImageDraw.Draw(img)

# Body wraps all the way round: 256 px wide, 176 px high (v 0..11). Two identical halves.
d.rectangle([0, 0, 255, 175], fill=WHITE)
for x in range(0, 256, 32):
    d.line([x, 0, x, 175], fill=(205, 200, 186))
for y in (30, 146):
    d.line([0, y, 255, y], fill=(205, 200, 186))
    for x in range(8, 256, 16):
        d.rectangle([x, y - 5, x + 1, y - 4], fill=(150, 146, 136))
for y in (0, 158):
    d.rectangle([0, y, 255, y + 17], fill=RED)
    d.rectangle([0, y + (17 if y == 0 else 0), 255, y + (17 if y == 0 else 0)], fill=(120, 20, 26))


def hazard(cx, cy, r):
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=YELLOW, outline=DARK, width=2)
    for a in (30, 150, 270):
        d.pieslice([cx - r + 5, cy - r + 5, cx + r - 5, cy + r - 5], a - 30, a + 30, fill=DARK)
    d.ellipse([cx - 6, cy - 6, cx + 6, cy + 6], fill=YELLOW)
    d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=DARK)


font = ImageFont.load_default(size=40)
word = Image.new('L', (150, 60))
ImageDraw.Draw(word).text((4, 2), 'NUKE', font=font, fill=255, stroke_width=1)
word = word.crop(word.getbbox()).resize((78, 30), 0).point(lambda v: 255 if v > 110 else 0).rotate(90, expand=True)
for cx in (32, 96, 160, 224):
    hazard(cx, 124, 21)
    img.paste(DARK + (255,), (cx - 15, 21), word)

# Flat colour swatches in the bottom rows (v 11..12), 16 px each
SW = {}
for i, (n, c) in enumerate(dict(red=RED, dark=DARK, cyan=CYAN, red2=(160, 28, 34), grey=(90, 94, 102), dark2=(28, 29, 34)).items()):
    d.rectangle([i * 16, 176, i * 16 + 15, 191], fill=c)
    SW[n] = [i + .2, 11.2, i + .8, 11.8]

# Fin (v 12..16, u 0..4) and glow ring (u 4..8); both use transparency
d.polygon([(0, 255), (0, 214), (62, 192), (62, 228)], fill=RED, outline=(120, 20, 26))
d.line([(6, 246), (56, 214)], fill=WHITE, width=5)
d.ellipse([64, 192, 127, 255], outline=CYAN, width=4)
os.makedirs(f'{OUT}/textures/item', exist_ok=True)
img.save(f'{OUT}/textures/item/nuke.png')

els = []


def section(y0, y1, r, uv=None, swatch=None, caps=True, outer_only=False, glow=0):
    """8 rotated slabs whose ends are the 16 outer faces. uv=(v0,v1) wraps the body texture round them."""
    half = r * math.tan(math.radians(11.25))
    for axis in ('z', 'x'):
        for k in (-1, 0, 1, 2):
            f = [8 - half, y0, 8 - r] if axis == 'z' else [8 - r, y0, 8 - half]
            t = [8 + half, y1, 8 + r] if axis == 'z' else [8 + r, y1, 8 + half]
            faces = {}
            for name, base in ((('north', 0), ('south', 8)) if axis == 'z' else (('west', 4), ('east', 12))):
                u = (base + k) % 16
                faces[name] = {'uv': [u, uv[0], u + 1, uv[1]] if uv else SW[swatch], 'texture': '#t'}
            if caps and not outer_only:
                faces['up'] = faces['down'] = {'uv': SW[swatch or 'red2'], 'texture': '#t'}
            e = {'from': [round(v, 3) for v in f], 'to': [round(v, 3) for v in t], 'faces': faces,
                 'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': k * 22.5}}
            if glow:
                e['light_emission'] = glow
            els.append(e)


for y0, y1, r in ((-16, -15, .7), (-15, -14, 1.5), (-14, -13, 2.2), (-13, -12, 2.9), (-12, -11, 3.5), (-11, -10, 4), (-10, -8.5, 4.6), (-8.5, -7, 5.2), (-7, -5, 5.7)):
    section(y0, y1, r, swatch='red')
section(-5, -4, 6.4, swatch='grey')
section(-4, 20, 6, uv=(0, 11))
section(20, 21, 6.4, swatch='grey')
section(21, 24, 5, swatch='dark')
section(24, 25, 5.4, swatch='grey')
section(25, 28, 4.4, swatch='dark2')
for y in (1, 16):
    section(y, y + .8, 9.6, swatch='cyan', outer_only=True, glow=15)
    els.append({'from': [-1.6, y + .4, -1.6], 'to': [17.6, y + .4, 17.6], 'light_emission': 15,
                'faces': {n: {'uv': [4, 12, 8, 16], 'texture': '#t'} for n in ('up', 'down')}})
# Fins sweep upwards and outwards. The texture's left edge is the side that touches the body.
A, B = [0, 12, 4, 16], [4, 12, 0, 16]
for lo, hi, axis, side in ((13.5, 21, 'x', 1), (-5, 2.5, 'x', -1), (13.5, 21, 'z', 1), (-5, 2.5, 'z', -1)):
    if axis == 'x':
        els.append({'from': [lo, 13, 8], 'to': [hi, 31, 8], 'faces': {'south': {'uv': A if side > 0 else B, 'texture': '#t'}, 'north': {'uv': B if side > 0 else A, 'texture': '#t'}}})
    else:
        els.append({'from': [8, 13, lo], 'to': [8, 31, hi], 'faces': {'west': {'uv': A if side > 0 else B, 'texture': '#t'}, 'east': {'uv': B if side > 0 else A, 'texture': '#t'}}})

for folder, name, data in (('models/item', 'nuke', {'textures': {'t': 'tiktokchaos:item/nuke', 'particle': 'tiktokchaos:item/nuke'}, 'elements': els}),
                           ('items', 'nuke', {'model': {'type': 'minecraft:model', 'model': 'tiktokchaos:item/nuke'}})):
    os.makedirs(f'{OUT}/{folder}', exist_ok=True)
    json.dump(data, open(f'{OUT}/{folder}/{name}.json', 'w'), separators=(',', ':'))
print(len(els), 'elements')
