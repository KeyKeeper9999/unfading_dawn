package com.keykeeper.dushi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.keykeeper.dushi.block.MobMarkBlockEntity;
import com.keykeeper.dushi.block.PlaceNameBlock;
import com.keykeeper.dushi.entity.SoulStainEntity;
import com.keykeeper.dushi.entity.SoulsMob;
import com.keykeeper.dushi.item.FlaskItem;
import com.keykeeper.dushi.item.SpellItem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The rules of the game that are not tied to one item or mob: souls, stamina, rolling, blows in the back. */
@EventBusSubscriber(modid = Dushi.MODID)
public final class SoulMechanics {
    /** Stamina a swing costs with anything that is not one of the mod's weapons. */
    private static final float DEFAULT_SWING_COST = 6.0F;
    /** A blow struck without stamina does this share of its damage. */
    private static final float EXHAUSTED_DAMAGE = 0.4F;
    private static final Identifier OVERBURDENED = Dushi.id("overburdened");
    /** One for every number of pieces of the scale coat that can be worn: at most one of them is on a player. */
    private static final Identifier[] WADING = {Dushi.id("wading_1"), Dushi.id("wading_2"), Dushi.id("wading_3"), Dushi.id("wading_4")};
    /** One modifier for every number of pieces of a clock-winder's coat worn. */
    private static final Identifier[] WINDING = {Dushi.id("winding_1"), Dushi.id("winding_2"), Dushi.id("winding_3"), Dushi.id("winding_4")};

    private SoulMechanics() {}

    /** Whether stamina and the like apply: not in creative or spectator mode. */
    public static boolean plays(Player player) {
        return !player.isCreative() && !player.isSpectator();
    }

    // ------------------------------------------------------------------ souls

    public static void giveSouls(ServerPlayer player, int amount) {
        if (amount <= 0) {
            return;
        }
        PlayerSoul soul = PlayerSoul.of(player);
        soul.souls += amount;
        player.syncData(Dushi.PLAYER_SOUL);
        PacketDistributor.sendToPlayer(player, new Net.Banner("", 0, "ui.souls_gain"));
    }

