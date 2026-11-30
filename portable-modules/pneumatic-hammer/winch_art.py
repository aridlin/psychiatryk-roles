"""Generate the hand winch's turned drum, open frame, chain guides and crank."""
from math import cos, sin, tau
from pathlib import Path
import json

from rivet_art import Mesh, cross, unit

ROOT = Path(__file__).parent / 'src/main/resources/assets/pneumatic_hammer/models/item'
UV = ((0, 0), (1, 0), (1, 1), (0, 1))


def beam(mesh, start, end, width, depth, material):
    axis = unit(tuple(b - a for a, b in zip(start, end)))
    reference = (0, 1, 0) if abs(axis[1]) < .9 else (0, 0, 1)
    right = unit(cross(axis, reference))
    up = cross(axis, right)
    corners = ((-1, -1), (1, -1), (1, 1), (-1, 1))

    def outline(center):
        return [tuple(c + r * x * width / 2 + u * y * depth / 2
                      for c, r, u in zip(center, right, up)) for x, y in corners]

    near, far = outline(start), outline(end)
    for i, normal in enumerate((tuple(-n for n in up), right, up, tuple(-n for n in right))):
        j = (i + 1) % 4
        mesh.quad((near[i], near[j], far[j], far[i]), UV, material, normal)
    mesh.quad(near, UV, material, tuple(-n for n in axis))
    mesh.quad(far, UV, material, axis)


def turned(mesh, y, z, profile, segments=16):
    for (a, r1, material), (b, r2, _) in zip(profile, profile[1:]):
        for i in range(segments):
            v0, v1 = i / segments, (i + 1) / segments

            def point(x, radius, v):
                return x, y + radius * cos(v * tau), z + radius * sin(v * tau)

            def normal(v):
                return unit((r1 - r2, (b - a) * cos(v * tau), (b - a) * sin(v * tau)))

            mesh.quad((point(a, r1, v0), point(a, r1, v1), point(b, r2, v1), point(b, r2, v0)),
                      ((0, v0), (0, v1), (1, v1), (1, v0)), material, normal((v0 + v1) / 2),
                      (normal(v0), normal(v1), normal(v1), normal(v0)))


def bolt(mesh, center, left):
    x, y, z = center
    s = -1 if left else 1
    section = [(x, .1, 'cast'), (x + s * .06, .36, 'steel'),
               (x + s * .25, .36, 'steel'), (x + s * .31, .06, 'cast')]
    if left:
        section.reverse()
    turned(mesh, y, z, section, 6)


