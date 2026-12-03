from pathlib import Path
import copy
import json
import random
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parent / 'src/main/resources'
asset = root / 'assets/pneumatic_hammer'
textures = asset / 'textures/item'
models = asset / 'models/item'
for folder in (textures, models, asset / 'lang', root / 'data/pneumatic_hammer/recipe'):
    folder.mkdir(parents=True, exist_ok=True)

materials = {
    'steel': (68, 79, 89),
    'trim': (141, 158, 162),
    'head': (33, 43, 50),
    'paint': (204, 140, 48),
    'grip': (45, 33, 32),
    'copper': (181, 96, 53),
    'glass': (96, 171, 161),
    'hazard': (243, 184, 70),
    'handle': (161, 55, 38),
    'white': (231, 232, 196),
}
for j, (material, color) in enumerate(materials.items()):
    rng = random.Random(220 + j)
    image = Image.new('RGB', (16, 16), color)
    for y in range(16):
        for x in range(16):
            delta = rng.randint(-6, 7) + (9 if y < 4 else -9 if y > 12 else 0)
            if material == 'hazard' and (x + y) % 10 >= 5:
                pix = tuple(channel + delta for channel in (33, 34, 37))
            else:
                pix = tuple(channel + delta for channel in color)
            image.putpixel((x, y), tuple(max(0, min(255, channel)) for channel in pix))
    detail = ImageDraw.Draw(image)
    if material in ('paint', 'head', 'trim', 'steel', 'copper'):
        for x in (2, 12):
            detail.line((x, 2, x+1, 2), fill=tuple(min(255, channel+19) for channel in color))
        detail.line((1, 15, 14, 15), fill=tuple(max(0, channel-24) for channel in color))
    if material == 'grip':
        for y in range(1, 16, 3):
            detail.line((0, y, 15, y), fill=(30, 24, 24))
    if material == 'glass':
        detail.rectangle((0,0,15,15), outline=(38,76,79))
        detail.line((2, 5, 5, 2), fill=(173, 227, 207))
        detail.line((3, 13, 10, 6), fill=(124,201,191))
    image.save(textures / f'{material}.png')

paint = Image.open(textures / 'paint.png').convert('RGBA')
for y in range(paint.height):
    for x in range(paint.width):
        r, g, b, alpha = paint.getpixel((x, y))
        neutral = min(255, round((.24 * r + .63 * g + .13 * b) * 1.58))
        paint.putpixel((x, y), (neutral, neutral, neutral, alpha))
paint.save(textures / 'paint_dyeable.png')

def cuboid(material, start, end, up=None, side=None):
    return {
        'from': start, 'to': end,
        'faces': {face: {'uv': [0, 0, 16, 16], 'texture': f'#{(up if face == "up" else side if face in ("east", "west") else None) or material}'}
                  for face in ('down', 'up', 'north', 'south', 'west', 'east')},
    }

