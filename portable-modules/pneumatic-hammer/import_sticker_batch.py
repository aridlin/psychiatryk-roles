"""Append individual sticker art and its audited metadata without changing existing IDs."""
from collections import Counter
import argparse
import io
import json
from pathlib import Path
from zipfile import ZipFile
from PIL import Image, ImageOps

ROOT = Path(__file__).parent
MANIFEST = ROOT / 'src/main/resources/assets/pneumatic_hammer/sticker-batches.json'
TILES = ROOT / 'sticker-batch-originals.png'
WIDTH, HEIGHT, COLUMNS = 128, 96, 10
FIELDS = ('id', 'display_name', 'lettering', 'tier', 'effect', 'trigger', 'equipment_slot', 'source_credit')


def import_batches(batches):
    catalog = json.loads(MANIFEST.read_text())
    known = {entry['id'] for entry in catalog}
    art = []
    for manifest, archive in batches:
        table = json.loads(manifest.read_text())
        rows = table if isinstance(table, list) else table.get('stickers', table.get('entries'))
        if Counter(row['tier'] for row in rows) != {'cosmetic': 17, 'utility': 2, 'strong': 1}:
            raise ValueError(f'{manifest.name} needs 17 cosmetic, 2 utility and 1 strong design')
        with ZipFile(archive) as zip_file:
            files = {Path(name).name: name for name in zip_file.namelist() if name.endswith('.png')}
            for row in rows:
                if row['id'] in known:
                    raise ValueError(f'Duplicate sticker ID: {row["id"]}')
                filename = next(row[key] for key in ('png_in_zip', 'png', 'individual_png', 'file') if key in row)
                with Image.open(io.BytesIO(zip_file.read(files[filename]))) as original:
                    image = original.convert('RGBA')
                alpha = image.getchannel('A')
                if alpha.getextrema() != (0, 255):
                    raise ValueError(f'{filename} needs a transparent background and opaque art')
                art.append(ImageOps.contain(image.crop(alpha.getbbox()), (WIDTH - 5, HEIGHT - 5), Image.Resampling.LANCZOS))
                known.add(row['id'])
        catalog.extend({key: row.get(key) for key in FIELDS} for row in rows)

    height = (len(catalog) + COLUMNS - 1) // COLUMNS * HEIGHT
    output = Image.new('RGBA', (COLUMNS * WIDTH, height))
    with Image.open(TILES) as original:
        output.alpha_composite(original.convert('RGBA'))
    for i, image in enumerate(art, len(catalog) - len(art)):
        x = i % COLUMNS * WIDTH + (WIDTH - image.width) // 2
        y = i // COLUMNS * HEIGHT + (HEIGHT - image.height) // 2
        output.alpha_composite(image, (x, y))
    output.save(TILES, optimize=True)
    MANIFEST.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + '\n')
    print(f'Added {len(art)} designs. Imported total: {len(catalog)}.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--batch', metavar=('MANIFEST', 'ARCHIVE'), nargs=2, action='append', type=Path, required=True)
    import_batches(parser.parse_args().batch)
