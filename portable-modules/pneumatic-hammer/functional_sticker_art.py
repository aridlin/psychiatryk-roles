"""Generate the printable functional sticker textures and their flat block models."""
import json
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

BASE = Path(__file__).parent / 'src/main/resources'
ASSET = BASE / 'assets/pneumatic_hammer'
DATA = BASE / 'data/pneumatic_hammer'
FONT = '/usr/share/fonts/noto/NotoSans-Bold.ttf'
W = 256

# Name, legends, stock, ink, and the ingredient that gives the sticker its effect.
DESIGNS = {
    'crossing_line': ('Do Not Cross This Line', ('DO NOT CROSS', 'THIS LINE'), '#ffd034', '#292522', 'iron_bars'),
    'magma_sticker': ('Hot Surface Sticker', ('HOT', 'SURFACE'), '#361d20', '#ffa383', 'magma_cream'),
    'torch_sticker': ('Torch Sticker', ('LAMP',), '#ffc267', '#54252d', 'torch'),
    'ice_sticker': ('Low Friction Sticker', ('SLIPPERY',), '#d5f3ff', '#205573', 'packed_ice'),
    'grip_sticker': ('Grip Sticker', ('GRIP', 'ZONE'), '#21312c', '#c8f480', 'leather'),
    'boost_sticker': ('Accelerator Sticker', ('BOOST',), '#c9f750', '#233921', 'powered_rail'),
    'bounce_sticker': ('Bounce Sticker', ('BOUNCE',), '#ebafef', '#562356', 'slime_ball'),
    'cushion_sticker': ('Landing Pad Sticker', ('LAND', 'HERE'), '#4c4a69', '#eacbff', 'white_wool'),
    'switch_sticker': ('Pressure Switch Sticker', ('PRESS',), '#e3e1d9', '#b3462c', 'stone_pressure_plate'),
    'climb_sticker': ('Climbing Sticker', ('CLIMB',), '#256282', '#d2f9f4', 'ladder'),
}

def dump(path, payload):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + '\n')

def font_for(text, limit, start):
    for size in range(start, 7, -1):
        font = ImageFont.truetype(FONT, size)
        if font.getlength(text) <= limit:
            return font
    raise ValueError(text)

def arrow(draw, ink, x, y, size):
    draw.polygon([(x,y-size),(x-size,y),(x-size*.36,y),(x-size*.36,y+size),
                  (x+size*.36,y+size),(x+size*.36,y),(x+size,y)], fill=ink)

def label(draw, words, x, y, width, size, color):
    draw.text((x,y),words,font=font_for(words,width,size),fill=color,anchor='mm')

