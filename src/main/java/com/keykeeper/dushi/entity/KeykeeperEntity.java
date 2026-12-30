package com.keykeeper.dushi.entity;

import com.keykeeper.dushi.Clock;
import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.Folk;
import com.keykeeper.dushi.Forge;
import com.keykeeper.dushi.Net;
import com.keykeeper.dushi.PlayerSoul;
import com.keykeeper.dushi.SoulMechanics;
import com.keykeeper.dushi.block.ClockSocketBlock;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The blind keykeeper: an old man hung with keys who sits where he was left and cannot get up any more.
 * He gives every newcomer a flask of warmth and a word of advice, once in that newcomer's life; after that he trades.
 */
public class KeykeeperEntity extends PathfinderMob {
    private static final int FIRST_LINES = 4;
    private static final int CLOCK_LINES = 3;
    private static final int IDLE_LINES = 10;
    private static final int DIGGING = 0;
    private static final int QUARRY_KEY = 8;

    public KeykeeperEntity(EntityType<? extends KeykeeperEntity> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 30.0).add(Attributes.MOVEMENT_SPEED, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 6.0F, 1.0F));
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (this.level() instanceof ServerLevel level && player instanceof ServerPlayer serverPlayer) {
            PlayerSoul soul = PlayerSoul.of(serverPlayer);
            if (!soul.metKeykeeper) {
                soul.metKeykeeper = true;
                Net.Speak.say(this, serverPlayer, Folk.KEEPER + ".first", 0, FIRST_LINES);
                // Whoever already carries a flask from a hearth gets a soul instead of a second one.
                if (soul.flaskGiven || SoulMechanics.hasFlask(serverPlayer)) {
                    this.give(serverPlayer, new ItemStack(Dushi.GREAT_SOUL.get()));
                } else {
                    this.give(serverPlayer, new ItemStack(Dushi.WARMTH_FLASK.get()));
                }
                soul.flaskGiven = true;
                this.give(serverPlayer, new ItemStack(Dushi.RETURN_EMBER.get(), 2));
                this.playSound(Dushi.sound("entity.keykeeper.give"), 1.0F, 1.0F);
                level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 8, 0.3, 0.2, 0.3, 0.01);
            } else {
                if (Clock.slain(level, "coming") && !Clock.state(level).has(ClockSocketBlock.Socket.KEEPER.bit)
                        && Forge.count(serverPlayer, Dushi.CLOCK_KEY.get()) <= 0) {
                    // The Coming is down: the key he kept for the borough, seventh of the clock's, is given at last.
                    Net.Speak.say(this, serverPlayer, Folk.KEEPER + ".clock", 0, CLOCK_LINES);
                    this.give(serverPlayer, new ItemStack(Dushi.CLOCK_KEY.get()));
                    this.playSound(Dushi.sound("entity.keykeeper.give"), 1.0F, 1.0F);
                    return InteractionResult.SUCCESS;
                }
                // What has happened in the world since: a click, a topic, each once.
                Folk.Topic topic = Folk.keeperNext(Clock.state(level), soul.heard);
                if (topic != null) {
                    Net.Speak.say(this, serverPlayer, Folk.KEEPER + "." + topic.id(), 0, topic.lines());
                    soul.heard.add(Folk.KEEPER + "." + topic.id());
                    return InteractionResult.SUCCESS;
                }
                // Then he trades: a word of advice and his wares.
                Net.Speak.say(this, serverPlayer, Folk.KEEPER + ".idle", this.advice(level), 1);
                Net.OpenShop.send(serverPlayer, this);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** A line of advice that is still true: not of the Gravedigger's digging once he lies still, nor of a key that has been found. */
    private int advice(ServerLevel level) {
        int line;
        do {
            line = this.random.nextInt(IDLE_LINES);
        } while (line == DIGGING && Clock.slain(level, "gravedigger") || line == QUARRY_KEY && Clock.slain(level, "chaplain"));
        return line;
    }

    private void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack) && this.level() instanceof ServerLevel level) {
            player.spawnAtLocation(level, stack);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distSqr) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 260;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return Dushi.sound("entity.keykeeper.ambient");
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return Dushi.sound("entity.keykeeper.ambient");
    }

    @Override
    protected SoundEvent getDeathSound() {
        return Dushi.sound("entity.withered.death");
    }

}
