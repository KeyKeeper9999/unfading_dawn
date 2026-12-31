# The Unfading Dawn (unfading_dawn)

A souls-like inside Minecraft: NeoForge mod for Minecraft 26.3. The mod is shown as "The Unfading Dawn" (in Russian «Немеркнущий
рассвет») and its id is `unfading_dawn`: namespace of every block, item and text, the folders of assets and data, the jar.
Its first, working name survives only where the game never shows it: the history of the repository (once `vsratie_dushi1`, now `unfading_dawn`) and, in half, the
Java package `com.keykeeper.dushi`, the class `Dushi` and the `DUSHI_*` switches of the tests. Never bring it back into
anything a player can see. `tools/rename_mod.py OLD NEW` is how the id was changed (text and paths of every tracked file).
The owner writes in Russian; texts exist in Russian and English.

The mod is a souls-like "in the spirit of", with its own world, names and designs: it does not copy the characters, bosses,
items or names of any existing game. Voices, magic and drones are synthesised; iron, swings, wood, water and great bells
stand on field recordings under CC0 (the owner asked for it: synthesised ones came out poor); the music is composed here and played on a free
sampled orchestra (the owner chose it over synthesis). Keep it that way when adding content.

The story the map tells, the traders and items agreed for the next round, and the places thought of after that are in
`docs/story.md` (in Russian). Read it before adding content or writing any text of the game, and keep it up to date.

## Where the rest is

This file holds what is common to the whole mod. Read the others only for the work in hand, and write new knowledge
into the file of its place or topic - here only what every chat needs:

- `docs/places/borough.md`, `stockade.md`, `quarry.md`, `mire.md`, `firwood.md`, `wharf.md`, `stubble.md`, `depths.md`, `ways.md` (what is behind the old barred ways) - a place: its way through,
  its levels, what is left for later, and its own dead and lords (their classes and what is particular about each);
- `docs/map.md` - how the map is generated, set down and checked, and the things learnt the hard way about it;
- `docs/animation.md` - poses, held things, moves: the rules learnt;
- `docs/balance.md` - souls, levels, what each place pays;
- `docs/story.md` - the story, what is built, what is agreed and what comes next (in Russian).
- `docs/workflow.md` - the owner's standing rules: limits, how to wait for runs, pictures, checks, what to hand over and how to report. Read it at the start of a chat.

A new place gets a new file in `docs/places/`.

## Building and checking

The owner allowed the cloud containers the NeoForge and Mojang servers (2026-12-30), so a build and both tests run there too, when GitHub gives no machine:
`apt-get install openjdk-25-jdk-headless`, `./gradlew build --no-daemon`, then the commands of the workflow (`eula.txt` as there; for the client `earlyWindowControl = false`
in `run/config/fml.toml` and `+extension GLX +render` for xvfb, and `SDL_VIDEO_FORCE_EGL=1` if it says "Couldn't find matching GLX visual"; under two minutes for a few pictures). What is handed over is still checked by the build in GitHub Actions
(`.github/workflows/build.yml`) on every push to `main`. The repository is public (`KeyKeeper9999/unfading_dawn`), which is what makes the hosted minutes free:
it must stay public, or go back to a runner of the owner's own. Branches `claude/**` and `sounds**` are built too, each into its own `ci-out-<branch, / as ->` and `ci-shots-<...>`, and cancel only their own runs. A push cancels the run before it, so changes are gathered and pushed together, and nothing is
pushed while a run is awaited. The workflow publishes its results to the `ci-out` branch:

- `summary.txt` - the run in a page (`tools/ci_summary.py`): `RESULT: OK` or `RESULT: LOOK` with what to look at; whether
  each test reached its end, mobs spawned, drills, missing resources, errors of the game, what the map's test did, and
  what changed against the run before (`counts.json`). Read this first and open a log only where it points;
- `sheets/*.jpg` and `sheets/index.txt` - the pictures nine to a sheet, by group, each under its name
  (`tools/ci_sheets.py`: `mobs_<place>`, `gear_held`, `items_player`, `buildings`, `map_<place>`, `map_lords`,
  `map_screens`). Look at the sheets of what was changed, all of them after a change that goes through everything;

- `build.log` - compiler output;
- `unfading_dawn.jar` - the mod (the jar never has a version in its name, so it can simply be overwritten);
- `server.log` - a dedicated server started with `DUSHI_SELFTEST=1`: `SelfTest.java` spawns every mob, makes them fight iron
  golems, drills every move of every mob, drives a stand-in player through souls, levelling, the flask, spells, the hearth,
  the shop and death, prints `DUSHI SELFTEST ...` lines and stops the server;
