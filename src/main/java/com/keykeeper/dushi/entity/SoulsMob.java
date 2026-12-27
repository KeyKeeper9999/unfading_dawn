package com.keykeeper.dushi.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.keykeeper.dushi.ArmorSet;
import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.block.MobMarkBlockEntity;

import net.minecraft.core.BlockPos;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Base of every hostile creature of the mod. Their blows are not instant: an attack is a move that lasts a number of ticks,
 * with a wind-up the player can read, an impact tick, and a recovery during which the mob is open. The move and its clock
 * are known on both sides, so the model can show it.
 */
public abstract class SoulsMob extends Monster {
    private static final EntityDataAccessor<Integer> ATTACK = SynchedEntityData.defineId(SoulsMob.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(SoulsMob.class, EntityDataSerializers.INT);

    /** Ticks since the current move began; counted on both sides. */
    public int attackTime;
    /** Ticks until the next move may begin. */
    protected int attackCooldown;
    /** Ticks without a target; a boss heals back up after a while. */
    private int idleTicks;
    private int blockedHits;
    private int blockedHitsAge;
    private int guardDownTicks;
    /** Length of the boss track in ticks (see tools/gen_sounds.py). */
    private static final int MUSIC_LENGTH = 960;
    /** How far from its mark a mob of the stockade strays before it turns back. */
    private static final double HOME_RANGE = 14.0;
    private static final double BAR_NEAR = 12.0;
    private static final double BAR_RANGE = 40.0;
    private int musicTicks;

    /** How much stronger the dead of a harder place are: health, the blows they deal, the souls they leave. */
    public static final float[] TIER_HEALTH = {1.0F, 1.35F, 1.45F, 2.0F};
    public static final float[] TIER_DAMAGE = {1.0F, 1.4F, 1.45F, 1.8F};
    public static final float[] TIER_SOULS = {1.0F, 1.25F, 1.3F, 2.0F};
    private static final Identifier TIER_MODIFIER = Dushi.id("tier");
    private int tier;

    private ServerBossEvent bossBar;

    /** A blow on its way to a place on the ground: a rock coming down from the roof, a crack running along the floor. */
    private record Pending(Vec3 at, int due, double radius, float damage, boolean fromAbove) {}

    private final List<Pending> pending = new ArrayList<>();
    private int clock;

    protected SoulsMob(EntityType<? extends SoulsMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ATTACK, 0);
        builder.define(PHASE, 1);
    }

    // ------------------------------------------------------------------ what a kind of mob defines

    /** Souls given for killing it. */
    public abstract int soulReward();

    /** Bosses have a health bar on the screen and reward everyone nearby. */
    public boolean isBoss() {
        return false;
    }

    /** Length of move {@code id} in ticks. */
    protected abstract int attackDuration(int id);

    /** Until which tick of move {@code id} the mob keeps turning towards its target. */
    protected int trackUntil(int id) {
        return this.attackDuration(id) / 3;
    }

    /** Called every tick when no move is running and the cooldown is over. Returns the move to start, or 0 to keep closing in. */
    public abstract int chooseAttack(LivingEntity target, double distance);

    /** Called every tick of a running move, with {@link #attackTime} already advanced. */
    protected abstract void attackTick(ServerLevel level, int id, int time);

    /** Ticks between two moves. */
    protected int attackPause(int finishedId) {
        return 12;
    }

    /** The mob stops walking when it is this close to its target. */
    public double stopDistance() {
        return 1.5;
    }

    // ------------------------------------------------------------------ several at once

    /**
     * A move that shows another one's pose, turned round on the spot or drawn out: the pose of {@code pose} is brought up
     * to its {@code impact} by tick {@code from}, held there while the body goes {@code degrees} round until tick
     * {@code until}, and played out after that. (From above, a turn to its left is less than nothing.)
     */
    protected record Round(int pose, int impact, int poseLength, int from, int until, float degrees) {
        int length() {
            return this.until + this.poseLength - this.impact;
        }

        /** The tick in which the blow of the turn lands. */
        int strikes() {
            return (this.from + this.until) / 2;
        }
    }

    /** What a lord remembers of one of those it fights. */
    private static final class Grudge {
        float hurt;
        int seen;
        int turnedTo;
    }

    /** Who counts as fighting a lord: near it, or not long since they were or struck it. */
    private static final double CROWD_NEAR = 16.0;
    private static final double CROWD_RANGE = 40.0;
    private static final int CROWD_FORGETS = 300;
    /** Without a move for so long, a lord gives up whoever leads it about, if there is somebody else. */
    private static final int LED_ABOUT = 70;
    private static final int CROWD_FIRST = 80;

