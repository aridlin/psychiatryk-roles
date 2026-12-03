"""Build a runtime atlas from the original ImageGen sticker art."""
from pathlib import Path
import math
import json
import re
from random import Random
from PIL import Image, ImageDraw, ImageFont, ImageOps, ImageChops

ROOT=Path(__file__).parent
ART=ROOT/'src/main/resources/assets/pneumatic_hammer/textures/item'
NAMES=re.findall(r'"([^"]+)"',(ROOT/'src/main/java/pl/aridlin/hammer/StickerCatalog.java').read_text().split('List.of(',1)[1].split(');',1)[0])
W,H,COLS,VARIANTS,ROWS=128,96,16,8,32
source=Image.open(ROOT/'sticker-print-originals.png').convert('RGBA')
assert source.size==(1120,1792) and len(NAMES)==80
batches=json.loads((ART.parent.parent/'sticker-batches.json').read_text())
batch_tiles=Image.open(ROOT/'sticker-batch-originals.png').convert('RGBA')
assert batch_tiles.size==(10*W,math.ceil(len(batches)/10)*H)

def fit(icon,width,height):
    return ImageOps.contain(icon.crop(icon.getbbox()),(width,height),Image.Resampling.LANCZOS)

wordmarks = [
    ("lessa", "SILLY", "#d1271f", "#fff9e6", "LiberationSans-BoldItalic"),
    ("KUKIRIN", "SERVICE DEPT.", "#211f1a", "#f79a35", "LiberationSans-Bold"),
    ("BARKA FM", "91.37 FM", "#070e13", "#f2f1e2", "LiberationMono-Bold"),
    ("Wieśniuk", "& Sons", "#e7d6a4", "#2b2118", "LiberationSerif-BoldItalic"),
    ("VOID DOOR", "CO.", "#e7d8f6", "#321645", "LiberationSans-Bold"),
    ("RIVET", "WORKS", "#a9b5b7", "#152c36", "LiberationSans-BoldItalic"),
    ("NO STEP", "", "#e7bb24", "#282021", "LiberationSans-Bold"),
    ("LOANER", "TOOL", "#e8dbc4", "#9d2b29", "LiberationMono-Bold"),
    ("HOLD MY", "BIRCH", "#e1ece0", "#1f6039", "LiberationSerif-Bold"),
    ("INSPECTED", "BY NOBODY", "#33233f", "#edc9e6", "LiberationSans-BoldItalic"),
    ("DO NOT", "LICK", "#efeada", "#be2f22", "LiberationSans-Bold"),
    ("VERY PRECISE", "ESTIMATES", "#1b3754", "#e8eefa", "LiberationMono-Bold"),
    ("HEAVY", "EQUIPMENT", "#ecd25c", "#241e19", "LiberationSans-Bold"),
    ("TWO-PERSON", "JOB", "#d56331", "#fff2dd", "LiberationSans-Bold"),
    ("TIME IS", "FAKE", "#efdae0", "#53364d", "LiberationSerif-BoldItalic"),
    ("QUALITY", "CONTROL", "#deece8", "#254651", "LiberationMono-Bold"),
    ("SPARE", "GRIP", "#723476", "#f7e9bc", "LiberationSans-BoldItalic"),
    ("IT COMPILES", "", "#222535", "#afbff7", "LiberationMono-Bold"),
    ("NO REPRO", "", "#db6f38", "#271d29", "LiberationSans-BoldItalic"),
    ("GIT BLAME", "", "#f2dfbd", "#52386a", "LiberationMono-Bold"),
    ("WORKS ON", "MY MACHINE", "#d9ee9e", "#28422a", "LiberationMono-Bold"),
    ("MAIN", "BRANCH", "#274871", "#e7f8e9", "LiberationSans-Bold"),
    ("DARK", "MODE", "#171626", "#dbacd7", "LiberationSerif-BoldItalic"),
    ("REEF", "FILTER", "#f0efd8", "#2d6d74", "LiberationSans-Bold"),
    ("OVEN", "RATED", "#9d3e2e", "#ffe4aa", "LiberationSans-Bold"),
    ("BRAMBLE", "GUARD", "#dde6a7", "#405730", "LiberationSerif-Bold"),
    ("FROST", "LINING", "#d0e7f2", "#2a426b", "LiberationSans-Bold"),
    ("IMPACT", "SHELL", "#fabb36", "#413123", "LiberationSans-BoldItalic"),
    ("SPARK", "SHIELD", "#4d3580", "#ebd573", "LiberationSans-Bold"),
    ("SEARCH", "LIGHT", "#e7e7b6", "#435036", "LiberationSans-BoldItalic"),
    ("COLD", "TAG", "#135473", "#d5effe", "LiberationSans-Bold"),
    ("SHOCK", "ABSORBER", "#282439", "#f0a760", "LiberationSans-BoldItalic"),
    ("SEGFAULT", "", "#47629e", "#faf1e6", "LiberationMono-Bold"),
    ("ROLLBACK", "", "#785237", "#f0e2c2", "LiberationSans-BoldItalic"),
    ("DO NOT", "REBASE", "#ffcb81", "#743b2f", "LiberationSans-Bold"),
    ("KERNEL", "PANIC", "#d85e46", "#fffbe1", "LiberationMono-Bold"),
    ("TILING", "UNION", "#152b33", "#a9e3dd", "LiberationSans-Bold"),
    ("RED DOT", "LABS", "#a52335", "#f4e3e1", "LiberationSans-BoldItalic"),
    ("RETIRED", "PROTOTYPE", "#e8d6cc", "#312b44", "LiberationMono-Bold"),
    ("LOW BATTERY", "SOCIETY", "#292d44", "#dbd8ee", "LiberationSans-BoldItalic"),
]
cc0 = ["heavy","players","hourglass","pen_paper"]

