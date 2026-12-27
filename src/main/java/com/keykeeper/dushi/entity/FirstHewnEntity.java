package com.keykeeper.dushi.entity;

import com.keykeeper.dushi.Charm;
import com.keykeeper.dushi.Dushi;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The First-Hewn: the first statue the quarry ever began, half as large again as those that came after. When the drift
 * broke through into the sky they stood it before the hole and barred the grate; what came up out of the hole has got into
 * its cracks. Not a lord of the place, but there is one of it, and it does not rise again.
 * <p>
 * It is an Unhewn with an Unhewn's three moves, and something after each: from under the block the floor cracks on, in
 * three lines (five once it is half broken), and after the push rock comes down where its prey stands. The push is still
 * the worst of it: there is a hole in the floor.
 */
public class FirstHewnEntity extends UnhewnEntity {
    /** How much larger than an Unhewn it is, and how much further it reaches. */
    public static final double SIZE = 1.5;
    private static final double REACH = 1.35;
    private static final int CRACK_LENGTH = 5;

    /** Only against several: both fists into the floor, and it heaves in rings, one after another, outwards. */
    public static final int QUAKE = 4;
    private static final Round QUAKE_ROUND = new Round(SMASH, SMASH_IMPACT, SMASH_DURATION, SMASH_IMPACT + 5, SMASH_IMPACT + 5, 0.0F);

    public FirstHewnEntity(EntityType<? extends FirstHewnEntity> type, Level level) {
        super(type, level);
        this.xpReward = 90;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return UnhewnEntity.createAttributes().add(Attributes.MAX_HEALTH, 950.0).add(Attributes.ATTACK_DAMAGE, 27.0)
                .add(Attributes.MOVEMENT_SPEED, 0.21).add(Attributes.ARMOR, 10.0).add(Attributes.SCALE, SIZE)
                .add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.FOLLOW_RANGE, 26.0);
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
        return super.stopDistance() * REACH;
    }

    @Override
    protected Round round(int id) {
        return id == QUAKE ? QUAKE_ROUND : null;
    }

    @Override
    protected int crowdMove(LivingEntity target, double distance, int near) {
        return near >= 2 ? QUAKE : 0;
    }

    @Override
    protected void roundTick(ServerLevel level, int id, int time) {
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (time < QUAKE_ROUND.from()) {
            this.showRound(level, 3.4, ParticleTypes.CRIT);
        }
        if (time == QUAKE_ROUND.from()) {
            this.hitAround(level, this.position(), 3.4, damage, 1.2, this.damageSources().mobAttack(this));
            this.rubble(level, this.position(), 70, 1.6);
            this.playSound(Dushi.sound("entity.quarry.rockfall"), 3.0F, 0.7F);
            for (int ring = 0; ring < 3; ring++) {
                double far = 5.0 + ring * 2.2;
                int places = 12 + ring * 5;
                for (int i = 0; i < places; i++) {
                    double angle = i * Math.PI * 2.0 / places;
                    this.strikeLater(this.position().add(Math.cos(angle) * far, 0.0, Math.sin(angle) * far), 12 + ring * 12, 1.15, damage * 0.7F, false);
                }
            }
        }
    }

    @Override
    public int chooseAttack(LivingEntity target, double distance) {
        return super.chooseAttack(target, distance / REACH);
    }

    @Override
    protected int hitArc(ServerLevel level, Vec3 facing, double range, double halfAngle, float damage, double knockback, boolean breaksGuard) {
        return super.hitArc(level, facing, range * REACH, halfAngle, damage, knockback, breaksGuard);
    }

    @Override
    protected void attackTick(ServerLevel level, int id, int time) {
        super.attackTick(level, id, time);
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (id == SMASH && time == SMASH_IMPACT) {
            int lines = this.getHealth() < this.getMaxHealth() * 0.5F ? 2 : 1;
            for (int line = -lines; line <= lines; line++) {
                Vec3 way = this.facing().yRot((float) Math.toRadians(line * 32.0));
                for (int i = 0; i < CRACK_LENGTH; i++) {
                    this.strikeLater(this.position().add(way.scale(4.6 + i * 1.6)), 9 + i * 4, 1.0, damage * 0.8F, false);
                }
            }
        }
        if (id == SHOVE && time == SHOVE_IMPACT + 4 && this.getTarget() != null) {
            Vec3 at = this.getTarget().position();
            this.strikeLater(new Vec3(at.x, this.getY(), at.z), 26, 2.2, damage, true);
            for (net.minecraft.world.entity.player.Player other : this.others()) {
                this.strikeLater(new Vec3(other.getX(), this.getY(), other.getZ()), 34, 2.2, damage, true);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        // (its own, and not an Unhewn's)
        this.spawnAtLocation(level, new ItemStack(Dushi.CHARMS.get(Charm.FIRST_CHISEL).get()));
        this.leave(level, Dushi.GREAT_SOUL.get(), 3, 4);
        this.leave(level, Dushi.IRON_WEDGE.get(), 3, 5);
    }

    @Override
    public float getVoicePitch() {
        return 0.7F + this.random.nextFloat() * 0.06F;
    }
}
