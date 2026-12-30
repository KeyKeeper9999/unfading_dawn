#!/usr/bin/env python3
"""Checks that every registered thing has its files: item definitions, models, textures, sounds, names in both languages.
Run from the repo root; exits with 1 if something is missing."""
import glob
import json
import os
import re
import sys

A = 'src/main/resources/assets/unfading_dawn'
J = 'src/main/java/com/keykeeper/dushi'
M = 'unfading_dawn'
problems = []
main = open(f'{J}/Dushi.java').read()
items = set(re.findall(r'(?:weapon|shield|registerItem|registerSimpleItem)\("(\w+)"', main))
spells = re.findall(r'^\s+[A-Z_]+\("(\w+)", SpellSchool', open(f'{J}/Spell.java').read(), re.M)
bolts = re.findall(r'^\s+[A-Z_]+\("(\w+)", [\d.]+, [\d.]+\)', open(f'{J}/entity/SpellBoltEntity.java').read(), re.M)
kinds = re.findall(r'^\s+[A-Z_]+\("(withered_\w+)"', open(f'{J}/entity/WitheredEntity.java').read(), re.M)
mobs = kinds + ['rust_knight', 'gilded_knight', 'keykeeper', 'overseer', 'chaplain', 'carrion_hound', 'gravedigger', 'blind_crawler', 'unhewn', 'first_hewn', 'taskmaster',
               'stone_eater', 'bone_pike', 'lanky', 'old_lanky', 'wisp', 'wallower', 'weeping_mother', 'wakeful', 'waker', 'sleeper', 'waxen', 'sleep_moth', 'shatun', 'elder',
               'dockhand', 'harpooner', 'oarsman', 'pilot', 'sand_crab', 'skua', 'helmsman', 'capsized',
               'reaper', 'mower', 'sackman', 'scorched', 'scarecrow', 'stook', 'sungazer', 'scorched_warden', 'hollow_miller',
               'usher', 'stray_shadow', 'longarm', 'handwalker', 'deepling', 'gut', 'clockhand', 'bolt', 'coming']
# the folk (Folk.java): one entity each; the lines they say are checked below, once the texts are read
folk_src = open(f'{J}/Folk.java').read()
folk = {}
for block in re.split(r'\n    (?=[A-Z]+\(")', folk_src)[1:]:
    head = re.match(r'[A-Z]+\("(\w+)", Pose\.\w+, (\d+),', block)
    if head:
        folk[head.group(1)] = [('idle', int(head.group(2)))] + [(tp, int(n)) for tp, n in re.findall(r'topic\("(\w+)", (\d+)', block.split(';')[0])]
mobs += list(folk)
charms = re.findall(r'^\s+[A-Z_]+\("(\w+)", \d+\)', open(f'{J}/Charm.java').read(), re.M)
armour = re.findall(r'"((?:prisoner|guard|rust|chaplain|vigil|mason|scale|oilskin|reaper|winder)_\w+)"', open(f'{J}/ArmorSet.java').read())
items |= set(armour)
items |= set(charms) | set(spells) | {b + '_bolt' for b in bolts} | {m + '_spawn_egg' for m in mobs} | {'hearth', 'fog_gate', 'mob_mark', 'forge'}
blocks = {'hearth', 'fog_gate', 'mob_mark', 'forge', 'place_name', 'shard_heap', 'locked_gate', 'shallows', 'sludge', 'sea_shallows', 'night_shallows', 'under_sky', 'sky_veil', 'sky_lid', 'clock_socket', 'tower_end'}
entities = set(mobs) | {'soul_stain', 'spell_bolt', 'tar_pot', 'powder_pot', 'thrown_wedge', 'mud_glob', 'root', 'thrown_harpoon', 'thrown_anchor', 'gear', 'tendril', 'coming_face', 'wall_eye', 'colossus', 'dolly', 'wave'}
lang = {l: json.load(open(f'{A}/lang/{l}.json', encoding='utf-8')) for l in ('ru_ru', 'en_us')}
for who, topics in folk.items():
    for tp, n in topics:
        for i in range(n + 1):
            key = f'dialogue.{M}.{who}.{tp}.{i}'
            for l, d in lang.items():
                if (key in d) != (i < n):
                    problems.append(f'{l}: {key} ' + ('is missing' if i < n else 'is there, but Folk.java does not count it'))


def need(path, what):
    if not os.path.exists(path):
        problems.append(f'{what}: missing {path}')
        return False
    return True


