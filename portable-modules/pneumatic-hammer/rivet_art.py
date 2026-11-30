"""Build the antique riveter's baked mesh and hand-worn metal materials."""
from math import cos, sin, tau, sqrt
from pathlib import Path
import json
import random
from PIL import Image, ImageFilter

ROOT = Path(__file__).parent / 'src/main/resources/assets/pneumatic_hammer'
PALETTES = {
    'turned': ((116, 120, 121), (104, 68, 46), .76),
    'collar': ((73, 68, 61), (92, 57, 36), .22),
    'cast': ((87, 77, 67), (108, 68, 44), .37),
    'bore': ((31, 32, 32), (46, 32, 24), .04),
}
TAU_STEPS = 24


def material_textures():
    rng = random.Random(182)
    textures = {}
    for name, (plain, oxide, polish) in PALETTES.items():
        mottling = Image.new('L', (128, 64))
        mottling.putdata([rng.randint(0, 255) for _ in range(128*64)])
        broad = mottling.filter(ImageFilter.GaussianBlur(2.1))
        fine = mottling.filter(ImageFilter.GaussianBlur(.6))
        texture = Image.new('RGB', mottling.size)
        for y in range(64):
            for x in range(128):
                roughness = broad.getpixel((x, y))
                pitting = fine.getpixel((x, y))
                rust = min(.9, max(0, (roughness - 131) / 10)) if name != 'bore' else .06
                streak = polish * (18*cos(tau*(y/64-.25)) + 11*cos(tau*y/64)**8)
                scratch = 14 if (x//8 + y*7) % 43 == 0 else 0
                fleck = (pitting - 128) * .22 + streak + scratch
                texture.putpixel((x, y), tuple(min(255,max(0,round(a*(1-rust)+b*rust+fleck)))
                    for a,b in zip(plain,oxide)))
        texture.save(ROOT / 'textures/item' / f'riveter_{name}.png')
        textures[name] = f'pneumatic_hammer:item/riveter_{name}'
    return textures


def subtract(a, b):
    return tuple(x-y for x,y in zip(a,b))


def cross(a, b):
    return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])


def unit(a):
    length = sqrt(sum(v*v for v in a))
    return tuple(v/length for v in a)


class Mesh:
    def __init__(self):
        self.lines = ['mtllib riveter.mtl', 'o antique_riveter']
        self.count = 0
        self.material = None

    def quad(self, vertices, uv, material, outward, normals=None):
        normal = unit(cross(subtract(vertices[1],vertices[0]),subtract(vertices[2],vertices[0])))
        if sum(a*b for a,b in zip(normal,outward)) < 0:
            vertices = vertices[::-1]
            uv = uv[::-1]
            normal = tuple(-v for v in normal)
            if normals is not None:
                normals = normals[::-1]
        if self.material != material:
            self.lines.append(f'usemtl {material}')
            self.material = material
        indices = []
        for point, (u,v), n in zip(vertices,uv,normals or (normal,)*4):
            self.lines.append('v {:.6f} {:.6f} {:.6f}'.format(*(p/16 for p in point)))
            self.lines.append(f'vt {u:.6f} {v:.6f}')
            self.lines.append('vn {:.6f} {:.6f} {:.6f}'.format(*n))
            self.count += 1
            indices.append(f'{self.count}/{self.count}/{self.count}')
        self.lines.append('f '+' '.join(indices))


def barrel(mesh):
    # A through bore, rolled muzzle, long tube and stepped collar.
    # Each row labels the surface running to the following row.
    profile = [
        (.93,.006,'bore'),(.90,.32,'bore'),(.49,.32,'bore'),(.44,.43,'turned'),(.47,.63,'collar'),
        (.59,.70,'collar'),(1.54,.70,'collar'),(1.63,.78,'turned'),
        (1.83,.82,'turned'),(8.98,.84,'turned'),(9.02,.91,'collar'),
        (9.35,.91,'collar'),(9.40,.95,'cast'),(9.91,.95,'cast'),
        (10.02,1.03,'collar'),(10.29,1.03,'turned'),(10.34,1.10,'cast'),
        (10.74,1.10,'collar'),(10.80,1.18,'cast'),(11.76,1.22,'cast'),
        (12.35,1.13,'cast'),(12.57,.90,'cast'),(12.59,.006,'cast'),
    ]
    for (a,r1,metal),(b,r2,_) in zip(profile,profile[1:]):
        for i in range(TAU_STEPS):
            v0,v1 = i/TAU_STEPS,(i+1)/TAU_STEPS
            def pair(x,r,v):
                angle=v*tau
                return (x,8.65+r*cos(angle),8+r*sin(angle))
            def normal(v):
                v *= tau
                return unit((r1-r2,(b-a)*cos(v),(b-a)*sin(v)))
            middle = normal((v0+v1)*.5)
            ns = (normal(v0),normal(v1),normal(v1),normal(v0))
            length = 1.0 if b-a>4 else min(.7,abs(b-a)*.8+.06)
            uv = ((.05,v0),(.05,v1),(.05+length*.94,v1),(.05+length*.94,v0))
            mesh.quad((pair(a,r1,v0),pair(a,r1,v1),pair(b,r2,v1),pair(b,r2,v0)),
                uv,metal,middle,ns)


