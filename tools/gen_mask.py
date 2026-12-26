#!/usr/bin/env python3
"""The mask of the Coming: a box model worn on the head as it is (Dushi.COMING_MASK has no equipment asset, so the game
draws the item itself on the head, by its "head" display: a unit of the model is 0.625 of a pixel of the body, the head is
the cube from 1.6 to 14.4, the face looks north). Run from the repo root; pass a file name for a preview."""
import math
import sys

from duskkit import GOLD, GOLD_D, GOLD_L, NIGHT, NIGHT_L, PALE, PALE_D, STAR, VIOLET, VIOLET_D, VIOLET_L
from gen_shields import write_json
from jsonmodel import JsonModel
from modelkit import blotch, shade, sheet

A = 'src/main/resources/assets/unfading_dawn'
MOD = 'unfading_dawn'
ARMS = 12


def mask():
    m = JsonModel(128, 'coming_mask')
    # the black disc before the face, round out of three slabs, a little wider than the head
    m.add(4, -1, -0.6, 12, 17, 1.0, 'disc', 'tall')
    m.add(1, 1, -0.6, 15, 15, 1.0, 'disc', 'mid')
    m.add(-1, 4, -0.6, 17, 12, 1.0, 'disc', 'wide')
    # what is left of the mask of gold the rite nailed over it: the brow and one cheek
    m.add(2, 10, -1.6, 14, 16, -0.6, 'gold', 'brow')
    m.add(2, 4, -1.4, 6, 10, -0.6, 'gold', 'cheek')
    # behind it the broken ring of light, and round that the crown of arms: a sheet painted on both sides
    m.add(-8, -8, 1.6, 24, 24, 1.7, 'halo', 'halo', faces=('north', 'south'), light=12, shade=False)
    # the band that holds it on
    m.add(0.8, 7, 1.0, 15.2, 9.5, 15.2, 'band', 'band')
    m.pack()

    def paint(e, d, px, py, w, h, rnd):
        gx = (e.to[0] - 1 - px) if d == 'north' else e.frm[0] + px      # from the wearer's right, in the model's own x
        gy = e.to[1] - 1 - py
        x, y = gx + 0.5 - 8, gy + 0.5 - 8
        far, ang = math.hypot(x, y), math.atan2(y, x)
        if e.mat == 'disc':
            if d not in ('north', 'south'):
                return NIGHT_L
            if d == 'south':
                return shade(NIGHT, 0.9)
            if far > 7.6 + 0.8 * math.cos(ang * 11):
                return VIOLET_L if far > 8.2 else VIOLET
            if far < 7 and blotch('maskstars', gx, gy, 0.8) > 0.93:
                return STAR
            return (3, 3, 8)
        if e.mat == 'gold':
            edge = d == 'north' and (blotch(f'broken{e.tag}', gx, gy, 1.6) > 0.72 and (py == h - 1 or px in (0, w - 1)))
            if edge:
                return None
            c = GOLD_L if py == 0 else (GOLD_D if (py == h - 1 or blotch('goldworn', gx, gy, 1.8) > 0.7) else GOLD)
            if e.tag == 'brow' and py == 3 and px in (2, 3, 4, 7, 8, 9):
                c = (20, 14, 12)                                         # the slits of its eyes, shut
            if e.tag == 'brow' and (px, py) in ((1, 1), (w - 2, 1)):
                c = (62, 64, 74)                                         # the nails
            return c if d == 'north' else shade(c, 0.7)
        if e.mat == 'halo':
            step = 2 * math.pi / ARMS
            k = round((ang - step / 2) / step)
            off = ang - (k * step + step / 2)                            # how far aside from the nearest arm
            aside = far * math.sin(off)
            if 9.6 < far < 11.4 and math.cos(ang * 7 + 0.6) > -0.5:
                return VIOLET_L if far > 10.4 else VIOLET
            reach = 14.6 if k % 2 else 12.8
            if 8 < far < reach and abs(aside) < 0.62:
                return PALE_D if far < 11 else PALE
            if reach - 0.2 <= far < reach + 1.5 and abs(aside) < 1.7 and int((aside + 2) * 1.3) % 2 == 0:
                return PALE                                              # the fingers, spread
            return None
        return VIOLET_D if (px + py) % 5 == 0 else (NIGHT_L if (px + py) % 2 else NIGHT)
    m.paint(paint, 41)
    return m


if __name__ == '__main__':
    m = mask()
    held = {'rotation': [0, 180, 0], 'translation': [0, 2, 0], 'scale': [0.4, 0.4, 0.4]}
    m.display = {
        'head': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
        'gui': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.52, 0.52, 0.52]},
        'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.4, 0.4, 0.4]},
        'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.6, 0.6, 0.6]},
        'thirdperson_righthand': held, 'thirdperson_lefthand': held, 'firstperson_righthand': held, 'firstperson_lefthand': held,
    }
    m.gui_light = 'front'
    m.save(A, 'item/coming_mask', 'item/coming_mask')
    write_json(f'{A}/items/coming_mask.json', {'model': {'type': 'minecraft:model', 'model': f'{MOD}:item/coming_mask'}})
    if len(sys.argv) > 1:
        sheet([m.render(size=(300, 320), zoom=9, yaw=math.radians(a), pitch=0.1) for a in (0, 35, 90, 180)], 4).save(sys.argv[1])