    private final Map<UUID, Grudge> grudges = new HashMap<>();
    private List<Player> crowd = List.of();
    private int crowdCooldown = CROWD_FIRST;
    private int stays;
    private int walked;
    private boolean moveDone;
    private int answers;

    /** The moves a lord makes only against several: how each is shown and how long it lasts; null for any other. */
    protected Round round(int id) {
        return null;
    }

    /** Called every tick of a move that {@link #round} knows, in place of {@link #attackTick}. */
    protected void roundTick(ServerLevel level, int id, int time) {
    }

    /**
     * Asked before {@link #chooseAttack} when a lord fights several and has not answered them all at once for a while:
     * a move that does, or 0.
     *
     * @param near how many of them stand within {@link #besetRange} of it
     */
    protected int crowdMove(LivingEntity target, double distance, int near) {
        return 0;
    }

    /** How near they have to stand, from the edge of the lord to theirs, to be round it. */
    protected double besetRange() {
        return 3.6;
    }

    /** Whether a lord can do anything to somebody who stands there; one it cannot reach it does not turn to. */
    protected boolean withinReach(Player player) {
        return true;
    }

    private int lengthOf(int id) {
        Round round = this.round(id);
        return round != null ? round.length() : this.attackDuration(id);
    }

    /** The move whose pose is shown, and how far along it is: what the model is told. */
    public int shownAttack() {
        Round round = this.round(this.attackId());
        return round != null ? round.pose() : this.attackId();
    }

    public float shownTime(float partialTicks) {
        float time = this.attackTime + partialTicks;
        Round round = this.round(this.attackId());
        if (round == null) {
            return time;
        }
        return time < round.from() ? time * round.impact() / round.from() : round.impact() + Math.max(0.0F, time - round.until());
    }

    /** How far round the body is turned by the move, in degrees. */
    public float shownTurn(float partialTicks) {
        Round round = this.round(this.attackId());
        if (round == null || round.degrees() == 0.0F) {
            return 0.0F;
        }
        float share = Math.max(0.0F, Math.min(1.0F, (this.attackTime + partialTicks - round.from()) / (round.until() - round.from())));
        return round.degrees() * share * share * (3.0F - 2.0F * share);
    }

    /** From edge to edge. */
    protected double gapTo(LivingEntity other) {
        return Math.max(0.0, this.distanceTo(other) - (other.getBbWidth() + this.getBbWidth()) * 0.5);
    }

    /** Those a lord fights besides its target; nobody when it fights one. */
    protected List<Player> others() {
        if (this.crowd.size() < 2 || !(this.getTarget() instanceof Player)) {
            return List.of();
        }
        List<Player> others = new ArrayList<>(this.crowd);
        others.removeIf(player -> player == this.getTarget() || !this.isFoe(player) || !this.withinReach(player));
        return others;
    }

    /**
     * Whom the {@code i}th of several things is meant for (spears, rocks, those who come at a call): the target and the
     * others by turns; always the target when a lord fights one.
     */
    protected LivingEntity quarry(int i) {
        LivingEntity target = this.getTarget();
        if (i <= 0) {
            return target;
        }
        List<Player> others = this.others();
        int turn = i % (others.size() + 1);
        return turn == 0 ? target : others.get(turn - 1);
    }

    /** Of those a lord fights, the one furthest from it. */
    protected LivingEntity furthest() {
        LivingEntity furthest = this.getTarget();
        for (Player other : this.others()) {
            if (furthest == null || this.distanceToSqr(other) > this.distanceToSqr(furthest)) {
                furthest = other;
            }
        }
        return furthest;
    }

    /** The move that answers several at once, if it is time for one. */
    int answerCrowd(LivingEntity target, double distance) {
        if (this.crowdCooldown > 0) {
            return 0;
        }
        List<Player> others = this.others();
        if (others.isEmpty()) {
            return 0;
        }
        int near = this.gapTo(target) < this.besetRange() ? 1 : 0;
        for (Player other : others) {
            if (this.gapTo(other) < this.besetRange()) {
                near++;
            }
        }
        int id = this.crowdMove(target, distance, near);
        if (id != 0) {
            this.crowdCooldown = 110 + this.random.nextInt(70);
            this.answers++;
        }
        return id;
    }