def font_for(family,size):
    return ImageFont.truetype('/usr/share/fonts/liberation/'+family+'.ttf',size)

def wordmark(index,variant):
    top, bottom, paper, ink, family=wordmarks[index]
    if variant % 2:
        paper, ink=ink, paper
    tile=Image.new('RGBA',(W,H))
    d=ImageDraw.Draw(tile)
    if index in (0,1,6,7,10,12,13):
        d.rounded_rectangle((2,15,125,81),5,fill=paper,outline=ink,width=2)
        d.rounded_rectangle((7,20,120,76),2,outline=ink,width=1)
    elif index in (3,8,14):
        d.ellipse((2,8,125,88),fill=paper,outline=ink,width=3)
    elif index in (2,4,9,15):
        d.polygon([(9,14),(113,14),(125,26),(125,80),(18,80),(2,67),(2,26)],fill=paper,outline=ink,width=3)
    else:
        d.rectangle((3,19,124,77),fill=paper,outline=ink,width=3)
        for corner in (9,118):
            d.ellipse((corner-2,22,corner+2,26),fill=ink)
    offset=0
    if 12 <= index < 16:
        icon=Image.open(ROOT/'sticker-cc0'/f'{cc0[index-12]}.png').convert('RGBA')
        icon=fit(icon,31,34)
        tint=Image.new('RGBA',icon.size,ink)
        tint.putalpha(icon.getchannel('A'))
        tile.alpha_composite(tint,(11,48-icon.height//2))
        offset=17
    sizes=range(42 if index==0 else 31,8,-1)
    for sz in sizes:
        f=font_for(family,sz)
        if f.getlength(top)<=104-offset*2: break
    d.text((64+offset,44 if not bottom else 36),top,fill=ink,font=f,anchor='mm')
    if bottom:
        f=font_for('LiberationSans-Bold',13 if index<12 else 10)
        d.text((64+offset,63),bottom,fill=ink,font=f,anchor='mm')
    if index in (7,9,11,15):
        # Uneven little ink spots give the stamp cuts a different finish from printed graphics.
        for n in range(26):
            x=8+(n*31+index*11)%112
            y=23+(n*17)%47
            if (n+index)%3==0: d.point((x,y),fill=paper)
    return tile

def art(i,variant):
    if i>=len(NAMES):
        index=i-len(NAMES)
        x,y=index%10*W,index//10*H
        icon=batch_tiles.crop((x,y,x+W,y+H))
        if variant%2:
            tinted=Image.new('RGBA',icon.size,['#e7cc99','#cbd7eb','#e9c2de','#aee0e3'][variant//2])
            mixed=Image.blend(icon,tinted,.16)
            mixed.putalpha(icon.getchannel('A'))
            icon=mixed
        return icon
    if i>=40:
        return wordmark(i-40,variant)
    x=i%5*224
    y=i//5*224
    icon=source.crop((x,y,x+224,y+224))
    tile=Image.new('RGBA',(W,H))
    if i==2:
        # Keep the commissioned maker's mark exact while using the generated illustration.
        d=ImageDraw.Draw(tile)
        d.rounded_rectangle((2,6,125,89),9,fill='#f9ecc7',outline='#583429',width=3)
        icon=fit(icon,47,51)
        tile.alpha_composite(icon,(7,21))
        f=ImageFont.truetype('/usr/share/fonts/liberation/LiberationSans-Bold.ttf',7)
        for k,t in enumerate(("THIS SWORD WAS","MADE BY DWARFS","WITH AUTISM","THAT'S HOW YOU","KNOW IT'S GOOD")):
            d.text((86,27+k*9),t,fill='#362527',font=f,anchor='mm')
    else:
        icon=fit(icon,W-9,H-7)
        if variant%2:
            alpha=icon.getchannel('A')
            tinted=Image.new('RGBA',icon.size,['#e7cc99','#cbd7eb','#e9c2de','#aee0e3'][variant//2])
            mixed=Image.blend(icon,tinted,.12 if i==0 else .19)
            mixed.putalpha(alpha)
            icon=mixed
        tile.alpha_composite(icon,((W-icon.width)//2,(H-icon.height)//2))
    return tile

def material_pattern(finish):
    layer=Image.new('RGBA',(W,H))
    draw=ImageDraw.Draw(layer)
    if finish==1:
        random=Random(311)
        for y in range(H):
            draw.line((0,y,W,y),fill=(227,236,245,random.randrange(5,20)))
    elif finish==2:
        random=Random(692)
        for _ in range(310):
            x=random.randrange(W); y=random.randrange(H)
            tint=random.choice([(255,252,239),(219,214,250),(208,237,254)])
            draw.point((x,y),fill=(*tint,random.randrange(18,77)))
    elif finish==3:
        for x in range(-H,W):
            rgb=tuple(round(176+79*math.sin(x*.062+j*2.094)) for j in range(3))
            draw.line((x,H,x+H,0),fill=(*rgb,108))
    return layer

PATTERNS={finish:material_pattern(finish) for finish in range(1,4)}

def finish_tile(tile,finish):
    if finish==0:
        return tile
    alpha=tile.getchannel('A')
    pattern=PATTERNS[finish].copy()
    pattern.putalpha(ImageChops.multiply(alpha,pattern.getchannel('A')))
    result=Image.alpha_composite(tile,pattern)
    result.putalpha(alpha)
    return result

def reflection_tile(tile,finish,seed):
    mask=Image.new('RGBA',(W,H))
    if finish==1:
        mask.paste((247,250,255,255),(0,0,W,H))
    elif finish==2:
        draw=ImageDraw.Draw(mask)
        random=Random(1117+seed//VARIANTS)
        for _ in range(220):
            x,y=random.randrange(W),random.randrange(H)
            rgb=random.choice([(255,246,226),(218,231,255),(255,234,244),(240,249,255)])
            strength=random.randrange(130,256)
            draw.point((x,y),fill=(*rgb,strength))
            if strength>233:
                draw.point((x+1,y),fill=(*rgb,115))
                draw.point((x,y+1),fill=(*rgb,105))
    mask.putalpha(ImageChops.multiply(tile.getchannel('A'),mask.getchannel('A')))
    return mask

count=(len(NAMES)+len(batches))*VARIANTS
decal_textures=ART.parent/'stickers'
decal_textures.mkdir(exist_ok=True)
page_size=ROWS*COLS
for page in range(math.ceil(count/page_size)):
    atlas=Image.new('RGBA',(COLS*W,ROWS*H))
    reflection=Image.new('RGBA',(COLS*W,ROWS*H))
    for absolute in range(page*page_size,min((page+1)*page_size,count)):
        cell=absolute%page_size
        variant=absolute%VARIANTS
        original=art(absolute//VARIANTS,variant)
        tile=finish_tile(original,variant//2)
        point=((cell%COLS)*W,(cell//COLS)*H)
        atlas.paste(tile,point)
        if variant//2 in (1,2):
            reflection.paste(reflection_tile(original,variant//2,absolute),point)
    reflection.save(decal_textures/f'reflection_{page}.png',optimize=True)
    atlas.save(decal_textures/f'atlas_{page}.png',optimize=True)

for item in ('sticker_sheet','sticker_scraper','loose_sticker'):
    image=Image.new('RGBA',(32,32))
    d=ImageDraw.Draw(image)
    if item=='sticker_sheet':
        d.polygon([(5,26),(8,4),(27,3),(26,26),(21,30),(5,30)],fill='#f9eddb',outline='#655a50',width=2)
        for x,y,color in [(10,9,'#f37844'),(18,8,'#59aa9e'),(12,17,'#504771'),(19,22,'#bb496c')]:
            d.rounded_rectangle((x,y,x+6,y+4),1,fill=color)
    elif item=='sticker_scraper':
        d.polygon([(5,28),(3,25),(16,13),(20,17),(8,31)],fill='#a74a28',outline='#3a2a27',width=2)
        d.polygon([(13,14),(15,8),(22,1),(29,8),(21,18),(17,19)],fill='#c1d2d6',outline='#3d5362',width=2)
        d.line((21,3,26,8),fill='#f1f8f3',width=2)
    else:
        d.rounded_rectangle((5,8,27,24),5,fill='#fff0d6',outline='#b8a190',width=2)
    image.save(ART/f'{item}.png')
