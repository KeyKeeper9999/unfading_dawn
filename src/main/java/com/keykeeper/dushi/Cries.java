package com.keykeeper.dushi;

import com.keykeeper.dushi.entity.SoulsMob;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/**
 * What the lords who still have words cry out in a fight, heard by everybody near and written over the hotbar while it sounds ({@link Net.Speak},
 * {@code client/Voices}): one line when he sees who came, at most four in the fight, far apart, one when his second phase begins, one as he dies,
 * and now and then one over a player he has killed. The lines are in tools/voices/lords.txt. Kept with the lord, not saved.
 */
public final class Cries {
    private static final Set<String> WHO = Set.of("gravedigger", "overseer", "chaplain", "taskmaster", "elder", "helmsman");
    /** How many lines each has for the fight itself. */
    public static final int FIGHT = 4;
    /** Ticks between two lines of a fight: this, and up to as much again. */
    private static final int APART = 400;
    /** How far off a lord is heard, blocks. */
    private static final double HEARD = 48.0;

    private final SoulsMob lord;
    private final String who;
    private final List<Integer> left = new ArrayList<>();
    private boolean met;
    private boolean metBefore;
    private int wait;

    private Cries(SoulsMob lord, String who) {
        this.lord = lord;
        this.who = who;
    }

    /** The voice of this mob, or null if it is no lord or has no words. */
    public static Cries of(SoulsMob mob) {
        String who = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
        return mob.isBoss() && WHO.contains(who) ? new Cries(mob, who) : null;
    }

    /** All who have words, for the tests. */
    public static Set<String> who() {
        return WHO;
    }

    /** Every tick of the lord's life. */
    public void tick() {
        if (this.lord.getTarget() == null) {
            return;
        }
        RandomSource random = this.lord.getRandom();
        if (!this.met) {
            this.met = true;
            this.left.clear();
            for (int n = 0; n < FIGHT; n++) {
                this.left.add(n);
            }
            Collections.shuffle(this.left, new java.util.Random(random.nextLong()));
            this.wait = APART + random.nextInt(APART);
            if (!this.metBefore || random.nextBoolean()) {        // (whoever comes back for the tenth time need not hear it every time)
                this.metBefore = true;
                this.cry("meet", 0);
            }
        } else if (--this.wait <= 0 && !this.left.isEmpty()) {
            this.wait = APART + random.nextInt(APART);
            this.cry("fight", this.left.remove(0));
        }
    }

    public void phase() {
        this.wait = Math.max(this.wait, APART);
        this.cry("phase", 0);
    }

    public void killed() {
        if (this.lord.isAlive() && this.lord.getRandom().nextInt(5) < 2) {
            this.wait = Math.max(this.wait, APART);
            this.cry("kill", 0);
        }
    }

    public void died() {
        this.cry("death", 0);
    }

    /** The fight is over and he is whole again. */
    public void forget() {
        this.met = false;
    }

    private void cry(String when, int n) {
        if (!(this.lord.level() instanceof ServerLevel level)) {
            return;
        }
        int heard = 0;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(this.lord) < HEARD * HEARD) {
                Net.Speak.cry(this.lord, player, this.who + "." + when, n);
                heard++;
            }
        }
        if (System.getenv("DUSHI_SELFTEST") != null) {
            System.out.println("DUSHI CRY " + this.who + "." + when + "." + n + " heard by " + heard);
        }
    }
}
