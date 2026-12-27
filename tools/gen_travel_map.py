#!/usr/bin/env python3
"""The map a player travels by (client/TravelScreen): the country itself, seen from above, drawn from the blocks of its
plan - never by hand, so it cannot disagree with the world. North is up, a pixel is a block.

Called by gen_world.py with the finished world; writes
- textures/gui/travel/ground.png - what is seen from above;
- textures/gui/travel/under.png - what lies under other things: the drifts of the quarry and the Sky Beneath, each the floor of
  its hollows, side by side in one picture (they do not lie over each other), the rest of the country a shadow round them;
- textures/gui/travel/fog_<zone>.png - the mist over a place that is still shut, half as fine; it covers all that is nearer
  to that place than to any other, and thins out a little way into its neighbours;
- data/unfading_dawn/travel_map.txt - where all that lies in the world (TravelMap.java), and for every place the block whose
  going (a locked gate, or a lord's seal) opens it.

A zone is what a player comes to between one gate and the next (gen_map.analyse.seen_at); what the old key opens is left out:
those are secrets."""
import json
import os

import numpy as np
from PIL import Image

from gen_structures import AIR, COLOURS

OUT = 'src/main/resources/assets/unfading_dawn/textures/gui/travel'
TABLE = 'src/main/resources/data/unfading_dawn/travel_map.txt'
GROUND, UNDER = 0, 1
# id (the text is place.unfading_dawn.ID), its picture, the seal that shuts it, the stages of the way in which it is walked
ZONES = (
    ('posad', GROUND, None, (None,)),
    ('stockade', GROUND, 'gravedigger', ('gravedigger', 'overseer', 'chaplain')),
    ('quarry', GROUND, 'quarry_key', ('quarry_key', 'taskmaster', 'stone_eater')),
    ('mire', GROUND, 'mire_key', ('mire_key', 'wallower', 'weeping_mother')),
    ('firwood', GROUND, 'firwood_key', ('firwood_key', 'shatun', 'elder')),
    ('wharf', GROUND, 'shore_key', ('shore_key', 'helmsman', 'capsized')),
    ('stubble', GROUND, 'stubble_key', ('stubble_key', 'scorched_warden', 'hollow_miller')),
    ('under_sky', UNDER, 'depths_key', ('depths_key', 'bolt', 'coming')),
)
SITES = {'posad': ('yard', 'lodge'), 'stockade': ('keeper', 'smithy', 'sacristy', 'terrace'), 'quarry': ('maw', 'sump'), 'mire': ('ferry', 'mill'),
         'firwood': ('old_fir', 'skete', 'reliquary'), 'wharf': ('harbour', 'karbas', 'lighthouse'), 'stubble': ('balk', 'kiln', 'granary'),
         'under_sky': ('brink', 'works', 'tear')}
# where a place's name is written on the picture: beside what there is to see, not over it
NAMES = {'posad': (481, 206), 'stockade': (170, 204), 'quarry': (541, 484), 'mire': (532, 12), 'firwood': (240, 64), 'wharf': (800, 352), 'stubble': (230, 436)}
UNDER_SITES = ('maw', 'sump', 'brink', 'works', 'tear')
# not there to the eye
UNSEEN = ('place_name', 'mob_mark', 'shard_heap', 'fog_gate', 'locked_gate', 'barrier', 'light[', 'structure_void', 'torch', 'lantern', 'glow_lichen')
# seen through, down there: the floor is what counts
VEILS = UNSEEN + ('sky_veil', 'sky_lid')
# the colours of the previews are chosen to tell things apart; these are what the things look like
TRUE = (('hearth', (200, 120, 50)), ('lily_pad', (40, 84, 36)), ('vine', (52, 84, 40)), ('sugar_cane', (120, 150, 80)), ('water', (44, 66, 92)), ('shallows', (96, 128, 136)))
UNDER_TOP = 15                      # the drifts' ceilings are under this layer, the valley's ground is at 16
REACH = 14                          # how far a mist goes into what is not its own


