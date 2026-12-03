"""Render the dedicated sticker atlas from the country-flags SVG archive and the USSR flag."""
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
from PIL import Image, ImageOps
import json
import re
import subprocess
import sys

out = Path(__file__).parent / 'src/main/resources/assets/pneumatic_hammer'
columns, rows, width, height = 16, 32, 128, 96

def svg_to_image(svg, limit_width, limit_height):
    raster = subprocess.run(['rsvg-convert', '--keep-aspect-ratio', '-w', str(limit_width), '-h', str(limit_height)],
                            input=svg, stdout=subprocess.PIPE, check=True).stdout
    return Image.open(BytesIO(raster)).convert('RGBA')

with ZipFile(sys.argv[1]) as archive:
    manifest_path = next(name for name in archive.namelist() if name.endswith('/countries.json'))
    names = {code.lower(): name for code, name in json.loads(archive.read(manifest_path)).items()}
    prefix = manifest_path.removesuffix('countries.json') + 'svg/'
    paths = {Path(path).stem: path for path in archive.namelist() if path.startswith(prefix) and path.endswith('.svg')}
    assert len(set(names) - set(paths)) == 0, 'Country archive is incomplete'
    extra = {'gb-eng': 'England', 'gb-nir': 'Northern Ireland', 'gb-sct': 'Scotland', 'gb-wls': 'Wales',
             'eu': 'European Union', 'xk': 'Kosovo'}
    flags = [(code, names.get(code) or extra.get(code) or code.upper(), archive.read(path))
             for code, path in sorted(paths.items()) if re.fullmatch(r'[a-z]{2}(?:-[a-z]{3})?', code)]

ussr = Path(sys.argv[2]).read_bytes()
flags.append(('su', 'Soviet Union', ussr))
manifest=out/'flag-stickers.json'
if manifest.exists():
    previous=[entry['code'] for entry in json.loads(manifest.read_text())]
    indexed={flag[0]:flag for flag in flags}
    assert set(previous)<=indexed.keys(), 'Keep old flag IDs available when refreshing the source archive'
    flags=[indexed.pop(code) for code in previous]+list(indexed.values())
assert len(flags) <= columns*rows
assert len({code for code, _, _ in flags}) == len(flags)
atlas = Image.new('RGBA', (columns*width, rows*height))
for index, (_, _, svg) in enumerate(flags):
    image = svg_to_image(svg, width-6, height-6)
    image = ImageOps.contain(image, (width-6, height-6), Image.Resampling.LANCZOS)
    x = index % columns * width + (width-image.width)//2
    y = index // columns * height + (height-image.height)//2
    atlas.paste(image, (x, y))
(out/'textures/stickers').mkdir(parents=True, exist_ok=True)
atlas.save(out/'textures/stickers/flags_atlas.png', optimize=True)
manifest.write_text(json.dumps(
    [{'code': code, 'name': name} for code, name, _ in flags], indent=2, ensure_ascii=False)+'\n')
(out/'textures/gui').mkdir(parents=True, exist_ok=True)
overlay = svg_to_image(ussr, 600, 300)
overlay.resize((600,300),Image.Resampling.LANCZOS).save(out/'textures/gui/soviet_flag.png')
print(f'Rendered {len(flags)} flag designs')

from sticker_vinyl_coverage import regenerate
regenerate()
