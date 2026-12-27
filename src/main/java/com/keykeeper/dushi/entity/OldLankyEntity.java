package com.keykeeper.dushi.entity;

import com.keykeeper.dushi.Charm;
import com.keykeeper.dushi.Dushi;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The Old Lanky One: the oldest of the thin ones of the bog, gone in under the rock behind the Weeping Mother's grove when
 * noon stopped, and grown there until it had no room to stand up. There is one of it, and it does not rise again.
 * <p>
 * It strikes as the others do, from further off. Where both its arms come down the bog heaves up on, along the line they
 * fell on; and at two thirds of its health and again at a third it calls two marsh lights in.
 */
public class OldLankyEntity extends LankyEntity {
    /** How much larger than a lanky one it is, and how much further it reaches. */
    public static final double SIZE = 1.35;
    private static final double REACH_SHARE = 1.3;
    private static final int HEAVES = 4;

    /** How many times it has called its lights in this fight. */
    private int calls;

    /** Only against several: both arms out, it goes round on the spot. */
    public static final int REEL = 4;
    private static final Round REEL_ROUND = new Round(SWEEP, 16, SWEEP_DURATION, 28, 42, 360.0F);

    public OldLankyEntity(EntityType<? extends OldLankyEntity> type, Level level) {
        super(type, level);
        this.xpReward = 90;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LankyEntity.createAttributes().add(Attributes.MAX_HEALTH, 1000.0).add(Attributes.ATTACK_DAMAGE, 26.0)
                .add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.ARMOR, 6.0).add(Attributes.SCALE, SIZE)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 28.0);
    }

    @Override
    public boolean isBoss() {
        return true;
    }

    @Override
    public int soulReward() {
        return 4500;
    }

    @Override
    public double stopDistance() {
        return super.stopDistance() * REACH_SHARE;
    }

    @Override
    protected Round round(int id) {
        return id == REEL ? REEL_ROUND : null;
    }

    @Override
    protected int crowdMove(LivingEntity target, double distance, int near) {
        return near >= 2 ? REEL : 0;
    }

    @Override
    protected void roundTick(ServerLevel level, int id, int time) {
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        this.swingRound(level, REEL_ROUND, time, 6.0, damage * 0.8F, 1.4, "entity.overseer.swing", 0.9F);
        if (time == REEL_ROUND.strikes()) {
            this.rubble(level, this.position(), 40, 2.6);
        }
    }

    @Override
    public int chooseAttack(LivingEntity target, double distance) {
        return super.chooseAttack(target, distance / REACH_SHARE);
    }

    @Override
    protected int hitArc(ServerLevel level, Vec3 facing, double range, double halfAngle, float damage, double knockback, boolean breaksGuard) {
        return super.hitArc(level, facing, range * REACH_SHARE, halfAngle, damage, knockback, breaksGuard);
    }

    /** What it throws up is the bog, not stone. */
    @Override
    protected void rubble(ServerLevel level, Vec3 at, int count, double spread) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUD.defaultBlockState()), at.x, at.y + 0.2, at.z, count, spread, 0.25, spread, 0.18);
        level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.2, at.z, count, spread, 0.1, spread, 0.0);
    }

    @Override
    protected void attackTick(ServerLevel level, int id, int time) {
        super.attackTick(level, id, time);
        if (id == SLAM && time == SLAM_IMPACT) {
            float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
            for (int i = 0; i < HEAVES; i++) {
                this.strikeLater(this.position().add(this.facing().scale(6.4 + i * 1.8)), 8 + i * 5, 1.3, damage * 0.8F, false);
            }
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        float share = this.getHealth() / this.getMaxHealth();
        if (this.getTarget() != null && this.calls < 2 && share < (this.calls == 0 ? 0.66F : 0.33F)) {
            this.calls++;
            this.callLights(level);
        }
    }

    private void callLights(ServerLevel level) {
        for (int side = -1; side <= 1; side += 2) {
            WispEntity light = Dushi.WISP.get().create(level, EntitySpawnReason.MOB_SUMMONED);
            if (light == null) {
                return;
            }
            Vec3 at = this.position().add(this.facing().yRot((float) Math.toRadians(side * 90.0)).scale(3.0));
            light.setPos(at.x, at.y + 2.4, at.z);
            light.called();
            light.setTarget(this.quarry((side + 1) / 2));
            level.addFreshEntity(light);
            level.sendParticles(ParticleTypes.GLOW, light.getX(), light.getY() + 0.4, light.getZ(), 16, 0.3, 0.3, 0.3, 0.05);
        }
    }

    @Override
    protected void onReset() {
        super.onReset();
        this.calls = 0;
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        // (its own, and not a lanky one's)
        this.spawnAtLocation(level, new ItemStack(Dushi.CHARMS.get(Charm.BOG_HEART).get()));
        this.leave(level, Dushi.GREAT_SOUL.get(), 3, 4);
        this.leave(level, Dushi.WITHE.get(), 3, 5);
    }

    @Override
    public float getVoicePitch() {
        return 0.7F + this.random.nextFloat() * 0.06F;
    }
}
