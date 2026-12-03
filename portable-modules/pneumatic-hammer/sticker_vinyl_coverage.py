"""Record which squeegee cells intersect the printed artwork on each sticker."""
from pathlib import Path
import json
from PIL import Image

root=Path(__file__).parent/'src/main/resources/assets/pneumatic_hammer'
textures=root/'textures/stickers'
cols, tile_w, tile_h, page=16,128,96,512
rows,cells=6,8

def coverage(image,index):
    x,y=index%cols*tile_w,index//cols*tile_h
    sticker=image.crop((x,y,x+tile_w,y+tile_h))
    mask=0
    for row in range(rows):
        for cell in range(cells):
            sample=sticker.crop((cell*tile_w//cells,row*tile_h//rows,
                                 (cell+1)*tile_w//cells,(row+1)*tile_h//rows))
            if sample.getextrema()[1]>=96:
                mask|=1<<(row*cells+cell)
    return mask

def masks(path,count):
    with Image.open(path) as image:
        alpha=image.getchannel('A')
        return [coverage(alpha,i) for i in range(count)]

def regenerate():
    regular_size=(80+len(json.loads((root/'sticker-batches.json').read_text())))*8
    flags_size=len(json.loads((root/'flag-stickers.json').read_text()))
    regular=[]
    for start in range(0,regular_size,page):
        regular.extend(masks(textures/f'atlas_{start//page}.png',min(page,regular_size-start)))
    flags=masks(textures/'flags_atlas.png',flags_size)
    assert all(regular) and all(flags)
    (root/'vinyl-coverage.json').write_text(json.dumps({'regular':regular,'flags':flags},separators=(',',':'))+'\n')


if __name__=='__main__':
    regenerate()
