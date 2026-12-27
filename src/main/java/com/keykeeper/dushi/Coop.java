package com.keykeeper.dushi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.keykeeper.dushi.entity.SoulsMob;
import com.keykeeper.dushi.item.FlaskItem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Playing together. Whoever is struck down with a partner near does not die at once: they lie, and the partner can raise
 * them for a gulp of the flask. Whom nobody raised comes back to their hearth, and the dead stay as they are; but whoever
 * fell in a fight with a lord watches the partner until the lord falls or the last of them does. Alone, death is what it
 * always was. The dead are the hardier, the more players there are.
 */
@EventBusSubscriber(modid = Dushi.MODID)
public final class Coop {
    /** How long somebody lies before they die, and how long it takes to raise them, in ticks. */
    public static final int DOWN_TICKS = 600;
    public static final int LIFT_TICKS = 80;
    /** What the raised one gets up with, as a share of their health; and for how many ticks nothing hurts them then. */
    private static final float LIFTED_HEALTH = 0.4F;
    private static final int GRACE = 40;
    private static final double LIFT_REACH = 2.5;
    /** What is taken off the pace of one who lies: they crawl (which the game itself makes slow), about half a block in a second. */
    private static final double CRAWL = -0.65;
    private static final double STILL = -1.0;
    /** For how long the jump key is held by one who does not want to wait. */
    private static final int GIVE_UP_TICKS = 40;
    /** How far a partner may be for a fallen one to lie and wait, and how far a lord's fight reaches. */
    private static final double RANGE = 96.0;
    /** A fight nobody fights for this many ticks is over. */
    private static final int FIGHT_OVER = 40;
    /** What every player past the first adds to the health of the dead, and to that of a lord. */
    public static final float HARDIER = 0.15F;
    public static final float LORD_HARDIER = 0.35F;

    /** What {@link PlayerOwn#owed} says of one who lies. */
    static final String DOWN = "down";
    private static final Identifier HELD = Dushi.id("held");

    private Coop() {}

    /** What the server knows of a player who lies or watches; not saved ({@link PlayerOwn#owed} is what is). */
    public static final class State {
        /** Nothing hurts the player for this many ticks. */
        int grace;
        /** For how many ticks the jump key has been held. */
        int givingUp;
        /** The death being carried out is one that was put off: it goes through. */
        boolean finishing;
        /** The one who is raising this player. */
        ServerPlayer helper;
        /** What struck the player down. */
        DamageSource source;
        /** The lord they fell to, whether it has fallen since, and for how long its fight has been still. */
        UUID lord;
        boolean avenged;
        int still;
        /** Where the watching player fell. */
        Vec3 place;
        /** Whom they watch. */
        UUID watched;
        /** Heaps of ash to be shown empty, and in how many ticks (see {@link OwnLoot}). */
        final Map<BlockPos, Integer> hide = new HashMap<>();
    }

    // ------------------------------------------------------------------ who plays

