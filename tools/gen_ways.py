"""The barred ways of the map "Вышний Острог": five grates that led nowhere, and what is behind them now.

Two short ways, each shut by an iron door whose lever is on the side a player comes to it from first:
- the Reapers' road: from the granary behind the Great Mill down under the fields to the fissure behind the Breach, in the
  quarry - a few steps from the sump and the Lower Grate, whose key lies in that same granary. Half way there is the
  diggers' camp, and in its chest the key of the old grates;
- the road of the three: from the court behind the White Tent to the Mire's mill, the way three of the skete went to the
  hanging of the Weeping Mother.

Two hiding places behind old grates that one key opens (locked_gate[lock=old]), each with one strong dead and what it kept:
- the barred drift of the quarry's lower workings, which broke through into the sky: the First-Hewn;
- the hollow under the rock behind the Mother's grove: the Old Lanky One.

And one way that no grate shut: the keeper's road, from a cleft in the lighthouse's rock down and under the sea to an iron door in
the cliff behind the port, its lever on the inside - from the far end of the Wharf back to its hearth on dry feet.

Built after every place (it cuts into what they left): Ways(b, gy).build(). Views' names begin with `ways_`."""
import math

import gen_quarry
import gen_shore
import gen_swamp
from gen_map import FLOOR_LANTERN, LANTERN, hsh, stairs
from gen_structures import AIR, MOD

SKY, VEIL = MOD + ':under_sky[tone=%d]', MOD + ':sky_veil[mist=%d]'
LOG = 'minecraft:spruce_log[axis=%s]'
SOUL_FLOOR = 'minecraft:soul_lantern[hanging=false]'
GRANARY = (141, 438)                 # the granary's grate (gen_stubble.granary)
FISSURE = (39, 444)                  # the fissure's (gen_quarry.breach)
COURT = (449, 418)                   # the skete's court (gen_skete.store)
DRIFT = (28, 508)                    # the drift's (gen_quarry.workings): the middle of three
GROVE = (440, 614)                   # the grove's (gen_swamp.isle)
CAMP = (84, 434)                     # the diggers' camp, half way under the fields
HALL, HALL_R = (48, 508), 9          # where the drift broke through
PIT = (49, 502)                      # and the hole in its floor
HOLLOW, HOLLOW_R = (440, 637), 10    # under the rock behind the grove
CLEFT = (gen_shore.LIGHT[0] - 6, gen_shore.LIGHT[1] + 5)     # the first step down, on the rock behind the lighthouse
STORE, STORE_R = (166, 777), 6       # the keeper's store, under the north edge of the rock
SEEP, SEEP_R = (166, 706), 8         # half way ashore: where the sea has come in
CLIFF = (184, 645)                   # the door in the cliff behind the port's back yards


