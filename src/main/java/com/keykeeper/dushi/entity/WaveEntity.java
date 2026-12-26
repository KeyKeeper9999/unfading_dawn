package com.keykeeper.dushi.entity;

import com.keykeeper.dushi.Dushi;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A wave of the sea that has stood at the turn since the day was stopped, got up by a player far from any water: it runs
 * along the ground from their feet, as wide as a cart, over everybody in its way - each once - and breaks on whatever it
 * cannot climb. One summoned by hand stands where it is, strikes nobody and stays to be looked at.
 */
public class WaveEntity extends Entity {
    public static final int RUNS = 15;
    private static final double SPEED = 0.8;
    /** What it goes up in its stride. */
    private static final double CLIMBS = 1.3;

    private LivingEntity caster;
    private float damage;
    private Vec3 way = new Vec3(0.0, 0.0, 1.0);
    private int age;
    private final java.util.Set<Integer> struck = new java.util.HashSet<>();

    public WaveEntity(EntityType<? extends WaveEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static WaveEntity run(ServerLevel level, LivingEntity caster, Vec3 look, float damage) {
        WaveEntity wave = new WaveEntity(Dushi.WAVE.get(), level);
        wave.caster = caster;
        wave.damage = damage;
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        wave.way = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, caster.getYRot()) : flat.normalize();
        wave.setPos(caster.getX(), caster.getY(), caster.getZ());
        level.addFreshEntity(wave);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), Dushi.sound("player.undertow"), SoundSource.PLAYERS, 1.2F, 0.8F);
        return wave;
    }

    /** Half its width: it spreads as it goes. */
    private double half() {
        return 1.2 + 0.07 * this.age;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        if (this.caster == null) {
            this.age = RUNS / 2;
            this.foam(level);
            return;
        }
        this.age++;
        Vec3 next = this.position().add(this.way.scale(SPEED));
        Vec3 ground = RootEntity.ground(level, next.x, next.y + 1.0, next.z);
        if (this.age > RUNS || ground == null || ground.y > this.getY() + CLIMBS || ground.y < this.getY() - 4.0) {
            this.foam(level);
            level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.6, this.getZ(), 16, 0.8, 0.4, 0.8, 0.05);
            this.discard();
            return;
        }
        this.setPos(next.x, ground.y, next.z);
        this.foam(level);
        DamageSource source = this.damageSources().indirectMagic(this, this.caster);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(this.position(), this.position()).inflate(4.0, 2.5, 4.0),
                e -> e != this.caster && e.isAlive() && !(e instanceof ArmorStand) && !this.struck.contains(e.getId())
                        && !(this.caster instanceof Player player && e instanceof Player other && !player.canHarmPlayer(other)))) {
            Vec3 to = victim.position().subtract(this.position());
            double wide = victim.getBbWidth() * 0.5;
            double along = Math.abs(to.x * this.way.x + to.z * this.way.z);
            double aside = Math.abs(to.x * -this.way.z + to.z * this.way.x);
            if (along > 0.6 + wide || aside > this.half() + wide || to.y > 2.0 || to.y + victim.getBbHeight() < -0.2) {
                continue;
            }
            this.struck.add(victim.getId());
            victim.hurtServer(level, source, this.damage);
            victim.knockback(1.1, -this.way.x, -this.way.z, source, 3.0F);
            victim.clearFire();
        }
    }

    /** What is seen of it: a wall of spray across its way, white along the top, and drops falling out of it. */
    private void foam(ServerLevel level) {
        double half = this.half();
        for (double off = -half; off <= half; off += 0.4) {
            double x = this.getX() - this.way.z * off;
            double z = this.getZ() + this.way.x * off;
            double high = 1.5 - 0.5 * Math.abs(off) / half;
            level.sendParticles(ParticleTypes.SPLASH, x, this.getY() + 0.2, z, 4, 0.12, 0.1, 0.12, 0.1);
            level.sendParticles(ParticleTypes.FALLING_WATER, x, this.getY() + high * 0.7, z, 3, 0.12, high * 0.3, 0.12, 0.0);
            level.sendParticles(ParticleTypes.CLOUD, x, this.getY() + high, z, 1, 0.08, 0.08, 0.08, 0.01);
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
    }
}
