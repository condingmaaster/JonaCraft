#!/usr/bin/env python3
"""Builds the three citrine cluster block models (small, medium, large) from a list of crystal prisms.

Each prism is a square shaft with a stepped, pointed tip; it stands upright, turned 45 degrees about the
vertical, or leans 22.5 degrees away from the cluster centre. All faces use the facet strips of
textures/block/citrine_crystal.png (see gen_citrine.py). The models point up; the block state turns them
towards the six faces like any directional cluster.

Run from the repository root: python3 terra/tools/crystals/gen_citrine_models.py
"""
import json

OUT = "terra/src/main/resources/assets/jonacraft_terra/models/block/"
TEXTURE = "jonacraft_terra:block/citrine_crystal"

# (centre x, centre z, width, shaft height, lean) - lean: None, "turn" (45 degrees about y),
# "-x", "+x", "-z", "+z" (22.5 degrees towards that side).
CLUSTERS = {
    "small_citrine_cluster": [
        (8.0, 8.5, 2, 3.0, "turn"),
        (5.5, 9.5, 2, 2.0, "-x"),
        (10.0, 6.5, 2, 1.5, "-z"),
    ],
    "medium_citrine_cluster": [
        (8.0, 8.0, 3, 6.0, "turn"),
        (4.5, 9.5, 2, 4.0, "-x"),
        (11.0, 10.0, 2, 3.5, "+z"),
        (9.5, 4.5, 2, 3.0, "-z"),
        (11.5, 6.0, 2, 2.0, "+x"),
    ],
    "large_citrine_cluster": [
        (8.0, 8.0, 4, 9.0, "turn"),
        (4.0, 8.5, 3, 6.5, "-x"),
        (12.0, 7.0, 3, 5.5, "+x"),
        (7.0, 12.0, 2, 5.0, "+z"),
        (9.0, 3.5, 2, 4.5, "-z"),
        (11.5, 11.5, 2, 3.0, None),
        (4.5, 4.5, 2, 2.5, None),
    ],
}
LEANS = {
    "-x": ("z", 22.5),   # right-hand rotation about z tips +y towards -x
    "+x": ("z", -22.5),
    "+z": ("x", 22.5),   # right-hand rotation about x tips +y towards +z
    "-z": ("x", -22.5),
}


def r(value):
    return round(value, 3)


def box(x, z, width, y0, y1, faces, rotation):
    half = width / 2
    element = {
        "from": [r(x - half), r(y0), r(z - half)],
        "to": [r(x + half), r(y1), r(z + half)],
        "faces": faces,
    }
    if rotation:
        element["rotation"] = rotation
    return element


def side_faces(width, v0, v1, lit_u, shade_u, top_uv):
    lit = [lit_u, r(v0), lit_u + width, r(v1)]
    shade = [shade_u, r(v0), shade_u + width, r(v1)]
    faces = {
        "north": {"uv": lit, "texture": "#crystal"},
        "south": {"uv": lit, "texture": "#crystal"},
        "east": {"uv": shade, "texture": "#crystal"},
        "west": {"uv": shade, "texture": "#crystal"},
    }
    if top_uv:
        faces["up"] = {"uv": top_uv, "texture": "#crystal"}
    return faces


def prism(x, z, width, height, lean):
    rotation = None
    if lean == "turn":
        rotation = {"origin": [x, 0, z], "axis": "y", "angle": 45}
    elif lean:
        axis, angle = LEANS[lean]
        rotation = {"origin": [x, 0, z], "axis": axis, "angle": angle}
    elements = []
    # Shaft: side rows end at texture row 12, so the base of every crystal has the same dark tone.
    rows = min(height, 12)
    elements.append(box(x, z, width, 0, height,
                        side_faces(width, 12 - rows, 12, 0, 4, None), rotation))
    # Stepped tip: each step one pixel narrower, the last one carries the bright point.
    y = height
    step_width = width - 1
    while step_width >= 1:
        rise = 1.5 if step_width > 1 else 1.0
        elements.append(box(x, z, step_width, y, y + rise,
                            side_faces(step_width, 0, rise, 12, 12, [8, 0, 8 + step_width, step_width]), rotation))
        y += rise
        step_width -= 1
    if width == 1:
        elements[-1]["faces"]["up"] = {"uv": [8, 0, 9, 1], "texture": "#crystal"}
    return elements


def model(prisms):
    elements = []
    for spec in prisms:
        elements.extend(prism(*spec))
    return {
        "parent": "minecraft:block/block",
        "ambientocclusion": False,
        "textures": {"particle": "#crystal", "crystal": TEXTURE},
        "elements": elements,
        "display": {
            "gui": {"rotation": [30, 225, 0], "translation": [0, 2, 0], "scale": [0.8, 0.8, 0.8]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
        },
    }


def main():
    for name, prisms in CLUSTERS.items():
        with open(OUT + name + ".json", "w", encoding="utf-8", newline="\n") as f:
            json.dump(model(prisms), f, indent=2)
            f.write("\n")


if __name__ == "__main__":
    main()