class Ways:
    def __init__(self, b, gy):
        self.b, self.g = b, gy
        self.LOW, self.DEN = gy - 13, gy - 4
        self.lit = []

    # ------------------------------------------------------------------ tools

    def stone(self, x, y, z):
        return gen_quarry.deep(x, y, z) if y < self.g - 4 else 'minecraft:andesite' if hsh(x, y, z, 1500) < 0.4 else 'minecraft:stone'

    def mud(self, x, y, z):
        n = hsh(x, y, z, 1501)
        return 'minecraft:packed_mud' if n < 0.45 else 'minecraft:muddy_mangrove_roots[axis=y]' if n < 0.75 else 'minecraft:moss_block'

    def skin(self, before, mat):
        """Rock round whatever was cut since `before` (see Quarry.skin)."""
        b = self.b
        for (x, y, z) in [c for c in b.cells if c not in before]:
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    for dz in (-1, 0, 1):
                        n = (x + dx, y + dy, z + dz)
                        if n not in b.cells and n[1] <= self.g and b.inside(*n):
                            b.cells[n] = mat(*n)

    def cut(self, x0, z0, x1, z1, y, high, floor):
        b = self.b
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                b.set(x, y, z, floor(x, y, z))
                b.fill(x, y + 1, z, x, y + high, z, AIR)

    def flight(self, x, z, way, y, steps, kind, floor, half=1):
        """Steps down from the floor y, the first of them at (x, z), going `way`; returns the floor they come to."""
        b = self.b
        dx, dz = {'east': (1, 0), 'west': (-1, 0), 'north': (0, -1), 'south': (0, 1)}[way]
        back = {'east': 'west', 'west': 'east', 'north': 'south', 'south': 'north'}[way]
        for i in range(steps):
            for side in range(-half, half + 1):
                cx, cz = x + dx * i + (side if dz else 0), z + dz * i + (side if dx else 0)
                b.set(cx, y - i - 1, cz, floor(cx, y - i - 1, cz))
                b.set(cx, y - i, cz, stairs(kind, back))
                b.fill(cx, y - i + 1, cz, cx, y - i + 4, cz, AIR)
                b.flights.append((cx, y - i, cz))
            if i % 4 == 2:
                b.set(x + dx * i, y - i + 4, z + dz * i, 'minecraft:light[level=11,waterlogged=false]')
        return y - steps

    def set_of_timber(self, x, z, along, y, lamp):
        """A post against either wall of a way three wide and a cap over them, in the way's own cells beside the walls' line."""
        b = self.b
        for d in (-2, 2):
            cx, cz = (x, z + d) if along == 'x' else (x + d, z)
            b.fill(cx, y + 1, cz, cx, y + 3, cz, LOG % 'y')
            b.set(cx, y, cz, self.stone(cx, y, cz))
        for d in (-2, -1, 0, 1, 2):
            cx, cz = (x, z + d) if along == 'x' else (x + d, z)
            b.set(cx, y + 4, cz, LOG % ('z' if along == 'x' else 'x'))
        if lamp:
            b.set(x, y + 3, z, LANTERN)

    def drive(self, points, y, floor, every=8):
        """A level way three wide and three high through these points, timbered, a lamp on every set."""
        for (x0, z0), (x1, z1) in zip(points, points[1:]):
            self.cut(x0 - 1, z0 - 1, x1 + 1, z1 + 1, y, 3, floor) if x0 <= x1 and z0 <= z1 else \
                self.cut(max(x0, x1) + 1, max(z0, z1) + 1, min(x0, x1) - 1, min(z0, z1) - 1, y, 3, floor)
        for (x0, z0), (x1, z1) in zip(points, points[1:]):
            along = 'x' if z0 == z1 else 'z'
            length = abs(x1 - x0) + abs(z1 - z0)
            sx, sz = (x1 > x0) - (x1 < x0), (z1 > z0) - (z1 < z0)
            for i in range(4, length - 2, every):
                self.set_of_timber(x0 + sx * i, z0 + sz * i, along, y, True)

    def round(self, cx, cz, r, y, high, floor, salt):
        """A hollow nobody squared: a floor at y and a roof that comes down to the walls."""
        b, cells = self.b, []
        for x in range(cx - r - 1, cx + r + 2):
            for z in range(cz - r - 1, cz + r + 2):
                d = math.hypot(x - cx, z - cz) + (gen_quarry.smooth(x, z, 4, salt) - 0.5) * 2.0
                if d > r:
                    continue
                top = y + 3 + int((high - 3) * math.sqrt(max(0.0, 1.0 - (d / r) ** 2)) + hsh(x, 1, z, salt) * 0.8)
                b.set(x, y, z, floor(x, y, z))
                b.fill(x, y + 1, z, x, top, z, AIR)
                cells.append((x, z))
        return set(cells)

    def strong(self, kind, x, y, z, facing, tier=0):
        """A mark, with a tier if the dead there are to be more than they were born."""
        self.b.mob(kind, x, y, z, facing)
        if tier:
            self.b.cells[(x, y, z)] = self.b.cells[(x, y, z)].replace(']', f',tier={tier}]')

    # ------------------------------------------------------------------ the short ways

    def reapers_road(self):
        b, g, low = self.b, self.g, self.LOW
        b.zone = 'great_mill'
        before = set(b.cells)
        gx, gz = GRANARY
        floor = gen_quarry.low_floor
        # out of the granary: a doorway where the grate was, and stairs down, east and then north under the rock
        b.fill(gx, g + 1, gz, gx, g + 3, gz, AIR)
        self.cut(gx + 1, gz - 1, gx + 2, gz + 1, g, 3, self.stone)
        y = self.flight(gx + 3, gz, 'east', g, 5, 'cobblestone', self.stone)
        self.cut(gx + 8, gz - 1, gx + 10, gz + 1, y, 4, self.stone)
        b.set(gx + 10, y + 1, gz + 1, FLOOR_LANTERN)
        y = self.flight(gx + 9, gz - 2, 'north', y, 8, 'cobbled_deepslate', gen_quarry.deep)
        if y != low:
            raise ValueError(f'the stairs under the granary come to {y}, not to {low}')
        top_z = gz - 10
        cx, cz = CAMP
        self.drive([(gx + 9, top_z - 1), (118, top_z - 1), (118, cz), (52, cz), (52, 430), (39, 430), (39, 439)], low, floor)
        b.threshold('to_afternoon', gx + 2, low + 1, top_z - 2, gx + 3, top_z)
        b.threshold('to_night', gx - 1, low + 1, top_z - 2, gx, top_z)
        # the diggers' camp: they were barred in from both ends
        camp = self.round(cx, cz, 7, low, 6, floor, 1510)
        b.zone = 'workings'
        b.loot(cx, low + 1, cz - 5, 'old_way', 'south')
        b.barrels(((cx + 3, low + 1, cz - 5), (cx + 4, low + 1, cz - 4)))
        b.set(cx - 2, low + 1, cz + 4, 'minecraft:campfire[facing=north,lit=false,signal_fire=false,waterlogged=false]')
        for x, z in ((cx - 4, cz + 3), (cx, cz + 5)):
            b.set(x, low + 1, z, 'minecraft:gray_carpet')
        for x, z in ((cx - 3, cz - 4), (cx + 4, cz + 3)):
            b.set(x, low + 1, z, SOUL_FLOOR)
        self.strong('digger', cx - 4, low + 1, cz + 1, 'east', 3)
        self.strong('digger', cx + 3, low + 1, cz + 2, 'west', 3)
        self.strong('sapper', cx + 1, low + 1, cz - 3, 'south', 3)
        b.ambient((cx - 4, cx, cx + 4), low + 3, (cz - 5, cz - 2, cz + 2, cz + 5), 10)
        # the fissure: a door in it, the lever on this side
        fx, fz = FISSURE
        b.zone = 'breach'
        self.cut(fx - 1, fz - 5, fx + 1, fz - 1, low, 3, floor)
        b.set(fx - 1, low + 1, fz - 3, SOUL_FLOOR)
        for x in (fx - 1, fx + 1):
            b.fill(x, low + 1, fz, x, low + 3, fz, 'minecraft:deepslate_bricks')
        b.set(fx, low + 3, fz, 'minecraft:deepslate_bricks')
        b.door(fx, low + 1, fz, 'south', (fx + 1, low + 2, fz - 1), 'north')
        self.skin(before, self.stone)
        return camp

    def road_of_the_three(self):
        b, g = self.b, self.g
        b.zone = 'white_tent'
        gx, gz = COURT
        before = set(b.cells)
        floor = self.stone
        # the door in the court's wall: the lever on the court's side
        for z in (gz - 1, gz + 1):
            b.fill(gx, g + 1, z, gx, g + 3, z, 'minecraft:polished_andesite')
        b.set(gx, g + 3, gz, 'minecraft:polished_andesite')
        b.door(gx, g + 1, gz, 'east', (gx - 1, g + 2, gz - 1), 'west')
        ex, wz, mx = gx + 6, 468, 443
        self.drive([(gx + 2, gz), (ex, gz), (ex, wz), (mx, wz), (mx, 477)], g, floor, every=9)
        for z in range(476, 481):                                # out through the cliff, and clear before it
            for x in range(mx - 1, mx + 2):
                b.fill(x, g + 1, z, x, g + 3, z, AIR)
                b.set(x, g, z, gen_swamp.bank(x, g, z))
        b.threshold('to_foredawn', ex - 1, g + 1, 438, ex + 1, 439)
        b.threshold('to_murk', ex - 1, g + 1, 442, ex + 1, 443)
        # three went this way: where each stopped to pray there is a candle still
        for i, z in enumerate((428, 446, 459)):
            side = 2 if i % 2 else -2
            b.fill(ex + side, g + 1, z, ex + side, g + 2, z, AIR)
            b.set(ex + side, g, z, 'minecraft:polished_andesite')
            b.set(ex + side, g + 1, z, 'minecraft:candle[candles=%d,lit=true,waterlogged=false]' % (3 - i))
        self.skin(before, self.stone)

    def keepers_road(self):
        """The keeper of the light went ashore for oil and bread when the sea would not let him: under it."""
        b, g = self.b, self.g
        b.zone = 'lighthouse'
        before = set(b.cells)
        floor, under = gen_shore.stack, g - 12
        cx, cz = CLEFT
        top = g + 2                                              # the rock the tower stands on
        # the cleft: steps down along the back of the tower, a lamp at their head
        y = self.flight(cx, cz, 'north', top, top - under, 'cobblestone', floor)
        if y != under:
            raise ValueError(f'the steps under the lighthouse come to {y}, not to {under}')
        for x in (cx - 1, cx, cx + 1):                           # (the edge of the rock is ragged: a level sill before the first step)
            for z in (cz + 1, cz + 2):
                b.set(x, top, z, floor(x, top, z))
                b.set(x, top - 1, z, floor(x, top - 1, z))
                b.fill(x, top + 1, z, x, top + 3, z, AIR)
        b.set(cx + 1, top + 1, cz + 2, FLOOR_LANTERN)
        foot = cz - (top - under)                                # the first level row
        sx, sz = STORE
        store = self.round(sx, sz, STORE_R, under, 5, floor, 1540)
        self.drive([(cx, foot), (cx, sz), (sx, sz)], under, floor, every=30)
        # what he kept dry: oil for the light, rope, and a bed for the nights the sea was over the causeway
        b.barrels(((sx + 4, under + 1, sz - 2), (sx + 4, under + 1, sz - 1), (sx + 4, under + 2, sz - 1), (sx + 3, under + 1, sz - 3)))
        b.loot(sx + 4, under + 1, sz + 1, 'under_light', 'west')
        for x, z in ((sx + 1, sz + 4), (sx + 2, sz + 4)):
            b.set(x, under + 1, z, 'minecraft:gray_carpet')
        b.set(sx + 3, under + 1, sz + 3, FLOOR_LANTERN)
        self.strong('oarsman', sx + 1, under + 1, sz, 'west', 1)
        # under the sea: his lamps are still alight, and nobody says who fills them
        wx, wz = SEEP
        px, pz = CLIFF
        turn = pz - 15
        self.drive([(sx, sz - STORE_R + 1), (sx, turn), (px, turn)], under, floor, every=9)
        seep = self.round(wx, wz, SEEP_R, under, 6, floor, 1541)
        for (x, z) in seep:
            if gen_shore.smooth(x, z, 4, 1542) > 0.34 and b.free(x, under + 1, z) and abs(x - wx) + abs(z - wz) > 1:
                b.set(x, under, z, gen_shore.sand(x, under, z))
                b.set(x, under + 1, z, gen_shore.FILM)
        for x, z in ((wx - 6, wz + 1), (wx + 5, wz - 3)):        # the timbers it was propped with when it began to come in
            b.set(x, under, z, floor(x, under, z))
            top_y = under + 1
            while top_y < under + 9 and (b.free(x, top_y, z) or gen_shore.FILM in str(b.get(x, top_y, z))):
                b.set(x, top_y, z, LOG % 'y')
                top_y += 1
            b.set(x + (1 if x < wx else -1), under + 3, z, 'minecraft:wall_torch[facing=%s]' % ('east' if x < wx else 'west'))
        for x, z in ((wx + 6, wz + 1), (wx - 4, wz - 3), (wx + 3, wz + 3), (wx - 3, wz + 4), (wx + 2, wz - 4)):
            b.set(x, under + 1, z, AIR)                          # (nothing is set in a film of water)
        b.loot(wx + 6, under + 1, wz + 1, 'under_sea', 'west')
        self.strong('sand_crab', wx - 4, under + 1, wz - 3, 'south', 1)
        self.strong('sand_crab', wx + 3, under + 1, wz + 3, 'south', 1)
        self.strong('sand_crab', wx - 3, under + 1, wz + 4, 'south', 1)
        self.strong('dockhand', wx + 2, under + 1, wz - 4, 'south', 1)
        b.ambient((wx - 4, wx, wx + 4), under + 4, (wz - 4, wz, wz + 4), 9)
        # up to the port: the door is in the cliff, the lever on this side of it
        up = self.flight(px, pz - 3, 'north', g, 12, 'cobblestone', floor)
        if up != under:
            raise ValueError(f'the steps behind the port come to {up}, not to {under}')
        self.cut(px - 1, pz - 2, px + 1, pz - 1, g, 3, floor)
        for x in (px - 1, px, px + 1):
            for high in (1, 2, 3):
                b.set(x, g + high, pz, 'minecraft:stone_bricks')
            b.set(x, g, pz, 'minecraft:stone_bricks')
            for z in range(pz + 1, pz + 5):                      # and nothing stands before it in the yard
                if self.port_yard(x, z):
                    b.fill(x, g + 1, z, x, g + 3, z, AIR)
        b.door(px, g + 1, pz, 'south', (px + 1, g + 2, pz - 1), 'north')
        b.set(px - 1, g + 1, pz - 1, FLOOR_LANTERN)
        self.skin(before, floor)
        return store

    def port_yard(self, x, z):
        """Whether this column before the door is still cliff or the port's open back yard (not one of its houses)."""
        return z < gen_shore.PZ + gen_shore.T

    # ------------------------------------------------------------------ the hiding places

    def broken_drift(self):
        """The drift that was barred: at its end the floor fell in, and there was a sky under it. They stood the first
        thing they had ever hewn before the hole, and shut the grate."""
        b, low = self.b, self.LOW
        b.zone = 'workings'
        gx, gz = DRIFT
        before = set(b.cells)
        floor = gen_quarry.low_floor
        hx, hz = HALL
        self.cut(gx + 1, gz - 1, hx - HALL_R + 1, gz + 1, low, 3, floor)
        b.set(gx + 5, low + 1, gz + 1, SOUL_FLOOR)
        cells = self.round(hx, hz, HALL_R, low, 8, floor, 1520)
        px, pz = PIT
        for (x, z) in cells:                                     # the hole: over it one is gone, as anywhere under that sky
            if ((x - px) / 3.6) ** 2 + ((z - pz) / 2.4) ** 2 < 1.0 + (hsh(x, 2, z, 1521) - 0.5) * 0.4:
                b.fill(x, low - 6, z, x, low, z, AIR)
                b.set(x, low - 7, z, SKY % 0)
                b.set(x, low - 4, z, VEIL % 1)
        b.fog('first_hewn_fog', hx - HALL_R - 1, low + 1, gz - 1, hx - HALL_R - 1, low + 3, gz + 1, 'z')
        # what else they had begun: blocks to stand behind
        for x, z, high in ((hx - 4, hz - 4, 3), (hx - 3, hz + 5, 2), (hx + 5, hz - 3, 3), (hx + 3, hz + 6, 3)):
            b.set(x, low + 1, z, 'minecraft:polished_diorite')
            b.fill(x, low + 2, z, x, low + high, z, 'minecraft:calcite')
        b.loot(hx + 7, low + 1, hz + 1, 'quarry_sealed', 'west')
        for x, z in ((hx - 6, hz + 3), (hx + 6, hz + 4), (hx + 6, hz - 4)):
            if b.free(x, low + 1, z):
                b.set(x, low + 1, z, SOUL_FLOOR)
        b.ambient((hx - 6, hx - 2, hx + 2, hx + 6), low + 3, (hz - 6, hz - 3, hz + 1, hz + 5, hz + 8), 11)
        self.strong('first_hewn', hx + 3, low + 1, hz + 1, 'west')
        self.skin(before, gen_quarry.deep)

    def hollow(self):
        """Behind the grove: steps down under the rock, and a hollow the bog has seeped into, held up by roots."""
        b, g, den = self.b, self.g, self.DEN
        b.zone = 'isle'
        gx, gz = GROVE
        before = set(b.cells)
        hx, hz = HOLLOW
        self.cut(gx - 1, gz + 1, gx + 1, gz + 4, g, 3, self.mud)
        for x in range(gx - 6, gx + 7):                          # (the grove's edge is ragged: a wall of roots either side of the grate)
            for z in (gz, gz + 1):
                if abs(x - gx) > 1:
                    b.fill(x, g + 1, z, x, g + 5, z, gen_swamp.WOOD if hsh(x, 0, z, 1532) < 0.6 else self.mud)
        b.fill(gx - 1, g, gz, gx + 1, g, gz, self.mud)
        b.fill(gx - 1, g + 4, gz, gx + 1, g + 4, gz, gen_swamp.BARK % 'x')
        b.set(gx + 1, g + 1, gz + 2, FLOOR_LANTERN)
        y = self.flight(gx, gz + 5, 'south', g, 4, 'mud_brick', self.mud)
        self.cut(gx - 1, gz + 9, gx + 1, hz - HOLLOW_R + 1, y, 3, self.mud)
        cells = self.round(hx, hz, HOLLOW_R, y, 9, self.mud, 1530)
        b.fog('old_lanky_fog', gx - 1, y + 1, gz + 11, gx + 1, y + 3, gz + 11, 'x')
        roots = ((hx - 5, hz - 3), (hx + 5, hz - 2), (hx - 4, hz + 5), (hx + 5, hz + 5))
        for x, z in roots:
            top = y + 1
            while top < y + 14 and b.free(x, top, z):
                b.set(x, top, z, gen_swamp.WOOD)
                top += 1
            b.set(x, y + 3, z, gen_swamp.GLOW)
        b.loot(hx, y + 1, hz + 7, 'mire_sealed', 'north')
        self.strong('old_lanky', hx, y + 1, hz + 2, 'north')
        for (x, z) in cells:                                     # a film of the bog on its floor, in patches
            if gen_quarry.smooth(x, z, 4, 1531) > 0.52 and b.free(x, y + 1, z) and hz - 7 < z and abs(x - hx) + abs(z - hz - 7) > 2:
                b.set(x, y + 1, z, gen_swamp.SHALLOWS)
        b.ambient((hx - 3, hx, hx + 3), y + 5, (hz - 4, hz, hz + 4), 9)
        self.skin(before, self.mud)

    # ------------------------------------------------------------------ all of it

    def build(self):
        self.b.seals['old_key'] = [(DRIFT[0], y, z) for y in range(self.LOW + 1, self.LOW + 4) for z in range(DRIFT[1] - 1, DRIFT[1] + 2)]
        self.b.seals['old_key_grove'] = [(x, y, GROVE[1]) for x in range(GROVE[0] - 1, GROVE[0] + 2) for y in range(self.g + 1, self.g + 4)]
        for cells, axis in ((self.b.seals['old_key'], 'z'), (self.b.seals['old_key_grove'], 'x')):
            for cell in cells:
                self.b.set(*cell, f'{MOD}:locked_gate[axis={axis},lock=old]')
        self.reapers_road()
        self.road_of_the_three()
        self.keepers_road()
        self.broken_drift()
        self.hollow()

    def views(self):
        g, low, den = self.g, self.LOW, self.DEN
        gx, gz = GRANARY
        cx, cz = CAMP
        hx, hz = HALL
        ox, oz = HOLLOW
        ex = COURT[0] + 6
        lx, lz = CLEFT
        sx, sz = STORE
        wx, wz = SEEP
        px, pz = CLIFF
        under = g - 12
        return [
            ('ways_cleft_behind_the_light', (lx + 0.5, g + 5.2, lz + 5.5), (lx + 0.5, g, lz - 4)),
            ('ways_cleft_steps', (lx + 0.5, under + 2.6, sz + 3.5), (lx + 0.5, under + 9, lz)),
            ('ways_keepers_store', (sx - 4, under + 2.8, sz - 1.5), (sx + 4, under + 1.8, sz + 1.5)),
            ('ways_under_the_sea', (wx + 0.5, under + 2.6, 762), (wx + 0.5, under + 2.4, 730)),
            ('ways_where_the_sea_came_in', (wx + 0.5, under + 3, wz + 9), (wx + 0.5, under + 2, wz - 2)),
            ('ways_steps_to_the_port', (px + 0.5, under + 2.6, pz - 15.5), (px + 0.5, g + 1, pz - 2)),
            ('ways_port_door', (px - 3.5, g + 2.6, pz + 3.5), (px + 0.5, g + 2, pz + 0.5)),
            ('ways_granary_door', (gx - 5, g + 2.6, gz + 1.5), (gx + 4, g + 1.6, gz + 0.5)),
            ('ways_granary_stairs', (gx + 9.5, low + 2.6, gz - 11.5), (gx + 9.5, low + 8, gz - 1)),
            ('ways_under_the_fields', (112, low + 2.6, cz + 0.5), (90, low + 2.4, cz + 0.5)),
            ('ways_diggers_camp', (cx + 6, low + 2.6, cz + 0.5), (cx - 2, low + 2, cz - 2)),
            ('ways_fissure_door', (39.5, low + 2.6, 437), (39.5, low + 2.2, 444)),
            ('ways_fissure_door_from_the_breach', (39.5, low + 2.6, 450), (39.5, low + 2.2, 444)),
            ('ways_court_door', (COURT[0] - 5, g + 2.6, COURT[1] + 1.5), (COURT[0], g + 2.2, COURT[1])),
            ('ways_road_of_the_three', (ex + 0.5, g + 2.6, 424), (ex + 0.5, g + 2.2, 446)),
            ('ways_mouth_in_the_mire', (442, g + 3, 489), (443.5, g + 2, 477)),
            ('ways_drift_grate', (23, low + 2.6, DRIFT[1] + 0.5), (34, low + 2.4, DRIFT[1] + 0.5)),
            ('ways_drift_hall', (hx - 7, low + 2.8, hz + 1.5), (hx + 4, low + 2.6, hz - 1)),
            ('ways_drift_hole', (hx - 4, low + 4.5, hz - 1.5), (PIT[0] + 0.5, low - 3, PIT[1] + 0.5)),
            ('ways_grove_grate', (GROVE[0] + 0.5, g + 2.6, GROVE[1] - 6), (GROVE[0] + 0.5, g + 2, GROVE[1] + 2)),
            ('ways_hollow', (ox + 0.5, den + 2.8, oz - HOLLOW_R + 2), (ox + 0.5, den + 3.4, oz + 4)),
            ('ways_hollow_from_the_side', (ox - 7, den + 4, oz + 1), (ox + 4, den + 3, oz + 3)),
        ]

    def probes(self):
        return [('ways_store', (STORE[0], self.g - 11, STORE[1] - 2)), ('ways_sea', (SEEP[0], self.g - 11, SEEP[1])),
                ('ways_under_sea', (STORE[0], self.g - 11, 740)), ('ways_camp', (CAMP[0], self.LOW + 1, CAMP[1])), ('ways_road', (COURT[0] + 6, self.g + 1, 452)),
                ('ways_drift', (HALL[0], self.LOW + 1, HALL[1] + 2)), ('ways_hollow', (HOLLOW[0], self.DEN + 1, HOLLOW[1] - 1))]