def texture(name, words, stock, ink, pressed=False):
    image = Image.new('RGBA',(W,W))
    d = ImageDraw.Draw(image)
    if name == 'crossing_line':
        d.rounded_rectangle((0,90,255,166),4,fill='#14161b',outline='#fff1a7',width=2)
        for x in range(-14,256,22):
            d.polygon(((x,92),(x+9,92),(x+16,101),(x+7,101)),fill=stock)
            d.polygon(((x,155),(x+9,155),(x+16,164),(x+7,164)),fill=stock)
        label(d, 'DO NOT CROSS',128,125,223,31,stock)
        label(d, 'THIS LINE',128,146,170,17,'#fff6d0')
    elif name == 'magma_sticker':
        d.polygon([(128,16),(248,226),(230,242),(26,242),(8,226)],fill='#461a26',outline='#fff1dc',width=5)
        d.polygon([(128,31),(230,213),(26,213)],fill='#f45536')
        for x in range(84,181,24):
            d.line([(x,90),(x-7,116),(x+5,141),(x-3,162)],fill='#ffd98b',width=7)
        label(d,'HOT',128,188,144,54,'#2d1021')
        label(d,'SURFACE',128,226,137,19,'#fff1dc')
    elif name == 'torch_sticker':
        d.ellipse((14,14,242,242),fill='#2b202a',outline='#ffd755',width=6)
        for angle in range(0,360,30):
            a=math.radians(angle)
            d.line((128+71*math.cos(a),116+71*math.sin(a),128+91*math.cos(a),116+91*math.sin(a)),
                fill='#e9a549',width=6)
        d.polygon([(118,172),(111,113),(139,103),(147,147),(133,175)],fill='#915d47')
        d.polygon([(128,53),(154,90),(147,125),(123,136),(102,109),(105,83)],fill='#fe7542')
        d.polygon([(128,80),(143,109),(130,123),(116,110)],fill='#fff6a1')
        label(d,'LAMPLIGHT',128,198,150,26,'#fff3c1')
    elif name == 'ice_sticker':
        d.polygon([(128,7),(248,99),(204,230),(52,230),(8,99)],fill='#263865',outline='#e3faff',width=6)
        d.polygon([(128,22),(230,104),(113,113),(35,90)],fill='#89d6f8')
        d.polygon([(35,90),(113,113),(100,181),(24,114)],fill='#467fb4')
        for y in (119,137,155):
            d.line((71,y,122,y-5,174,y-6),fill='#d8f6ff',width=4)
        label(d,'SLIP!',132,194,163,50,'#f1fbff')
    elif name == 'grip_sticker':
        d.rounded_rectangle((24,12,231,242),40,fill='#183a32',outline='#e5ff86',width=6)
        d.rounded_rectangle((43,27,212,162),28,fill='#39654c')
        for y in range(44,150,22):
            for x in range(52,208,29):
                offset=6 if (y//22)%2 else 0
                d.line([(x+offset,y),(x+offset+9,y+8),(x+offset+18,y)],fill='#dcf77d',width=4)
        label(d,'GRIP',128,193,155,48,'#ecffb3')
        label(d,'TREAD',128,222,140,17,'#a5e57b')
    elif name == 'boost_sticker':
        d.polygon([(128,6),(249,125),(225,125),(225,229),(31,229),(31,125),(7,125)],fill='#253c30',outline='#d7ff70',width=6)
        for y in (91,128,165):
            d.line((68,y+13,128,y-28,188,y+13),fill='#ceff5b',width=17,joint='curve')
        label(d,'BOOST',128,204,150,30,'#f1ffd6')
    elif name == 'bounce_sticker':
        d.ellipse((8,10,247,246),fill='#492365',outline='#ffe2f7',width=6)
        d.ellipse((31,31,224,222),outline='#a267ba',width=3)
        d.arc((59,65,191,167),185,352,fill='#fcb0ec',width=12)
        arrow(d,'#fcb0ec',180,113,20)
        d.line((73,160,119,160,133,145,151,179,174,157,191,157),fill='#fff5a2',width=5,joint='curve')
        label(d,'BOING',128,201,170,37,'#fff3fc')
    elif name == 'cushion_sticker':
        d.polygon([(128,8),(244,67),(244,181),(128,246),(12,181),(12,67)],fill='#413558',outline='#f4ddff',width=5)
        for x in (74,128,182):
            d.line((x,53,x,115),fill='#ffcdb0',width=9)
            d.line((x-14,99,x,115,x+14,99),fill='#ffcdb0',width=7)
        d.rounded_rectangle((42,125,214,158),14,fill='#a593d5',outline='#ede6ff',width=4)
        label(d,'SOFT',128,183,120,31,'#fff1ff')
        label(d,'LANDING',128,206,140,21,'#ead9ff')
    elif name == 'switch_sticker':
        d.polygon([(53,14),(203,14),(242,53),(242,203),(203,242),(53,242),(14,203),(14,53)],
            fill='#252531',outline='#e8cc93',width=6)
        lamp='#ffe9ae' if pressed else '#6b2935'
        d.ellipse((51,42,205,186),fill='#2e1623',outline='#dd8169',width=5)
        d.ellipse((64,43 if pressed else 36,192,168 if pressed else 156),
            fill='#983544' if pressed else '#e84450',outline='#ffa779',width=5)
        label(d,'PRESS',128,105,107,29,'#fff0d6')
        for x in (65,128,191):
            d.ellipse((x-9,203,x+9,221),fill=lamp,outline='#c36962',width=2)
    elif name == 'climb_sticker':
        d.polygon([(57,11),(197,11),(238,47),(238,197),(197,241),(57,241),(18,197),(18,47)],
            fill='#164c62',outline='#bffff0',width=5)
        for x in (91,163):
            d.line((x,42,x,161),fill='#99ead8',width=10)
        for y in (61,90,119,148):
            d.line((91,y,163,y),fill='#99ead8',width=8)
        d.line((41,105,58,87,75,105),fill='#ffd66d',width=7)
        d.line((182,105,199,87,216,105),fill='#ffd66d',width=7)
        label(d,'CLIMB',128,196,155,38,'#d7fff2')
    return image

def element(start, end, faces):
    return {'from':start,'to':end,'faces':{f:{'texture':'#label','uv':[0,0,16,16]} for f in faces}}

def model(name):
    result = {'render_type':'minecraft:cutout','textures':{'label':f'pneumatic_hammer:block/stickers/{name}','particle':'#label'}}
    if name in ('torch_sticker','climb_sticker'):
        result['elements']=[element([0,0,.03],[16,16,.20],['south'])]
    else:
        result['elements']=[element([0,.125,0],[16,.155,16],['up'])]
    return result

def state_table(name):
    here = f'pneumatic_hammer:block/{name}'
    if name == 'crossing_line':
        table={}
        for direction,y in {'north':0,'east':90,'south':180,'west':270}.items():
            for half in ('upper','lower'):
                table[f'facing={direction},half={half}']={'model':here if half=='lower' else 'minecraft:block/air','y':y}
        return table
    if name in ('torch_sticker','climb_sticker'):
        return {f'facing={direction}':{'model':here,'x':x,'y':y} for direction,(x,y) in
            {'south':(0,0),'west':(0,90),'north':(0,180),'east':(0,270),'up':(90,0),'down':(270,0)}.items()}
    if name == 'boost_sticker':
        return {f'facing={direction}':{'model':here,'y':y} for direction,y in
            {'north':0,'east':90,'south':180,'west':270,'up':0,'down':0}.items()}
    if name == 'switch_sticker':
        return {'powered=false':{'model':here},'powered=true':{'model':here+'_pressed'}}
    return {'':{'model':here}}

for name,(_label,words,stock,ink,ingredient) in DESIGNS.items():
    img=texture(name, words, stock, ink)
    path=ASSET/f'textures/block/stickers/{name}.png'
    path.parent.mkdir(parents=True,exist_ok=True)
    img.save(path)
    block_model = model(name)
    dump(ASSET/f'models/block/{name}.json', block_model)
    if name == 'switch_sticker':
        texture(name, words, stock, ink, pressed=True).save(path.with_stem(name+'_pressed'))
        block_model['textures']['label'] += '_pressed'
        dump(ASSET/f'models/block/{name}_pressed.json',block_model)
    dump(ASSET/f'blockstates/{name}.json',{'variants':state_table(name)})
    dump(ASSET/f'models/item/{name}.json',{'parent':'minecraft:item/generated',
        'textures':{'layer0':f'pneumatic_hammer:block/stickers/{name}'}})
    dump(DATA/f'recipe/{name}.json',{'type':'minecraft:crafting_shapeless','category':'misc',
        'ingredients':[{'item':'minecraft:paper'},{'item':'minecraft:'+ingredient}],
        'result':{'id':f'pneumatic_hammer:{name}','count':2 if name in ('magma_sticker','switch_sticker') else 4}})
    conditions=[{'condition':'minecraft:survives_explosion'}]
    if name == 'crossing_line':
        conditions.append({'condition':'minecraft:block_state_property','block':f'pneumatic_hammer:{name}',
                           'properties':{'half':'lower'}})
    dump(DATA/f'loot_table/blocks/{name}.json',{'type':'minecraft:block','pools':[{'rolls':1,
        'entries':[{'type':'minecraft:item','name':f'pneumatic_hammer:{name}','conditions':conditions}]}]})
