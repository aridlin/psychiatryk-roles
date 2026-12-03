"""Build the sickle’s continuous steel crescent, cutting bevel, and turned wooden handle."""
from pathlib import Path
import json
import math

out=Path(__file__).parent/'src/main/resources/assets/pneumatic_hammer/models/item'
lines=['mtllib sickle.mtl','o sickle']
vertex_count=0
material=None

def quad(kind, points):
    global vertex_count, material
    if material!=kind:
        lines.append('usemtl '+kind)
        material=kind
    a,b,c,_=points
    ab=tuple(b[i]-a[i] for i in range(3))
    ac=tuple(c[i]-a[i] for i in range(3))
    n=(ab[1]*ac[2]-ab[2]*ac[1],ab[2]*ac[0]-ab[0]*ac[2],ab[0]*ac[1]-ab[1]*ac[0])
    length=math.hypot(*n) or 1
    for p,uv in zip(points,((.10,.10),(.90,.10),(.90,.90),(.10,.90))):
        lines.append('v '+' '.join(f'{v+.5:.5f}' for v in p))
        lines.append(f'vt {uv[0]} {uv[1]}')
    lines.extend('vn '+' '.join(f'{v/length:.5f}' for v in n) for _ in points)
    pos=range(vertex_count+1,vertex_count+5)
    lines.append('f '+' '.join(f'{i}/{i}/{i}' for i in pos))
    vertex_count+=4

def spindle(kind, lower, upper, bottom_radius, top_radius):
    segments=10
    for i in range(segments):
        a,b=i*math.tau/segments,(i+1)*math.tau/segments
        def at(y,r,t):
            return (.018+math.cos(t)*r,y,math.sin(t)*r)
        quad(kind,(at(lower,bottom_radius,a),at(upper,top_radius,a),at(upper,top_radius,b),at(lower,bottom_radius,b)))
        quad(kind,((.018,lower,0),at(lower,bottom_radius,a),at(lower,bottom_radius,b),(.018,lower,0)))
        quad(kind,((.018,upper,0),at(upper,top_radius,b),at(upper,top_radius,a),(.018,upper,0)))

spindle('wood',-.47,-.39,.043,.058)
spindle('wood',-.391,-.12,.058,.044)
spindle('dark',-.477,-.447,.042,.044)
spindle('dark',-.15,-.081,.047,.048)
spindle('steel',-.088,-.04,.036,.035)

control=[
    (.018,-.067,.073),(-.081,.047,.106),(-.129,.216,.120),
    (-.048,.395,.136),(.138,.479,.125),(.338,.424,.093),
    (.471,.296,.057),(.469,.176,.025),(.394,.105,.004),
]

def sample(k,t,component):
    p0,p1,p2,p3=[control[max(0,min(i,len(control)-1))][component] for i in (k-1,k,k+1,k+2)]
    return .5*((2*p1)+(-p0+p2)*t+(2*p0-5*p1+4*p2-p3)*t*t+(-p0+3*p1-3*p2+p3)*t*t*t)

curve=[tuple(sample(k,j/4,component) for component in range(3))
       for k in range(len(control)-1) for j in range(4)]
curve.append(control[-1])

sections=[]
for i,(x,y,width) in enumerate(curve):
    prev=curve[max(0,i-1)]
    following=curve[min(len(curve)-1,i+1)]
    dx,dy=following[0]-prev[0],following[1]-prev[1]
    normal_length=math.hypot(dx,dy)
    nx,ny=-dy/normal_length,dx/normal_length
    depth=.007+.017*min(1,width/.11)
    def segment(offset,z):
        return (x+nx*offset,y+ny*offset,z)
    sections.append((segment(width*.5,depth),segment(-width*.16,depth),segment(-width*.5,.001),
                     segment(width*.5,-depth),segment(-width*.16,-depth),segment(-width*.5,-.001)))

for a,b in zip(sections,sections[1:]):
    quad('steel',(a[0],a[1],b[1],b[0]))
    quad('edge',(a[1],a[2],b[2],b[1]))
    quad('steel',(a[4],a[3],b[3],b[4]))
    quad('edge',(a[5],a[4],b[4],b[5]))
    quad('dark',(a[3],a[0],b[0],b[3]))
    quad('edge',(a[2],a[5],b[5],b[2]))
(out/'sickle.obj').write_text('\n'.join(lines)+'\n')
(out/'sickle.mtl').write_text(''.join(f'newmtl {name}\nKa 0 0 0\nKd 1 1 1\nmap_Kd #{name}\n\n'
                                    for name in ('wood','dark','steel','edge')))
model={
    'loader':'neoforge:obj','model':'pneumatic_hammer:models/item/sickle.obj',
    'automatic_culling':False,'shade_quads':True,'flip_v':True,'emissive_ambient':False,'gui_light':'side',
    'textures':{'wood':'minecraft:block/stripped_spruce_log','dark':'pneumatic_hammer:item/riveter_cast',
                'steel':'pneumatic_hammer:item/steel','edge':'pneumatic_hammer:item/handbrake_zinc','particle':'#steel'},
    'display':{
        'gui':{'rotation':[7,22,18],'translation':[-2.5,0,0],'scale':[.86]*3},
        'firstperson_righthand':{'rotation':[3,-15,-16],'translation':[-3.4,1.9,0],'scale':[.73]*3},
        'firstperson_lefthand':{'rotation':[3,15,-16],'translation':[-3.4,1.9,0],'scale':[.73]*3},
        'thirdperson_righthand':{'rotation':[8,-42,-10],'translation':[0,2.1,0],'scale':[.88]*3},
        'thirdperson_lefthand':{'rotation':[8,42,-10],'translation':[0,2.1,0],'scale':[.88]*3},
        'ground':{'translation':[0,2,0],'scale':[.55]*3},
    },
}
(out/'sickle.json').write_text(json.dumps(model,indent=2)+'\n')
