#!/usr/bin/env python3
"""Build the folded item and the open seat from the same steel frame design."""
import json
from pathlib import Path

RES = Path(__file__).parent / "src/main/resources/assets/pneumatic_hammer"
TEXTURES = {
    "tube": "pneumatic_hammer:item/handbrake_steel",
    "seat": "pneumatic_hammer:item/steel",
    "hinge": "pneumatic_hammer:item/riveter_cast",
    "cap": "pneumatic_hammer:item/handbrake_rubber",
    "rivet": "pneumatic_hammer:item/handbrake_zinc",
    "particle": "pneumatic_hammer:item/handbrake_steel",
}
DIRECTIONS = ("north", "south", "west", "east", "up", "down")


def chair(opened, cutout):
    elements = []

    def box(material, start, end, angle=0, origin=None):
        element = {
            "from": start,
            "to": end,
            "faces": {face: {"texture": f"#{material}", "uv": [0, 0, 16, 16]} for face in DIRECTIONS},
        }
        if angle:
            element["rotation"] = {"axis": "x", "angle": angle, "origin": origin}
        elements.append(element)

    back_z = 11.6 if opened else 8.5
    back_y = 17.45 if opened else 16.9
    for x in (2.65, 12.35):
        box("tube", [x, 7.7 if opened else .6, back_z], [x + 1, back_y, back_z + 1])
        box("tube", [x + .15, back_y, back_z], [x + 1.15, back_y + .55, back_z + 1])
    box("tube", [3.65, back_y + .23, back_z], [12.35, back_y + .96, back_z + 1])
    box("seat", [3.45, back_y - 4.15, back_z - .19], [12.55, back_y + .24, back_z + .62])
    for x in (4.15, 11.4):
        box("rivet", [x, back_y - 3.2, back_z - .24], [x + .44, back_y - 2.76, back_z - .19])

    if opened:
        for x in (2.65, 12.35):
            box("tube", [x, -.55, 4.75], [x + 1, 8.85, 5.75], 22.5, [8, 8.85, 5.25])
        for x in (3.85, 11.15):
            box("tube", [x, -.55, 9.2], [x + 1, 8.85, 10.26], -22.5, [8, 8.85, 9.73])
        for x, z in ((2.65, 1.65), (12.35, 1.65), (3.85, 13.22), (11.15, 13.22)):
            box("cap", [x - .1, 0, z - .25], [x + 1.1, .9, z + 1.11])
        box("tube", [3.65, 2.3, 3.08], [12.35, 3.04, 3.94])
        box("tube", [4.85, 3.6, 11.54], [11.15, 4.41, 12.44])
        for x in (2.38, 12.27):
            box("hinge", [x, 7.33, 6.86], [x + 1.35, 8.62, 9.22])
            box("tube", [x + .28, 7.96, 4.86], [x + .96, 8.61, 11.68])

        def pan(material, x0, a0, x1, a1, depth=.76):
            box(material, [x0, 7.64, a0], [x1, 7.64 + depth, a1])
    else:
        for x in (3.85, 11.15):
            box("tube", [x, .7, 7.03], [x + 1, 10.6, 7.93])
        for x in (2.65, 12.35):
            box("cap", [x - .075, .05, 8.41], [x + 1.075, 1.17, 9.59])
            box("hinge", [x - .21, 7.43, 7.06], [x + 1.18, 8.91, 9.59])
        box("tube", [4.85, 1.39, 7.03], [11.15, 2.11, 7.93])

        def pan(material, x0, a0, x1, a1, depth=.76):
            box(material, [x0, a0, 8.14 - depth], [x1, a1, 8.14])

    # The joke variant has a real opening near the hinge, including on the folded item.
    pan("tube", 3.60, 3.9, 12.40, 4.53, .88)
    pan("tube", 3.60, 10.86, 12.40, 11.50, .88)
    pan("tube", 3.60, 4.53, 4.06, 10.86, .88)
    pan("tube", 11.94, 4.53, 12.40, 10.86, .88)
    if cutout:
        for bounds in ((4.06, 4.53, 11.94, 7.48), (4.06, 7.48, 6.45, 10.10),
                       (9.55, 7.48, 11.94, 10.10), (4.06, 10.10, 11.94, 10.86)):
            pan("seat", *bounds)
    else:
        pan("seat", 4.06, 4.53, 11.94, 10.86)

    model = {"textures": TEXTURES, "elements": elements}
    if not opened:
        model["display"] = {
            "gui": {"rotation": [12, 222, 29], "translation": [0, -1.0, 0], "scale": [.78] * 3},
            "thirdperson_righthand": {"rotation": [44, 0, -11], "translation": [2, 1.7, 4.2], "scale": [1.01] * 3},
            "thirdperson_lefthand": {"rotation": [44, 0, -11], "translation": [2, 1.7, 4.2], "scale": [1.01] * 3},
            "firstperson_righthand": {"rotation": [-20, 15, -16], "translation": [0, 0, 0], "scale": [.81] * 3},
            "ground": {"translation": [0, 2, 0], "scale": [.59] * 3},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, -1, 0], "scale": [.85] * 3},
        }
    return model


for name, opened, cutout in (("steel_folding_chair", False, False), ("steel_fondling_chair", False, True),
                              ("chair_open", True, False), ("chair_open_cutout", True, True)):
    path = RES / "models/item" / f"{name}.json"
    model = chair(opened, cutout)
    header = {key: value for key, value in model.items() if key != "elements"}
    lines = [json.dumps(element, separators=(",", ":")) for element in model["elements"]]
    path.write_text(json.dumps(header, indent=2)[:-2] + ',\n  "elements": [\n    ' + ',\n    '.join(lines) + '\n  ]\n}\n')