    /** Whether a hearth stands within a few steps of the player: there the dead do not take notice of them. */
    public static boolean nearHearth(Player player) {
        BlockPos centre = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-HEARTH_PEACE, -2, -HEARTH_PEACE), centre.offset(HEARTH_PEACE, 2, HEARTH_PEACE))) {
            if (player.level().getBlockState(pos).is(Dushi.HEARTH.get())) {
                return true;
            }
        }
        return false;
    }

    private static final int HEARTH_PEACE = 6;

    /** Souls for killing {@code victim}. */
    public static int soulsFor(LivingEntity victim) {
        if (victim instanceof SoulsMob mob) {
            return mob.reward();
        }
        if (victim instanceof Enemy) {
            return Math.max(5, Math.round(victim.getMaxHealth() * 1.5F));
        }
        return 0;
    }

    @SubscribeEvent
    static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        if (victim instanceof ServerPlayer player) {
            onPlayerDeath(level, player);
            if (event.getSource().getEntity() instanceof SoulsMob slayer && slayer.cries() != null) {
                slayer.cries().killed();
            }
            return;
        }
        MobMarkBlockEntity.mobDied(victim);
        int souls = soulsFor(victim);
        if (souls <= 0) {
            return;
        }
        // Souls go to everyone who plays, wherever they are and whoever struck the blow.
        java.util.Set<ServerPlayer> heirs = new java.util.LinkedHashSet<>(Coop.party(level.getServer()));
        if (victim.getKillCredit() instanceof ServerPlayer killer) {
            heirs.add(killer);
        }
        if (victim instanceof SoulsMob mob && mob.isBoss()) {
            Clock.bossSlain(level, victim);
            if (mob.cries() != null) {
                mob.cries().died();
            }
            Coop.lordSlain(level, mob);
            Score.slain(level, mob);
            for (ServerPlayer player : heirs) {
                giveSouls(player, Math.round(souls * Charm.COFFIN_NAIL.more(player)));
                PacketDistributor.sendToPlayer(player, new Net.Banner("banner.unfading_dawn.boss_defeated", Net.Banner.GOLD, "ui.boss_defeated"));
            }
        } else if (victim.getKillCredit() instanceof ServerPlayer) {
            for (ServerPlayer player : heirs) {
                giveSouls(player, Math.round(souls * Charm.COFFIN_NAIL.more(player)));
            }
            level.sendParticles(ParticleTypes.SOUL, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ(), 5, 0.2, 0.3, 0.2, 0.02);
        }
    }

    /** What a death costs: the souls carried, left at {@code place}. */
    static void leaveSouls(ServerLevel level, ServerPlayer player, net.minecraft.world.phys.Vec3 place) {
        PlayerSoul soul = PlayerSoul.of(player);
        soul.stainGeneration++;
        soul.lostSouls = soul.souls;
        if (soul.souls > 0) {
            SoulStainEntity.drop(level, player, place, soul.souls, soul.stainGeneration);
            soul.souls = 0;
        }
    }

    /** The souls carried stay where the player fell; an older stain of theirs, if any, is lost for good. */
    public static void onPlayerDeath(ServerLevel level, ServerPlayer player) {
        PlayerSoul soul = PlayerSoul.of(player);
        Coop.forget(player, soul);
        leaveSouls(level, player, deathPlace(player));
        soul.rollTicks = 0;
        player.setForcedPose(null);
        player.syncData(Dushi.PLAYER_SOUL);
        PacketDistributor.sendToPlayer(player, new Net.Banner("", Net.Banner.RED, "ui.death"));
        // The enemies around are whole again at once, and the dead among them rise: the next attempt starts from the beginning,
        // wherever the player comes back to. (Not while somebody else plays on: it is their attempt too.)
        if (!Coop.othersStand(player)) {
            MobMarkBlockEntity.resetAround(level, BlockPos.containing(deathPlace(player)), MobMarkBlockEntity.RESET_RADIUS);
        }
        soul.coop.place = null;
        // Remember what was carried and where: death takes the souls, not the belongings.
        Inventory inventory = player.getInventory();
        List<ItemStack> kept = new ArrayList<>(inventory.getContainerSize());
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            kept.add(inventory.getItem(slot).copy());
        }
        KEPT.put(player.getUUID(), kept);
    }

    /** What each player carried at the moment of death, until the game has finished scattering it. */
    private static final Map<UUID, List<ItemStack>> KEPT = new HashMap<>();

    /** The dead keep their belongings: what the game was about to scatter goes back to where it was. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlayerDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        List<ItemStack> kept = KEPT.remove(player.getUUID());
        if (kept == null || event.getDrops().isEmpty()) {
            return;
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < kept.size() && slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, kept.get(slot));
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            event.getEntity().getInventory().replaceWith(event.getOriginal().getInventory());
        }
    }

    /**
     * Who may not build (a player of an adventure map) may not put things into a painted pot either: there would be no
     * getting them out again without breaking it.
     */
    @SubscribeEvent
    static void onUsePot(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().getAbilities().mayBuild && event.getLevel().getBlockState(event.getPos()).is(Blocks.DECORATED_POT)) {
            event.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ joining and respawning

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerSoul soul = PlayerSoul.of(player);
            soul.applyAttributes(player);
            player.syncData(Dushi.PLAYER_SOUL);
            settle(player);
            showHour(player);
            Score.forget(player);
        }
    }

    /**
     * In a world whose game mode is adventure the game does not look for a place around the world's spawn: it takes the spawn
     * itself and lets the player sink to the floor under it. It does so before that place is loaded, finds no floor at all
     * and leaves the player at the bottom of the world, which on a map built in the void is a fall to death. A player
     * found in the column of the spawn, under its floor, is put back on it.
     */
    private static void settle(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        LevelData.RespawnData spawn = level.getRespawnData();
        BlockPos pos = spawn.pos();
        BlockPos at = player.blockPosition();
        if (spawn.dimension() == level.dimension() && at.getX() == pos.getX() && at.getZ() == pos.getZ() && at.getY() < pos.getY()
                && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()) {
            player.connection.teleport(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, spawn.yaw(), spawn.pitch());
            player.fallDistance = 0.0;
            PlayerSoul.of(player).hasGround = false;
        }
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerSoul soul = PlayerSoul.of(player);
            soul.applyAttributes(player);
            settle(player);
            player.setHealth(player.getMaxHealth());
            soul.stamina = soul.maxStamina();
            soul.regenPause = 0;
            player.syncData(Dushi.PLAYER_SOUL);
            refill(player);
            // Dying is a rest of a kind: the dead around the place the player comes back to rise again too, unless others play on.
            if (!Coop.othersStand(player)) {
                MobMarkBlockEntity.resetAround(player.level(), player.blockPosition(), MobMarkBlockEntity.RESET_RADIUS);
            }
            // the player comes back to the hearth they rested at, and to its hour; a newcomer's first place is the world's own
            PlayerOwn.of(player).hour = soul.hearthHour;
            showHour(player);
            if (soul.lostSouls > 0) {
                player.sendOverlayMessage(Component.translatable("message.unfading_dawn.souls_left", soul.lostSouls));
            }
        }
    }

    @SubscribeEvent
    static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.syncData(Dushi.PLAYER_SOUL);
            showHour(player);
        }
    }

    public static boolean hasFlask(Player player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (player.getInventory().getItem(slot).getItem() instanceof FlaskItem) {
                return true;
            }
        }
        return false;
    }

    /** Fills every flask and restores every spell the player carries. */
    public static void refill(Player player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if ((stack.getItem() instanceof FlaskItem || stack.getItem() instanceof SpellItem) && stack.getDamageValue() != 0) {
                stack.setDamageValue(0);
            }
        }
    }

    // ------------------------------------------------------------------ stamina

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        PlayerSoul soul = PlayerSoul.of(player);
        boolean wasRolling = soul.rollTicks > 0;
        if (!plays(player)) {
            soul.stamina = soul.maxStamina();
            soul.regenPause = 0;
            soul.tickStamina(false, false, 1.0F);
        } else {
            soul.tickStamina(player.isSprinting() && !player.isPassenger(), player.isBlocking() && Gear.tiresTheArm(player.getItemBlockingWith()),
                    Gear.staminaRegen(player));
            if (soul.stamina <= 0.0F && player.isSprinting()) {
                player.setSprinting(false);
            }
        }
        if (soul.down > 0) {
            if (player.getForcedPose() != Pose.SWIMMING) {
                player.setForcedPose(Pose.SWIMMING);       // one who lies, lies: on their own screen too
            }
        } else if (soul.rollTicks == 0 && (wasRolling || player.getForcedPose() == Pose.SWIMMING)) {
            player.setForcedPose(null);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            Coop.tick(serverPlayer, soul);
            if (player.tickCount % 10 == 0) {
                Score.tick(serverPlayer, soul);
            }
            OwnLoot.tick(serverPlayer, soul);
            if (!player.isAlive() || soul.fallen) {
                return;
            }
            if (player.tickCount % 10 == 0) {
                weighDown(serverPlayer);
                wade(serverPlayer);
                wind(serverPlayer);
                if (Gear.masked(player)) {
                    player.removeEffect(net.minecraft.world.effect.MobEffects.DARKNESS);
                }
            }
            ground(serverPlayer, soul);
            undertow(serverPlayer, soul);
            if (player.tickCount % (20 * Charm.TIDE_PEARL.amount) == 0 && Charm.TIDE_PEARL.on(player) && player.isAlive()
                    && player.getHealth() < player.getMaxHealth()) {
                player.heal(1.0F);
            }
            if (player.tickCount % 10 == 0) {
                soul.atHearth = soul.down > 0 || nearHearth(serverPlayer);
            }
            if (player.tickCount % 40 == 0) {
                TravelMap.raise(serverPlayer);
            }
            // A threshold crossed: the name of the place, the first time the player comes to it and never again.
            BlockState at = serverPlayer.level().getBlockState(serverPlayer.blockPosition());
            if (at.getBlock() instanceof PlaceNameBlock) {
                PlaceNameBlock.Place place = at.getValue(PlaceNameBlock.PLACE);
                if (place.named && soul.discover(place.id)) {
                    PacketDistributor.sendToPlayer(serverPlayer, new Net.Banner("place.unfading_dawn." + place.id, Net.Banner.PALE, "ui.place"));
                }
                // Every place has its hour, for whoever comes into it.
                hour(serverPlayer, place.hour);
            }
            // The client counts by itself between these corrections.
            if (player.tickCount % 40 == 0) {
                serverPlayer.syncData(Dushi.PLAYER_SOUL);
            }
        }
    }

    /**
     * Sets the hour a player sees in a world whose time stands still (an adventure map: there every place has its own hour, and
     * it changes in the passages between them, where no sky is seen). The world's own clock is not touched: two players in
     * two places see two hours. In a world where time moves nothing is done.
     */
    public static void hour(ServerPlayer player, int hour) {
        ServerLevel level = player.level();
        if (hour >= 0 && Clock.ended(level)) {
            hour = MIDNIGHT;                               // the bell has struck: the day is over, in every place
        }
        PlayerOwn own = PlayerOwn.of(player);
        if (hour < 0 || level.getGameRules().get(GameRules.ADVANCE_TIME) || own.hour == hour) {
            return;
        }
        own.hour = hour;
        showHour(player);
    }

    /** Tells the player's client their own hour: when it changes, and again whenever the game has told it the world's. */
    private static void showHour(ServerPlayer player) {
        ServerLevel level = player.level();
        PlayerOwn own = PlayerOwn.of(player);
        if (level.getGameRules().get(GameRules.ADVANCE_TIME)) {
            return;
        }
        if (Clock.ended(level)) {
            own.hour = MIDNIGHT;
        }
        long shown = own.hour >= 0 ? own.hour : level.getDefaultClockTime();
        level.dimensionType().defaultClock().ifPresent(clock -> player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTimePacket(
                level.getGameTime(), Map.of(clock, new net.minecraft.world.clock.ClockNetworkState(shown, 0.0F, 0.0F)))));
    }

    /** The hour of the night that comes when the day is ended. */
    private static final int MIDNIGHT = 18000;

    /** The hour the player sees, as a hearth remembers it; -1 where time moves. */
    public static int hourNow(ServerPlayer player) {
        ServerLevel level = player.level();
        if (level.getGameRules().get(GameRules.ADVANCE_TIME)) {
            return -1;
        }
        int own = PlayerOwn.of(player).hour;
        return own >= 0 ? own : (int) Math.floorMod(level.getDefaultClockTime(), 24000L);
    }

    /** A fall this long over nothing at all is not waited out to the bottom of the world. */
    private static final double HOPELESS_FALL = 24.0;

    /**
     * Remembers where the player last stood; ends a fall into the void early; and, in a world where health does not come
     * back by itself (an adventure map of this kind), keeps hunger out of the game.
     */
    private static void ground(ServerPlayer player, PlayerSoul soul) {
        ServerLevel level = player.level();
        if (player.onGround() && plays(player) && player.isAlive()
                && level.getBlockState(player.getOnPos()).getBlock() instanceof com.keykeeper.dushi.block.UnderSkyBlock) {
            // the bottom of the Sky Beneath is not a floor (the block says so itself to whoever steps on it; this is for whoever came to it otherwise)
            player.hurtServer(level, level.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            return;
        }
        if (player.onGround() && !player.isSpectator() && soul.undertow == 0) {
            soul.groundX = player.getX();
            soul.groundY = player.getY();
            soul.groundZ = player.getZ();
            soul.hasGround = true;
        } else if (plays(player) && player.isAlive() && player.fallDistance > HOPELESS_FALL
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ()) <= level.getMinY()) {
            player.hurtServer(level, level.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
        }
        if (player.tickCount % 20 == 0 && !level.getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION)) {
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(5.0F);
        }
    }

    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> SHORE = net.minecraft.resources.ResourceKey.create(
            net.minecraft.core.registries.Registries.BIOME, Dushi.id("shore"));
    /** How long the sea lets somebody be before it begins to take them, in ticks; and how often it takes after that. */
    public static final int UNDERTOW_GRACE = 30;
    private static final int UNDERTOW_EVERY = 10;
    /** The share of a player's health the sea takes each time. */
    private static final float UNDERTOW_TAKES = 0.17F;

    private static boolean wet(net.minecraft.world.level.Level level, BlockPos pos) {
        net.minecraft.world.level.material.Fluid fluid = level.getFluidState(pos).getType();
        return fluid == net.minecraft.world.level.material.Fluids.WATER || fluid == net.minecraft.world.level.material.Fluids.FLOWING_WATER;
    }

    /** How many blocks of water stand in the column {@code pos} is in, counted from the block itself both ways. */
    public static int waterDepth(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!wet(level, pos)) {
            return 0;
        }
        int depth = 1;
        BlockPos.MutableBlockPos at = pos.mutable();
        while (depth < 8 && wet(level, at.move(0, -1, 0))) {
            depth++;
        }
        at.set(pos);
        while (depth < 8 && wet(level, at.move(0, 1, 0))) {
            depth++;
        }
        return depth;
    }

    /**
     * The sea of the Morning Wharf is waded and not swum: the tide has stood at the turn since the day was stopped, and where
     * the water is deeper than the knee it takes whoever is in it under - after a moment's warning, and quickly. It is
     * what keeps the ships out and what keeps a newcomer on the piers, the sand and the stones. (Only in that place: by
     * its biome. The Mire's water is swum as before.)
     */
    private static void undertow(ServerPlayer player, PlayerSoul soul) {
        ServerLevel level = player.level();
        boolean taken = plays(player) && player.isAlive() && player.isInWater() && level.getBiome(player.blockPosition()).is(SHORE)
                && waterDepth(level, player.blockPosition()) >= 2;
        if (!taken) {
            soul.undertow = 0;
            return;
        }
        if (++soul.undertow == 1) {
            player.sendOverlayMessage(Component.translatable("message.unfading_dawn.undertow"));
            level.playSound(null, player.getX(), player.getY(), player.getZ(), Dushi.sound("player.undertow"), net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        Vec3 motion = player.getDeltaMovement();
        if (soul.undertow > UNDERTOW_GRACE / 2) {
            // down, and held: the legs do nothing against it
            player.setDeltaMovement(motion.x * 0.5, Math.min(motion.y, -0.12), motion.z * 0.5);
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
        }
        if (soul.undertow >= UNDERTOW_GRACE && (soul.undertow - UNDERTOW_GRACE) % UNDERTOW_EVERY == 0) {
            player.hurtServer(level, level.damageSources().drown(), Math.max(2.0F, player.getMaxHealth() * UNDERTOW_TAKES));
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, player.getX(), player.getY() + 1.0, player.getZ(), 16, 0.3, 0.5, 0.3, 0.02);
        }
    }

    /** Where a stain or a reset should be centred for a player who has just died: where they last stood, if they fell. */
    public static Vec3 deathPlace(ServerPlayer player) {
        PlayerSoul soul = PlayerSoul.of(player);
        if (soul.coop.place != null) {
            return soul.coop.place;                        // they have been watching somebody since
        }
        if (soul.hasGround && (soul.undertow > 0 || player.getY() < soul.groundY - 4.0 || player.getY() < player.level().getMinY() + 2)) {
            return new Vec3(soul.groundX, soul.groundY, soul.groundZ);
        }
        return player.position();
    }

    /** Someone carrying more than they can bear walks slowly. */
    private static void weighDown(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        boolean over = plays(player) && Gear.burden(player) == Gear.Burden.OVER;
        if (over != speed.hasModifier(OVERBURDENED)) {
            speed.removeModifier(OVERBURDENED);
            if (over) {
                speed.addTransientModifier(new AttributeModifier(OVERBURDENED, -0.35, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                player.sendOverlayMessage(Component.translatable("message.unfading_dawn.overburdened"));
            }
        }
    }

    /** The scales of the Mire's pike: with every piece worn, water holds the legs less. */
    static void wade(ServerPlayer player) {
        AttributeInstance water = player.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
        if (water == null) {
            return;
        }
        int worn = plays(player) ? Gear.worn(player, ArmorSet.SCALE) : 0;
        for (int pieces = 1; pieces <= WADING.length; pieces++) {
            Identifier id = WADING[pieces - 1];
            if ((pieces == worn) != water.hasModifier(id)) {
                water.removeModifier(id);
                if (pieces == worn) {
                    water.addTransientModifier(new AttributeModifier(id, ArmorSet.SCALE.bonus * pieces, AttributeModifier.Operation.ADD_VALUE));
                }
            }
        }
    }

    /** The coat of those who wound the clock: with every piece worn, a swing comes round sooner. */
    static void wind(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed == null) {
            return;
        }
        int worn = plays(player) ? Gear.worn(player, ArmorSet.WINDER) : 0;
        for (int pieces = 1; pieces <= WINDING.length; pieces++) {
            Identifier id = WINDING[pieces - 1];
            if ((pieces == worn) != speed.hasModifier(id)) {
                speed.removeModifier(id);
                if (pieces == worn) {
                    speed.addTransientModifier(new AttributeModifier(id, ArmorSet.WINDER.bonus * pieces, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
            }
        }
    }

    /** The bob of the Bolt has struck {@code victim}: it tolls, and the dead who stand close by feel a share of it. */
    static void toll(ServerLevel level, Player striker, LivingEntity victim, float amount) {
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(Gear.TOLL_REACH),
                e -> e != victim && e != striker && e.isAlive() && e instanceof Enemy)) {
            near.hurtServer(level, level.damageSources().indirectMagic(striker, striker), amount * Gear.TOLL_SHARE);
            near.knockback(0.5, striker.getX() - near.getX(), striker.getZ() - near.getZ(), level.damageSources().indirectMagic(striker, striker), 1.0F);
        }
        for (int i = 0; i < 20; i++) {
            double angle = i * Math.PI / 10.0;
            level.sendParticles(ParticleTypes.WAX_ON, victim.getX() + Math.cos(angle) * Gear.TOLL_REACH * 0.8, victim.getY() + 0.3,
                    victim.getZ() + Math.sin(angle) * Gear.TOLL_REACH * 0.8, 1, 0.1, 0.1, 0.1, 0.0);
        }
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), Dushi.sound("entity.bolt.strike"), SoundSource.PLAYERS, 0.7F, 1.4F);
    }

    /** Every swing at something costs stamina; a swing without any is feeble. */
    @SubscribeEvent
    static void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!plays(player) || !(event.getTarget() instanceof LivingEntity || event.getTarget() instanceof com.keykeeper.dushi.entity.FaceEntity)) {
            return;
        }
        PlayerSoul soul = PlayerSoul.of(player);
        Gear.Weapon weapon = Gear.weapon(player.getMainHandItem());
        float cost = Gear.swingCost(player, weapon != null ? weapon.stamina() : DEFAULT_SWING_COST);
        // Only a full swing counts: tapping the button does not drain the bar.
        if (player.getAttackStrengthScale(0.5F) < 0.5F) {
            cost *= 0.35F;
        }
        soul.exhaustedSwing = !soul.spend(cost);
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.syncData(Dushi.PLAYER_SOUL);
        }
    }

    // ------------------------------------------------------------------ damage

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        // The dead of a harder place hit harder, whatever they hit with.
        if (event.getSource().getEntity() instanceof SoulsMob attacker && attacker.tier() > 0) {
            event.setAmount(event.getAmount() * attacker.damageScale());
        }
        // A stonecutter's felt and leather take the worst out of a blast and of rock coming down.
        if (victim instanceof Player player && (event.getSource().is(DamageTypeTags.IS_EXPLOSION) || SoulsMob.rockfall)) {
            event.setAmount(event.getAmount() * Gear.blastShare(player));
        }
        // A reaper's harvest clothes were made for that sun; and behind the door of a kiln, held up, a fire is a small thing.
        if (victim instanceof Player player && event.getSource().is(DamageTypeTags.IS_FIRE)) {
            float share = Gear.fireShare(player);
            if (player.isBlocking() && player.getItemBlockingWith() != null && player.getItemBlockingWith().is(Dushi.KILN_DOOR.get())) {
                share *= Gear.DOOR_FIRE;
                player.clearFire();
            }
            event.setAmount(event.getAmount() * share);
        }
        // Rolling through a blow.
        if (victim instanceof Player player && PlayerSoul.of(player).rollTicks > Net.ROLL_TICKS - Gear.safeTicks(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().getEntity() instanceof Player attacker && event.getSource().getDirectEntity() == attacker
                && event.getSource().is(DamageTypeTags.IS_PLAYER_ATTACK)) {
            PlayerSoul soul = PlayerSoul.of(attacker);
            float amount = event.getAmount();
            Gear.Weapon weapon = Gear.weapon(attacker.getMainHandItem());
            if (weapon != null) {
                amount *= soul.weaponBonus(weapon.strength(), weapon.dexterity());
                if (isBehind(attacker, victim) && victim instanceof Mob) {
                    amount *= Gear.backstab(attacker, weapon);
                    level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), Dushi.sound("player.backstab"), SoundSource.PLAYERS, 1.0F, 1.0F);
                    level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 14, 0.3, 0.3, 0.3, 0.3);
                }
            }
            if (soul.exhaustedSwing && plays(attacker)) {
                amount *= EXHAUSTED_DAMAGE;
            }
            // The Elder's great candle is still alight: what it strikes burns (the waxen and the Elder do not).
            if (attacker.getMainHandItem().is(Dushi.GREAT_CANDLE.get()) && !victim.fireImmune()) {
                victim.igniteForSeconds(Gear.CANDLE_BURNS);
            }
            // So is the pole the Scorched Warden had for an arm.
            if (attacker.getMainHandItem().is(Dushi.WARDEN_POLE.get()) && !victim.fireImmune()) {
                victim.igniteForSeconds(Gear.POLE_BURNS);
                com.keykeeper.dushi.entity.FlourCloudEntity.kindle(level, victim.position(), 1.0);
            }
            // The bob of the Bolt tolls; a tap of it does not.
            if (attacker.getMainHandItem().is(Dushi.BOLT_BOB.get()) && amount >= Gear.TOLL_LEAST) {
                toll(level, attacker, victim, amount);
            }
            event.setAmount(amount);
        } else if (event.getSource().getEntity() instanceof Player archer && event.getSource().getDirectEntity() instanceof AbstractArrow) {
            // An arrow flies truer from a deft hand, whatever bow sent it.
            event.setAmount(event.getAmount() * (1.0F + Gear.ARROW_DEXTERITY * PlayerSoul.of(archer).stats[PlayerSoul.DEXTERITY]));
        }
        // The hangman's rope: whatever a player strikes with - steel, arrow or spell - what is nearly done for feels it more.
        if (event.getSource().getEntity() instanceof Player finisher && victim != finisher) {
            event.setAmount(event.getAmount() * Charm.finishing(finisher, victim) * Charm.opening(finisher, victim));
        }
        // The heart of the bog holds up whoever is nearly done for.
        if (victim instanceof Player player && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setAmount(event.getAmount() * Charm.enduring(player));
        }
    }

    /** True if {@code attacker} stands behind {@code victim}, judged by the way the victim's body faces. */
    public static boolean isBehind(LivingEntity attacker, LivingEntity victim) {
        Vec3 facing = Vec3.directionFromRotation(0.0F, victim.yBodyRot);
        Vec3 toAttacker = new Vec3(attacker.getX() - victim.getX(), 0.0, attacker.getZ() - victim.getZ());
        if (toAttacker.lengthSqr() < 1.0E-4) {
            return false;
        }
        return facing.dot(toAttacker.normalize()) < -0.5;
    }

    /** A blow caught on a shield costs stamina; with none left the guard breaks. */
    @SubscribeEvent
    static void onShieldBlock(LivingShieldBlockEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getBlocked() || !plays(player)) {
            return;
        }
        ItemStack shield = player.getItemBlockingWith();
        float stability = shield != null ? Math.max(0.0F, Gear.stability(shield)) : Gear.DEFAULT_STABILITY;
        PlayerSoul soul = PlayerSoul.of(player);
        float cost = Math.max(4.0F, event.getBlockedDamage() * 5.0F * (1.0F - stability) * Gear.blockCost(player));
        net.minecraft.world.entity.Entity struckBy = event.getDamageSource().getDirectEntity();
        boolean thrown = event.getDamageSource().is(DamageTypeTags.IS_PROJECTILE) || struckBy instanceof net.minecraft.world.entity.projectile.Projectile;
        boolean free = Gear.caughtFree(shield, thrown, player.getTicksUsingItem());
        boolean held = free || soul.spend(cost);
        if (free && shield.is(Dushi.DIAL_SHIELD.get())) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), Dushi.sound("entity.bolt.tock"), SoundSource.PLAYERS, 0.8F, 1.6F);
        }
        // A pillory holds whoever put their hands into it.
        if (held && shield != null && shield.is(Dushi.PILLORY_SHIELD.get()) && !thrown && struckBy instanceof LivingEntity caught && caught != player
                && caught.distanceToSqr(player) < 25.0) {
            boolean lord = caught instanceof com.keykeeper.dushi.entity.SoulsMob dead && dead.isBoss();
            caught.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, Gear.PILLORY_HOLDS, Gear.pilloryGrip(lord),
                    false, true, true), player);
        }
        // A crab's shell is as sharp as it was on the crab.
        if (held && shield != null && shield.is(Dushi.SHELL_SHIELD.get()) && !thrown && struckBy instanceof LivingEntity pricked && pricked != player
                && pricked.distanceToSqr(player) < 25.0) {
            pricked.hurtServer(player.level(), player.damageSources().thorns(player), event.getBlockedDamage() * Gear.SHELL_PRICKS);
        }
        player.syncData(Dushi.PLAYER_SOUL);
        // A waker's board answers a blow: whoever struck it is thrown back.
        if (held && shield != null && shield.is(Dushi.WAKER_BOARD.get()) && event.getDamageSource().getDirectEntity() instanceof LivingEntity striker
                && striker != player && striker.distanceToSqr(player) < 16.0) {
            striker.knockback(Gear.BOARD_THROWS, player.getX() - striker.getX(), player.getZ() - striker.getZ(), event.getDamageSource(), 3.0F);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), Dushi.sound("entity.waker.knock"), SoundSource.PLAYERS, 0.9F, 1.2F);
        }
        if (!held && shield != null) {
            BlocksAttacks blocks = shield.get(DataComponents.BLOCKS_ATTACKS);
            if (blocks != null) {
                blocks.disable(player.level(), player, 3.0F, shield);
            }
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), Dushi.sound("player.guard_break"), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }
}
