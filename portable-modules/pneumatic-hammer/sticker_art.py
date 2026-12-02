"""Build a runtime atlas from the original ImageGen sticker art."""
from pathlib import Path
import math
import re
from PIL import Image, ImageDraw, ImageFont, ImageOps

ROOT=Path(__file__).parent
ART=ROOT/'src/main/resources/assets/pneumatic_hammer/textures/item'
NAMES=re.findall(r'"([^"]+)"',(ROOT/'src/main/java/pl/aridlin/hammer/StickerCatalog.java').read_text().split('List.of(',1)[1].split(');',1)[0])
W,H,COLS,VARIANTS=128,96,16,8
source=Image.open(ROOT/'sticker-print-originals.png').convert('RGBA')
assert source.size==(1120,1792) and len(NAMES)==56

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
    if index>=12:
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

atlas=Image.new('RGBA',(COLS*W,math.ceil(len(NAMES)*VARIANTS/COLS)*H))
for i in range(len(NAMES)):
    for v in range(VARIANTS):
        n=i*VARIANTS+v
        atlas.paste(art(i,v),((n%COLS)*W,(n//COLS)*H))
decal_textures=ART.parent/'stickers'
decal_textures.mkdir(exist_ok=True)
atlas.save(decal_textures/'atlas.png',optimize=True)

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
