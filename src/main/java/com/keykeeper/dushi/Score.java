package com.keykeeper.dushi;

import com.keykeeper.dushi.entity.SoulsMob;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Which music each player ought to hear. The server decides it for every player apart - by where they stand, who hunts them, which lord
 * they fight - and tells their client only when it changes ({@link Net.Music}); how one piece gives way to another is the client's
 * business ({@code client/ScoreClient}). The pieces are written in tools/gen_music.py: a track here is the event {@code music.TRACK}.
 *
 * <p>In this order: the night after the bell; nothing for the dead; a lord's fight (its first piece or, from its second phase on, its
 * second); one who lies struck down; a lord just fallen; three or more of the dead at once; a hearth; the place. The places are known by
 * where they are on the map, not by the thresholds crossed, so that a player who was in the middle of one when the music was added,
 * who travelled, or who watches a partner hears the right thing. In a world that is not the map there are only the fights and the
 * hearths, and between them the game's own music.
 */
public final class Score {
    /** The game's own music, nothing of the mod's. */
    public static final String NONE = "";
    /** No music at all, not the game's either. */
    public static final String SILENCE = "silence";

    /** Lords of the hideouts: one piece for all of them. */
    private static final Set<String> LESSER = Set.of("first_hewn", "old_lanky");
    /** A lord is heard from here once it fights, and to here until it stops. */
    private static final double NEAR = 40.0;
    private static final double FAR = 64.0;
    /** Ticks of the piece for a fallen lord. */
    private static final int VICTORY = 27 * 20;
    private static final int CROWD = 3;

    /** What is known of one player's hearing. */
    private static final class Ear {
        String sent = NONE;
        String lord;
        UUID lordId;
        int lordUntil;
        int victoryUntil;
        final Map<UUID, Integer> hunters = new HashMap<>();
        int dangerUntil;
        int hearth;
        String place = NONE;
        String next = NONE;
        int nextFor;
    }

    private static final Map<UUID, Ear> EARS = new HashMap<>();

    private Score() {}

    private static Ear ear(ServerPlayer player) {
        return EARS.computeIfAbsent(player.getUUID(), id -> new Ear());
    }

    private static int now(ServerLevel level) {
        return level.getServer().getTickCount();
    }

    /** The client knows of nothing (it has just come in): everything is told anew. */
    static void forget(ServerPlayer player) {
        EARS.remove(player.getUUID());
    }

    /** Every half second of a lord's fight: whoever is near it hears its music. */
    public static void fight(ServerLevel level, SoulsMob lord) {
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(lord.getType()).getPath();
        String track = LESSER.contains(id) ? "hideout" : "boss_" + id + (lord.phase() >= 2 ? "_2" : "");
        if (!Dushi.hasSound("music." + track)) {
            track = "hideout";
        }
        int now = now(level);
        for (ServerPlayer player : level.players()) {
            Ear ear = ear(player);
            boolean hears = now < ear.lordUntil;
            if (hears && !lord.getUUID().equals(ear.lordId)) {
                continue;                                  // (two lords at once: the first one's goes on)
            }
            double range = hears ? FAR : NEAR;
            if (lord.getTarget() == player || player.distanceToSqr(lord) < range * range) {
                ear.lord = track;
                ear.lordId = lord.getUUID();
                ear.lordUntil = now + 40;
            }
        }
    }

    /** A lord has fallen: for those who heard its fight. */
    static void slain(ServerLevel level, SoulsMob lord) {
        int now = now(level);
        for (ServerPlayer player : level.players()) {
            Ear ear = ear(player);
            if (now < ear.lordUntil && lord.getUUID().equals(ear.lordId)) {
                ear.lordUntil = 0;
                ear.victoryUntil = now + VICTORY;
            }
        }
    }

    /** One of the dead, not a lord, is after the player. */
    public static void hunted(ServerPlayer player, SoulsMob mob) {
        ear(player).hunters.put(mob.getUUID(), now(player.level()));
    }

    /** Twice a second for every player, the dead and the watching too. */
    static void tick(ServerPlayer player, PlayerSoul soul) {
        Ear ear = ear(player);
        String track = choose(player, soul, ear);
        if (!track.equals(ear.sent)) {
            ear.sent = track;
            PacketDistributor.sendToPlayer(player, new Net.Music(track));
        }
    }

