# The barred ways

Part of the map "Вышний Острог". What is common to the whole map is in `docs/map.md`. All of it is `tools/gen_ways.py`, built after every
place: it cuts into what they left. The five grates that led nowhere are two short ways and two hiding places.

## The short ways

Each is shut by an iron door at its far end, the lever on the side a player comes from first (`b.door`).

- The road under the fields: the granary behind the Great Mill -> stairs down thirteen -> a timbered way west under the Stubble -> the diggers'
  camp (`CAMP`: two diggers and a sapper of tier 3; the chest `old_way` with the key `old_key`) -> the door in the fissure behind the Breach. From
  there the sump and the Lower Grate are a minute away, and the Lower Grate's key lies in the granary.
- The road of the three: a door in the court behind the White Tent -> a way through the rock at the valley's level, a candle at each of three
  stops -> a mouth in the cliff north of the Mire's mill. The hour is turned in its long leg.

- The keeper's road (nobody barred it): a cleft in the rock behind the lighthouse (`CLEFT`) -> fourteen steps down -> the keeper's store (`STORE`,
  the chest `under_light`, an oarsman of tier 1) -> under the sea, thirteen under the port's ground -> a hall the sea has seeped into (`SEEP`:
  three crabs and a dockhand of tier 1, the chest `under_sea`) -> steps up to an iron door in the cliff behind the port's back yards (`CLIFF`), its
  lever inside. A minute from the lighthouse to the port's hearth. Its lamps are lit, and nobody says who fills them (the keeper is not decided).

## The hiding places

Both grates are `locked_gate[lock=old]`; one key opens both. The check's names for them are `old_key` and `old_key_grove` (a seal is one sheet).

- The barred drift of the lower workings (`HALL`): a round hall with a hole in its floor and sky under it (`PIT`), blocks to stand behind, the chest
  `quarry_sealed`. `FirstHewnEntity` is an `UnhewnEntity` half as large again: the floor cracks on from under its block in three lines (five under
  half its health), rock falls where its prey stands after the push - and the push is towards the hole, if one stands wrongly.
- The hollow behind the Mother's grove (`HOLLOW`), under four trunks of root, the chest `mire_sealed`. `OldLankyEntity` is a `LankyEntity` a third
  larger: the bog heaves up on along the line of its slam, and at two thirds and one third of its health it calls two marsh lights.

Each leaves 4500 souls, once. Both are `isBoss()` (a bar, music, slain for good) and their marks are `boss`; their size is the attribute SCALE, so model, box and all grow
together, and their reach is multiplied in `hitArc`. They wear their kin's meshes and sounds with textures of their own (`gen_unhewn.first_hewn`,
`gen_lanky.old_one`). Each leaves a charm: `first_chisel` (the first blow at an unhurt foe, `Charm.opening`) and `bog_heart` (hurt less under a
third of one's health, `Charm.enduring`).
