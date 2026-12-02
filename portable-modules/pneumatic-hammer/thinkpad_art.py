"""Generate the low-poly ThinkPad model and its mock Hyprland desktop texture."""
from pathlib import Path
import json
from PIL import Image, ImageDraw, ImageFont

ASSETS = Path(__file__).parent / 'src/main/resources/assets/pneumatic_hammer'
ELEMENTS = []
PALETTE = [
    (28, 29, 33), (40, 42, 47), (21, 22, 24), (58, 60, 67),
    (126, 128, 137), (183, 26, 49), (189, 195, 199), (87, 206, 120),
    (13, 16, 20), (12, 14, 17), (156, 162, 175), (114, 18, 30),
]


def box(start, end, material, *, top=None, front=None):
    colored = {'up': top, 'south': front}
    faces = {}
    for direction in ('north', 'south', 'west', 'east', 'up', 'down'):
        m = material if colored.get(direction) is None else colored[direction]
        u, v = (m % 4) * 4, (m // 4) * 4
        faces[direction] = {'texture': '#body', 'uv': [u + .5, v + .5, u + 3.5, v + 3.5]}
    ELEMENTS.append({'from': start, 'to': end, 'faces': faces})


box([.75, .08, .68], [15.25, 1.18, 13.67], 0, top=1)
box([.94, 0, .85], [15.06, .12, 13.46], 2)
for x in (1.35, 13.8):
    for z in (1.3, 12.1):
        box([x, -.13, z], [x + .85, .01, z + .7], 2)

# Lid, recessed front bezel, glass and split hinges.
box([.89, 1.25, .48], [15.11, 10.77, 1.57], 0)
box([1.13, 1.55, 1.57], [14.87, 10.48, 1.64], 2)
box([1.32, 2.2, 1.64], [14.68, 10.02, 1.66], 9)
for x in (1.3, 11.8):
    box([x, .86, 1.58], [x + 2.9, 1.58, 2.53], 3, top=4)
box([7.89, 10.21, 1.64], [8.14, 10.44, 1.67], 4)
box([13.21, 1.77, 1.64], [14.47, 1.89, 1.67], 10)
box([14.17, 1.86, 1.65], [14.27, 1.96, 1.68], 5)
box([13.1, 8.44, .45], [14.64, 8.64, .48], 6)
box([14.3, 8.57, .43], [14.44, 8.74, .46], 5)

# Keyboard, space bar, TrackPoint, trackpad and red stitched mouse buttons.
box([1.55, 1.17, 2.95], [14.45, 1.21, 9.56], 2)
for row, count in enumerate((14, 14, 14, 13, 12)):
    z = 3.09 + row * 1.15
    for col in range(count):
        x = 1.71 + col * .9 + (row >= 3) * .17
        if row == 4 and 3 <= col < 9:
            continue
        box([x, 1.20, z], [x + .76, 1.36, z + .91], 3, top=1)
box([4.50, 1.20, 7.69], [9.80, 1.36, 8.60], 3, top=1)
box([7.57, 1.34, 6.36], [8.12, 1.59, 6.91], 11, top=5)
box([5.51, 1.19, 10.19], [10.49, 1.23, 12.97], 3)
box([5.71, 1.23, 10.36], [10.29, 1.25, 12.74], 1)
for x, w in ((5.52, 1.95), (7.53, .9), (8.50, 1.97)):
    box([x, 1.22, 9.61], [x + w, 1.30, 10.08], 0)
    box([x + .07, 1.30, 9.94], [x + w - .07, 1.32, 10.02], 5)
box([13.92, 1.19, 2.72], [14.56, 1.26, 3.29], 2)
box([14.17, 1.26, 2.91], [14.31, 1.28, 3.04], 7)
for z in (3.4, 5.55, 7.8):
    box([.72, .43, z], [.76, .86, z + .91], 2)
for z in (3.1, 5.3, 7.45):
    box([15.24, .38, z], [15.27, .79, z + 1.21], 2)
    box([15.27, .44, z + .11], [15.29, .55, z + .92], 4)

display = {
    'firstperson_righthand': {'rotation': [10, -5, -2], 'translation': [-6.25, 7.9, 1.4], 'scale': [.76] * 3},
    'firstperson_lefthand': {'rotation': [10, -5, -2], 'translation': [-6.25, 7.9, 1.4], 'scale': [.76] * 3},
    'thirdperson_righthand': {'rotation': [2, 180, 0], 'translation': [0, 3.4, 6], 'scale': [.62] * 3},
    'thirdperson_lefthand': {'rotation': [2, 180, 0], 'translation': [0, 3.4, 6], 'scale': [.62] * 3},
    'ground': {'translation': [0, 4, 0], 'scale': [.45] * 3},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 2, 0], 'scale': [.9] * 3},
    'gui': {'rotation': [32, -34, 0], 'translation': [1, 3, 0], 'scale': [1.01] * 3},
}
model = {'ambientocclusion': False, 'gui_light': 'front', 'textures': {
    'body': 'pneumatic_hammer:item/thinkpad_material',
    'particle': 'pneumatic_hammer:item/thinkpad_material',
}, 'elements': ELEMENTS, 'display': display}
(ASSETS / 'models/item/thinkpad.json').write_text(json.dumps(model, separators=(',', ':')) + '\n')