def noise(shape, cell, seed):
    """Smooth noise 0..1."""
    rng = np.random.default_rng(seed)
    small = rng.random((shape[0] // cell + 3, shape[1] // cell + 3)).astype(np.float32)
    big = Image.fromarray(small).resize((small.shape[1] * cell, small.shape[0] * cell), Image.BICUBIC)
    return np.asarray(big)[:shape[0], :shape[1]]


def clouds(shape, seed):
    return np.clip(0.5 * noise(shape, 48, seed) + 0.3 * noise(shape, 20, seed + 1) + 0.2 * noise(shape, 8, seed + 2), 0, 1)


def blur(a, r):
    a = a.astype(np.float32)
    for axis in (0, 1):
        wide = np.pad(a, [(r, r) if i == axis else (0, 0) for i in (0, 1)], mode='edge')
        a = sum(np.take(wide, range(i, i + a.shape[axis]), axis) for i in range(2 * r + 1)) / (2 * r + 1)
    return a


def distance(mask, limit=400):
    """How far every cell is from the mask, near enough (steps straight and aslant by turns)."""
    out = np.where(mask, 0, limit).astype(np.int16)
    now = mask.copy()
    for step in range(1, limit):
        grown = now.copy()
        grown[1:] |= now[:-1]
        grown[:-1] |= now[1:]
        grown[:, 1:] |= now[:, :-1]
        grown[:, :-1] |= now[:, 1:]
        if step % 2:
            for a, b in ((slice(1, None), slice(None, -1)), (slice(None, -1), slice(1, None))):
                for c, d in ((slice(1, None), slice(None, -1)), (slice(None, -1), slice(1, None))):
                    grown[a, c] |= now[b, d]
        new = grown & ~now
        if not new.any():
            break
        out[new] = step
        now = grown
    return out


def relief(rgb, height, strength):
    """Light from the north-west on what stands up, and a little shade under it."""
    h = height.astype(np.float32)
    dy, dx = np.gradient(h)
    slope = np.clip((dx + dy) * strength, -0.42, 0.34)
    shade = np.clip((blur(h, 5) - h) * 0.012, -0.12, 0.3)
    return rgb * (1 + slope - shade)[..., None]


def draw(b, seen_at, spawn, world, scenery):
    """b: the finished Map; seen_at: analyse.seen_at; world: the function from the plan to the world;
    scenery: the columns (x, z) that are a place's own to the eye, walked or not (its biome's), by the place's id."""
    cells, W, D, low = b.cells, b.w, b.d, b.low
    H = b.h - low
    kinds, palette, unseen, veil, water, void = {}, [], [], [], [], []

    def kind(state):
        name = state[2] if isinstance(state, tuple) else state
        if name not in kinds:
            kinds[name] = len(palette)
            short = name.split(':')[1]
            colour = next((c for key, c in TRUE + tuple(COLOURS) if key in short.split('[')[0]), (120, 110, 100))
            palette.append(colour)
            unseen.append(any(k in short for k in UNSEEN))
            veil.append(any(k in short for k in VEILS))
            water.append('water' in short.split('[')[0] or 'shallows' in short.split('[')[0])
            void.append('under_sky' in short)
        return kinds[name]

    solid = np.full((W, H, D), -1, np.int16)               # -1 nothing written, -2 air
    for (x, y, z), state in cells.items():
        solid[x, y - low, z] = -2 if state == AIR else kind(state)
    palette, unseen, veil, water, void = (np.array(a) for a in (palette, unseen, veil, water, void))
    X, Z = np.indices((W, D))
    picture = lambda a: a[::-1]                            # the plan's x runs to the world's north: up

    # -- the ground
    there = solid >= 0
    there[there] = ~unseen[solid[there]]
    top = H - 1 - there[:, ::-1].argmax(1)
    nothing = ~there.any(1)                                # (the plan's rim, where the world's own forest begins)
    top[nothing] = int(np.median(top))
    k = np.where(nothing, 0, solid[X, top, Z])
    rgb = np.where(nothing[..., None], (52, 78, 48), palette[k]).astype(np.float32)
    wet = water[k] & ~nothing
    # how deep the water is: the floor under it
    dry = there.copy()
    dry[there] = ~water[solid[there]]
    floor = H - 1 - dry[:, ::-1].argmax(1)
    depth = np.where(wet, np.clip(top - floor, 0, 8), 0).astype(np.float32)
    # a block's own speckle is noise at this size: half of it is its neighbours'
    soft = np.stack([blur(rgb[..., i], 1) for i in range(3)], -1)
    rgb = np.where(wet[..., None], rgb, rgb * 0.45 + soft * 0.55)
    rgb = np.where(wet[..., None], rgb * (1.18 - 0.05 * depth)[..., None] * (0.94 + 0.1 * noise((W, D), 6, 5))[..., None], rgb)
    img = relief(picture(rgb), picture(np.where(wet, floor, top)) * ~picture(wet) + picture(wet) * picture(top), 0.11)
    # an old chart's ink: less colour, warmer, darker towards the edges
    grey = img.mean(-1, keepdims=True)
    img = (grey * 0.3 + img * 0.7) * np.array((0.98, 0.92, 0.80))
    ground = np.clip(img, 0, 255).astype(np.uint8)

    # -- the zones
    zones, before = {}, set()
    where = {}
    for opened, seen in seen_at:
        where[opened] = seen - before
        before = seen
    for name, layer, seal, stages in ZONES:
        zones[name] = np.array(sorted(set().union(*(where[s] for s in stages))))

    # -- under the ground: the floors of the hollows that are walked in, and what is within a few steps of where one walks
    def hollow(name, ceiling):
        at = zones[name]
        at = at[at[:, 1] <= ceiling]
        walked = np.zeros((W, D), bool)
        walked[at[:, 0], at[:, 2]] = True
        near = distance(walked, 9) < 7
        slab = solid[:, :ceiling + 1 - low]
        open_ = slab == -2
        seen_through = slab >= 0
        seen_through[seen_through] = veil[slab[seen_through]] | unseen[slab[seen_through]]
        open_ |= seen_through
        n = open_.shape[1]
        roof = n - 1 - open_[:, ::-1].argmax(1)
        has = open_.any(1) & near
        # down from the highest air to the first thing under it
        under_roof = ~open_ & (np.arange(n)[None, :, None] < roof[:, None, :])
        ground_ = n - 1 - under_roof[:, ::-1].argmax(1)
        found = under_roof.any(1)
        return has, np.where(found, ground_, 0), found & (slab[X, np.where(found, ground_, 0), Z] >= 0)

    shape = (W, D)
    rock = np.array((30, 27, 31), np.float32) * (0.8 + 0.4 * noise(shape, 5, 9))[..., None]
    ghost = ground.astype(np.float32).mean(-1, keepdims=True) * np.array((0.20, 0.18, 0.19))
    under = rock.copy()
    open_zone = {}
    whole = np.zeros(shape, bool)
    for name, ceiling, tint in (('quarry', UNDER_TOP, (0.86, 0.84, 0.82)), ('under_sky', low + 40, (0.95, 0.97, 1.15))):
        has, floor_, real = hollow(name, ceiling)
        kk = np.where(real, solid[X, floor_, Z], 0)
        col = np.where(real[..., None], palette[kk], (14, 14, 30)).astype(np.float32)
        col = np.where((real & void[kk])[..., None], np.array((26, 30, 78), np.float32), col)
        col = col * 0.45 + np.stack([blur(col[..., i], 1) for i in range(3)], -1) * 0.55
        level = floor_.astype(np.float32)
        level[~has] = level[has].mean()
        lit = relief(picture(col * np.array(tint)), picture(level), 0.09)
        if name == 'under_sky':
            lit = lit * 1.05 + np.array((12, 14, 24))      # its own dusk: everything there is blue-black, and it must be read
        m = picture(has)
        under[m] = lit[m]
        open_zone[name] = m
        whole |= m
    edge = distance(whole, 6)
    under = np.where(((edge > 0) & (edge <= 1))[..., None], np.array((8, 7, 9), np.float32), under)
    under = np.where(((edge > 1) & (edge <= 3))[..., None], np.array((86, 76, 66), np.float32) * (0.75 + 0.5 * noise(shape, 3, 11))[..., None], under)

    # -- whose every place is: the nearest zone's
    def mists(names, spots):
        away = np.stack([distance(spots[n]) for n in names])
        whose = away.argmin(0)
        out = {}
        for i, n in enumerate(names):
            d = distance(whose == i, REACH * 2).astype(np.float32)
            ragged = REACH * (0.45 + 0.9 * noise(shape, 14, 21))
            a = np.clip(1 - d / ragged, 0, 1)
            out[n] = a * a * (3 - 2 * a), whose == i
        return out

    spots = {}
    for name, layer, seal, stages in ZONES:
        m = np.zeros((W, D), bool)
        m[zones[name][:, 0], zones[name][:, 2]] = True
        for x, z in scenery.get(name, ()):                 # (fields nobody can walk to are the Stubble's, not whoever's is nearer)
            m[x, z] = True
        spots[name] = picture(m)
    on_ground = [z[0] for z in ZONES if z[1] == GROUND]
    fog = mists(on_ground, spots)
    down = mists(['quarry', 'under_sky'], open_zone)
    fog['under_sky'] = down['under_sky']
    # what is remembered of the ground, down there: the town above and the hill of the quarry, which is open to whoever looks
    known = np.zeros(shape, np.float32)
    for n in ('posad', 'quarry'):
        known = np.maximum(known, fog[n][0])
    under = np.where(((edge > 3) | (edge >= 6))[..., None], under * (1 - 0.55 * known[..., None]) + ghost * known[..., None] * 1.0, under)
    under = np.clip(under, 0, 255).astype(np.uint8)

    os.makedirs(OUT, exist_ok=True)
    save = lambda im, name: im.save(f'{OUT}/{name}.png', optimize=True)
    save(Image.fromarray(ground), 'ground')
    save(Image.fromarray(under), 'under')
    cloud = clouds(shape, 31)
    cloud = np.clip((cloud - 0.25) / 0.5, 0, 1)
    mist = (np.array((58, 57, 64)) + cloud[..., None] * np.array((62, 58, 54)))
    lines = []
    wx, _, wz = world(0, 0, 0, spawn)
    x0, z0 = int(np.floor(wx)), int(np.floor(wz)) - (W - 1)   # the world's block under the picture's first pixel
    lines.append(f'size {D} {W}')
    lines.append(f'origin {x0} {z0}')
    for name, layer, seal, stages in ZONES:
        a, own = fog[name]
        if seal:
            alpha = np.clip(a * 255, 0, 255)
            half = np.concatenate([mist, alpha[..., None]], -1)
            half = half[:W // 2 * 2, :D // 2 * 2].reshape(W // 2, 2, D // 2, 2, 4).mean((1, 3)).astype(np.uint8)
            rows, cols = np.nonzero(half[..., 3])
            box = (int(cols.min()), int(rows.min()), int(cols.max()) + 1, int(rows.max()) + 1)
            half[half[..., 3] == 0] = 0
            save(Image.fromarray(half).crop(box), f'fog_{name}')
            with open(f'{OUT}/fog_{name}.png.mcmeta', 'w') as f:
                json.dump({'texture': {'blur': True, 'clamp': True}}, f)
                f.write('\n')
            gate = [int(np.floor(v)) for v in world(*sorted(b.seals[seal])[0], spawn)]
        else:
            box, gate = (0, 0, 0, 0), None
        lines.append(f'zone {name} {layer} ' + (' '.join(map(str, gate)) if gate else '- - -') + ' ' + ' '.join(str(v * 2) for v in box) + ' %d %d' % NAMES.get(name, (0, 0)))
        if name in open_zone:                               # what is looked at when the picture of what lies under is opened
            rows, cols = np.nonzero(open_zone[name])
            lines.append(f'under {name} {cols.min()} {rows.min()} {cols.max()} {rows.max()}')
    at = {h[0]: h[1:] for h in b.hearths}
    owner = {site: zone for zone, sites in SITES.items() for site in sites}
    for site in sorted(set(at) ^ set(owner)):
        print(f'  PROBLEM: the hearth {site} and the map of travelling (gen_travel_map.SITES) do not agree')
    for site, zone in owner.items():
        if site in at:
            spot = [int(np.floor(v)) for v in world(*at[site], spawn)]
            lines.append(f'site {site} {UNDER if site in UNDER_SITES else GROUND} ' + ' '.join(map(str, spot)) + f' {zone}')
    with open(TABLE, 'w') as f:
        f.write('\n'.join(lines) + '\n')
    print(f'  the map to travel by: {D}x{W}, {len(ZONES)} places, {len(at)} hearths')
