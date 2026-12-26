# The High Stockade

Part of the map "Вышний Острог". What is common to the whole map is in `docs/map.md`.

## The place

- The High Stockade (`tools/gen_map.py`, in its own coordinates; `gen_world.py` sets it down on the floor of the gorge):
  a lower fortress and an upper city on two crags, at an hour of evening that never ends. South gate (hearth, anvil) ->
  ward, cells, walls -> bridge tower (its ground door is opened from inside) -> great bridge -> gate hall (the Overseer;
  a seal behind him) -> square (hearth, anvil) -> cloister and chapter room / bell tower -> covered walk -> the
  cathedral's east gallery -> nave (postern and west door open shortcuts; sacristy hearth) -> crypt under the nave
  (optional, comes out in the alley behind the chapter room) -> choir (the Chaplain) -> treasury and terrace.
  Whoever falls from its walls lands on the floor of the gorge and walks back round to the causeway.

## The folk

The folk (2026-11-02): the Debtor sits in the middle cell of the cell block (25, L0 + 1, 210), where a withered prisoner was; the view `cells_debtor` looks in. See `docs/story.md`, «Народ».

## Its shield and its spell

- `pillory_shield` (the chest `far_tower`, an anvil, the Debtor once the Overseer is down): whoever strikes it with their own hands is slowed for
  `Gear.PILLORY_HOLDS` ticks (`Gear.pilloryGrip`: a lord only a little; `SoulMechanics.onShieldBlock`). What is thrown is not held.
- `LAST_LIGHT` (the chest `belfry`, an anvil, the Candlewife once the Chaplain is down): the first spell that is put on oneself. The game's own
  Resistance, a fifth off every blow; a stronger caster has it longer (`Spell.LIGHT_FOR`, `LIGHT_LONGEST`), never thicker.