    /** Everyone who plays in this world: the watching too, but nobody in creative mode. */
    public static List<ServerPlayer> party(MinecraftServer server) {
        List<ServerPlayer> party = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (ServerPlayer player : level.players()) {
                if (SoulMechanics.plays(player) || PlayerSoul.of(player).fallen) {
                    party.add(player);
                }
            }
        }
        return party;
    }

    /** On their feet: neither dead, nor lying, nor watching. */
    public static boolean stands(ServerPlayer player) {
        PlayerSoul soul = PlayerSoul.of(player);
        return player.isAlive() && SoulMechanics.plays(player) && soul.down == 0 && !soul.fallen;
    }

    /** The others who are on their feet, anywhere in the world. */
    private static List<ServerPlayer> standing(ServerPlayer besides) {
        List<ServerPlayer> standing = party(besides.level().getServer());
        standing.removeIf(player -> player == besides || player.getUUID().equals(besides.getUUID()) || !stands(player));
        return standing;
    }

    /** Whether somebody else plays on: then this player's death does not begin the world anew. */
    public static boolean othersStand(ServerPlayer player) {
        return !standing(player).isEmpty();
    }

    private static List<ServerPlayer> standingNear(ServerPlayer besides, Vec3 place) {
        List<ServerPlayer> near = standing(besides);
        near.removeIf(player -> player.level() != besides.level() || player.distanceToSqr(place) > RANGE * RANGE);
        return near;
    }

    /** One who lies is left alone by everything. */
    public static boolean spared(Player player) {
        return PlayerSoul.of(player).down > 0;
    }

    /** Whether the player can do nothing: they lie, or are busy raising somebody. */
    public static boolean held(Player player) {
        PlayerSoul soul = PlayerSoul.of(player);
        return soul.down > 0 || soul.helping > 0;
    }

    /** A lord in a fight near {@code place}, or null. */
    private static SoulsMob lordFighting(ServerLevel level, Vec3 place) {
        SoulsMob nearest = null;
        for (SoulsMob mob : level.getEntitiesOfClass(SoulsMob.class, new net.minecraft.world.phys.AABB(place, place).inflate(RANGE), SoulsMob::fighting)) {
            if (nearest == null || mob.distanceToSqr(place) < nearest.distanceToSqr(place)) {
                nearest = mob;
            }
        }
        return nearest;
    }

    // ------------------------------------------------------------------ falling

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PlayerSoul soul = PlayerSoul.of(player);
        if (soul.coop.finishing || !SoulMechanics.plays(player)) {
            return;
        }
        Vec3 place = SoulMechanics.deathPlace(player);
        if (standingNear(player, place).isEmpty()) {
            return;
        }
        // (what falls out of the world or is held under by the sea cannot be reached by anybody)
        boolean lost = event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) || soul.undertow > 0;
        soul.coop.source = event.getSource();
        if (!lost) {
            event.setCanceled(true);
            layDown(player, soul);
        } else {
            SoulsMob lord = lordFighting(player.level(), place);
            if (lord != null) {
                event.setCanceled(true);
                watch(player, soul, lord, place);
            }
        }
    }

    private static void layDown(ServerPlayer player, PlayerSoul soul) {
        soul.down = DOWN_TICKS;
        soul.lift = 0;
        soul.rollTicks = 0;
        soul.atHearth = true;                              // (what grabs or wakes at a player's step asks this too)
        soul.coop.givingUp = 0;
        PlayerOwn.of(player).owed = DOWN;
        player.setHealth(1.0F);
        player.clearFire();
        player.stopUsingItem();
        player.stopRiding();
        player.closeContainer();
        player.resetFallDistance();
        player.setForcedPose(Pose.SWIMMING);
        player.setGlowingTag(true);
        hold(player, CRAWL);
        ServerLevel level = player.level();
        for (SoulsMob mob : level.getEntitiesOfClass(SoulsMob.class, player.getBoundingBox().inflate(RANGE), mob -> mob.getTarget() == player)) {
            mob.setLastHurtByMob(null);
            mob.setTarget(null);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), Dushi.sound("player.guard_break"), SoundSource.PLAYERS, 1.0F, 0.7F);
        for (ServerPlayer other : standingNear(player, player.position())) {
            other.sendOverlayMessage(Component.translatable("message.unfading_dawn.coop.down", player.getDisplayName()));
        }
        player.syncData(Dushi.PLAYER_SOUL);
    }

    /** Takes the legs of a player, wholly or in part, or gives them back (0); whoever's are taken does not jump at all. */
    private static void hold(ServerPlayer player, double pace) {
        hold(player.getAttribute(Attributes.MOVEMENT_SPEED), pace);
        hold(player.getAttribute(Attributes.JUMP_STRENGTH), pace == 0.0 ? 0.0 : STILL);
    }

    private static void hold(AttributeInstance value, double amount) {
        if (value == null) {
            return;
        }
        AttributeModifier now = value.getModifier(HELD);
        if ((now == null ? 0.0 : now.amount()) == amount) {
            return;
        }
        value.removeModifier(HELD);
        if (amount != 0.0) {
            value.addTransientModifier(new AttributeModifier(HELD, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void helpedBy(PlayerSoul soul, ServerPlayer helper) {
        ServerPlayer before = soul.coop.helper;
        if (before != helper && before != null) {
            PlayerSoul.of(before).helping = 0;
            hold(before, spared(before) ? CRAWL : 0.0);
            before.syncData(Dushi.PLAYER_SOUL);
        }
        if (before != helper && helper != null) {
            hold(helper, STILL);
            helper.stopUsingItem();
        }
        soul.coop.helper = helper;
    }

    /** Off the ground, one way or the other. */
    private static void getUp(ServerPlayer player, PlayerSoul soul) {
        helpedBy(soul, null);
        soul.down = 0;
        soul.lift = 0;
        soul.atHearth = false;
        PlayerOwn.of(player).owed = "";
        player.setForcedPose(null);
        player.setGlowingTag(false);
        hold(player, 0.0);
    }

    /** A death that nothing puts off: whoever lay lies no more. */
    static void forget(ServerPlayer player, PlayerSoul soul) {
        if (soul.down > 0) {
            getUp(player, soul);
        }
    }

    private static ItemStack charged(ServerPlayer player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof FlaskItem && FlaskItem.charges(stack) > 0) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** The partner crouching over the one who lies, if they have something to raise them with. */
    private static ServerPlayer helper(ServerPlayer player, PlayerSoul soul) {
        ServerPlayer found = null;
        for (ServerPlayer other : standingNear(player, player.position())) {
            if (!other.isShiftKeyDown() || other.distanceToSqr(player) > LIFT_REACH * LIFT_REACH
                    || PlayerSoul.of(other).helping > 0 && soul.coop.helper != other) {
                continue;
            }
            if (charged(other).isEmpty()) {
                if (player.tickCount % 20 == 0) {
                    other.sendOverlayMessage(Component.translatable("message.unfading_dawn.coop.no_charge"));
                }
            } else if (found == null || soul.coop.helper == other) {
                found = other;
            }
        }
        return found;
    }

    // ------------------------------------------------------------------ every tick

    /** Every tick of every player, on the server. */
    static void tick(ServerPlayer player, PlayerSoul soul) {
        if (soul.coop.grace > 0) {
            soul.coop.grace--;
        }
        if (!player.isAlive()) {
            return;
        }
        if (soul.down > 0) {
            tickDown(player, soul);
        } else if (soul.fallen) {
            tickWatching(player, soul);
        } else if (!PlayerOwn.of(player).owed.isEmpty()) {
            finish(player, soul);                          // left the game lying or watching, and has come back
        }
    }

    private static void tickDown(ServerPlayer player, PlayerSoul soul) {
        ServerPlayer helper = helper(player, soul);
        helpedBy(soul, helper);
        hold(player, helper != null ? STILL : CRAWL);
        if (helper != null) {
            soul.lift++;
            PlayerSoul.of(helper).helping = soul.lift;
            if (soul.lift % 5 == 0) {
                player.level().sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 0.3, player.getZ(), 3, 0.4, 0.1, 0.4, 0.01);
                helper.syncData(Dushi.PLAYER_SOUL);
                player.syncData(Dushi.PLAYER_SOUL);
            }
            if (soul.lift >= LIFT_TICKS) {
                ItemStack flask = charged(helper);
                if (!helper.getAbilities().instabuild) {
                    flask.setDamageValue(flask.getDamageValue() + 1);
                }
                rise(player, soul, LIFTED_HEALTH);
            }
            return;
        }
        if (soul.lift > 0) {
            soul.lift = 0;
            player.syncData(Dushi.PLAYER_SOUL);
        }
        soul.down--;
        if (soul.down % 10 == 0) {
            player.syncData(Dushi.PLAYER_SOUL);
        }
        soul.coop.givingUp = player.getLastClientInput().jump() ? soul.coop.givingUp + 1 : 0;
        boolean alone = !othersStand(player);
        if (soul.down > 0 && soul.coop.givingUp < GIVE_UP_TICKS && !alone) {
            return;
        }
        Vec3 place = player.position();
        SoulsMob lord = alone || standingNear(player, place).isEmpty() ? null : lordFighting(player.level(), place);
        getUp(player, soul);
        if (lord != null) {
            watch(player, soul, lord, place);
        } else {
            finish(player, soul);
        }
    }

    /** On their feet again where they lay. */
    private static void rise(ServerPlayer player, PlayerSoul soul, float share) {
        getUp(player, soul);
        soul.coop.place = null;
        soul.coop.grace = GRACE;
        player.setHealth(Math.max(1.0F, player.getMaxHealth() * share));
        soul.stamina = soul.maxStamina();
        ServerLevel level = player.level();
        level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 24, 0.3, 0.6, 0.3, 0.03);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), Dushi.sound("ui.hearth_lit"), SoundSource.PLAYERS, 0.7F, 1.2F);
        player.syncData(Dushi.PLAYER_SOUL);
    }

    /** The death that was put off comes. */
    private static void finish(ServerPlayer player, PlayerSoul soul) {
        soul.coop.finishing = true;
        if (soul.fallen || !PlayerOwn.of(player).owed.isEmpty()) {
            stopWatching(player, soul);
        }
        player.setHealth(0.0F);
        player.die(soul.coop.source != null ? soul.coop.source : player.level().damageSources().generic());
        soul.coop.finishing = false;
    }

    // ------------------------------------------------------------------ watching the fight to its end

    private static void watch(ServerPlayer player, PlayerSoul soul, SoulsMob lord, Vec3 place) {
        if (soul.down > 0) {
            getUp(player, soul);
        }
        soul.fallen = true;
        soul.rollTicks = 0;
        soul.coop.lord = lord.getUUID();
        soul.coop.avenged = false;
        soul.coop.still = 0;
        soul.coop.place = place;
        soul.coop.watched = null;
        PlayerOwn.of(player).owed = player.gameMode().getName();
        player.setHealth(player.getMaxHealth());
        player.clearFire();
        player.closeContainer();
        player.setGameMode(GameType.SPECTATOR);
        PacketDistributor.sendToPlayer(player, new Net.Banner("", Net.Banner.RED, "ui.death"));
        PacketDistributor.sendToPlayer(player, new Net.Watch(true));
        player.syncData(Dushi.PLAYER_SOUL);
        look(player, soul, standingNear(player, place));
    }

    /** Keeps the eyes of the fallen on a partner: the next one, if they have looked away (the crouch key does that). */
    private static void look(ServerPlayer player, PlayerSoul soul, List<ServerPlayer> partners) {
        if (partners.isEmpty() || partners.contains(player.getCamera())) {
            return;
        }
        int last = -1;
        for (int i = 0; i < partners.size(); i++) {
            if (partners.get(i).getUUID().equals(soul.coop.watched)) {
                last = i;
            }
        }
        ServerPlayer next = partners.get((last + 1) % partners.size());
        soul.coop.watched = next.getUUID();
        player.setCamera(next);
    }

    private static void tickWatching(ServerPlayer player, PlayerSoul soul) {
        List<ServerPlayer> partners = standingNear(player, soul.coop.place);
        if (soul.coop.avenged) {
            Vec3 to = partners.isEmpty() ? soul.coop.place : partners.get(0).position();
            stopWatching(player, soul);
            player.teleportTo(player.level(), to.x, to.y, to.z, java.util.Set.of(), player.getYRot(), 0.0F, true);
            rise(player, soul, 1.0F);
            return;
        }
        boolean fought = player.level().getEntity(soul.coop.lord) instanceof SoulsMob lord && lord.fighting();
        soul.coop.still = fought ? 0 : soul.coop.still + 1;
        if (partners.isEmpty() || soul.coop.still > FIGHT_OVER) {
            finish(player, soul);
            return;
        }
        look(player, soul, partners);
        if (player.tickCount % 40 == 0) {
            // (the first time, the partner may not have been known to the watcher's client yet)
            player.connection.send(new ClientboundSetCameraPacket(player.getCamera()));
        }
        if (player.getCamera() instanceof ServerPlayer partner) {
            SoulMechanics.hour(player, PlayerOwn.of(partner).hour);
        }
    }

    private static void stopWatching(ServerPlayer player, PlayerSoul soul) {
        PlayerOwn own = PlayerOwn.of(player);
        if (!own.owed.isEmpty() && !own.owed.equals(DOWN)) {
            player.setCamera(player);
            player.setGameMode(GameType.byName(own.owed, GameType.ADVENTURE));
            PacketDistributor.sendToPlayer(player, new Net.Watch(false));
        }
        own.owed = "";
        soul.fallen = false;
        soul.atHearth = false;
        player.setGlowingTag(false);
        player.syncData(Dushi.PLAYER_SOUL);
    }

    /** A lord has fallen: whoever fell to it stands again beside the one who finished it, and whoever lies near gets up. */
    static void lordSlain(ServerLevel level, SoulsMob lord) {
        for (ServerPlayer player : party(level.getServer())) {
            PlayerSoul soul = PlayerSoul.of(player);
            if (soul.fallen && lord.getUUID().equals(soul.coop.lord)) {
                soul.coop.avenged = true;                  // (they get up in their own tick)
            } else if (soul.down > 0 && player.level() == level && player.distanceToSqr(lord) <= RANGE * RANGE) {
                rise(player, soul, LIFTED_HEALTH);
            }
        }
    }

    /**
     * The last who stood has left a lord's fight and sat down at a hearth: the fight is lost. Whoever fell in it stands up
     * beside them, whole, with their souls left where they fell, and the lord is whole again, however far from the hearth it
     * is. A fight that another player still carries on is let be.
     */
    public static void fightLeft(ServerPlayer resting) {
        for (ServerPlayer player : party(resting.level().getServer())) {
            PlayerSoul soul = PlayerSoul.of(player);
            if (player == resting || !soul.fallen || soul.coop.avenged) {
                continue;
            }
            ServerLevel level = player.level();
            if (level.getEntity(soul.coop.lord) instanceof SoulsMob lord && com.keykeeper.dushi.block.MobMarkBlockEntity.busy(lord, resting)) {
                continue;
            }
            Vec3 place = soul.coop.place != null ? soul.coop.place : player.position();
            if (level != resting.level() || resting.distanceToSqr(place) > RANGE * RANGE / 4.0) {
                com.keykeeper.dushi.block.MobMarkBlockEntity.resetAround(level, BlockPos.containing(place),
                        com.keykeeper.dushi.block.MobMarkBlockEntity.RESET_RADIUS, resting);
            }
            stopWatching(player, soul);
            SoulMechanics.leaveSouls(level, player, place);
            player.teleportTo(resting.level(), resting.getX(), resting.getY(), resting.getZ(), java.util.Set.of(), resting.getYRot(), 0.0F, true);
            player.removeAllEffects();
            SoulMechanics.refill(player);
            SoulMechanics.hour(player, SoulMechanics.hourNow(resting));
            rise(player, soul, 1.0F);
        }
    }

    // ------------------------------------------------------------------ what cannot be done, and what cannot hurt

    /**
     * On the map (a world whose time stands still) players do each other no harm, whenever its save was made. It is the game's own
     * rule, so that swings, arrows and spells all ask it; any other world keeps what its owner has set.
     */
    @SubscribeEvent
    static void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        calm(event.getServer());
    }

    static void calm(MinecraftServer server) {
        var rules = server.overworld().getGameRules();
        if (!rules.get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME)) {
            rules.set(net.minecraft.world.level.gamerules.GameRules.PVP, false, server);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onHurt(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (spared(player) || PlayerSoul.of(player).coop.grace > 0)) {
            event.setCanceled(true);
        }
    }

    /** The dead are hardier the more players there are: every blow takes the less of them. */
    @SubscribeEvent
    static void onDamage(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof SoulsMob mob && mob.level() instanceof ServerLevel level
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setNewDamage(event.getNewDamage() / hardiness(party(level.getServer()).size(), mob.isBoss()));
        }
    }

    /** By how much the health of one of the dead counts for more with so many players. */
    public static float hardiness(int players, boolean lord) {
        return 1.0F + (lord ? LORD_HARDIER : HARDIER) * Math.max(0, players - 1);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onAttack(AttackEntityEvent event) {
        if (spared(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (spared(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (held(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (spared(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onHitBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (spared(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            helpedBy(PlayerSoul.of(player), null);
        }
    }
}
