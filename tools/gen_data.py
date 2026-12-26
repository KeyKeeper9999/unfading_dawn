#!/usr/bin/env python3
"""Everything under data/ that is not a building plan: recipes, what the chests of the buildings hold, item tags,
and the worldgen files that make the buildings appear. Run from the repo root."""
import glob
import json
import os

DATA = 'src/main/resources/data'
MOD = 'unfading_dawn'
M = f'{MOD}:'
MC = 'minecraft:'


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(data, f, indent=2)
        f.write('\n')


# ---------------------------------------------------------------------------------------------------- recipes

RECIPES = {}


def shaped(name, pattern, key, count=1, category='equipment', result=None):
    RECIPES[name] = {'type': 'minecraft:crafting_shaped', 'category': category, 'key': key, 'pattern': pattern,
                     'result': {'id': result or M + name, **({'count': count} if count > 1 else {})}}


def shapeless(name, ingredients, count=1, category='misc', result=None):
    RECIPES[name] = {'type': 'minecraft:crafting_shapeless', 'category': category, 'ingredients': ingredients,
                     'result': {'id': result or M + name, **({'count': count} if count > 1 else {})}}


I, N, S, L = MC + 'iron_ingot', MC + 'iron_nugget', MC + 'stick', MC + 'leather'
P, LOG, STRING = '#minecraft:planks', '#minecraft:logs', MC + 'string'
CLOTH, SCRAP, SOUL, GREAT = M + 'tattered_cloth', M + 'rust_scrap', M + 'nameless_soul', M + 'great_soul'
GOLD = MC + 'gold_nugget'

# the hearth: a campfire in an iron brazier on stone, lit with a soul
shaped('hearth', [' N ', 'ICI', 'BBB'], {'N': SOUL, 'I': I, 'C': MC + 'campfire', 'B': MC + 'stone_bricks'}, category='building')
shaped('forge', ['N', 'A', 'L'], {'N': SOUL, 'A': MC + 'anvil', 'L': LOG}, category='building')
# weapons
shaped('club', ['W', 'W', 'S'], {'W': LOG, 'S': S})
shaped('shiv', ['N', 'S'], {'N': N, 'S': S})
shaped('dagger', ['I', 'L'], {'I': I, 'L': L})
shaped('shortsword', ['I', 'I', 'L'], {'I': I, 'L': L})
shaped('longsword', [' I ', ' I ', 'NLN'], {'I': I, 'N': N, 'L': L})
shaped('broadsword', ['II', 'II', ' L'], {'I': I, 'L': L})
shaped('sabre', ['  I', ' I ', 'L  '], {'I': I, 'L': L})
shaped('hatchet', ['IL', 'S '], {'I': I, 'L': L, 'S': S})
shaped('battle_axe', ['III', 'ISI', ' S '], {'I': I, 'S': S})
shaped('flanged_mace', [' I ', 'III', ' S '], {'I': I, 'S': S})
shaped('short_bow', ['S#', 'S#'], {'S': S, '#': STRING})
# shields
shaped('plank_shield', ['PSP', 'PPP'], {'P': P, 'S': S})
shaped('round_shield', [' P ', 'PIP', ' P '], {'P': P, 'I': I})
shaped('guard_shield', ['IPI', 'ILI', ' I '], {'P': P, 'I': I, 'L': L})
shaped('tower_shield', ['RRR', 'RLR', 'RRR'], {'R': SCRAP, 'L': L})
# catalysts
shaped('scholar_staff', ['  A', ' S ', 'S  '], {'A': MC + 'amethyst_shard', 'S': S})
shaped('prayer_beads', [' # ', '#G#', ' # '], {'#': STRING, 'G': GOLD})
shapeless('ember_glove', [L, L, '#minecraft:coals', MC + 'flint'], category='equipment')
# spells: a sheet of paper, a soul to write with, and something of the spell's nature
for name, soul, extra in (('soul_shard', SOUL, MC + 'lapis_lazuli'), ('heavy_soul_shard', GREAT, MC + 'lapis_lazuli'),
                          ('mend', SOUL, MC + 'glow_berries'), ('rebuke', SOUL, MC + 'feather'),
                          ('flare', SOUL, MC + 'gunpowder'), ('fire_orb', GREAT, MC + 'gunpowder')):
    shapeless(name, [MC + 'paper', soul, extra])