def model_ok(ref, seen=()):
    ns, path = ref.split(':')
    if ns != M:
        return
    file = f'{A}/models/{path}.json'
    if not need(file, f'model {ref}'):
        return
    data = json.load(open(file))
    for tex in data.get('textures', {}).values():
        if tex.startswith(M + ':'):
            need(f'{A}/textures/{tex.split(":")[1]}.png', f'texture of {ref}')
    if 'parent' in data and data['parent'] not in seen:
        model_ok(data['parent'], seen + (ref,))


def walk(node):
    if isinstance(node, dict):
        if node.get('type') == 'minecraft:model':
            model_ok(node['model'])
        for v in node.values():
            walk(v)
    elif isinstance(node, list):
        for v in node:
            walk(v)


for name in sorted(items):
    if need(f'{A}/items/{name}.json', f'item {name}'):
        walk(json.load(open(f'{A}/items/{name}.json')))
    key = f'block.{M}.{name}' if name in blocks else f'item.{M}.{name}'
    for l, d in lang.items():
        if key not in d:
            problems.append(f'{l}: no name for {key}')
for name in blocks:
    if need(f'{A}/blockstates/{name}.json', f'block {name}'):
        for variant in json.load(open(f'{A}/blockstates/{name}.json'))['variants'].values():
            for entry in variant if isinstance(variant, list) else [variant]:        # (one model, or several to pick among)
                model_ok(entry['model'])
for name in entities:
    for l, d in lang.items():
        if f'entity.{M}.{name}' not in d:
            problems.append(f'{l}: no name for entity {name}')
for tex in re.findall(r'"(textures/entity/[\w/]+\.png)"', ''.join(open(f).read() for f in glob.glob(f'{J}/client/*.java'))):
    need(f'{A}/{tex}', 'entity texture')
for kind in kinds + ['blind_crawler', 'unhewn', 'unhewn_glow', 'first_hewn', 'first_hewn_glow', 'old_lanky', 'old_lanky_glow', 'taskmaster', 'taskmaster_glow', 'stone_eater', 'stone_eater_glow', 'bone_pike',
                     'bone_pike_glow', 'lanky', 'lanky_glow', 'wisp', 'wisp_glow', 'wallower', 'wallower_glow', 'weeping_mother', 'weeping_mother_glow', 'wakeful', 'wakeful_glow', 'waker', 'waker_glow', 'sleeper',
                     'waxen', 'waxen_glow', 'sleep_moth', 'sleep_moth_glow', 'shatun', 'shatun_glow', 'elder', 'elder_glow', 'elder_asleep_glow',
                     'dockhand', 'harpooner', 'oarsman', 'pilot', 'pilot_glow', 'helmsman', 'helmsman_glow', 'sand_crab', 'skua', 'capsized', 'capsized_glow',
                     'reaper', 'mower', 'sackman', 'scorched', 'scorched_glow', 'hollow_miller', 'hollow_miller_glow', 'scarecrow', 'scorched_warden',
                     'scorched_warden_glow', 'stook', 'sungazer', 'sungazer_glow', 'millstone', 'dusk_beam', 'amber_shaft', 'wall_eye', 'wall_eye_glow', 'gear', 'gear_glow', 'tendril', 'tendril_glow', 'colossus', 'colossus_glow',
                     'usher', 'usher_glow', 'stray_shadow', 'stray_shadow_glow', 'longarm', 'longarm_glow', 'handwalker', 'handwalker_glow', 'deepling',
                     'deepling_glow', 'gut', 'gut_glow', 'clockhand', 'clockhand_glow', 'bolt', 'bolt_glow', 'coming', 'coming_glow']:
    need(f'{A}/textures/entity/{kind}.png', 'entity texture')
# the map to travel by (tools/gen_travel_map.py): its pictures, the names of its places, and a place on it for every named hearth
table = [l.split() for l in open(f'src/main/resources/data/{M}/travel_map.txt')]
pieces = [p[1] for p in table if p[0] == 'piece']
for picture in ['ground', 'under'] + [('under_' if p[1] == '1' else '') + 'fog_' + pieces[int(p[2])] for p in table if p[0] == 'fog']:
    need(f'{A}/textures/gui/travel/{picture}.png', 'picture of the map to travel by')
for p in table:
    for l, d in lang.items():
        if p[0] == 'name' and f'place.{M}.{p[1]}' not in d:
            problems.append(f'{l}: no name for the place {p[1]}')