def model():
    mesh = Mesh()
    mesh.lines = ['mtllib hand_winch.mtl', 'o hand_chain_winch']
    for x in (4.25, 11.75):
        turned(mesh, 9.0, 8.25, [
            (x-.52, .03, 'paint'), (x-.52, 2.64, 'paint'), (x-.33, 2.92, 'steel'),
            (x+.31, 2.92, 'steel'), (x+.52, 2.61, 'paint'), (x+.52, .03, 'cast')
        ], 14)
        beam(mesh, (x, 7.9, 3.45), (x, 7.1, 9.6), 1.2, 1.8, 'cast')
        beam(mesh, (x, 10.1, 4.1), (x, 10.9, 8.8), 1.05, 1.1, 'paint')
        for y, z in ((10.8, 8.25), (7.95, 6.95), (7.95, 9.6)):
            bolt(mesh, (x + (-.52 if x < 8 else .52), y, z), x < 8)

    # The exposed drum has two flanges with a dark winding surface between them.
    turned(mesh, 9.0, 8.25, [
        (4.7, .07, 'cast'), (4.79, 2.05, 'steel'), (5.03, 2.31, 'steel'),
        (5.33, 2.31, 'steel'), (5.53, 1.64, 'cast'), (10.47, 1.64, 'cast'),
        (10.64, 2.31, 'steel'), (10.97, 2.31, 'steel'), (11.24, 2.05, 'cast'), (11.3, .07, 'cast')
    ])
    for winding in range(4):
        for step in range(12):
            def wrapped(i):
                angle = tau * i / 12
                return 5.57+(winding+i/12)*1.12, 9.0+1.79*cos(angle), 8.25+1.79*sin(angle)
            beam(mesh, wrapped(step), wrapped(step+1), .32, .21, 'chain')

    for y in (8.18, 9.62):
        turned(mesh, y, 3.25, [(4.8, .03, 'cast'), (5, .47, 'steel'), (11, .47, 'steel'), (11.2, .03, 'cast')], 12)
    for x in (5, 11):
        beam(mesh, (x, 8.2, 2.55), (x, 9.65, 2.55), .85, .58, 'steel')

    # Rear handgrip, open guard, and folding crank on the right cheek.
    beam(mesh, (8, 7.55, 10.6), (8, 2.4, 12.28), 2.86, 2.25, 'rubber')
    beam(mesh, (8, 2.52, 12.2), (8, 1.88, 12.44), 3.2, 2.5, 'cast')
    for start, end in [((8, 7.6, 8), (8, 4.6, 7.8)), ((8, 4.6, 7.8), (8, 3.55, 8.65)),
                       ((8, 3.55, 8.65), (8, 3.7, 11.3))]:
        beam(mesh, start, end, .54, .53, 'cast')
    beam(mesh, (8, 7.7, 9.05), (8, 6.05, 9.84), .44, .47, 'steel')
    turned(mesh, 9, 8.25, [(12.23, .04, 'cast'), (12.27, .93, 'chain'),
                           (12.66, .84, 'steel'), (13.58, .62, 'steel'), (13.69, .04, 'steel')], 12)
    beam(mesh, (13.42, 9, 8.25), (13.42, 11.47, 10.64), .66, .77, 'steel')
    turned(mesh, 11.47, 10.64, [(13.4, .04, 'steel'), (13.48, .55, 'rubber'),
                                (15.63, .55, 'rubber'), (15.84, .04, 'cast')], 12)

    textures = {'steel':'pneumatic_hammer:item/riveter_turned', 'cast':'pneumatic_hammer:item/riveter_cast',
                'chain':'pneumatic_hammer:item/riveter_collar', 'rubber':'minecraft:block/black_concrete',
                'paint':'minecraft:block/cut_copper', 'particle':'pneumatic_hammer:item/riveter_cast'}
    display = {
        'gui': {'rotation': [21, 148, -9], 'scale': [1.18] * 3},
        'firstperson_righthand': {'rotation': [7, -27, -13], 'translation': [1.5, 1, 0], 'scale': [.72] * 3},
        'firstperson_lefthand': {'rotation': [7, 27, 13], 'translation': [1.5, 1, 0], 'scale': [.72] * 3},
        'thirdperson_righthand': {'rotation': [45, 0, -6], 'translation': [0, 3, 2], 'scale': [.62] * 3},
        'thirdperson_lefthand': {'rotation': [45, 0, 6], 'translation': [0, 3, 2], 'scale': [.62] * 3},
        'ground': {'translation': [0, 2, 0], 'scale': [.56] * 3}
    }
    model_data = {'loader':'neoforge:obj', 'model':'pneumatic_hammer:models/item/hand_winch.obj',
                  'automatic_culling':False, 'shade_quads':True, 'flip_v':True, 'emissive_ambient':False,
                  'gui_light':'side', 'textures':textures, 'display':display}
    (ROOT/'hand_winch.json').write_text(json.dumps(model_data, indent=2)+'\n')
    (ROOT/'hand_winch.obj').write_text('\n'.join(mesh.lines)+'\n')
    (ROOT/'hand_winch.mtl').write_text('\n'.join(
        f'newmtl {name}\nKa 0 0 0\nKd 1 1 1\nmap_Kd #{name}\n' for name in textures if name!='particle'))


if __name__ == '__main__':
    model()