# things to throw and to use up
shapeless('tar_pot', [MC + 'clay_ball', '#minecraft:coals', MC + 'gunpowder'], count=2)
shapeless('return_ember', [SOUL, '#minecraft:coals'], count=2)
shapeless('iron_from_scrap', [SCRAP, SCRAP], count=3, result=MC + 'iron_nugget')
# armour: rags of cloth, mail of scrap, plate hammered over the mail, vestments of cloth trimmed with gold
ARMOUR_SHAPES = (['XXX', 'X X'], ['X X', 'XXX', 'XXX'], ['XXX', 'X X', 'X X'], ['X X', 'X X'])
TRIMMED = (['XGX', 'X X'], ['X X', 'XGX', 'XXX'], ['XGX', 'X X', 'X X'], ['X X', 'G G'])
for i, (rags, mail, plate, vestment) in enumerate(zip(
        ('prisoner_hood', 'prisoner_rags', 'prisoner_breeches', 'prisoner_wraps'),
        ('guard_hat', 'guard_hauberk', 'guard_leggings', 'guard_boots'),
        ('rust_helm', 'rust_cuirass', 'rust_tassets', 'rust_sabatons'),
        ('chaplain_mitre', 'chaplain_cassock', 'chaplain_skirt', 'chaplain_shoes'))):
    shaped(rags, ARMOUR_SHAPES[i], {'X': CLOTH})
    shaped(mail, ARMOUR_SHAPES[i], {'X': SCRAP})
    shaped(plate, [' R ', 'RAR', ' I '], {'R': SCRAP, 'A': M + mail, 'I': I})
    shaped(vestment, TRIMMED[i], {'X': CLOTH, 'G': GOLD})


# ---------------------------------------------------------------------------------------------------- chests