named = set(re.findall(r'[A-Z_]+\("(\w+)"\)', re.search(r'enum Site.*?;', open(f'{J}/block/HearthBlock.java').read(), re.S).group(0))) - {'none'}
if named != {p[1] for p in table if p[0] == 'site'}:
    problems.append(f'the named hearths and those of the map to travel by differ: {sorted(named ^ {p[1] for p in table if p[0] == "site"})}')
sounds = json.load(open(f'{A}/sounds.json'))
registered = set(re.findall(r'"((?:entity|ui|block|item|player|music|ambient)\.[\w.]+)"', main[main.index('SOUND_NAMES'):main.index('static {', main.index('SOUND_NAMES'))]))
used = set(re.findall(r'sound\("([\w.]+)"\)', ''.join(open(f).read() for f in glob.glob(f'{J}/**/*.java', recursive=True))))
used |= set(re.findall(r'new Net\.Banner\("[\w.]*", [\w.]+, "([\w.]+)"\)', ''.join(open(f).read() for f in glob.glob(f'{J}/**/*.java', recursive=True))))
# the folk's voices are played by the client alone and are not registered: every line said has one, and no other
voiced = {name for name in sounds if name.startswith('voice.')}
for name in voiced ^ {'voice.' + k.split('.', 2)[2] for k in lang['ru_ru'] if k.startswith('dialogue.') and k.count('.') == 4}:
    problems.append(f'voice {name} ' + ('has no line' if name in voiced else 'is missing'))
for name in registered ^ (set(sounds) - voiced):
    problems.append(f'sound {name} is {"not in sounds.json" if name in registered else "in sounds.json but not registered"}')
for name in used - registered:
    problems.append(f'sound {name} is played but not registered')
for name, entry in sounds.items():
    for s in entry['sounds']:
        ref = s if isinstance(s, str) else s['name']
        need(f'{A}/sounds/{ref.split(":")[1]}.ogg', f'sound {name}')
    for l, d in lang.items():
        if 'subtitle' in entry and entry['subtitle'] not in d:
            problems.append(f'{l}: no subtitle for {name}')
for k in set(lang['ru_ru']) ^ set(lang['en_us']):
    problems.append(f'text {k} is not in both languages')
# every thing a player can hold says something of itself (tools/lore.py): spells have their own line, a suit one for its four pieces
spells = {k.split('.')[2] for k in lang['ru_ru'] if k.startswith('spell.') and k.endswith('.desc')}
unspoken = spells | set(armour) | {i for i in items if i.endswith('_spawn_egg') or i.endswith('_bolt')} | {'soul_stain', 'mud_glob'}
told = {k.split('.', 2)[2] for k in lang['ru_ru'] if k.startswith('lore.')}
for name in told - {'set.' + n.split('_')[0] for n in armour}:
    if name not in items:
        problems.append(f'lore of {name}, which is no item')
for name in sorted(set(items) - unspoken - told):
    if f'item.{M}.{name}' in lang['ru_ru']:
        problems.append(f'{name} has no lore')
for name in {n.split('_')[0] for n in armour}:
    if 'set.' + name not in told:
        problems.append(f'the suit {name} has no lore')
# recipes, chest loot and plans may only name items and loot tables that exist
DATA = 'src/main/resources/data/unfading_dawn'
names = set()
for path in glob.glob(f'{DATA}/recipe/*.json') + glob.glob(f'{DATA}/loot_table/chests/**/*.json', recursive=True):
    for ref in re.findall(M + r':(\w+)', open(path).read()):
        if ref not in items:
            problems.append(f'{path}: no such item {ref}')
for path in glob.glob(f'{DATA}/plan/*.txt') + glob.glob('map/*.plan.txt'):
    for ref in re.findall(r'^chest ' + M + r':chests/([\w/]+)', open(path).read(), re.M):
        need(f'{DATA}/loot_table/chests/{ref}.json', f'loot table of {path}')
for name in armour:
    suit = name.split('_')[0]
    for layer in ('humanoid', 'humanoid_leggings'):
        need(f'{A}/textures/entity/equipment/{layer}/{suit}.png', f'worn texture of {name}')
    need(f'{A}/equipment/{suit}.json', f'equipment definition of {name}')
for p in problems:
    print(p)
print(f'{len(items)} items, {len(entities)} entities, {len(sounds)} sounds: {len(problems)} problem(s)')
sys.exit(1 if problems else 0)