    /** Who is in the fight: looked over a few times a second. */
    private void gatherCrowd(ServerLevel level) {
        List<Player> found = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            double distance = this.distanceTo(player);
            if (!this.isFoe(player) || distance > CROWD_RANGE || this.overlooks(player)) {
                continue;
            }
            Grudge grudge = this.grudges.get(player.getUUID());
            if (player == this.getTarget() || distance < CROWD_NEAR && this.hasLineOfSight(player)) {
                if (grudge == null) {
                    grudge = new Grudge();
                    grudge.turnedTo = this.clock;
                    this.grudges.put(player.getUUID(), grudge);
                }
                grudge.seen = this.clock;
            }
            if (grudge != null && this.clock - grudge.seen < CROWD_FORGETS) {
                grudge.hurt *= 0.98F;
                found.add(player);
            }
        }
        this.crowd = found;
    }

    /**
     * A lord with several about it does not run after one of them while the rest hack at its back: after a move it looks
     * round for whom to turn to next, and it leaves whoever leads it about for one who is at hand. It never changes its
     * mind in the middle of a move, so a wind-up still means whom it is turned to.
     */
    private void crowdTick(ServerLevel level) {
        if (this.clock % 5 == 0) {
            this.gatherCrowd(level);
        }
        if (this.crowdCooldown > 0) {
            this.crowdCooldown--;
        }
        if (this.attackId() != 0) {
            this.walked = 0;
            return;
        }
        boolean done = this.moveDone;
        this.moveDone = false;
        if (!(this.getTarget() instanceof Player target)) {
            return;
        }
        List<Player> others = this.others();
        if (others.isEmpty()) {
            this.stays = 0;
            this.walked = 0;
            return;
        }
        this.walked++;
        boolean out = !this.isFoe(target) || !this.withinReach(target);
        boolean ledAbout = this.walked > LED_ABOUT;
        LivingEntity striker = this.getLastHurtByMob();
        boolean harried = this.walked > 15 && this.gapTo(target) > 6.0 && striker != target && striker instanceof Player && others.contains(striker)
                && this.tickCount - this.getLastHurtByMobTimestamp() < 10 && this.gapTo(striker) < 4.0;
        if (!done && !out && !ledAbout && !harried) {
            return;
        }
        Player next = null;
        double best = out ? Double.NEGATIVE_INFINITY : this.pull(target, others) - 3.0 * this.stays - (ledAbout ? 8.0 : 0.0);
        for (Player other : others) {
            double pull = this.pull(other, others) + (harried && other == striker ? 8.0 : 0.0);
            if (pull > best) {
                best = pull;
                next = other;
            }
        }
        this.walked = 0;
        if (next != null) {
            this.turnTo(next);
        }
    }

    /** How much somebody draws a lord to them: by being near, by hurting it, by having been left alone for long. */
    private double pull(Player player, List<Player> others) {
        Grudge grudge = this.grudges.get(player.getUUID());
        double pull = 10.0 - 0.4 * Math.min(20.0, this.gapTo(player)) + this.random.nextDouble() * 3.0;
        if (grudge != null) {
            float all = 1.0F;
            for (Grudge one : this.grudges.values()) {
                all += one.hurt;
            }
            pull += 5.0 * grudge.hurt / all + Math.min(4.0, (this.clock - grudge.turnedTo) / 80.0);
        }
        // whoever is busy raising a fallen partner is let be a little longer than another would be
        return com.keykeeper.dushi.Coop.held(player) ? pull - 5.0 : pull;
    }

    /** From now on it is this one a lord fights. */
    protected void turnTo(LivingEntity next) {
        this.moveDone = false;
        if (next == null || next == this.getTarget()) {
            return;
        }
        if (this.getTarget() != null) {
            Grudge left = this.grudges.get(this.getTarget().getUUID());
            if (left != null) {
                left.turnedTo = this.clock;
            }
        }
        this.setTarget(next);
        this.stays = 0;
        this.walked = 0;
    }

    /** The ring a blow all round will reach to, shown on the ground while it is being wound up. */
    protected void showRound(ServerLevel level, double radius, net.minecraft.core.particles.ParticleOptions of) {
        if (this.attackTime % 3 != 0) {
            return;
        }
        for (int i = 0; i < 20; i++) {
            double angle = i * Math.PI / 10.0 + this.attackTime * 0.05;
            level.sendParticles(of, this.getX() + Math.cos(angle) * radius, this.getY() + 0.15, this.getZ() + Math.sin(angle) * radius, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    /**
     * One tick of a blow that goes all the way round: the ring while it is wound up, a sound as it is let go, and
     * everybody within {@code radius} struck and thrown off half way through the turn.
     */
    protected void swingRound(ServerLevel level, Round round, int time, double radius, float damage, double knockback, String sound, float pitch) {
        if (time < round.from()) {
            this.showRound(level, radius, ParticleTypes.CRIT);
        }
        if (time == round.from() - 2) {
            this.playSound(Dushi.sound(sound), 2.0F, pitch);
        }
        if (time == round.strikes()) {
            this.hitAround(level, this.position(), radius, damage, knockback, this.damageSources().mobAttack(this));
            for (int i = 0; i < 10; i++) {
                double angle = i * Math.PI / 5.0;
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, this.getX() + Math.cos(angle) * (radius - 1.0), this.getY() + 1.2,
                        this.getZ() + Math.sin(angle) * (radius - 1.0), 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    /** How many times it has answered several at once: for the tests. */
    public int answers() {
        return this.answers;
    }

    // ------------------------------------------------------------------ the place it belongs to

    public int tier() {
        return this.tier;
    }

    /** Set by the mark that raises the mob: 0 for the first places of a map, up to 3 for its last. */
    public void setTier(int tier) {
        this.tier = Math.max(0, Math.min(TIER_HEALTH.length - 1, tier));
        AttributeInstance health = this.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.removeModifier(TIER_MODIFIER);
            if (this.tier > 0) {
                health.addPermanentModifier(new AttributeModifier(TIER_MODIFIER, TIER_HEALTH[this.tier] - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
            this.setHealth(this.getMaxHealth());
        }
    }

    public float damageScale() {
        return TIER_DAMAGE[this.tier];
    }

    /** Souls given for killing it where it stands. */
    public int reward() {
        return Math.round(this.soulReward() * TIER_SOULS[this.tier]);
    }

    /**
     * Whether the mob takes no notice of this target: a player by a hearth, unless it is fighting them already or they
     * struck it first.
     */
    public boolean overlooks(LivingEntity target) {
        if (target instanceof Player lying && com.keykeeper.dushi.Coop.spared(lying)) {
            return true;
        }
        return target instanceof Player player && target != this.getTarget() && this.getLastHurtByMob() != target
                && com.keykeeper.dushi.PlayerSoul.of(player).atHearth;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !(target instanceof Player lying && com.keykeeper.dushi.Coop.spared(lying)) && super.canAttack(target);
    }

    /** Whether a lord is in the middle of a fight, or was a moment ago. */
    public boolean fighting() {
        return this.isBoss() && this.isAlive() && (this.getTarget() != null || this.idleTicks <= 200 && this.getHealth() < this.getMaxHealth());
    }

    @Override
    public void setTarget(LivingEntity target) {
        if (this.overlooks(target) || target instanceof SoulsMob) {
            return;                                       // (a sapper's powder hurts his fellows; they do not turn on him for it)
        }
        super.setTarget(target);
    }

    // ------------------------------------------------------------------ moves

    public int attackId() {
        return this.entityData.get(ATTACK);
    }

    public int phase() {
        return this.entityData.get(PHASE);
    }

    protected void setPhase(int phase) {
        this.entityData.set(PHASE, phase);
    }

    /** Puts the mob in a phase outright: for the tests, which look at every phase without fighting their way to it. */
    public void showPhase(int phase) {
        this.setPhase(phase);
    }

    /** One number more for the model, if a kind has a use for it (see BossRenderState.extra). */
    public float renderExtra() {
        return 0.0F;
    }

    public boolean canStartAttack() {
        return this.attackId() == 0 && this.attackCooldown <= 0;
    }

    public void startAttack(int id) {
        this.entityData.set(ATTACK, id);
        this.attackTime = 0;
    }

    protected void endAttack() {
        int id = this.attackId();
        this.entityData.set(ATTACK, 0);
        this.attackTime = 0;
        this.attackCooldown = this.attackPause(id);
        this.moveDone = true;
        this.stays++;
        // After its own blow a shield bearer needs a moment to bring the shield back up.
        if (this.guardBreakHits() > 0) {
            this.lowerGuard(16);
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (ATTACK.equals(key) && this.level().isClientSide()) {
            this.attackTime = 0;
        }
    }

    @Override
    public void aiStep() {
        if (this.attackId() != 0) {
            this.attackTime++;
        }
        super.aiStep();
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        int id = this.attackId();
        if (id != 0) {
            this.getNavigation().stop();
            LivingEntity target = this.getTarget();
            Round round = this.round(id);
            if (target != null && this.attackTime <= (round != null ? round.from() - 6 : this.trackUntil(id))) {
                this.lookAt(target, 30.0F, 30.0F);
                this.setYBodyRot(this.getYRot());
            }
            if (round != null) {
                this.roundTick(level, id, this.attackTime);
            } else {
                this.attackTick(level, id, this.attackTime);
            }
            if (this.attackId() == id && this.attackTime >= this.lengthOf(id)) {
                this.endAttack();
            }
        } else if (this.attackCooldown > 0) {
            this.attackCooldown--;
        }
        if (this.guardBreakHits() > 0) {
            this.guardTick();
        }
        this.clock++;
        if (this.isBoss()) {
            this.crowdTick(level);
        }
        if (!this.pending.isEmpty()) {
            this.pendingTick(level);
        }
        if (this.tickCount % 60 == 0) {
            this.homeTick();
        }
        if (this.isBoss()) {
            this.bossBar().setProgress(this.getHealth() / this.getMaxHealth());
            this.musicTick(level, this.getTarget() != null && this.isAlive());
            // A boss left alone recovers, so a failed attempt starts from the beginning.
            if (this.getTarget() == null) {
                if (++this.idleTicks > 200 && this.getHealth() < this.getMaxHealth()) {
                    this.heal(this.getMaxHealth() * 0.02F);
                    if (this.getHealth() >= this.getMaxHealth()) {
                        this.onReset();
                    }
                }
            } else {
                this.idleTicks = 0;
            }
        }
    }

    /**
     * A mob put there by a mark of the stockade stays around it: with nobody to fight it walks back, and one whose mark
     * has since raised another in its place is a leftover and goes.
     */
    private void homeTick() {
        if (MobMarkBlockEntity.disowned(this)) {
            this.discard();
            return;
        }
        BlockPos home = MobMarkBlockEntity.homeOf(this);
        if (home != null && this.getTarget() == null && this.attackId() == 0 && home.distSqr(this.blockPosition()) > HOME_RANGE * HOME_RANGE) {
            this.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.0);
        }
    }

    /** A rest at a hearth sends a living boss back to where it waits, whole again. */
    public void returnHome(double x, double y, double z, float yaw) {
        this.recover();
        this.teleportTo(x, y, z);
        this.setYRot(yaw);
        this.setYBodyRot(yaw);
        this.setYHeadRot(yaw);
    }

    /** Whole again and with nobody to fight, as if the fight had never begun: after a player's rest or death. */
    public void recover() {
        if (this.attackId() != 0) {
            this.endAttack();
        }
        this.setTarget(null);
        this.setLastHurtByMob(null);
        this.getNavigation().stop();
        this.setHealth(this.getMaxHealth());
        this.clearFire();
        this.removeAllEffects();
        this.onReset();
        if (this.isBoss() && this.level() instanceof ServerLevel level) {
            this.stopMusic(level);
        }
    }

    /** A boss has fully recovered after losing its target. */
    protected void onReset() {
        this.setPhase(1);
        this.pending.clear();
        this.grudges.clear();
        this.crowd = List.of();
        this.crowdCooldown = CROWD_FIRST;
        this.stays = 0;
        this.walked = 0;
    }

    // ------------------------------------------------------------------ hitting

    /** Horizontal unit vector the body faces. */
    public Vec3 facing() {
        return Vec3.directionFromRotation(0.0F, this.getYRot());
    }

    protected boolean isFoe(LivingEntity entity) {
        return entity != this && entity.isAlive() && !(entity instanceof SoulsMob) && !(entity instanceof ArmorStand)
                && !(entity instanceof Player player && (player.isCreative() || player.isSpectator() || com.keykeeper.dushi.Coop.spared(player)));
    }

    /**
     * Hurts everything within {@code range} blocks (measured to the edge of the victim) inside a cone in front of the mob.
     *
     * @param halfAngle half of the cone's opening in degrees; 180 hits all around
     * @return how many were hit
     */
    protected int hitArc(ServerLevel level, double range, double halfAngle, float damage, double knockback) {
        return this.hitArc(level, this.facing(), range, halfAngle, damage, knockback, false);
    }

    /**
     * The same, in any direction (a tail strikes behind), and, if {@code breaksGuard}, with a blow no shield holds: a
     * guard it lands on is knocked down and most of the blow goes through.
     */
    protected int hitArc(ServerLevel level, Vec3 facing, double range, double halfAngle, float damage, double knockback, boolean breaksGuard) {
        double minDot = Math.cos(Math.toRadians(halfAngle));
        DamageSource source = this.damageSources().mobAttack(this);
        int hits = 0;
        List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(range + 2.0, 2.0, range + 2.0), this::isFoe);
        for (LivingEntity victim : victims) {
            Vec3 to = new Vec3(victim.getX() - this.getX(), 0.0, victim.getZ() - this.getZ());
            double distance = to.length() - victim.getBbWidth() * 0.5 - this.getBbWidth() * 0.5;
            if (distance > range || Math.abs(victim.getY() - this.getY()) > 3.0 + this.getBbHeight() * 0.5) {
                continue;
            }
            if (halfAngle < 180.0 && to.lengthSqr() > 0.6 && to.normalize().dot(facing) < minDot) {
                continue;
            }
            float dealt = damage;
            if (breaksGuard && victim.isBlocking()) {
                breakGuard(level, victim);
                dealt = damage * 0.7F;
            }
            if (victim.hurtServer(level, source, dealt)) {
                hits++;
                if (knockback > 0.0) {
                    victim.knockback(knockback * com.keykeeper.dushi.Gear.thrown(victim), this.getX() - victim.getX(), this.getZ() - victim.getZ(), source, damage);
                }
                this.struck(level, victim);
            }
        }
        return hits;
    }

    /**
     * Called for everybody a blow of {@link #hitArc} or {@link #hitAround} has just hurt (not one that was rolled
     * through or stopped whole by a shield): for what a blow does besides hurting - setting alight, slowing.
     */
    protected void struck(ServerLevel level, LivingEntity victim) {
    }

    /** Knocks a raised shield down for a couple of seconds. */
    protected static void breakGuard(ServerLevel level, LivingEntity victim) {
        ItemStack shield = victim.getItemBlockingWith();
        if (shield != null) {
            BlocksAttacks blocks = shield.get(DataComponents.BLOCKS_ATTACKS);
            if (blocks != null) {
                blocks.disable(level, victim, 2.0F, shield);
            }
        }
        victim.stopUsingItem();
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), Dushi.sound("player.guard_break"), SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
    }

    /** Stone thrown up from the ground: chips of the block and a puff of dust. */
    protected void rubble(ServerLevel level, Vec3 at, int count, double spread) {
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.CALCITE.defaultBlockState()),
                at.x, at.y + 0.2, at.z, count, spread, 0.25, spread, 0.18);
        level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.2, at.z, Math.max(1, count / 5), spread * 0.6, 0.1, spread * 0.6, 0.02);
    }

    /**
     * In {@code delay} ticks the ground at {@code at} is struck: whoever still stands within {@code radius} of it is hurt.
     * Until then the place is marked - dust sifting down from the roof for a falling rock, chips jumping for a crack -
     * so that it can be stepped out of.
     */
    protected void strikeLater(Vec3 at, int delay, double radius, float damage, boolean fromAbove) {
        this.pending.add(new Pending(at, this.clock + delay, radius, damage, fromAbove));
    }

    public int pendingStrikes() {
        return this.pending.size();
    }

    private void pendingTick(ServerLevel level) {
        Iterator<Pending> all = this.pending.iterator();
        while (all.hasNext()) {
            Pending strike = all.next();
            if (this.clock >= strike.due()) {
                all.remove();
                this.strikeLands(level, strike.at(), strike.radius(), strike.damage(), strike.fromAbove());
            } else {
                this.strikeComing(level, strike.at(), strike.radius(), strike.due() - this.clock, strike.fromAbove());
            }
        }
    }

    /** The clock the marked places are counted by: for drawing them. */
    protected int strikeClock() {
        return this.clock;
    }

    /** True while rock that came down from above is hurting whoever stood under it: a stonecutter's gear knows it (see SoulMechanics). */
    public static boolean rockfall;

    /** A place marked by {@link #strikeLater} is struck: the hurt, and what is seen and heard of it. Rock, unless a kind says otherwise. */
    protected void strikeLands(ServerLevel level, Vec3 at, double radius, float damage, boolean fromAbove) {
        rockfall = fromAbove;
        try {
            this.hitAround(level, at, radius, damage, 0.4, this.damageSources().mobAttack(this));
        } finally {
            rockfall = false;
        }
        this.rubble(level, at, fromAbove ? 36 : 14, radius * 0.5);
        if (fromAbove) {
            level.playSound(null, at.x, at.y, at.z, Dushi.sound("entity.quarry.rockfall"), this.getSoundSource(), 1.6F, 0.85F + this.random.nextFloat() * 0.3F);
        }
    }

    /** Every tick until then: how the place is shown, {@code left} ticks before it is struck. */
    protected void strikeComing(ServerLevel level, Vec3 at, double radius, int left, boolean fromAbove) {
        if (fromAbove) {
            if (this.clock % 2 == 0) {
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.FALLING_DUST,
                        net.minecraft.world.level.block.Blocks.CALCITE.defaultBlockState()), at.x, at.y + 4.5, at.z, 3, radius * 0.4, 0.6, radius * 0.4, 0.0);
                level.sendParticles(ParticleTypes.WHITE_ASH, at.x, at.y + 0.15, at.z, 4, radius * 0.45, 0.02, radius * 0.45, 0.0);
            }
            if (this.clock % 4 == 0) {
                // the edge of the place it will land on, drawn in smoke on the floor
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4.0 + this.clock * 0.1;
                    level.sendParticles(ParticleTypes.SMOKE, at.x + Math.cos(angle) * radius, at.y + 0.1, at.z + Math.sin(angle) * radius, 1, 0.0, 0.0, 0.0, 0.0);
                }
            }
            if (left == 5) {
                // and the rock itself, on its way down
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
                        net.minecraft.world.level.block.Blocks.CALCITE.defaultBlockState()), at.x, at.y + 4.0, at.z, 40, radius * 0.35, 2.0, radius * 0.35, 0.0);
            }
        } else if (this.clock % 2 == 0) {
            this.rubble(level, at, 3, radius * 0.3);
        }
    }

    /** Hurts everything standing within {@code radius} of a point. */
    protected int hitAround(ServerLevel level, Vec3 centre, double radius, float damage, double knockback, DamageSource source) {
        int hits = 0;
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                new net.minecraft.world.phys.AABB(centre, centre).inflate(radius + 1.0, 3.0, radius + 1.0), this::isFoe)) {
            double distance = Math.sqrt(victim.distanceToSqr(centre.x, victim.getY(), centre.z)) - victim.getBbWidth() * 0.5;
            if (distance > radius) {
                continue;
            }
            if (victim.hurtServer(level, source, damage)) {
                hits++;
                if (knockback > 0.0) {
                    victim.knockback(knockback * com.keykeeper.dushi.Gear.thrown(victim), centre.x - victim.getX(), centre.z - victim.getZ(), source, damage);
                }
                this.struck(level, victim);
            }
        }
        return hits;
    }

    /** Throws {@code victim} with the given velocity; a player's own client is told at once. */
    protected static void shove(LivingEntity victim, Vec3 velocity) {
        float share = com.keykeeper.dushi.Gear.thrown(victim);
        victim.setDeltaMovement(share < 1.0F ? new Vec3(velocity.x * share, velocity.y, velocity.z * share) : velocity);
        victim.needsSync = true;
        if (victim instanceof ServerPlayer player) {
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }

    /** Boss music: starts the track for everyone near, and again every time it has played through. */
    protected void musicTick(ServerLevel level, boolean fighting) {
        if (fighting) {
            if (this.musicTicks-- <= 0) {
                this.musicTicks = MUSIC_LENGTH;
                for (ServerPlayer player : level.players()) {
                    if (player.distanceToSqr(this) < 64.0 * 64.0) {
                        player.connection.send(new ClientboundStopSoundPacket(null, SoundSource.MUSIC));
                        player.connection.send(new ClientboundSoundPacket(Holder.direct(Dushi.sound("music.boss")), SoundSource.MUSIC,
                                player.getX(), player.getY(), player.getZ(), 1.0F, 1.0F, this.random.nextLong()));
                    }
                }
            }
        } else if (this.musicTicks > 0) {
            this.stopMusic(level);
        }
    }

    protected void stopMusic(ServerLevel level) {
        this.musicTicks = 0;
        for (ServerPlayer player : level.players()) {
            player.connection.send(new ClientboundStopSoundPacket(Dushi.id("music.boss"), SoundSource.MUSIC));
        }
    }

    // ------------------------------------------------------------------ what is left behind

    /** Throws once more for what the mob leaves, and gives it back instead of dropping it: another player's share of it. */
    public java.util.Collection<net.minecraft.world.entity.item.ItemEntity> rollDrops(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        this.captureDrops(new java.util.ArrayList<>());
        this.dropFromLootTable(level, source, killedByPlayer);
        this.dropCustomDeathLoot(level, source, killedByPlayer);
        return this.captureDrops(null);
    }

    /** Drops between {@code min} and {@code max} of an item. */
    protected void leave(ServerLevel level, ItemLike item, int min, int max) {
        int count = min + this.random.nextInt(max - min + 1);
        if (count > 0) {
            this.spawnAtLocation(level, new ItemStack(item, count));
        }
    }

    /** With the given chance, drops one of an item. */
    protected void leaveMaybe(ServerLevel level, ItemLike item, float chance) {
        if (this.random.nextFloat() < chance) {
            this.spawnAtLocation(level, new ItemStack(item));
        }
    }

    /** With the given chance, drops one piece of a suit of armour, picked at random. */
    protected void leavePiece(ServerLevel level, ArmorSet set, float chance) {
        if (this.random.nextFloat() < chance) {
            this.spawnAtLocation(level, new ItemStack(set.piece(this.random.nextInt(4))));
        }
    }

    protected void swingArm() {
        this.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
    }

    // ------------------------------------------------------------------ shield

    /** Blows a shield takes in a row before the arm holding it drops; 0 for mobs that do not carry one. */
    protected int guardBreakHits() {
        return 0;
    }

    /** The shield stays down for this many more ticks. */
    protected void lowerGuard(int ticks) {
        this.guardDownTicks = Math.max(this.guardDownTicks, ticks);
        if (this.isUsingItem() && this.getUsedItemHand() == InteractionHand.OFF_HAND) {
            this.stopUsingItem();
        }
    }

    /** The shield is up whenever the mob has someone to fight and is not in the middle of a blow of its own. */
    private void guardTick() {
        if (this.blockedHits > 0 && ++this.blockedHitsAge > 100) {
            this.blockedHits = 0;
        }
        if (this.guardDownTicks > 0) {
            this.guardDownTicks--;
        }
        boolean wantsGuard = this.getTarget() != null && this.attackId() == 0 && this.guardDownTicks == 0 && !this.getOffhandItem().isEmpty();
        boolean guarding = this.isUsingItem() && this.getUsedItemHand() == InteractionHand.OFF_HAND;
        if (wantsGuard && !this.isUsingItem()) {
            this.startUsingItem(InteractionHand.OFF_HAND);
        } else if (!wantsGuard && guarding) {
            this.stopUsingItem();
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        boolean guarding = this.guardBreakHits() > 0 && this.isBlocking();
        float before = this.getHealth();
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt && this.isBoss() && source.getEntity() instanceof Player player) {
            Grudge grudge = this.grudges.computeIfAbsent(player.getUUID(), id -> new Grudge());
            grudge.hurt += Math.max(0.0F, before - this.getHealth());
            grudge.seen = this.clock;
        }
        if (guarding && this.isAlive() && this.getHealth() >= before && source.getDirectEntity() != null) {
            this.blockedHitsAge = 0;
            if (++this.blockedHits >= this.guardBreakHits()) {
                this.blockedHits = 0;
                this.lowerGuard(50);
                this.playSound(Dushi.sound("player.guard_break"), 1.0F, 0.9F);
                level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + this.getBbHeight() * 0.6, this.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
            }
        }
        return hurt;
    }

    // ------------------------------------------------------------------ boss bar

    private ServerBossEvent bossBar() {
        if (this.bossBar == null) {
            this.bossBar = new ServerBossEvent(UUID.randomUUID(), this.getDisplayName(), this.bossBarColor(), BossEvent.BossBarOverlay.PROGRESS);
            this.bossBar.setDarkenScreen(true);
        }
        return this.bossBar;
    }

    protected BossEvent.BossBarColor bossBarColor() {
        return BossEvent.BossBarColor.RED;
    }

    @Override
    public void setCustomName(Component name) {
        super.setCustomName(name);
        if (this.bossBar != null) {
            this.bossBar.setName(this.getDisplayName());
        }
    }

    /**
     * The bar is shown to those the boss is fighting or who stand in front of it, not to everyone who can see the building:
     * to players within {@link #BAR_RANGE} while it has a target, and to anyone within {@link #BAR_NEAR} at any time.
     */
    private void updateBossBar(ServerLevel level) {
        ServerBossEvent bar = this.bossBar();
        boolean fighting = this.getTarget() != null && this.isAlive();
        for (ServerPlayer player : level.players()) {
            double distance = player.distanceToSqr(this);
            boolean show = this.isAlive() && (distance < BAR_NEAR * BAR_NEAR || (fighting && distance < BAR_RANGE * BAR_RANGE));
            if (show != bar.getPlayers().contains(player)) {
                if (show) {
                    bar.addPlayer(player);
                } else {
                    bar.removePlayer(player);
                }
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.isBoss() && this.tickCount % 10 == 1 && this.level() instanceof ServerLevel level) {
            this.updateBossBar(level);
        }
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        if (this.isBoss()) {
            this.bossBar().removePlayer(player);
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (this.isBoss() && this.level() instanceof ServerLevel level) {
            this.stopMusic(level);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distSqr) {
        return !this.isBoss() && super.removeWhenFarAway(distSqr);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("Phase", this.phase());
        output.putInt("Tier", this.tier);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.setPhase(input.getIntOr("Phase", 1));
        this.tier = Math.max(0, Math.min(TIER_HEALTH.length - 1, input.getIntOr("Tier", 0)));
    }
}