def item(name, weight=1, count=None):
    entry = {'type': 'minecraft:item', 'name': name, 'weight': weight}
    if count:
        entry['modifier'] = [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': count[0], 'max': count[1]}}]
    return entry


def nothing(weight):
    return {'type': 'minecraft:empty', 'weight': weight}


def pool(*entries, rolls=1):
    return {'rolls': rolls, 'entries': list(entries)}


CHESTS = {
    # by the keeper's hearth: enough for someone who arrives with empty hands
    'stockade_gate': [pool(item(M + 'plank_shield')), pool(item(M + 'club'), item(M + 'shiv')), pool(item(M + 'tar_pot', count=(2, 3))),
                      pool(item(MC + 'bread', count=(2, 4))), pool(item(M + 'return_ember'))],
    'stockade_cell': [pool(item(CLOTH, count=(2, 4))), pool(item(M + 'shiv'), item(M + 'prisoner_hood'), item(M + 'prisoner_rags'), item(SOUL)),
                      pool(item(MC + 'bread', count=(1, 2)), item(MC + 'bone', count=(1, 3)))],
    'stockade_hall': [pool(item(GREAT, count=(1, 2))), pool(item(SCRAP, count=(3, 6))),
                      pool(item(M + 'broadsword'), item(M + 'battle_axe'), item(M + 'flanged_mace'), item(M + 'tower_shield')),
                      pool(item(I, count=(2, 5))), pool(item(M + 'guard_hat'), item(M + 'guard_hauberk'), item(M + 'guard_leggings'), item(M + 'guard_boots'))],
    'stockade_chapel': [pool(item(GREAT)), pool(item(M + 'mend'), item(M + 'rebuke'), item(M + 'soul_shard'), item(M + 'flare')),
                        pool(item(M + 'chaplain_skirt'), item(M + 'chaplain_shoes')), pool(item(MC + 'gold_ingot', count=(1, 3))),
                        pool(item(M + 'prayer_beads'), item(M + 'scholar_staff'), item(M + 'ember_glove'))],
    # on the roof of the cell block, past the archers
    'stockade_treasure': [pool(item(M + 'flask_shard')), pool(item(GREAT)), pool(item(M + 'return_ember', count=(2, 3))), pool(item(M + 'short_bow'))],
    'outpost': [pool(item(SOUL, count=(1, 2))), pool(item(CLOTH, count=(1, 3)), item(SCRAP, count=(1, 2))), pool(item(MC + 'bread', count=(1, 3))),
                pool(item(M + 'club'), item(M + 'dagger'), item(M + 'plank_shield'), item(M + 'short_bow'), item(M + 'tar_pot', count=(2, 2)), nothing(2)),
                pool(item(M + 'flask_shard'), nothing(9)), pool(item(MC + 'arrow', count=(4, 8)), nothing(1))],
}

# The chests of the map "High Stockade" (tools/gen_map.py): each holds exactly what is listed, the same for everyone.
# The charms lie in them one to a place (the knot of ash is the keykeeper's: see Shop.java).
MAP_CHESTS = {
    # the Dead Borough: what a newcomer starts with is poor on purpose; the town's blind alleys make up for it
    'start': [(M + 'broken_sword', 1), (M + 'plank_shield', 1), (M + 'tar_pot', 2)],
    'borough_alley': [(M + 'club', 1), (CLOTH, 2)],
    'borough_nook': [(SCRAP, 3), (CLOTH, 2)],
    'borough_house': [(M + 'prisoner_rags', 1), (M + 'return_ember', 1), (SOUL, 1)],
    'borough_yard': [(M + 'hatchet', 1), (M + 'tar_pot', 2)],
    'tanners': [(M + 'prisoner_wraps', 1), (CLOTH, 4), (SCRAP, 2)],
    'market': [(M + 'round_shield', 1), (SOUL, 1), (SCRAP, 2)],
    'shambles_yard': [(M + 'dagger', 1), (SCRAP, 3)],
    'butchers': [(SOUL, 1), (M + 'tar_pot', 3), (CLOTH, 2)],
    'chapel': [(GREAT, 1), (SCRAP, 4), (M + 'return_ember', 2), (M + 'coffin_nail', 1)],
    # the High Stockade (flask shards are not in chests: they lie in the ash, see ShardBlock, or are left by the lords)
    'gatehouse': [(SCRAP, 3), (M + 'tar_pot', 2), (SOUL, 1)],
    'cells': [(CLOTH, 3), (SOUL, 1), (M + 'shiv', 1), (M + 'fetter_link', 1)],
    'store': [(SCRAP, 4), (M + 'tar_pot', 3), (MC + 'arrow', 12)],
    'far_tower': [(SOUL, 2), (SCRAP, 2), (M + 'pillory_shield', 1)],
    'bridge_tower': [(M + 'short_bow', 1), (MC + 'arrow', 16), (M + 'return_ember', 1)],
    'smithy': [(SCRAP, 4), (CLOTH, 4), (SOUL, 1)],
    'chapter': [(M + 'rebuke', 1), (M + 'prayer_beads', 1), (GREAT, 1)],
    'chapter_arms': [(M + 'guard_hauberk', 1), (SOUL, 2), (SCRAP, 3)],
    'tower_nook': [(M + 'tar_pot', 4), (M + 'return_ember', 2)],
    'belfry': [(GREAT, 1), (M + 'return_ember', 1), (M + 'last_light', 1)],
    'west_gallery': [(M + 'guard_shield', 1), (GREAT, 1), (SCRAP, 4)],
    'sacristy': [(M + 'mend', 1), (M + 'return_ember', 2), (SOUL, 2), (M + 'candle_stub', 1)],
    'crypt': [(GREAT, 1), (M + 'rust_cuirass', 1)],
    'crypt_side': [(SCRAP, 6), (M + 'heavy_soul_shard', 1), (SOUL, 2)],
    'treasury': [(GREAT, 3), (M + 'quarry_key', 1)],          # the key of the Quarrymen's Gate: the way to the White Pit
    'treasury_arms': [(M + 'chaplain_skirt', 1), (M + 'chaplain_shoes', 1), (M + 'tower_shield', 1)],
    # the White Pit (tools/gen_quarry.py)
    'quarry_shed': [(M + 'powder_pot', 4), (M + 'iron_wedge', 2), (SCRAP, 3), (M + 'stone_hammer', 1)],
    'quarry_field': [(M + 'iron_wedge', 3), (SOUL, 2), (M + 'return_ember', 1), (M + 'carver_buckler', 1)],
    'quarry_shop': [(GREAT, 1), (M + 'iron_wedge', 2), (CLOTH, 4), (M + 'wedge_cord', 1)],
    'quarry_eyes': [(GREAT, 2), (M + 'powder_pot', 3), (M + 'soul_scatter', 1)],
    'quarry_rim': [(M + 'powder_pot', 4), (M + 'return_ember', 2), (SOUL, 2)],
    'quarry_workings': [(GREAT, 2), (M + 'iron_wedge', 3)],
    'quarry_stall': [(GREAT, 1), (M + 'rust_helm', 1), (SCRAP, 6), (M + 'mason_apron', 1)],                # a stonecutter's peg: what hung on it
    'quarry_breach': [(GREAT, 4), (M + 'return_ember', 3), (M + 'iron_wedge', 4), (M + 'mire_key', 1)],      # the key of the Mire Gate
    # the Mire (tools/gen_swamp.py)
    'mire_end': [(GREAT, 1), (M + 'tar_pot', 4), (CLOTH, 4), (M + 'fish_knife', 1)],
    'mire_loft': [(GREAT, 2), (M + 'return_ember', 2), (M + 'withe', 2), (M + 'scale_coat', 1)],
    'mire_gallows': [(GREAT, 2), (SCRAP, 6), (M + 'withe', 3), (M + 'marsh_fire', 1)],
    'mire_stage': [(M + 'boat_hook', 1), (M + 'bone_scale', 3), (M + 'return_ember', 1), (M + 'pike_tooth', 1)],      # the fishers' stage: what they fished with
    'mire_cove': [(GREAT, 3), (M + 'heavy_soul_shard', 1), (M + 'bone_scale', 2), (M + 'fish_spear', 1)],
    'mire_mill': [(GREAT, 2), (M + 'return_ember', 3), (SCRAP, 6), (M + 'scale_shield', 1)],
    'mire_hollow': [(GREAT, 3), (M + 'tar_pot', 4), (M + 'withe', 3), (M + 'root_snare', 1)],
    'mire_grove': [(GREAT, 5), (M + 'return_ember', 3), (M + 'bone_scale', 4), (M + 'weeping_herb', 1), (M + 'firwood_key', 1)],      # the key of the Wood Wicket
    # the Black Firwood and the skete (tools/gen_skete.py)
    'firwood_stakes': [(GREAT, 2), (M + 'bleached_linen', 4), (M + 'return_ember', 2), (M + 'waker_board', 1)],
    'firwood_shrine': [(M + 'waker_mallet', 1), (M + 'candle_wax', 4), (GREAT, 2)],                # what the waker of the shrine would have left to the next
    'firwood_den': [(GREAT, 4), (M + 'shatun_hide', 2), (SCRAP, 6)],
    'skete_tent': [(M + 'vigil_cowl', 1), (M + 'vigil_wraps', 1), (M + 'bleached_linen', 4)],
    'skete_altar': [(M + 'vigil_wax', 1), (M + 'candle_wax', 4), (GREAT, 2)],
    'skete_wax_yard': [(M + 'vigil_staff', 1), (M + 'candle_wax', 8), (GREAT, 3), (M + 'hot_wax', 1)],
    'skete_store': [(GREAT, 6), (M + 'return_ember', 3), (M + 'vigil_shift', 1), (M + 'vigil_skirt', 1), (M + 'shore_key', 1)],      # the key of the Sea Gate
    # the Morning Wharf (tools/gen_shore.py)
    'wharf_office': [(GREAT, 3), (M + 'return_ember', 3), (M + 'sailcloth', 4), (M + 'oilskin_smock', 1)],
    'wharf_loft': [(M + 'harpoon', 1), (M + 'tarred_rope', 4), (GREAT, 2)],                        # the net loft: what the whalers hung up to dry
    'wharf_shed': [(M + 'cargo_hook', 1), (M + 'tarred_rope', 3), (M + 'tar_pot', 4)],
    'ship_hold': [(GREAT, 5), (M + 'oilskin_souwester', 1), (M + 'sailcloth', 6), (M + 'return_ember', 2), (M + 'rudder_shield', 1)],
    'mole_end': [(GREAT, 3), (M + 'crab_shell', 3), (M + 'oar', 1), (M + 'ebb', 1)],
    'spit_wreck': [(GREAT, 3), (M + 'oilskin_boots', 1), (M + 'crab_shell', 3), (M + 'tarred_rope', 2)],
    'boulders_cache': [(GREAT, 4), (M + 'return_ember', 3), (M + 'oilskin_trousers', 1), (M + 'shell_shield', 1)],
    'lighthouse_cellar': [(GREAT, 4), (M + 'sailcloth', 4), (M + 'tarred_rope', 4), (M + 'crab_shell', 4), (M + 'ninth_wave', 1)],
    'under_light': [(GREAT, 5), (M + 'return_ember', 3), (M + 'tarred_rope', 4), (M + 'sailcloth', 4), (M + 'tar_pot', 4)],     # under the rock: what the keeper kept dry
    'under_sea': [(GREAT, 4), (M + 'crab_shell', 5), (M + 'powder_pot', 3)],                          # half way ashore, where the sea has seeped in
    'lighthouse_lamp': [(GREAT, 6), (M + 'sea_knot', 1), (M + 'return_ember', 3), (M + 'stubble_key', 1)],          # the key of the Reapers' Gate
    # the Stubble (tools/gen_stubble.py)
    'stubble_field': [(GREAT, 3), (M + 'rye_straw', 4), (M + 'return_ember', 2), (M + 'reaper_sickle', 1), (M + 'reaper_hat', 1)],   # what somebody left in the corn
    'stubble_barn': [(GREAT, 4), (M + 'flour_sack', 4), (M + 'rye_straw', 4), (M + 'thresh_flail', 1), (M + 'reaper_shirt', 1)],
    'stubble_mill': [(GREAT, 7), (M + 'return_ember', 3), (M + 'flour_sack', 6), (M + 'twin_ear', 1), (M + 'dry_wind', 1),
                     (M + 'depths_key', 1)],                                                       # the Miller's own; and the key of the Lower Grate
    # the Sky Beneath (tools/gen_depths.py): what those who wound the clock left on their way down, and what has settled there since
    'depths_brink': [(GREAT, 4), (M + 'return_ember', 3), (M + 'winder_cap', 1), (M + 'dusk_sliver', 2)],
    'depths_water': [(GREAT, 5), (M + 'return_ember', 2), (M + 'tar_pot', 4), (M + 'winder_boots', 1), (M + 'dusk_sliver', 3)],
    'depths_island': [(GREAT, 6), (M + 'powder_pot', 4), (M + 'still_hour', 1), (M + 'clock_brass', 3)],
    'depths_works': [(GREAT, 5), (M + 'return_ember', 3), (M + 'rust_scrap', 6), (M + 'winder_coat', 1), (M + 'dial_shield', 1), (M + 'clock_brass', 4)],
    'depths_causeway': [(GREAT, 5), (M + 'return_ember', 2), (M + 'winder_breeches', 1), (M + 'usher_nail', 1)],
    'depths_ledge': [(GREAT, 4), (M + 'powder_pot', 4), (M + 'tar_pot', 4), (M + 'spare_second', 1), (M + 'dusk_sliver', 4)],
    'depths_tear': [(GREAT, 12), (M + 'return_ember', 4), (M + 'dusk_ray', 1), (M + 'dusk_sliver', 4)],
    # behind the old grates (tools/gen_ways.py): the diggers' camp under the fields, with the key of those grates; and what the two strong dead kept
    'old_way': [(GREAT, 2), (M + 'powder_pot', 4), (M + 'iron_wedge', 4), (M + 'old_key', 1)],
    'quarry_sealed': [(GREAT, 4), (M + 'dusk_sliver', 4), (M + 'mason_cap', 1), (M + 'mason_breeches', 1), (M + 'mason_boots', 1)],
    'mire_sealed': [(GREAT, 4), (M + 'clock_brass', 4), (M + 'scale_hood', 1), (M + 'scale_leggings', 1), (M + 'scale_waders', 1)],
}
for _name, _items in MAP_CHESTS.items():
    CHESTS['map/' + _name] = [pool(item(_id, count=(_n, _n)) if _n > 1 else item(_id)) for _id, _n in _items]

# ---------------------------------------------------------------------------------------------------- tags and worldgen

TAGS = {
    f'{MOD}/tags/item/repairs_cloth': [CLOTH, M + 'bleached_linen', M + 'sailcloth'],
    f'{MOD}/tags/item/repairs_scrap': [SCRAP],
    # where the buildings may stand: any land of the overworld (water and cliffs are ruled out by the structure itself)
    f'{MOD}/tags/worldgen/biome/has_structure': ['#minecraft:is_overworld'],
    'minecraft/tags/item/head_armor': [M + n for n in ('prisoner_hood', 'guard_hat', 'rust_helm', 'chaplain_mitre', 'vigil_cowl', 'mason_cap', 'scale_hood', 'oilskin_souwester', 'reaper_hat', 'winder_cap', 'coming_mask')],
    'minecraft/tags/item/chest_armor': [M + n for n in ('prisoner_rags', 'guard_hauberk', 'rust_cuirass', 'chaplain_cassock', 'vigil_shift', 'mason_apron', 'scale_coat', 'oilskin_smock', 'reaper_shirt', 'winder_coat')],
    'minecraft/tags/item/leg_armor': [M + n for n in ('prisoner_breeches', 'guard_leggings', 'rust_tassets', 'chaplain_skirt', 'vigil_skirt', 'mason_breeches', 'scale_leggings', 'oilskin_trousers', 'reaper_breeches', 'winder_breeches')],
    'minecraft/tags/item/foot_armor': [M + n for n in ('prisoner_wraps', 'guard_boots', 'rust_sabatons', 'chaplain_shoes', 'vigil_wraps', 'mason_boots', 'scale_waders', 'oilskin_boots', 'reaper_bast', 'winder_boots')],
}


def structure(plan):
    # no monsters of the game's own spawn inside: the dead of the place are put there by its marks
    return {'type': f'{MOD}:plan', 'plan': plan, 'biomes': f'#{MOD}:has_structure', 'step': 'surface_structures',
            'terrain_adaptation': 'beard_thin', 'spawn_overrides': {'monster': {'bounding_box': 'full', 'spawns': []}}}


STRUCTURE_SETS = {
    # a stockade every few hundred blocks where the land allows (many places are too steep or too wet), outposts far more often but never right beside a stockade
    'stockades': {'placement': {'type': 'minecraft:random_spread', 'salt': 918273645, 'spacing': 24, 'separation': 10},
                  'structures': [{'structure': f'{MOD}:stockade', 'weight': 1}]},
    'outposts': {'placement': {'type': 'minecraft:random_spread', 'salt': 564738291, 'spacing': 14, 'separation': 6,
                               'exclusion_zone': {'other_set': f'{MOD}:stockades', 'chunk_count': 6}},
                 'structures': [{'structure': f'{MOD}:outpost', 'weight': 1}]},
}

# The Mire's own biome. A map's builder lays it over the place (MapBuilder, map/biomes.txt); the game never generates it.
# The game darkens whatever fog and sky a biome names by the hour (data/minecraft/timeline/day.json), and towards
# the setting or the risen sun it paints both orange, which no biome can take away: so the Mire's hour is one of full
# day (PlaceNameBlock.MURK), when the game leaves them as they are named here, and its gloom is its own - the fog and
# the sky dark, and what light the sky gives cut to less than half and turned green.
MIRE = {
    'attributes': {
        'minecraft:visual/fog_color': '#46603c',
        'minecraft:visual/sky_color': '#3a5433',
        'minecraft:visual/fog_start_distance': 0.0,
        'minecraft:visual/fog_end_distance': 72.0,
        'minecraft:visual/sky_fog_end_distance': 64.0,
        'minecraft:visual/cloud_fog_end_distance': 128.0,      # no clouds: they are further off than this, and white
        'minecraft:visual/sky_light_factor': 0.42,
        'minecraft:visual/sky_light_color': '#b4e09c',
        'minecraft:visual/ambient_light_color': '#0a140a',
        'minecraft:visual/water_fog_color': '#1e2a16',
        'minecraft:visual/water_fog_end_distance': {'argument': 0.6, 'modifier': 'multiply'},
        'minecraft:visual/ambient_particles': {'argument': [{'particle': {'type': 'minecraft:spore_blossom_air'}, 'probability': 0.006}], 'modifier': 'append'},
    },
    'carvers': [],
    'downfall': 0.9,
    'effects': {'dry_foliage_color': '#6b5a34', 'foliage_color': '#5a7436', 'grass_color': '#57703a', 'water_color': '#4f6f4a'},
    'features': [],
    'has_precipitation': True,
    'temperature': 0.8,
}

# The Morning Wharf's biome: a morning mist over the sea, pale and a little warm, the far end of the long pier just lost
# in it; the game itself lights its edge towards the risen sun (the hour is PlaceNameBlock.SUNRISE), and here that is
# wanted. The sea is grey-green and one cannot see far into it.
SHORE = {
    'attributes': {
        'minecraft:visual/fog_color': '#cfc8bc',
        'minecraft:visual/sky_color': '#a9bccb',
        'minecraft:visual/fog_start_distance': 0.0,
        'minecraft:visual/fog_end_distance': 132.0,
        'minecraft:visual/sky_fog_end_distance': 120.0,
        'minecraft:visual/water_fog_color': '#1d3b42',
        'minecraft:visual/water_fog_end_distance': {'argument': 0.7, 'modifier': 'multiply'},
        # a wave now and then, a gull more seldom (one event, weighted: see gen_sounds.WEIGHTS); about one of them in twenty
        # seconds, and none of it a loop, so nothing goes on sounding when one has left the shore
        'minecraft:audio/ambient_sounds': {'additions': {'sound': f'{MOD}:ambient.shore.sea', 'tick_chance': 0.0025}},
    },
    'carvers': [],
    'downfall': 0.5,
    'effects': {'dry_foliage_color': '#8a7a4c', 'foliage_color': '#6f8a4a', 'grass_color': '#7d9458', 'water_color': '#4c8794'},
    'features': [],
    'has_precipitation': True,
    'temperature': 0.6,
}

# The Stubble's biome: the afternoon of a harvest day. A white, hot sky with hardly any blue left in it; the far end of
# a field lost in a haze the colour of chaff; and the grass of the place - which is its corn, standing and cut - the
# colour of ripe rye. Grasshoppers, all the time.
STUBBLE = {
    'attributes': {
        'minecraft:visual/fog_color': '#f0e0b2',
        'minecraft:visual/sky_color': '#7fb2e8',
        'minecraft:visual/fog_start_distance': 24.0,
        'minecraft:visual/fog_end_distance': 150.0,
        'minecraft:visual/sky_fog_end_distance': 140.0,
        'minecraft:visual/cloud_fog_end_distance': 128.0,      # a bare sky: the clouds are further off than this
        'minecraft:visual/sky_light_color': '#fff2d2',         # and the light of it is the colour of straw
    },
    'carvers': [],
    'downfall': 0.0,
    'effects': {'dry_foliage_color': '#b89a4a', 'foliage_color': '#9a9a48', 'grass_color': '#d6b24e', 'water_color': '#6a8c8a'},
    'features': [],
    'has_precipitation': False,
    'temperature': 1.6,
}

# The biome of the Sky Beneath: the hour after sunset, kept under a hill. The place is shut in on every side and no sky
# of the game's is seen from it - its sky is blocks (UnderSkyBlock) that are drawn at their own brightness; what the
# biome gives is the fog, a dark blue, which is the horizon those blocks fade into a long way off, and a little light
# of the same colour that is everywhere and comes from nowhere, so that the dark of the place is blue and not black.
# Its hour is noon (PlaceNameBlock.BLUE_HOUR): at night the game would blacken the fog.
UNDER_SKY = {
    'attributes': {
        'minecraft:visual/fog_color': '#0b0f2e',
        'minecraft:visual/sky_color': '#03040b',
        'minecraft:visual/fog_start_distance': 26.0,
        'minecraft:visual/fog_end_distance': 124.0,
        'minecraft:visual/sky_fog_end_distance': 110.0,
        'minecraft:visual/cloud_fog_end_distance': 128.0,
        'minecraft:visual/sky_light_factor': 0.2,
        'minecraft:visual/sky_light_color': '#6a70c8',
        'minecraft:visual/ambient_light_color': '#0e1130',
        'minecraft:visual/water_fog_color': '#05061a',
        'minecraft:visual/ambient_particles': {'argument': [{'particle': {'type': 'minecraft:white_ash'}, 'probability': 0.0025}], 'modifier': 'append'},
    },
    'carvers': [],
    'downfall': 0.0,
    'effects': {'dry_foliage_color': '#2a2c4a', 'foliage_color': '#2a2c4a', 'grass_color': '#2a2c4a', 'water_color': '#0c0e2a'},
    'features': [],
    'has_precipitation': False,
    'temperature': 0.5,
}

if __name__ == '__main__':
    write_json(f'{DATA}/{MOD}/worldgen/biome/under_sky.json', UNDER_SKY)
    write_json(f'{DATA}/{MOD}/worldgen/biome/stubble.json', STUBBLE)
    write_json(f'{DATA}/{MOD}/worldgen/biome/mire.json', MIRE)
    write_json(f'{DATA}/{MOD}/worldgen/biome/shore.json', SHORE)
    for old in glob.glob(f'{DATA}/{MOD}/recipe/*.json'):
        os.remove(old)
    for name, recipe in RECIPES.items():
        write_json(f'{DATA}/{MOD}/recipe/{name}.json', recipe)
    for name, pools in CHESTS.items():
        write_json(f'{DATA}/{MOD}/loot_table/chests/{name}.json', {'type': 'minecraft:chest', 'pools': pools})
    for path, values in TAGS.items():
        write_json(f'{DATA}/{path}.json', {'values': values})
    for plan in ('stockade', 'outpost'):
        write_json(f'{DATA}/{MOD}/worldgen/structure/{plan}.json', structure(plan))
    for name, data in STRUCTURE_SETS.items():
        write_json(f'{DATA}/{MOD}/worldgen/structure_set/{name}.json', data)
    print(f'{len(RECIPES)} recipes, {len(CHESTS)} chests, {len(TAGS)} tags')