def closed_curve(points):
    for i,b in enumerate(points):
        a,c,d = points[i-1], points[(i+1)%len(points)], points[(i+2)%len(points)]
        for step in range(3):
            t = step/3
            yield tuple(.5*(2*q + (-p+r)*t + (2*p-5*q+4*r-s)*t*t + (-p+3*q-3*r+s)*t**3)
                for p,q,r,s in zip(a,b,c,d))


def grip(mesh):
    # Matching landmarks trace the outside casting and the unobstructed grip opening.
    outer = [(11.65,9.80),(12.04,10.22),(12.45,10.77),(13.15,11.03),(13.90,10.86),
             (14.56,10.40),(14.92,9.69),(15.07,8.85),(15.16,8.09),(15.42,7.30),
             (15.62,6.91),(14.96,6.66),(13.98,6.66),(13.16,6.79),(12.20,7.01),
             (11.76,7.50),(11.60,8.20),(11.55,9.15)]
    inner = [(12.15,9.40),(12.43,9.83),(12.79,10.26),(13.29,10.45),(13.75,10.28),
             (14.05,9.97),(14.20,9.48),(14.30,8.86),(14.33,8.26),(14.28,7.83),
             (14.15,7.52),(13.91,7.37),(13.54,7.34),(13.02,7.51),(12.66,7.89),
             (12.46,8.27),(12.37,8.69),(12.26,9.05)]
    outside,inside = list(closed_curve(outer)),list(closed_curve(inner))
    n=len(outside)
    surfaces=((0,.75),(.14,.98),(.86,.98),(1,.72),(1,-.72),(.86,-.98),(.14,-.98),(0,-.75))
    def vertex(i, surface):
        mix,z = surfaces[surface]
        a,b=outside[i],inside[i]
        girth = .81 + .25*cos((a[0]-12)*.67)**2
        return (a[0]*(1-mix)+b[0]*mix,a[1]*(1-mix)+b[1]*mix,8+z*girth)
    for i in range(n):
        nxt=(i+1)%n
        for side in range(len(surfaces)):
            j=(side+1)%len(surfaces)
            # The outside outline runs clockwise. Increasing i crosses the grip face.
            vertices=(vertex(i,side),vertex(nxt,side),vertex(nxt,j),vertex(i,j))
            expected = tuple(-v for v in cross(subtract(vertices[1],vertices[0]),subtract(vertices[2],vertices[0])))
            uv=tuple(((p[0]-11.4)/4.5,(p[1]-6.2)/5) for p in vertices)
            mesh.quad(vertices,uv,'cast',expected)


def curved_trigger(mesh):
    # Swept sections keep the trigger rounded even when seen through the open grip.
    sections = [(13.13,10.36,.115),(13.12,10.06,.128),(13.01,9.63,.115),
                (12.85,9.20,.110),(12.66,8.87,.089),(12.57,8.77,.040)]
    for (x,y,r),(nx,ny,nr) in zip(sections,sections[1:]):
        def point(x,y,r,i):
            angle=tau*i/10
            return (x+r*cos(angle),y,8+r*1.82*sin(angle))
        for i in range(10):
            v=(point(x,y,r,i),point(x,y,r,i+1),point(nx,ny,nr,i+1),point(nx,ny,nr,i))
            angle=tau*(i+.5)/10
            mesh.quad(v,((0,0),(1,0),(1,1),(0,1)),'collar',(cos(angle),0,sin(angle)))


def model():
    textures = material_textures()
    textures['particle'] = textures['cast']
    mesh = Mesh()
    barrel(mesh)
    grip(mesh)
    curved_trigger(mesh)
    item = ROOT / 'models/item'
    (item/'riveter.obj').write_text('\n'.join(mesh.lines)+'\n')
    (item/'riveter.mtl').write_text('\n'.join(
        f'newmtl {name}\nKa 0 0 0\nKd 1 1 1\nmap_Kd #{name}\n' for name in PALETTES))
    display = {
        'gui': {'rotation':[8,163,15], 'scale':[.97,.97,.97]},
        'ground': {'rotation':[0,0,0], 'translation':[0,3,0], 'scale':[.61,.61,.61]},
        'fixed': {'rotation':[0,180,0], 'scale':[1.02,1.02,1.02]},
        'firstperson_righthand': {'rotation':[1,-53,-6], 'translation':[-4.25,3.5,-4.3], 'scale':[1.02,1.02,1.02]},
        'firstperson_lefthand': {'rotation':[1,127,-6], 'translation':[-4.25,3.5,-4.3], 'scale':[1.02,1.02,1.02]},
        'thirdperson_righthand': {'rotation':[0,-90,0], 'translation':[0,-.75,-5.11], 'scale':[.94,.94,.94]},
        'thirdperson_lefthand': {'rotation':[0,90,0], 'translation':[0,-.75,-5.11], 'scale':[.94,.94,.94]},
    }
    (item/'riveter.json').write_text(json.dumps({
        'loader':'neoforge:obj','model':'pneumatic_hammer:models/item/riveter.obj',
        'automatic_culling':False,'shade_quads':True,'flip_v':True,'emissive_ambient':False,
        'gui_light':'side','textures':textures,'display':display,
    },indent=2)+'\n')


if __name__ == '__main__':
    model()