- pictures and `client.log` - only if the file `.ci/client` exists: the real client is started under xvfb with
  `DUSHI_CLIENTTEST=1`; `client/ClientSelfTest.java` makes a world, lines up mobs, blocks and items, takes screenshots
  and quits. This is how the look of the mod is checked. It adds about five minutes to the run. The client renders in
  software there, a few frames a second, so a picture of a move is taken with the move frozen at a chosen tick
  (`attack(type, id, tick)` in the script) - never by timing. The script also presses the real roll key, dies, respawns
  and walks into the stain, and prints what it measured as `DUSHI CLIENTTEST ...` lines in `client.log`.

The server test ends with `WorldTest.java`: gear numbers, recipes and chest loot as loaded by the game, both buildings set
down from their plans and counted, the marks raising, losing and raising their mobs, and both buildings looked up in the
world the server generated. The client test makes an ordinary world, works on a stone stage at y = 180, and at the end
flies to the nearest outpost and stockade and takes pictures from fixed places of their plans (`view(...)`).

The pictures in full are in the branch `ci-shots` (`shots/NAME.png`), which is large: do not fetch it, take one picture:
`gh api -H "Accept: application/vnd.github.raw" "repos/KeyKeeper9999/unfading_dawn/contents/shots/NAME.png?ref=ci-shots" > NAME.png`.

