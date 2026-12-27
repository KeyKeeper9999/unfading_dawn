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
import com.keykeeper.dushi.block.LockedGateBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the map to travel by (client/TravelMapScreen) knows of the world: where its picture lies, where the named hearths are,
 * and which places are still shut. All of it is in {@code data/unfading_dawn/travel_map.txt}, written with the pictures by
 * tools/gen_travel_map.py when the world is.
 *
 * <p>Nothing of it is saved. A world is known for the map by a hearth: one the player has rested at that bears a name and
 * stands where the table says. A place is open when the gate before it is gone from the world, or when the player has
 * rested there; so a world begun long before this was written shows rightly from the first look.
 */
public final class TravelMap {
    public static final int GROUND = 0;
    public static final int UNDER = 1;

    /**
     * A place that opens as a whole: its id (the text is place.unfading_dawn.ID), the picture it is on, a block of the gate or the seal
     * that shuts it (null: always open), the box of its mist on the picture (left, top, right, bottom) and where its name is written.
     */
    public record Zone(String id, int layer, BlockPos gate, int left, int top, int right, int bottom, int nameX, int nameY) {}

    /** A named hearth, the picture it is on and the place it is in (its number in {@link #ZONES}). */
    public record Site(int layer, BlockPos pos, int zone) {}

    public static final List<Zone> ZONES = new ArrayList<>();
    public static final Map<String, Site> SITES = new HashMap<>();
    /** What of the lower picture is worth looking at in each place that is on it: left, top, right, bottom. */
    public static final Map<String, int[]> DEEP = new HashMap<>();
    /** The size of the pictures: a pixel is a block. */
    public static int width = 1;
    public static int height = 1;
    /** The world's x and z at the picture's first pixel; x runs right, z down. */
    public static int originX;
    public static int originZ;

    /** The gates seen gone, a bit for each, and the server they were seen by: they never come back. */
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
                case "zone" -> ZONES.add(new Zone(p[1], Integer.parseInt(p[2]), p[3].equals("-") ? null : pos(p, 3),
                        Integer.parseInt(p[6]), Integer.parseInt(p[7]), Integer.parseInt(p[8]), Integer.parseInt(p[9]),
                        Integer.parseInt(p[10]), Integer.parseInt(p[11])));
                case "under" -> DEEP.put(p[1], new int[] {Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5])});
                case "site" -> SITES.put(p[1], new Site(Integer.parseInt(p[2]), pos(p, 3), zone(p[6])));
                default -> { }
            }
        }
    }

    private static BlockPos pos(String[] p, int at) {
        return new BlockPos(Integer.parseInt(p[at]), Integer.parseInt(p[at + 1]), Integer.parseInt(p[at + 2]));
    }

    /** The number of the place of that id, or -1. */
    public static int zone(String id) {
        for (int i = 0; i < ZONES.size(); i++) {
            if (ZONES.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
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

    /** Which places are open to a player who has rested at these hearths, a bit for each; 0 if the world is not the map's. */
    public static int open(MinecraftServer server, List<PlayerSoul.Rest> rests) {
        int open = 0;
        for (PlayerSoul.Rest rest : rests) {
            Site site = site(rest);
            if (site != null && site.zone() >= 0) {
                open |= 1 << site.zone();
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
        for (int i = 0; i < ZONES.size(); i++) {
            BlockPos gate = ZONES.get(i).gate();
            if (gate == null) {
                gone |= 1 << i;
            } else if ((gone & 1 << i) == 0) {
                BlockState state = level.getBlockState(gate);
                boolean shut = state.getBlock() instanceof LockedGateBlock || state.getBlock() instanceof FogGateBlock && state.getValue(FogGateBlock.SEALED);
                if (!shut) {
                    gone |= 1 << i;
                }
            }
        }
        return open | gone;
    }
}