material = Image.new('RGBA', (16, 16))
d = ImageDraw.Draw(material)
for i, rgb in enumerate(PALETTE):
    x, y = (i % 4) * 4, (i // 4) * 4
    d.rectangle((x, y, x + 3, y + 3), fill=rgb + (255,))
material.save(ASSETS / 'textures/item/thinkpad_material.png')


def font(size, bold=False):
    family = 'LiberationMono-Bold' if bold else 'LiberationMono-Regular'
    return ImageFont.truetype('/usr/share/fonts/liberation/' + family + '.ttf', size)


def desktop(title, detail, failure=False):
    image = Image.new('RGB', (480, 281), '#121622')
    d = ImageDraw.Draw(image)
    for y in range(281):
        d.line((0, y, 480, y), fill=(18 + y // 16, 22 + y // 20, 34 + y // 16))
    d.polygon([(0, 280), (276, 22), (314, 22), (42, 280)], fill='#222739')
    d.polygon([(37, 280), (307, 22), (350, 22), (80, 280)], fill='#1e283b')
    d.rounded_rectangle((7, 5, 472, 27), 6, fill='#1e2433', outline='#2f3b4e')
    for i in range(3):
        x = 13 + 19 * i
        d.rounded_rectangle((x, 9, x + 15, 23), 3, fill='#75dde4' if i == 0 else '#313b50')
        d.text((x + 5, 10), str(i + 1), font=font(10, True), fill='#152634' if i == 0 else '#98a4bc')
    d.text((181, 11), 'HYPRLAND', font=font(11, True), fill='#81dbe5')
    d.text((380, 11), 'WiFi    BAT', font=font(10), fill='#c5d0e7')
    d.rounded_rectangle((12, 37, 109, 265), 5, fill='#151923', outline='#3d7481')
    d.rectangle((13, 43, 107, 60), fill='#263044')
    d.text((20, 45), 'foot', font=font(11, True), fill='#afcee1')
    for i, line in enumerate(('thinkpad', '~ $ hyprinfo', 'HYPR / tile', 'mock OS', '', '~ $ _')):
        d.text((19, 72 + i * 15), line, font=font(10), fill='#80dcb6' if i in (0, 5) else '#aab4ca')
    d.rounded_rectangle((114, 37, 469, 266), 6, fill='#161c29', outline='#69c1d3', width=2)
    d.rectangle((117, 41, 466, 67), fill='#263243')
    d.rounded_rectangle((127, 48, 148, 61), 3, fill='#dd3046')
    d.polygon([(135, 51), (135, 58), (142, 54)], fill='#fff4f3')
    d.text((157, 48), 'YouTube', font=font(13, True), fill='#e8f0f9')
    d.rectangle((119, 70, 464, 252), fill='#080e16')
    d.text((292, 152), title, anchor='mm', font=font(23, True), fill='#ffc0af' if failure else '#bfedf2')
    d.text((292, 181), detail, anchor='mm', font=font(12), fill='#86a4bd')
    return image


folder = ASSETS / 'textures/thinkpad'
folder.mkdir(exist_ok=True)
desktop('YouTube', '/thinkpad play <url>').save(folder / 'desktop.png')
desktop('Buffering...', 'Preparing the video stream').save(folder / 'loading.png')
desktop('Video unavailable', 'Check the relay and URL', True).save(folder / 'failed.png')