`git fetch origin +ci-out:refs/remotes/origin/ci-out` and read the files (the branch is written anew every time: without
the `+` a fetch into an existing ref is refused and yesterday's files are read); the commit message of `ci-out` names the
commit of `main` it was built from. A whole run - build, server, then the client's pictures and, beside them in a copy of the tree, the map and its pictures - took
about 45 minutes one after another; `times.log` in `ci-out` says what each part took now. `.ci/gpu` makes the clients try the
owner's video card through WSL and fall back to software (`*.log.gpu` is kept then); tried once, the driver lost the device a minute into the world
(`D3D12: Removing Device`), so it is left off.
If `client.log` stops after the resources are loaded and there are no pictures, look in it for `Failed to create model`:
a model class that asks for a part its mesh does not have (see "mirror" below) stops the client at its loading screen,
and would stop a player's too.

The map (see "The map" below) is built by the same workflow when `.ci/map` exists: a dedicated server is started in a
flat world of forest (the `generator-settings` in the workflow: 73 blocks of ground, its top layer at y = 9) with
`DUSHI_BUILDMAP=map/high_stockade.plan.txt`; `MapBuilder.java` fells the forest where the map goes, sets the plan down,
works the light out again, sets the rules of the world, saves and stops; the world folder is zipped. `ci-out` then also has:

- `map.log` - `DUSHI MAP ...` lines: the size of the plan, what stands in the world (a count of block entities), and the
  light read out at the places listed in `map/light.txt`;
- `High_Stockade.zip` - the map as players get it (unpack into `saves`); the workflow gives the world its shown name
  (`tools/name_world.py`), `map/icon.png` and `map/readme.txt`;
- `mapclient.log` and the pictures `m*` - only if `.ci/mapshots` exists: the client opens the saved world the way a player
  would (`client/MapSelfTest.java`, `DUSHI_MAPTEST=map/views.txt`), says how a newcomer starts (`DUSHI MAPTEST ...`),
  flies to every view of `map/views.txt` and takes a picture, then throws every lever and kills the bosses and says
  what the doors and the seals did.

What is written in `.ci/client` and `.ci/mapshots` is what gets photographed; empty is everything. `.ci/client`: places (`borough` `quarry`
`mire` `firwood` `wharf` `stubble` `depths`), `base` (the stockade's dead, gear, items, buildings) or the beginning of a picture's name (`k6_`);
the roll, the death and the buildings are then left out. `.ci/mapshots`: `borough` `stockade` `quarry` `mire` `firwood` `wharf` `stubble`
`depths` `lords`, or the beginning of a view's name; the levers, the lords' seals and the travelling are then left out (`travel` is the travelling alone). While one place is
worked on, name it in both (a run is then about ten minutes); empty both for the one full run at the end of a stage.

`.ci/skip_server` skips the server self-test (to save minutes while only the map is worked on); delete it and restore
`.ci/client` before finishing, so that everything is checked once together.

Other switches: `.ci/dump_api` makes the workflow write `javap` signatures of the whole game to `ci-out/api/` (useful when
moving to a new Minecraft version: names change a lot between versions); `.ci/ref.txt` lists class files to copy out.

## Layout

- `src/main/java/com/keykeeper/dushi/` - `Dushi` (all registries), `PlayerSoul` (souls, stats, stamina of a player; a data
  attachment synced to the player's own client), `SoulMechanics` (the rules: souls for kills, the stain on death, stamina,
  rolling through blows, backstabs, guard break), `Net` (messages), `Spell`, `Shop`.
- `Forge` (the recipes of the old anvil: parts and souls, each on a shelf: weapons, shields, armour, magic, supplies),
  `block/ForgeBlock`, `client/ForgeScreen` (a tab for every shelf).
- `block/FogGateBlock` - fog before a boss; `sealed=true` is the amber seal that lets nobody through until the boss of
  that room dies (`lift` clears the nearest fog and every seal within reach of the boss's mark).
- `block/PlaceNameBlock` - a threshold nobody sees or feels: a player who steps through it is shown the name of the
  place (`place.unfading_dawn.<id>` in the texts; the list of places is the enum in the block). Every place has its
  hour, and in a world whose time stands still the threshold sets the hour that player sees (`SoulMechanics.hour`: a packet to them alone; the world's clock is not touched); a name is shown
  once, when the player first comes to the place (`PlayerSoul.placesSeen`, by id, saved with the player); `to_night`,
  `to_dusk` and `to_murk` have no name and only do that. No item: a map's builder sets it; with a mob mark in hand it can be seen
  and removed in creative. A hearth remembers the hour it was rested at, for those who come back to it by dying.
- `block/HearthBlock` - rest, level up, and travel: a player can go from the hearth they sit by to any other they have
  rested at (`HearthBlock.travel`, `client/TravelMapScreen`, `client/TravelScreen`; the list is `PlayerSoul.rests`, saved with the player, and is
  sent to the client when the hearth's screen opens). A map's hearth has a name, `site=` in its block state
  (`HearthBlock.Site`, text `hearth.unfading_dawn.<id>`): a new hearth of a map needs a new entry there and its text.
  Arriving is resting: the hour of the place comes back with it.
- `TravelMap` + `client/TravelMapScreen` - the way from hearth to hearth over a picture of the country, mist over every piece
  of it the player has not come through (each player's own). The pictures and their table (`data/unfading_dawn/travel_map.txt`) are drawn from the plan's own blocks by
  `tools/gen_travel_map.py`, at the end of `gen_world.py`. Nothing of it is saved: the world is known for the map by a named hearth
  standing where the table says; a rest opens the piece up to that hearth and what of its place lies before it, the stretch behind a place's last hearth opens when its
  lord's seal is gone, the last piece of all opens everything. In any other world the list (`TravelScreen`) opens. A new hearth of the map is a line in `PIECES` there
  (`check_assets.py` asks). `LATE` there are hearths that are not in the plan: `TravelMap.raise` sets them down in a world already being played (the grove's, behind the Weeping Mother).
- `block/LockedGateBlock` (`locked_gate`) - an iron grate across a way that a map keeps shut until a key is found
  somewhere else: whoever touches it with the key among their things opens the whole gate, for good (the key is kept).
  `lock=` in the state says which key (`LockedGateBlock.Lock`): a new gate is a new entry there and a new key item.
  No item: maps set it.
- `block/ShardBlock` (`shard_heap`) - a flask shard glowing in a heap of ash: taken with a click, once by every player. Flask shards
  are not put in chests: they lie in such heaps or are left by the lords, about two to a part of a map.
- `Clock` + `ClockState` (a level attachment, `Dushi.CLOCK`) - the end of the map: seven `block/ClockSocketBlock`s (the keys of the six gates and
  the keykeeper's `clock_key`) start the clock; a started clock raises the tower of `plan/clock_tower.txt` in the borough as soon as a
  player is near (layer by layer, `Net.Quake` shakes the screens: `DushiClient.onCamera`); at its top `block/TowerEndBlock` is the rope of
  the great bell (everything of the mod's lies down, midnight everywhere, and a colossus rises out of the sea) or the
  Founder's seat (nothing ends). Both ends are watched in a cutscene (`Net.Cutscene`, `client/Cinema`: the camera is a client-only `DollyEntity`
  that the game is made to look through, moved along a keyed path; `client/CutsceneScreen` holds the controls and takes a key to skip; the hud
  is hidden and, for the bell, the render distance raised); `client/EndingScreen` shows the end after it. Where the plans stand is `data/unfading_dawn/clock_sites.txt`,
  written by `gen_world.py`; the plans by `gen_tower.py`. The lords that fell are kept in `ClockState.slain` for the folk's talk.
- The colossus over the sea (`entity/ColossusEntity`, `client/ColossusModel`, `ColossusRenderer`, `Cinema`; the model and its two textures
  by `tools/gen_colossus.py`, the sounds `colossus/*` by `gen_sounds.py`): it stands at `Clock.figureSite()`, about 450 blocks from the tower,
  far beyond where any entity is sent, so it exists **on the client alone** - the server never has one; `Net.Colossus` says where it stands and
  how long ago it began to rise (sent at the rope, and again to whoever logs in, respawns or comes back into the overworld), and its age is read
  off the level's game time. A decoration: nothing can touch or hurt it, it strikes nobody. Three things learnt about drawing something that far:
  the game draws an entity only if the section of the world at the entity's place is built (`LevelExtractor` asks
  `LevelRenderer.isSectionCompiledAndVisible`, never true 450 blocks off), so `Cinema.onTick` keeps the entity beside the camera and
  `ColossusRenderer.getRenderOffset` moves its drawing to where it stands; the fog of the game's own sight is moved out of the way while
  anyone is near enough to see it (`Cinema.onFog`); and an entity put into a client's own world needs a number first (`Entity.setId`; `Cinema`
  gives numbers from 1 000 000 000 up). Its sounds (the sea heaving, three roars) are not positional: `Cinema.tickFigure` plays them at fixed
  ticks of its rising to everyone, and shakes the screens (`DushiClient.shake`).
- `Folk` + `entity/FolkEntity` - the folk of the map (seven people who talk; `client/FolkModel`, `FolkRenderer`, one mesh and
  seven textures by `tools/gen_folk.py`). A click says the next topic the world allows (a lord fallen, the clock started, the
  tower raised, the seat taken: read off `ClockState`) that this player has not heard (`PlayerSoul.heard`), then idle talk.
  A topic is an entry in the enum with its count of lines; its texts are `dialogue.unfading_dawn.<who>.<topic>.<n>`, written in
  `tools/voices/talk.txt` (Russian, with how each is acted) and `talk_en.txt`, and `check_assets.py` checks that the counts and the texts agree. The keykeeper tells of the world the same way (`Folk.KEEPER_TOPICS`), before his advice and wares. Their marks are left alone at a
  rest unless they were killed (`MobMarkBlock.Kind.folk`, like the keykeeper's). The hangman goes for good once the
  Weeping Mother has fallen, and gives the talker a charm, the `hanging_rope`. When a trader among them has nothing new to say, a click
  is idle talk and his wares (`Shop`).
- The folk and the keykeeper speak aloud, in Russian: `Net.Speak.say` puts the lines into the chat of the player who clicked and has their client
  play them one after another (`client/Voices`; the game's "voice" slider; only that player hears them). The sounds `voice.<who>.<topic>.<n>` are in `sounds.json` but not registered.
  They are made outside the build, by `tools/voices/`: `voice_lines.py` (the model VoxCPM2 acts each line, several takes; a video card or patience) ->
  `pick.py` (measures, cleans and picks; `picks.txt` overrules it) -> `finish.py PICKED src/main/resources/assets/unfading_dawn/sounds/voice ogg`, then `SOUNDS_NEW=1` `gen_sounds.py`.
  A line whose text changes needs a new take; `check_assets.py` asks only that every line has some file. Plain living speech, no riddles: the owner judged the old lines dead.
- `Cries` - what the lords who still have words cry in a fight: when he sees who came, at most four lines far apart, at his second phase, dying, now and then over
  a player he killed; heard by all within 48 blocks, written over the hotbar while it sounds (`client/Voices`). Texts `tools/voices/lords.txt` and `lords_en.txt`, the sound by
  `tools/voices/lord_beast.py` (its head says what was learnt); a lord is given words by his id in `Cries.WHO`, eight lines and eight files. How loud a voice is lives in its file alone (the game plays nothing above 1): `LORD_DB` in `lord_beast.py`, `FOLK_DB` in `finish.py`; the music is not turned down under a voice (the owner's word).
- `Shop` - the lists of the keykeeper and five of the folk: a thing, its price, and the lord who has to fall before it is laid out
  (`Ware.after`). `Net.OpenShop` carries whose list it is and what of it is out; `Net.Buy` names the trader's entity and the place in the whole
  list, and the server checks both. Every trader also buys (`Shop.gives`, `Net.Sell`, the second tab of `ShopScreen`). A new material or a thing in neither list needs its price in `Shop.worth`. A new ware is a line there; a new trader also needs a title, `screen.unfading_dawn.shop.<id>`.
- `MapBuilder` (build only) and `client/MapSelfTest` (build only) - see "The map".
- `Coop` - playing together: who plays (`party`), the struck down who lie and are raised for a gulp, the fallen who watch a lord's fight
  (spectators for that time; `PlayerOwn.owed` keeps the death owed by whoever leaves the game meanwhile), and how much hardier the
  dead are (a blow is divided, their health is not raised: the game caps it). A death or a respawn resets the marks only if nobody else
  stands (`othersStand`); a rest always does, but for a lord in a fight with another player. Whatever new looks for players to harm
  should ask `Coop.spared` (`SoulsMob.isFoe`, `setTarget` and `canAttack` do). `CoopTest` plays it through with two stand-in players.
- `PlayerOwn` (attachment, saved, server only) and `OwnLoot` - what is each player's own: the hour they see, their share of every chest of the
  mod (the chest's loot table is never unpacked), the shard heaps they have taken (the block stays; the taker is sent `taken=true`), and
  what the dead leave (`OwnDropEntity`, seen by its heir only).
- `Score` - the music each player ought to hear, decided on the server for every player apart (the fights near them, whether they lie, a crowd of
  the dead, a hearth, the place by its coordinates and biome: `Score.place`) and sent when it changes (`Net.Music`); `client/ScoreClient` plays it and
  sees to how one piece gives way to another, keeps the game's own music silent meanwhile, and gives the menu its theme. A new lord needs
  `boss_<its id>` and `boss_<its id>_2` in `gen_music.py` and among the sounds of `Dushi` (without them it is heard as `hideout`); a new place needs its
  piece, a line in `Score.place` and its name in `ScoreClient.PLACES`.
- `Gear` - what the rules know about any piece of gear, the game's own included: stamina cost, scaling and backstab of
  a weapon (by item tag for vanilla ones), stability of a shield, weight of everything worn or held, and the burden that
  follows from the weight (it decides the roll). `ArmorSet` - the mod's ten suits (the last the coat of those who wound the clock) and the gift of each (the prisoner's,
  the guard's, the rusted plate, the chaplain's, the linen of the Unsleeping, a stonecutter's felt and leather, the
  Mire's coat of scales, a seaman's oilskins). A gift is a function of `Gear` asked where the thing happens (`staminaRegen`,
  `blockCost`, `drowse`, `blastShare`, `wading`, `fireShare`, `thrown`: how far a blow throws - asked by `SoulsMob.shove` and by both
  of its hits); a blow that must be known for what it is says so while it lands (`SoulsMob.rockfall`).
- `Charm` + `item/CharmItem` - the charms: sixteen small things, one or two to a place, one worn at a time (`PlayerSoul.charm`,
  kept through death). A charm is put on by using it and the one worn before comes back into the hand; it is taken off at
  a hearth (`HearthScreen`) and shown beside the flask (`SoulsHud`). What each gives is asked of the enum where the thing
  happens (`Charm.X.more(player)`, `.less(player)`, `.on(player)`). A new charm is an entry there, an icon, its two texts
  and a source: a chest of its place (`gen_data.py`), a lord's drop, or the keykeeper.
- `Spell` - every spell: what it costs, and in `cast` what it does. What pours from a palm (`FLARE`, `HOT_WAX`) is a jet:
  `jetTouches` asks, a quarter of a pace at a time along it, for the nearest point of a thing's box - not for its middle,
  which for a thing as wide as a wagon is out of reach when its side is in one's face - and `lick` takes its shield down
  and its moment of grace after another blow away, so that the flame lands on what it visibly covers. (The moment of grace is `LivingEntity.damageCooldownTime` in this version; `setInvulnerableTime` is something else and changes nothing about it.) `ROOT_SNARE` is a
  `RootEntity` called by a player (`aimed` picks whom the eyes are on); `MARSH_FIRE` is a wisp's flame that, thrown by a
  player, bends towards what is near its way (`SpellBoltEntity.seek`) and clings. A new spell is an entry, its `cast`,
  a glyph in `gen_items.py`, two texts, a recipe and a place it is found.
- Catalysts are `item/CatalystItem` (`Dushi.CATALYSTS`), three to a school: what a spell's strength and its stamina are multiplied by.
- Whatever changes the hand it was used from must return `InteractionResult.SUCCESS.heldItemTransformedTo(...)`: the game puts the thing used back over it otherwise (charms were lost that way until 1.1.2). Test such a thing with `player.gameMode.useItem`, not `stack.use`.
- Shields are `item/GuardShieldItem` (`Dushi.shield`): how much of a blow they take, how much of it costs no stamina, and,
  for those that are more than their numbers, a weight of their own and a trait - the carver's buckler does not slow the
  return of stamina while it is up (`Gear.tiresTheArm`), the scale shield weighs half of what its stability would make
  it, a waker's board throws back whoever struck it (`SoulMechanics.onShieldBlock`), a shell pricks, a rudder's blade and a dial catch some blows free (`Gear.caughtFree`), a pillory holds whoever struck it (`Gear.pilloryGrip`).
- `block/MobMarkBlock` + `MobMarkBlockEntity` - a ring of ash where a mob of a building rises: when a player comes near,
  and again after any rest at a hearth or death within 96 blocks. A slain boss stays slain; a living one goes back and heals.
  A mark has a `tier` (0-3): the same mob with more health, harder blows and more souls (`SoulsMob.TIER_*`), so that a
  later place can use the dead of an earlier one.
- A player within six blocks of a hearth is not noticed by the dead (`PlayerSoul.atHearth`, `SoulsMob.setTarget`); one
  they are already fighting is not let off by running to it.
- `world/` - `Plan` reads a building from `data/unfading_dawn/plan/NAME.txt`, `PlanStructure` picks a level, dry place
  and one of four turns, `PlanPiece` sets the blocks. The worldgen JSON only names the plan.
- `entity/` - `SoulsMob` is the base of every enemy: an attack is a "move" with a wind-up, an impact tick and a recovery,
  known on both sides so the model can show it. `SoulsCombatGoal` walks the mob to its target and lets it choose moves.
  What moves are made of: `hitArc` (a cone before the mob, or in any direction - a tail - and, if asked, through a
  raised shield, which it knocks down), `hitAround`, `shove`, and `strikeLater` - a blow that lands on a place on the
  ground after a delay, the place marked until then (dust sifting down for a falling rock, chips for a crack running
  along the floor). The dead do not turn on each other: `setTarget` ignores another `SoulsMob`.
- A lord against several (`SoulsMob`, "several at once"; nothing of it runs against one player): after each move it weighs whom to turn to
  (`pull`: near, hurting it, long left alone) and never in the middle of one. `quarry(i)` is whom the `i`th spear, rock or helper is
  meant for, `others()` everybody but the target: a new move that aims should ask these, not `getTarget()` alone. `crowdMove` is asked before
  `chooseAttack` every six seconds or so and returns a move that reaches all round. A move made only against several is a `Round`: the pose of an
  existing move, turned round on the spot by the renderer (`shownAttack`, `shownTime`, `shownTurn`), ticked in `roundTick`. `CoopTest.lords` fights every
  lord with two stand-ins and with one.
- `block/ShallowsBlock` (`shallows`; `sea_shallows` is the same thing in the sea's grey, for the Wharf's sands) - a
  hand's depth of water over a floor, which is a floor: no fluid in it, so nobody is slowed and the roll works. `block/SludgeBlock` (`sludge`) lies some seconds where a clot burst, slows
  whoever is not of the dead (`makeStuckInBlock`: the roll too), and leaves the shallows again if it lay in them.
  A mob mark can stand in water (`waterlogged`).
- `block/UnderSkyBlock` (`under_sky`, twelve tones) - a piece of sky: drawn at full brightness whatever the light;
  whoever stands on it is gone, as into the void (the bottom of a pit). `block/SkyVeilBlock` (`sky_veil`, six
  thicknesses) - a sheet of mist with stars, seen through, nothing to the touch; `block/SkyLidBlock` (`sky_lid`, a
  block entity; `client/SkyLidRenderer`) - a square of sky drawn the way the game draws the gate to its End: a roof
  that is no roof is sheets of the one under a tiling of the other. With them `night_shallows`, the shallows in a
  film that shines a little. Maps set them (the Sky Beneath); see `docs/places/depths.md`.
- A mob that must send one more number to its model every frame says it in `SoulsMob.renderExtra()`
  (`BossRenderState.extra`: the Bolt's swing, how far round the Coming is turned in its crack). `SunShaftEntity` has a hue
  (`dusk(...)`: the Coming's violet, `amber(...)`: the Bolt's hall) and may be a ray from a place (`ray(...)`).
- What a lord strikes with that is not itself is an entity that is not a mob, cannot be struck and is not saved, with
  the lord for its owner: `RootEntity`, `GearEntity` (the Bolt's wheels and weights), `TendrilEntity` (the Coming's arms), `WallEyeEntity` (the eyes in the rock of its hall).
  A part of a lord that is far from the box it is struck by can be struck where it is: `FaceEntity` (the Coming's disc) hands a blow on to its lord.
  Summoned by hand such a thing strikes nobody and stays to be looked at (the pictures do that).
- `client/Look` - the mod's looks for the game's own screens, in every world: `MenuScreen` (the main menu: the game's buttons said as lines, before a
  hearth at night under the old fir of the Black Firwood) and `FallenScreen` (death; the world goes grey by `post_effect/grey.json`) stand in for the game's by
  `ScreenEvent.Opening`, the pause gets its word, the hearts and the food are hidden for the bars of `SoulsHud` (which end before a lord's bar in the
  middle). Buttons, fields, sliders, tabs, checkboxes, lists and the hotbar are only pictures under `assets/minecraft/textures/gui`, all by `tools/gen_menu.py`; so are the
  words, one picture to a language. The six sides of the menu's background are taken by the game: `DUSHI_MAPTEST=map/menu.txt DUSHI_MAPONLY=pano` (the figures round the hearth are
  summoned there), then `gen_menu.py run/pano_menu/screenshots`. The same run photographs the menu, the pause, the bars and the death.
- `client/` - models, renderers, `SoulsHud`, `HearthScreen`, `ShopScreen`, the roll key.
- `tools/` - everything generated is generated from here; run `sh tools/build_assets.sh [preview dir]` from the repo root:
  - `modelkit.py` - entity models described once in Python: texture layout, the mesh part of the Java model class (written
    between the `// <generated mesh>` markers) and a software preview render;
  - `gen_withered.py` (ten kinds on one model: prisoner, guard, archer, acolyte, the town's townsman, butcher and
    watchman, the quarry's digger, barrowman and sapper), `gen_knight.py`, `gen_keykeeper.py`, `gen_overseer.py`,
    `gen_chaplain.py`, `gen_hound.py`, `gen_gravedigger.py`, `gen_crawler.py`, `gen_unhewn.py`, `gen_taskmaster.py`,
    `gen_stone_eater.py`, `gen_pike.py`, `gen_lanky.py`, `gen_wisp.py`, `gen_wallower.py`, `gen_mother.py`, `gen_root.py`,
    `gen_sect.py` (the wakeful, the waker and the sleeper on one model), `gen_waxen.py`, `gen_moth.py`, `gen_shatun.py`,
    `gen_elder.py`, `gen_sailor.py` (five seamen on one mesh), `gen_crab.py`, `gen_skua.py`, `gen_capsized.py`,
    `gen_fieldhand.py` (five fieldhands on one mesh), `gen_scarecrow.py`, `gen_stook.py` (and the millstone), `gen_sungazer.py`,
    `gen_dusk.py` (six of the Sky Beneath), `gen_clock.py` (the clockhand, the Bolt, and the works of its hall: a wheel and a weight), `gen_coming.py` (the Coming - with its poses, which it writes into the model - the arm it reaches out of the floor with, and the eyes that open in the rock; all three paint with `duskkit.py`) - the mobs; `gen_anchor.py` (the Helmsman's cast anchor), `gen_beam.py` (a shaft of sunlight, see-through and shining) and `gen_colossus.py` (the figure over the sea, 1024x1024 texture,
    with a preview: `PYTHONPATH=tools python3 tools/gen_colossus.py [preview.png [ages]]`; `NOJAVA=1` leaves the Java model alone; its `pose_at(age)` is what `ColossusModel.setupAnim` does) - things that fly or stand that are not mobs
    (the withered are eleven kinds now: the Mire's drowned too). `Model.mirror` gives a mirrored part the parent of its
    source with "right" turned to "left" in the name: a part whose parent is named otherwise (`leg_r1`, `wing_r`) must be
    given its `parent=`, or the left shin hangs from the right leg - which the preview shows only if one looks, and the
    game refuses outright;
  - `gen_items.py` (icons), `gen_mask.py` (the mask of the Coming, worn as a box model), `gen_shields.py` and `gen_blocks.py` (box models), `gen_sounds.py`, `gen_lang.py` (all texts), `lore.py` (what each thing says of itself, the last lines of its tooltip: a new item needs one, `check_assets.py` asks);
  - `recorded.py` - the recorded side of `gen_sounds.py`: `clang`, `plate`, `rattle`, `chain`, `whoosh` (a swing; `gust` is air nobody
    swings), `wood_knock`, `splash` and `recorded.church` play clips of `tools/recordings/` (origin of each in `SOURCES.md`), sized and
    drawn out to what is asked. A swing is never slowed down to make it longer (it turns into a thud): `stretch` keeps its pitch.
    `recorded.take(k)` gives a second version of a sound; what is heard at every blow has two to five. `levels.json` holds how loud
    each sound was when the game's volumes were set. `SOUNDS_RECORDED=1` writes only these sounds, `SOUNDS_NEW=1` only missing ones.
    `cut_recordings.py LIBRARY` cuts the clips anew from the library of the sound-effects skill (needed only to add a clip);
  - `gen_music.py` (the scores, 48 pieces) and `musickit.py` (what plays them): not run by `build_assets.sh`. It needs
    `apt install libfluidsynth3 musescore-general-soundfont-lossless` (the font is MIT, parts CC0) and three minutes for everything;
    `PYTHONPATH=tools python3 tools/gen_music.py 'boss_bolt*' hearth` makes only the named. How loud each instrument is in a piece is the number
    `db` in its score; a melody whose bar does not add up is refused. Nobody but the owner can hear it: he listens on a page;
  - `gen_armor.py` - worn textures (64x32, the game's armour layout), icons and equipment definitions of the suits;
  - `gen_structures.py` - the buildings, block by block, with top-down and isometric previews; bars, fences and walls
    are written already joined to their neighbours, because nothing joins them during world generation;
  - `gen_data.py` - recipes, chest loot, tags, structure and structure-set JSON;
  - `check_assets.py` - checks that everything registered has its files and names;
  - `gen_world.py` - the map (not run by `build_assets.sh`: `PYTHONPATH=tools python3 tools/gen_world.py [preview dir]`);
    it puts together the land, `gen_village.py` (the Dead Borough), `gen_map.py` (the High Stockade),
    `gen_quarry.py` (the White Pit), `gen_swamp.py` (the Mire), `gen_skete.py` (the Black Firwood), `gen_shore.py`
    (the Morning Wharf), `gen_stubble.py` (the Stubble and its open country; `preview_stubble.py DIR` builds that place alone, in half a minute)
    `gen_travel_map.py` (the picture a player travels by, drawn from the finished world), `gen_ways.py` (the barred ways between them) and `gen_depths.py` (the Sky Beneath: caves far under the ground, the great ones with a sky; `preview_depths.py DIR` builds it alone in seconds and walks it); without a preview directory it takes about three and a half minutes, with one about six;
  - `balance.py` - the sums of the map's progression (`PYTHONPATH=tools python3 tools/balance.py`): it reads
    `map/census.json`, which `gen_world.py` writes (what comes into reach before each lord), so it takes a second -
    run it after `gen_world.py` when the map changed, and by itself when only numbers in the Java changed.

  Never edit generated textures, models, `sounds.json` or the lang files by hand: change the generator and run it.
  Animations (`setupAnim`) are hand-written Java; when a rest pose changes, update the pose in the generator's preview too.

## Conventions

- Item icons are 16x16 in the style of the game's own; 32x32 only for the two-handed weapons. Mobs and blocks are models.
- A weapon's damage, speed and reach are ordinary item attributes; stamina cost, scaling and backstab live in `WeaponItem`.
- The left mouse button is 1 in this version, not 0 (middle 2, right 3): write `InputConstants.MOUSE_BUTTON_LEFT`, and let a test of a click go through `minecraft.mouseHandler`
  (`onMove`, `onButton`) - one that called the screen with a button of its own making passed while no click of a player's worked (1.2.0 to 1.4.1).
- A block state property needs two values at least (the game refuses to register a block otherwise).
- In this version a loot entry's functions are written under the key `modifier` and a pool's conditions under
  `condition` (see `gen_data.py`); `functions`/`conditions` are silently ignored.
- The floor of a yard must not be dirt or grass: trees and flowers are planted after structures and grow through it.
- A boss's bar is shown to players it fights or who stand within 12 blocks, not to everyone who can see the building.
- Everything a player needs has a source: a recipe, a drop, a chest or the keykeeper. When adding an item, add at least
  one of these in `gen_data.py`, the mob's `dropCustomDeathLoot` or `Shop`.
- Dying costs the souls carried and nothing else: belongings are put back in their slots (`SoulMechanics.onPlayerDrops`).
- Flask gulps and spell casts are kept as item wear whose last point is never spent ("broken" in the item definition
  means empty).
- Before adding content, look at the previews; after adding, check `server.log` and the screenshots.

## The map

"Вышний Острог" (the High Stockade) is an adventure map for the mod, one world that grows place by place. It is the
mod's own country, in the spirit of the genre and a copy of nothing in it. The land is a wooded plateau with a gorge cut
into it (`tools/gen_world.py`); the country outside the plan is the flat forest the world itself is made of.

The places, in the order they are played: the Dead Borough (`gen_village.py`; the hub: the yard of the first hearth) ->
the High Stockade (`gen_map.py`) -> the White Pit (`gen_quarry.py`) -> the Mire (`gen_swamp.py`) -> the Black Firwood
(`gen_skete.py`) -> the Morning Wharf (`gen_shore.py`) -> the Stubble (`gen_stubble.py`) -> the Sky Beneath (`gen_depths.py`). Each is behind a locked gate of the hub whose key lies behind
the second lord of the place before it (the last, the Sky Beneath, behind a grate in the quarry's sump). Each has a file in `docs/places/`; how the map is built and checked, and what
went wrong before, is in `docs/map.md`; what each place pays is in `docs/balance.md`.
