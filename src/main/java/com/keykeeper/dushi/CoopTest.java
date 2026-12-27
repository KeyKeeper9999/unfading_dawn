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
                ClientInformation.createDefault());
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