    /** What the player was last told to hear. */
    static String heard(ServerPlayer player) {
        return ear(player).sent;
    }

    private static String choose(ServerPlayer player, PlayerSoul soul, Ear ear) {
        ServerLevel level = player.level();
        int now = now(level);
        ear.hunters.values().removeIf(tick -> now - tick > 30);
        if (Clock.ended(level)) {
            return "after";
        }
        // Whoever watches a partner's fight hears it with the partner's ears.
        ServerPlayer body = player.getCamera() instanceof ServerPlayer partner ? partner : player;
        if (body != player) {
            Ear theirs = ear(body);
            ear.lord = theirs.lord;
            ear.lordId = theirs.lordId;
            ear.lordUntil = theirs.lordUntil;
        }
        if (!player.isAlive()) {
            ear.lordUntil = 0;
            ear.dangerUntil = 0;
            return SILENCE;
        }
        if (now < ear.lordUntil) {
            ear.victoryUntil = 0;
            return ear.lord;
        }
        if (soul.down > 0) {
            return "fallen";
        }
        if (now < ear.victoryUntil) {
            return "victory";
        }
        if (ear.hunters.size() >= CROWD || (now < ear.dangerUntil && !ear.hunters.isEmpty())) {
            ear.dangerUntil = now + 100;
        }
        if (now < ear.dangerUntil) {
            return "danger";
        }
        // Someone who only runs past a hearth does not change the music, nor somebody who takes two steps away from it.
        ear.hearth = Math.max(0, Math.min(10, ear.hearth + (soul.atHearth ? 1 : -1)));
        if (ear.hearth >= 6 || (ear.hearth > 0 && ear.sent.equals("hearth"))) {
            return "hearth";
        }
        String place = place(level, body.blockPosition());
        if (!place.equals(ear.next)) {
            ear.next = place;
            ear.nextFor = 0;
        }
        if (++ear.nextFor >= 4 || ear.place.isEmpty()) {
            ear.place = place;
        }
        return ear.place;
    }

    /** Whether this is the world of the map: its time stands still and its newcomers wake at the middle of the world. */
    private static boolean onTheMap(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || level.getGameRules().get(GameRules.ADVANCE_TIME)) {
            return false;
        }
        BlockPos spawn = level.getRespawnData().pos();
        return Math.abs(spawn.getX()) <= 8 && Math.abs(spawn.getZ()) <= 8;
    }

    /**
     * The place of the map a point is in. Four of the places have a biome of their own; the others are told by where they lie (the map
     * is in docs/map.md; the numbers are the world's).
     */
    static String place(ServerLevel level, BlockPos at) {
        if (!onTheMap(level)) {
            return NONE;
        }
        int x = at.getX();
        int y = at.getY();
        int z = at.getZ();
        if (y < -12) {
            boolean hall = x >= 220 && x <= 246 && z >= 111 && z <= 136;
            return hall ? "clock" : "under_sky";
        }
        if (y < 7 && x > -100 && x < 80 && z > 58) {
            return "quarry";                               // (its drifts run under the edge of the Stubble)
        }
        String biome = level.getBiome(at).unwrapKey().map(key -> key.identifier().getPath()).orElse("");
        switch (biome) {
            case "mire", "stubble":
                return biome;
            case "shore":
                return "wharf";
            case "under_sky":
                return "under_sky";
            default:
                break;
        }
        if (x >= 80) {
            return "wharf";
        }
        if (z < -48 && x < -92) {
            return "firwood";
        }
        if (z < -61) {
            return "mire";
        }
        if (x < -178) {
            return "stockade";
        }
        if (z > 58) {
            return x > -100 ? "quarry" : "stubble";
        }
        BlockPos tower = Clock.towerSite();
        if (tower != null && level.getData(Dushi.CLOCK).raised && Math.abs(x - tower.getX()) <= 24 && Math.abs(z - tower.getZ()) <= 24) {
            return "clock";
        }
        return "borough";
    }

    /** Every track there is, as the client may be told of it (for the tests). */
    static List<String> places() {
        return List.of("borough", "stockade", "quarry", "mire", "firwood", "wharf", "stubble", "under_sky");
    }
}
