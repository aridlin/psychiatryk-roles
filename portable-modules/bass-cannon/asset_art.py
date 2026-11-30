"""Generate the remaining pixel textures for sparks and captured sound samples."""
from pathlib import Path
from PIL import Image, ImageDraw

root = Path(__file__).parent / 'src/main/resources/assets/psychiatryk_bass'
ink = '#141d25'
steel = '#394854'
edge = '#81949b'
teal = '#4fd3bd'
sand = '#d7a05a'

def save(name, pixels):
    image = Image.new('RGBA', (16, 16))
    pixels(ImageDraw.Draw(image))
    image.save(root/'textures'/f'{name}.png')

def case(draw):
    draw.rectangle((0, 0, 15, 15), steel)
    draw.rectangle((0, 0, 15, 15), outline=ink)
    draw.line((1, 1, 14, 1), fill=edge)
    draw.line((1, 14, 14, 14), fill=teal)
    draw.rectangle((3, 4, 12, 11), fill=ink)
    for x in range(4, 13, 2):
        draw.line((x, 5, x, 10), fill=steel)
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        draw.point((x, y), fill=sand)

def waveform(draw, frame):
    draw.ellipse((1, 2, 14, 13), fill='#12242c', outline='#4c998e')
    for x, amplitude in enumerate([1, 2, 5, 3, 1, 4, 2, 3, 1], 3):
        amplitude = (amplitude + frame + x % 2) % 5
        draw.line((x, 7-amplitude, x, 8+amplitude), fill='#a4ffe1' if x % 2 else teal)
    draw.point((13, 3), fill=sand)

save('block/case', case)
sample = Image.new('RGBA',(16,64))
for frame in range(4):
    tile = Image.new('RGBA', (16,16))
    waveform(ImageDraw.Draw(tile), frame)
    sample.paste(tile,(0,frame*16))
sample.save(root/'textures/item/sample.png')
(root/'textures/item/sample.png.mcmeta').write_text('{"animation":{"frametime":3,"interpolate":false}}\n')