pieces = [
    ('head', (6.4,-15.5,6.4),(9.6,-13.3,9.6)),
    ('trim', (6.7,-13.4,6.7),(9.3,-12.9,9.3)),
    ('grip', (6.8,-13.0,6.8),(9.2,-9.3,9.2)),
    ('steel',(7,-9.4,7),(9,10.5,9)),
    ('grip',(6.8,-4.6,6.8),(9.2,1.4,9.2)),
    ('trim',(6.55,1.4,6.55),(9.45,2.2,9.45)),
    ('paint',(6.55,5,6.55),(9.45,7.1,9.45)),
    ('head',(5.8,8.0,5.9),(10.2,9.1,10.1)),
    ('steel',(5.0,9.1,5.4),(11.0,15.0,10.6)),
    ('paint',(4.8,9.55,5.1),(11.2,14.1,10.9)),
    ('hazard',(4.65,11.1,5.0),(4.83,13.0,11.0)),
    ('head',(4.85,14.1,5.3),(11.15,15.1,10.7)),
    ('trim',(5.45,15.05,5.6),(10.55,16.1,10.4)),
    ('steel',(6.2,16,6.2),(9.8,23.8,9.8)),
    ('trim',(6.65,16.6,6.05),(9.35,23.0,6.65)),
    ('copper',(5.25,13.65,8.6),(6.0,21.0,9.45)),
    ('copper',(5.25,20.8,8.6),(8.9,21.55,9.45)),
    ('copper',(8.2,21.0,8.6),(8.9,25.2,9.45)),
    ('trim',(4.95,13.7,8.4),(6.24,14.3,9.65)),
    ('trim',(5.0,20.3,8.35),(6.25,21.55,9.70)),
    ('head',(6.1,22.65,6.25),(9.9,24.3,9.75)),
    ('trim',(6.05,24.05,6.05),(9.95,25.1,9.95)),
    ('head',(-.1,24.9,4.9),(16.1,30.4,11.1)),
    ('paint',(2.0,24.65,4.6),(14.0,30.75,11.4)),
    ('paint',(3.55,30.7,5.1),(12.45,31.7,10.9)),
    ('steel',(6,31.65,6.2),(10,32,9.8)),
    ('hazard',(3.1,25.5,4.5),(5.95,29.9,4.64)),
    ('hazard',(10.05,25.5,11.36),(12.9,29.9,11.5)),
    ('trim',(-.24,24.55,4.38),(1.95,30.85,11.62)),
    ('trim',(14.05,24.55,4.38),(16.24,30.85,11.62)),
    ('head',(-1.0,25.1,4.9),(-.20,30.3,11.1)),
    ('head',(16.2,25.1,4.9),(17.0,30.3,11.1)),
    ('steel',(-1.24,25.6,5.40),(-.97,29.8,10.6)),
    ('steel',(16.97,25.6,5.40),(17.24,29.8,10.6)),
    ('head',(6.2,26.0,4.49),(9.8,30.1,4.6)),
    ('trim',(6.6,26.4,4.31),(9.4,29.7,4.52)),
    ('glass',(6.9,26.7,4.21),(9.1,29.38,4.33)),
    ('white',(7.90,27.10,4.17),(8.14,28.87,4.22)),
    ('white',(7.45,27.08,4.17),(8.61,27.31,4.22)),
    ('head',(10.95,11.5,7.0),(11.55,13.5,9.0)),
    ('trim',(11.52,11.85,7.35),(12.05,13.15,8.65)),
]
display = {
    'thirdperson_righthand': {'rotation':[8,-88,-6], 'translation':[0,3.2,1.4], 'scale':[1.0,1.0,1.0]},
    'thirdperson_lefthand': {'rotation':[8,88,6], 'translation':[0,3.2,1.4], 'scale':[1.0,1.0,1.0]},
    'firstperson_righthand': {'rotation':[8,-32,27], 'translation':[-1,3.4,0], 'scale':[.65,.65,.65]},
    'firstperson_lefthand': {'rotation':[8,32,-27], 'translation':[-1,3.4,0], 'scale':[.65,.65,.65]},
    'gui': {'rotation':[22,136,-38], 'translation':[1,-1.2,0], 'scale':[.49,.49,.49]},
    'ground': {'rotation':[0,0,30], 'translation':[0,2,0], 'scale':[.34,.34,.34]},
    'fixed': {'rotation':[0,180,-30], 'translation':[0,0,0], 'scale':[.45,.45,.45]},
}
palette = {name:f'pneumatic_hammer:item/{name}' for name in materials}
palette['particle'] = palette['steel']
base = {'textures': palette, 'display': display, 'elements': [cuboid(*piece) for piece in pieces]}
crank = {'textures': palette, 'elements': [cuboid(*piece) for piece in [
    ('steel',(11.95,12.04,7.48),(12.90,12.96,8.52)),
    ('trim',(12.8,11.94,7.60),(13.45,15.43,8.40)),
    ('steel',(13.35,14.73,7.49),(15.7,15.56,8.51)),
    ('handle',(14.15,14.43,7.20),(15.87,15.84,8.80)),
    ('head',(15.87,14.60,7.36),(16.13,15.69,8.64)),
]]}
dyed = copy.deepcopy(base)
dyed['textures']['paint'] = 'pneumatic_hammer:item/paint_dyeable'
for piece in dyed['elements']:
    for face in piece['faces'].values():
        if face['texture'] == '#paint':
            face['tintindex'] = 0
base['overrides'] = [{'predicate': {'pneumatic_hammer:dyed': 1}, 'model': 'pneumatic_hammer:item/hammer_dyed'}]
for name,data in [('hammer',base), ('hammer_crank',crank), ('hammer_dyed',dyed)]:
    (models/f'{name}.json').write_text(json.dumps(data, separators=(',', ':')) + '\n')
translations = {
    'en_us': ['Pneumatic Hammer','Hold Use to crank up the pressure','Attack at full pressure to swing','Build pressure before swinging'],
    'pl_pl': ['Młot pneumatyczny','Przytrzymaj Użyj, aby kręcić korbą','Zaatakuj przy pełnym ciśnieniu','Najpierw nabij ciśnienie'],
}
for language, labels in translations.items():
    (asset/'lang'/f'{language}.json').write_text(json.dumps(dict(zip(
        ['item.pneumatic_hammer.hammer', 'pneumatic_hammer.charge_hint', 'pneumatic_hammer.attack_hint', 'pneumatic_hammer.low_pressure'],
        labels, strict=True)), ensure_ascii=False, indent=2)+'\n')
recipe = {'type':'minecraft:crafting_shaped', 'category':'equipment', 'pattern':['IPI','CBI',' K '],
          'key':{slot:{'item':item} for slot,item in zip('IPCBK',[
              'minecraft:iron_block','minecraft:piston','minecraft:copper_ingot','minecraft:breeze_rod','minecraft:chain'
          ], strict=True)}, 'result':{'id':'pneumatic_hammer:hammer','count':1}}
(root/'data/pneumatic_hammer/recipe/hammer.json').write_text(json.dumps(recipe, indent=2)+'\n')
