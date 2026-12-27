package com.keykeeper.dushi;

import java.util.List;
import java.util.UUID;

import com.keykeeper.dushi.block.MobMarkBlock;
import com.keykeeper.dushi.block.MobMarkBlockEntity;
import com.keykeeper.dushi.entity.OwnDropEntity;
import com.keykeeper.dushi.entity.SoulsMob;
import com.keykeeper.dushi.item.FlaskItem;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * Playing together, checked on the server with two players who are in the world as far as the rules can tell but have
 * nobody at the other end of the wire (so their ticks are counted by hand). Part of {@link WorldTest}.
 */
final class CoopTest {
    private CoopTest() {}

    private static void say(String line) {
        System.out.println("DUSHI SELFTEST coop: " + line);
    }

    private static void check(String what, boolean ok) {
        say(what + "=" + ok + (ok ? "" : " FAILED"));
    }

    private static ServerPlayer stand(ServerLevel level, String name, Vec3 at) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name),
                ClientInformation.createDefault()) {
            /** (The game lets nothing hurt a player whose client has not said that it has loaded the world: these have none.) */
            @Override
            public boolean isInvulnerableTo(ServerLevel world, DamageSource source) {
                return false;
            }

            /** (The game moves a player through their connection, and this one's is borrowed: it would move somebody else.) */
            @Override
            public boolean teleportTo(ServerLevel world, double x, double y, double z, java.util.Set<net.minecraft.world.entity.Relative> relatives,
                    float yaw, float pitch, boolean resetCamera) {
                setPos(x, y, z);
                return true;
            }
        };
        player.connection = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name)).connection;
        player.setPos(at);
        level.addNewPlayer(player);
        player.setGameMode(GameType.ADVENTURE);
        player.setHealth(player.getMaxHealth());
        return player;
    }

    private static void tick(ServerPlayer player, int times) {
        for (int i = 0; i < times; i++) {
            Coop.tick(player, PlayerSoul.of(player));
        }
    }

    /** What each of the two would hear at this moment. */
    private static String hears(ServerPlayer player) {
        Score.tick(player, PlayerSoul.of(player));
        return Score.heard(player);
    }

    private static void strike(ServerPlayer player) {
        player.setHealth(0.0F);
        player.die(player.level().damageSources().generic());
    }

    private static SoulsMob raise(ServerLevel level, MobMarkBlock.Kind kind, BlockPos at) {
        SoulsMob mob = (SoulsMob) kind.type().create(level, EntitySpawnReason.COMMAND);
        mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(mob);
        return mob;
    }

    static void run(ServerLevel level, BlockPos at) {
        ServerPlayer[] both = new ServerPlayer[2];
        try {
            both[0] = stand(level, "FirstTester", Vec3.atBottomCenterOf(at));
            both[1] = stand(level, "SecondTester", Vec3.atBottomCenterOf(at.east()));
            belongings(level, at, both[0], both[1]);
            fight(level, at, both);
            for (int i = 0; i < 2; i++) {
                level.removePlayerImmediately(both[i], Entity.RemovalReason.DISCARDED);
                both[i] = stand(level, i == 0 ? "FirstTester" : "SecondTester", Vec3.atBottomCenterOf(at.east(i)));
            }
            left(level, at, both[0], both[1]);
            lords(level, both[0], both[1]);
        } catch (RuntimeException e) {
            say("FAILED: " + e);
            e.printStackTrace(System.out);
        } finally {
            for (ServerPlayer player : both) {
                if (player != null) {
                    level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                }
            }
            for (Entity left : level.getEntitiesOfClass(Entity.class, new AABB(at).inflate(20.0), e -> e instanceof OwnDropEntity)) {
                left.discard();
            }
        }
    }

    private static void fight(ServerLevel level, BlockPos at, ServerPlayer[] both) {
        ServerPlayer first = both[0];
        ServerPlayer second = both[1];
        PlayerSoul one = PlayerSoul.of(first);
        PlayerSoul two = PlayerSoul.of(second);
        check("two play", Coop.party(level.getServer()).size() == 2);
        // struck down with a partner near: lies, is raised for a gulp
        strike(first);
        check("lies instead of dying", one.down == Coop.DOWN_TICKS && first.isAlive() && first.getHealth() == 1.0F && !Coop.stands(first));
        tick(first, 10);
        check("time runs", one.down == Coop.DOWN_TICKS - 10);
        double pace = first.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) / second.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        check("who lies can crawl, slowly", pace > 0.2 && pace < 0.5
                && first.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH) == 0.0);
        second.setShiftKeyDown(true);
        tick(first, 5);
        check("not raised without a gulp, nor is the partner held", one.lift == 0 && one.down == Coop.DOWN_TICKS - 15 && two.helping == 0);
        ItemStack flask = new ItemStack(Dushi.WARMTH_FLASK.get());
        second.getInventory().add(flask);
        ItemStack carried = second.getInventory().getNonEquipmentItems().stream()
                .filter(stack -> stack.is(Dushi.WARMTH_FLASK.get())).findFirst().orElseThrow();
        int gulps = FlaskItem.charges(carried);
        tick(first, 10);
        check("time stands while one is raised", one.lift == 10 && one.down == Coop.DOWN_TICKS - 15 && two.helping == 10 && Coop.held(second)
                && first.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) == 0.0
                && second.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) == 0.0);
        second.setShiftKeyDown(false);
        tick(first, 1);
        check("letting go lets go", one.lift == 0 && two.helping == 0 && !Coop.held(second)
                && second.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 0.0);
        second.setShiftKeyDown(true);
        tick(first, Coop.LIFT_TICKS);
        second.setShiftKeyDown(false);
        check("raised for one gulp", one.down == 0 && Coop.stands(first) && !Coop.held(second) && FlaskItem.charges(carried) == gulps - 1
                && first.getHealth() > 1.0F && PlayerOwn.of(first).owed.isEmpty());

        // the time runs out away from any lord: dies, and nothing around rises for it
        BlockPos stone = at.offset(3, 0, 0);
        level.setBlock(stone, Dushi.MOB_MARK.get().defaultBlockState().setValue(MobMarkBlock.MOB, MobMarkBlock.Kind.PRISONER), 3);
        MobMarkBlockEntity mark = (MobMarkBlockEntity) level.getBlockEntity(stone);
        mark.wake(level);
        UUID prisoner = mark.mob();
        one.souls = 50;
        strike(first);
        tick(first, Coop.DOWN_TICKS + 1);
        check("dies when the time is out", !first.isAlive() && one.souls == 0 && one.lostSouls == 50);
        check("a partner's death does not raise the dead", prisoner != null && prisoner.equals(mark.mob()));
        level.removePlayerImmediately(first, Entity.RemovalReason.DISCARDED);
        first = stand(level, "FirstTester", Vec3.atBottomCenterOf(at));      // (as the game does it: another body)
        both[0] = first;
        one = PlayerSoul.of(first);

        // a fight with a lord: the fallen one watches, and stands again when it falls
        SoulsMob lord = raise(level, MobMarkBlock.Kind.OVERSEER, at.offset(-4, 0, 0));
        lord.setTarget(second);
        check("a lord fights", lord.fighting());
        MobMarkBlockEntity.resetAround(level, at, 32, first);
        check("another's rest leaves the fight be", lord.getTarget() == second);
        strike(first);
        lord.setTarget(first);
        check("the dead leave alone who lies", lord.getTarget() == second && !lord.canAttack(first));
        tick(first, Coop.DOWN_TICKS);
        check("watches the partner", one.fallen && first.isSpectator() && first.getCamera() == second && first.isAlive());
        Score.fight(level, lord);
        check("the lord's music for the one who fights and the one who watches (" + hears(second) + ", " + hears(first) + ")",
                hears(second).equals("boss_overseer") && hears(first).equals("boss_overseer"));
        lord.showPhase(2);
        Score.fight(level, lord);
        check("its second piece in its second phase (" + hears(second) + ")", hears(second).equals("boss_overseer_2"));
        lord.showPhase(1);
        check("counts among the players still", Coop.party(level.getServer()).size() == 2);
        lord.setHealth(lord.getMaxHealth());
        lord.damageCooldownTime = 0;
        float before = lord.getHealth();
        DamageSource blow = level.damageSources().playerAttack(second);
        lord.hurtServer(level, level.damageSources().magic(), 10.0F);
        float took = before - lord.getHealth();
        say("a blow of 10 took " + took + " of a lord with two players" + (Math.abs(took - 10.0F / 1.35F) < 0.2F ? "" : " FAILED"));
        int[] souls = {one.souls, two.souls};
        lord.die(blow);
        tick(first, 1);
        check("stands again when the lord falls", !one.fallen && Coop.stands(first) && !first.isSpectator() && first.gameMode() == GameType.ADVENTURE
                && first.getHealth() == first.getMaxHealth());
        check("the music of a fallen lord (" + hears(second) + ", " + hears(first) + ")", hears(second).equals("victory") && hears(first).equals("victory"));
        check("a lord's souls to both", one.souls > souls[0] && two.souls > souls[1]);
        int[] shards = new int[2];
        for (OwnDropEntity drop : level.getEntitiesOfClass(OwnDropEntity.class, new AABB(at).inflate(20.0))) {
            if (drop.getItem().is(Dushi.FLASK_SHARD.get())) {
                shards[drop.broadcastToPlayer(first) ? 0 : 1]++;
            }
        }
        check("a lord leaves a share to each", shards[0] == 1 && shards[1] == 1);
        lord.discard();

        // an ordinary one, killed by one of them far from the other
        SoulsMob dead = raise(level, MobMarkBlock.Kind.TOWNSMAN, at.offset(-4, 0, 0));
        souls = new int[] {one.souls, two.souls};
        first.setPos(at.getX() + 500.0, at.getY(), at.getZ());
        dead.setLastHurtByPlayer(second, 100);
        dead.setLastHurtByMob(second);
        dead.die(blow);
        check("souls of the ordinary dead to both, however far", one.souls > souls[0] && two.souls > souls[1]);
        dead.discard();
        first.setPos(Vec3.atBottomCenterOf(at));

        // the last of them falls: both die, and the dead rise
        SoulsMob other = raise(level, MobMarkBlock.Kind.CHAPLAIN, at.offset(-4, 0, 0));
        other.setTarget(second);
        strike(first);
        tick(first, Coop.DOWN_TICKS);
        boolean watched = one.fallen;
        strike(second);
        check("the last one standing dies at once", !second.isAlive());
        tick(first, 1);
        check("and the watcher with them", watched && !first.isAlive() && !one.fallen && first.gameMode() == GameType.ADVENTURE);
        check("then the dead rise", mark.mob() == null || !mark.mob().equals(prisoner));
        other.discard();
        if (mark.mob() != null && level.getEntity(mark.mob()) != null) {
            level.getEntity(mark.mob()).discard();
        }
        level.setBlock(stone, Blocks.AIR.defaultBlockState(), 3);
        for (Entity stain : level.getEntitiesOfClass(com.keykeeper.dushi.entity.SoulStainEntity.class, new AABB(at).inflate(20.0))) {
            stain.discard();
        }
    }

    /**
     * Every lord against two who stand on either side of it and strike it by turns: it has to turn from one to the other,
     * hurt both and answer them both at once; and against one alone it has to do none of that.
     */
    private static void lords(ServerLevel level, ServerPlayer first, ServerPlayer second) {
        BlockPos middle = new BlockPos(0, 290, 0);
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-20, -2, -20), middle.offset(20, 5, 20))) {
            boolean rim = Math.max(Math.abs(pos.getX()), Math.abs(pos.getZ())) == 20;
            level.setBlock(pos, (pos.getY() < middle.getY() || rim ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        AABB stage = new AABB(middle).inflate(24.0, 14.0, 24.0);
        for (MobMarkBlock.Kind kind : MobMarkBlock.Kind.values()) {
            if (kind.boss) {
                lord(level, kind, middle, stage, first, second);
                second.setPos(500.0, 290.0, 500.0);
                lord(level, kind, middle, stage, first, null);
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-20, -2, -20), middle.offset(20, 5, 20))) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static void lord(ServerLevel level, MobMarkBlock.Kind kind, BlockPos middle, AABB stage, ServerPlayer first, ServerPlayer second) {
        ServerPlayer[] both = second == null ? new ServerPlayer[] {first} : new ServerPlayer[] {first, second};
        SoulsMob lord = raise(level, kind, middle);
        int[] hurt = new int[2];
        int[] held = new int[2];
        int turns = 0;
        int longest = 0;
        int since = 0;
        java.util.Map<Integer, Integer> moves = new java.util.TreeMap<>();
        int move = 0;
        int reached = 0;
        net.minecraft.world.entity.LivingEntity before = null;
        var health = net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH;
        for (int time = 0; time < 1600 && lord.isAlive(); time++) {
            for (int i = 0; i < both.length; i++) {
                ServerPlayer player = both[i];
                player.getAttribute(health).setBaseValue(1000.0);
                // (nobody moves them, so they are put back beside it: a couple of steps from its side, one on each)
                double away = 1.8 + lord.getBbWidth() * 0.5 + (time / 400 % 2 == 1 && i == 1 ? 5.0 : 0.0);
                double x = Math.max(-18.0, Math.min(18.0, lord.getX() + (i == 0 ? away : -away)));
                player.setPos(x, middle.getY(), Math.max(-18.0, Math.min(18.0, lord.getZ())));
                player.setHealth(1000.0F);
                player.damageCooldownTime = 0;
                if (time % 40 == i * 20) {
                    lord.damageCooldownTime = 0;
                    // (enough to bring it to its second half by the middle of the time, and not to its end)
                    float blow = lord.getHealth() > lord.getMaxHealth() * 0.4F ? lord.getMaxHealth() * 0.05F : 0.01F;
                    lord.hurtServer(level, level.damageSources().playerAttack(player), blow);
                }
            }
            level.tickNonPassenger(lord);
            for (Entity thing : level.getEntitiesOfClass(Entity.class, stage, e -> e != lord && !(e instanceof ServerPlayer))) {
                if (thing instanceof net.minecraft.world.entity.LivingEntity) {
                    thing.discard();                            // (those it calls, and what they would add to the count)
                } else {
                    level.tickNonPassenger(thing);
                }
            }
            for (int i = 0; i < both.length; i++) {
                hurt[i] += both[i].getHealth() < 1000.0F ? 1 : 0;
                held[i] += lord.getTarget() == both[i] ? 1 : 0;
            }
            if (lord.attackId() != 0 && (lord.attackId() != move || lord.attackTime < reached)) {
                moves.merge(lord.attackId(), 1, Integer::sum);
            }
            move = lord.attackId();
            reached = lord.attackTime;
            if (lord.getTarget() != null && lord.getTarget() != before) {
                turns += before != null ? 1 : 0;
                before = lord.getTarget();
                since = 0;
            }
            longest = Math.max(longest, ++since);
        }
        String name = kind.getSerializedName();
        String told = " turned " + turns + ", held " + held[0] + "/" + held[1] + ", longest " + longest + ", hurt " + hurt[0] + "/" + hurt[1] + ", all at once "
                + lord.answers() + ", moves " + moves;
        if (second == null) {
            check(name + " alone:" + told + " as before", turns == 0 && lord.answers() == 0 && hurt[0] > 0);
        } else {
            check(name + " against two:" + told + " fights both", turns >= 4 && hurt[0] > 0 && hurt[1] > 0 && lord.answers() > 0);
        }
        lord.discard();
        for (Entity left : level.getEntitiesOfClass(Entity.class, stage, e -> !(e instanceof ServerPlayer))) {
            left.discard();
        }
        for (ServerPlayer player : both) {
            player.getAttribute(health).setBaseValue(20.0);
            player.setHealth(20.0F);
            player.removeAllEffects();
            player.clearFire();
        }
    }

    /** The last one standing leaves a lord's fight and sits down at a hearth: the fallen one stands up there. */
    private static void left(ServerLevel level, BlockPos at, ServerPlayer first, ServerPlayer second) {
        BlockPos hearth = at.offset(4, 0, 2);
        level.setBlock(hearth, Dushi.HEARTH.get().defaultBlockState(), 3);
        PlayerSoul one = PlayerSoul.of(first);
        SoulsMob lord = raise(level, MobMarkBlock.Kind.OVERSEER, at.offset(-4, 0, 0));
        lord.setTarget(second);
        one.souls = 70;
        strike(first);
        tick(first, Coop.DOWN_TICKS);
        boolean watched = one.fallen && first.isSpectator();
        lord.setHealth(lord.getMaxHealth() * 0.5F);
        // another one rests while the second still fights: nothing changes
        ServerPlayer third = stand(level, "ThirdTester", Vec3.atBottomCenterOf(hearth.north()));
        BlockHitResult click = new BlockHitResult(Vec3.atCenterOf(hearth), Direction.UP, hearth, false);
        level.getBlockState(hearth).useWithoutItem(level, third, click);
        check("a rest of one who does not fight leaves the fight and the fallen be", watched && one.fallen && lord.getTarget() == second
                && lord.getHealth() < lord.getMaxHealth());
        level.removePlayerImmediately(third, Entity.RemovalReason.DISCARDED);
        second.setPos(Vec3.atBottomCenterOf(hearth.south()));
        level.getBlockState(hearth).useWithoutItem(level, second, click);
        check("the last one rests: the fallen stands up by the hearth", watched && !one.fallen && Coop.stands(first) && !first.isSpectator()
                && PlayerOwn.of(first).owed.isEmpty());
        check("whole, health " + first.getHealth() + " of " + first.getMaxHealth(), first.getHealth() == first.getMaxHealth());
        check("beside who rested", first.distanceTo(second) < 2.0F);
        check("its souls are where it fell, and the lord is whole", one.souls == 0 && one.lostSouls == 70 && lord.getTarget() == null
                && lord.getHealth() == lord.getMaxHealth());
        tick(first, 60);
        check("and it stays on its feet", Coop.stands(first));
        lord.discard();
        level.setBlock(hearth, Blocks.AIR.defaultBlockState(), 3);
        for (Entity stain : level.getEntitiesOfClass(com.keykeeper.dushi.entity.SoulStainEntity.class, new AABB(at).inflate(20.0))) {
            stain.discard();
        }
    }

    private static void belongings(ServerLevel level, BlockPos at, ServerPlayer first, ServerPlayer second) {
        BlockPos place = at.offset(2, 0, 2);
        level.setBlock(place, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(place);
        List<ResourceKey<net.minecraft.world.level.storage.loot.LootTable>> tables = level.getServer().reloadableRegistries().lookup()
                .lookupOrThrow(Registries.LOOT_TABLE).listElementIds().filter(key -> key.identifier().getNamespace().equals(Dushi.MODID)
                        && key.identifier().getPath().startsWith("chests/")).toList();
        chest.setLootTable(tables.get(0));
        Container mine = OwnLoot.box(first, level, chest);
        Container theirs = OwnLoot.box(second, level, chest);
        int things = things(mine);
        boolean full = things > 0 && things(theirs) > 0;
        mine.clearContent();
        mine.setChanged();
        check("a chest of " + tables.get(0).identifier().getPath() + ": something for each, emptied for one only", full
                && things(OwnLoot.box(first, level, chest)) == 0 && things(OwnLoot.box(second, level, chest)) == things(theirs) && chest.getLootTable() != null);
        // a charm an older version lost: the first took the link out of this chest and has it no more, the second has left it there
        chest.setLootTable(tables.stream().filter(key -> key.identifier().getPath().equals("chests/map/cells")).findFirst().orElseThrow());
        net.minecraft.world.item.Item link = Dushi.CHARMS.get(Charm.FETTER_LINK).get();
        PlayerOwn.of(second).chests.remove(PlayerOwn.key(level, place));
        OwnLoot.box(second, level, chest);
        PlayerOwn before = PlayerOwn.of(first);
        int back = OwnLoot.returnCharms(first);
        OwnLoot.returnCharms(second);
        check("a lost charm comes back, once, and only to who lost it", !before.chests.isEmpty() && back > 0 && Forge.count(first, link) == 1
                && Forge.count(second, link) == 0 && OwnLoot.returnCharms(first) == 0);
        for (var charm : Dushi.CHARMS.values()) {
            Forge.take(first, charm.get(), 1);
            Forge.take(second, charm.get(), 1);
        }
        level.setBlock(place, Dushi.SHARD_HEAP.get().defaultBlockState(), 3);
        int[] got = new int[2];
        ServerPlayer[] both = {first, second};
        for (int i = 0; i < 2; i++) {
            for (int click = 0; click < 2; click++) {
                level.getBlockState(place).useWithoutItem(level, both[i], new BlockHitResult(Vec3.atCenterOf(place), Direction.UP, place, false));
            }
            got[i] = Forge.count(both[i], Dushi.FLASK_SHARD.get());
        }
        check("a heap of ash: one shard for each", got[0] == 1 && got[1] == 1);
        level.setBlock(place, Blocks.AIR.defaultBlockState(), 3);

        level.getGameRules().set(GameRules.ADVANCE_TIME, false, level.getServer());
        long clock = level.getDefaultClockTime();
        SoulMechanics.hour(first, 6000);
        SoulMechanics.hour(second, 18000);
        boolean harmed = first.canHarmPlayer(second);
        Coop.calm(level.getServer());
        first.setHealth(first.getMaxHealth());
        boolean struck = first.hurtServer(level, level.damageSources().playerAttack(second), 5.0F);
        check("partners do each other no harm on the map", harmed && !first.canHarmPlayer(second) && !struck && first.getHealth() == first.getMaxHealth());
        level.getGameRules().set(GameRules.PVP, true, level.getServer());
        check("each their own hour", SoulMechanics.hourNow(first) == 6000 && SoulMechanics.hourNow(second) == 18000 && level.getDefaultClockTime() == clock);
        level.getGameRules().set(GameRules.ADVANCE_TIME, true, level.getServer());

        // what is a player's own is written down and read back
        var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        PlayerOwn read = PlayerOwn.CODEC.codec().encodeStart(ops, PlayerOwn.of(second)).flatMap(tag -> PlayerOwn.CODEC.codec().parse(ops, tag)).getOrThrow();
        check("saved and read back", read.hour == 18000 && read.shards.equals(PlayerOwn.of(second).shards) && read.chests.equals(PlayerOwn.of(second).chests)
                && read.shards.size() == 1 && read.chests.size() == 1);
    }

    private static int things(Container box) {
        int count = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            count += box.getItem(slot).getCount();
        }
        return count;
    }
}
