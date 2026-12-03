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

def texture(name, words, stock, ink):
    image = Image.new('RGBA',(W,W))
    draw = ImageDraw.Draw(image)
    if name == 'crossing_line':
        draw.rounded_rectangle((1,89,254,166),5,fill=stock,outline=ink,width=3)
        for x in range(10,247,22):
            draw.polygon(((x-7,91),(x+3,91),(x+9,100),(x-1,100)),fill=ink)
            draw.polygon(((x-7,155),(x+3,155),(x+9,164),(x-1,164)),fill=ink)
        for y,word in zip((117,142),words):
            draw.text((128,y),word,font=font_for(word,220,24),fill=ink,anchor='mm')
        return image

    draw.rounded_rectangle((9,9,246,246),26,fill=stock,outline=ink,width=4)
    draw.rounded_rectangle((17,17,238,238),21,outline=ink,width=2)
    if name == 'magma_sticker':
        for points in [
            [(40,30),(74,90),(102,111),(94,157),(55,167),(30,214)],
            [(218,19),(180,70),(202,120),(168,154),(183,204),(219,234)],
            [(29,122),(75,127),(97,149)],[(160,31),(162,84),(183,103)],
        ]:
            draw.line(points,fill='#a64135',width=5,joint='curve')
        draw.rounded_rectangle((56,70,200,188),13,fill=stock)
    if name == 'torch_sticker':
        draw.polygon([(130,29),(164,78),(155,121),(130,145),(100,131),(91,104),(109,77)],fill='#ee672c')
        draw.polygon([(130,70),(145,107),(133,133),(116,119)],fill='#fff5a2')
    if name in ('boost_sticker','climb_sticker'):
        arrow(draw,ink,128,89,45)
    if name == 'bounce_sticker':
        for x in (74,128,182):
            arrow(draw,ink,x,90,20)
    if name == 'ice_sticker':
        for i in range(6):
            a=i*math.tau/6
            dx,dy=math.cos(a),math.sin(a)
            draw.line((128,90,128+dx*54,90+dy*54),fill=ink,width=5)
            for direction in (-1,1):
                draw.line((128+dx*39,90+dy*39,128+dx*26-dy*direction*13,90+dy*26+dx*direction*13),
                          fill=ink,width=4)
    if name == 'grip_sticker':
        for y in range(35,222,21):
            for x in (36,49,206,219):
                draw.ellipse((x-2,y-2,x+2,y+2),fill=ink)
    if name == 'switch_sticker':
        draw.ellipse((80,45,176,139),outline=ink,width=5)
        draw.ellipse((105,70,151,115),fill=ink)
    if name == 'cushion_sticker':
        for sign in (-1,1):
            x=128+sign*64
            draw.line((x,46,x,84,x-sign*26,84),fill=ink,width=5)
    ys=(108,160) if len(words)==2 else (182,)
    for y,word in zip(ys,words):
        draw.text((128,y),word,font=font_for(word,177,49),fill=ink,anchor='mm',stroke_width=0)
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
    return {'':{'model':here}}

for name,(label,words,stock,ink,ingredient) in DESIGNS.items():
    img=texture(name, words, stock, ink)
    path=ASSET/f'textures/block/stickers/{name}.png'
    path.parent.mkdir(parents=True,exist_ok=True)
    img.save(path)
    dump(ASSET/f'models/block/{name}.json',model(name))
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
