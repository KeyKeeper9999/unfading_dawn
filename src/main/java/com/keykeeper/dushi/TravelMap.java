package com.keykeeper.dushi;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.keykeeper.dushi.block.FogGateBlock;
import com.keykeeper.dushi.block.HearthBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * What the map to travel by (client/TravelMapScreen) knows of the world: where its picture lies, where the named hearths are,
 * and which pieces of the country a player has come to. All of it is in {@code data/unfading_dawn/travel_map.txt}, written with the pictures by
 * tools/gen_travel_map.py when the world is.
 *
 * <p>Nothing of it is saved. A world is known for the map by a hearth: one the player has rested at that bears a name and
 * stands where the table says. A piece is the way up to a hearth, and opens to whoever has rested at it (so the mist is each
 * player's own); a stretch behind the last hearth of a place opens when the lord before it is down, to whoever rested at the hearth
 * before him. All of it is read off what was saved already, so a world begun long before this was written shows rightly at once.
 */
public final class TravelMap {
    public static final int GROUND = 0;
    public static final int UNDER = 1;

    /**
     * A piece of the country: its id (a hearth's, or its own), the place it belongs to (the text is place.unfading_dawn.PLACE), and, if no
     * hearth opens it, a block of the lord's seal that must be gone and the number of the piece that must be open before it.
     */
    public record Piece(String id, String place, BlockPos seal, int after) {}

    /** The mist over a piece on one of the pictures: its box (left, top, right, bottom), and the box of what there is to see in it. */
    public record Mist(int layer, int piece, int left, int top, int right, int bottom, int[] seen) {}

    /** Where the name of a place may be written: the first of its spots whose piece is open. */
    public record Name(String place, int layer, int piece, int x, int y) {}

    /** A named hearth, the picture it is on and the piece it opens (its number in {@link #PIECES}). */
    public record Site(int layer, BlockPos pos, int piece) {}

    public static final List<Piece> PIECES = new ArrayList<>();
    public static final List<Mist> MISTS = new ArrayList<>();
    public static final List<Name> NAMES = new ArrayList<>();
    public static final Map<String, Site> SITES = new HashMap<>();
    /** The hearths the mod sets down itself, and a block of the seal that must be gone first (see {@link #raise}). */
    private static final Map<String, BlockPos> LATE = new HashMap<>();
    /** The size of the pictures: a pixel is a block. */
    public static int width = 1;
    public static int height = 1;
    /** The world's x and z at the picture's first pixel; x runs right, z down. */
    public static int originX;
    public static int originZ;

    /** The seals seen gone, a bit for each piece behind one, and the server they were seen by: they never come back. */
    private static MinecraftServer seenBy;
    private static int gone;

    static {
        try (InputStream stream = Dushi.class.getResourceAsStream("/data/" + Dushi.MODID + "/travel_map.txt")) {
            if (stream != null) {
                read(new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)));
            }
        } catch (IOException | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("The map to travel by could not be read", e);
            SITES.clear();                                 // no world is known for the map then: the list is shown
        }
    }

    /** How near a player must be for a late hearth to be set down. */
    private static final double RAISE_NEAR = 48.0;

    private TravelMap() {}

    private static void read(BufferedReader reader) throws IOException {
        String line;
        while ((line = reader.readLine()) != null) {
            String[] p = line.trim().split(" ");
            switch (p[0]) {
                case "size" -> {
                    width = Integer.parseInt(p[1]);
                    height = Integer.parseInt(p[2]);
                }
                case "origin" -> {
                    originX = Integer.parseInt(p[1]);
                    originZ = Integer.parseInt(p[2]);
                }
                case "piece" -> PIECES.add(new Piece(p[1], p[2], p[3].equals("-") ? null : pos(p, 3), Integer.parseInt(p[6])));
                case "site" -> SITES.put(p[1], new Site(Integer.parseInt(p[2]), pos(p, 3), Integer.parseInt(p[6])));
                case "late" -> LATE.put(p[1], pos(p, 2));
                case "fog" -> MISTS.add(new Mist(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                        Integer.parseInt(p[5]), Integer.parseInt(p[6]),
                        new int[] {Integer.parseInt(p[7]), Integer.parseInt(p[8]), Integer.parseInt(p[9]), Integer.parseInt(p[10])}));
                case "name" -> NAMES.add(new Name(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5])));
                default -> { }
            }
        }
    }

    private static BlockPos pos(String[] p, int at) {
        return new BlockPos(Integer.parseInt(p[at]), Integer.parseInt(p[at + 1]), Integer.parseInt(p[at + 2]));
    }

    private static boolean overworld(PlayerSoul.Rest rest) {
        return rest.dimension().equals(Level.OVERWORLD.identifier().toString());
    }

    /** The hearth of the map this is, or null: it bears a name and stands where that hearth stands. */
    private static Site site(PlayerSoul.Rest rest) {
        Site site = SITES.get(rest.site());
        return site != null && overworld(rest) && site.pos().asLong() == rest.hearth() ? site : null;
    }

    /** On which picture of the map a hearth is; -1 if on none (another world, or beyond the map's edge). One somebody set down is told by its height. */
    public static int layer(PlayerSoul.Rest rest) {
        Site site = site(rest);
        if (site != null) {
            return site.layer();
        }
        BlockPos pos = BlockPos.of(rest.hearth());
        int x = pos.getX() - originX;
        int z = pos.getZ() - originZ;
        if (!overworld(rest) || !rest.site().equals(HearthBlock.Site.NONE.id) || x < 0 || z < 0 || x >= width || z >= height) {
            return -1;
        }
        return pos.getY() < MapBuilder.ORIGIN.getY() - 4 ? UNDER : GROUND;
    }

    /**
     * A hearth walked past leaves no hole in the mist: whoever is further along a place has come through what was before it.
     * And with the last piece of all the whole country lies open.
     */
    private static int filled(int open) {
        int last = PIECES.size() - 1;
        if ((open & 1 << last) != 0) {
            return (1 << last + 1) - 1;
        }
        for (int i = last; i > 0; i--) {
            if ((open & 1 << i) != 0 && PIECES.get(i - 1).place().equals(PIECES.get(i).place())) {
                open |= 1 << i - 1;
            }
        }
        return open;
    }

    /**
     * Sets down the hearths that were thought of after the map was handed out: near a player, once the lord's seal is gone.
     * The world is known for the map by another hearth of the same place, so nothing is ever set down in any other world.
     * Asked now and then by {@link SoulMechanics} for every player.
     */
    static void raise(ServerPlayer player) {
        ServerLevel level = player.level();
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        for (Map.Entry<String, BlockPos> late : LATE.entrySet()) {
            Site site = SITES.get(late.getKey());
            BlockPos seal = late.getValue();
            if (site == null || site.pos().distSqr(player.blockPosition()) > RAISE_NEAR * RAISE_NEAR || !level.isLoaded(site.pos()) || !level.isLoaded(seal)
                    || !level.getBlockState(site.pos()).isAir() || sealed(level, seal) || !level.getBlockState(site.pos().below()).isSolidRender()
                    || !level.getEntities(null, new AABB(site.pos())).isEmpty()) {
                continue;
            }
            Site before = SITES.get(PIECES.get(site.piece() - 1).id());
            BlockState known = level.getBlockState(before.pos());
            if (!known.is(Dushi.HEARTH.get()) || !known.getValue(HearthBlock.SITE).id.equals(PIECES.get(site.piece() - 1).id())) {
                continue;
            }
            for (HearthBlock.Site name : HearthBlock.Site.values()) {
                if (name.id.equals(late.getKey())) {
                    level.setBlockAndUpdate(site.pos(), Dushi.HEARTH.get().defaultBlockState().setValue(HearthBlock.SITE, name));
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, site.pos().getX() + 0.5, site.pos().getY() + 0.5, site.pos().getZ() + 0.5, 30, 0.4, 0.4, 0.4, 0.02);
                    level.playSound(null, site.pos(), Dushi.sound("block.hearth.rest"), SoundSource.BLOCKS, 1.0F, 0.7F);
                }
            }
        }
    }

    private static boolean sealed(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof FogGateBlock && state.getValue(FogGateBlock.SEALED);
    }

    /** Which pieces are open to a player who has rested at these hearths, a bit for each; 0 if the world is not the map's. */
    public static int open(MinecraftServer server, List<PlayerSoul.Rest> rests) {
        int open = 0;
        for (PlayerSoul.Rest rest : rests) {
            Site site = site(rest);
            if (site != null) {
                open |= 1 << site.piece();
            }
        }
        if (open == 0) {
            return 0;
        }
        if (seenBy != server) {
            seenBy = server;
            gone = 0;
        }
        ServerLevel level = server.overworld();
        for (int i = 0; i < PIECES.size(); i++) {
            Piece piece = PIECES.get(i);
            // (asked only of whoever has come up to the lord: the block may lie far away, and its chunk has to be read)
            if (piece.seal() == null || (open & 1 << piece.after()) == 0) {
                continue;
            }
            if ((gone & 1 << i) == 0) {
                if (!sealed(level, piece.seal())) {
                    gone |= 1 << i;
                }
            }
            open |= gone & 1 << i;
        }
        return filled(open);
    }
}
