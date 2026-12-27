package com.keykeeper.dushi;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

/**
 * What of the world is a player's own when several play in it: the hour they see, the heaps of ash they have taken a shard
 * from, and what lies for them in every chest they have opened. Saved with the player, kept through death, server only.
 */
public final class PlayerOwn {
    public static final MapCodec<PlayerOwn> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT.optionalFieldOf("hour", -1).forGetter(own -> own.hour),
            Codec.STRING.optionalFieldOf("owed", "").forGetter(own -> own.owed),
            Codec.STRING.listOf().optionalFieldOf("shards", List.of()).forGetter(own -> List.copyOf(own.shards)),
            Codec.unboundedMap(Codec.STRING, ItemContainerContents.CODEC).optionalFieldOf("chests", Map.of()).forGetter(own -> Map.copyOf(own.chests)),
            Codec.BOOL.optionalFieldOf("charms_returned", false).forGetter(own -> own.charmsReturned))
            .apply(instance, (hour, owed, shards, chests, charmsReturned) -> {
                PlayerOwn own = new PlayerOwn();
                own.hour = hour;
                own.owed = owed;
                own.shards.addAll(shards);
                own.chests.putAll(chests);
                own.charmsReturned = charmsReturned;
                return own;
            }));

    /** The hour the player sees, in a world whose time stands still (see {@link SoulMechanics#hour}); -1 while it is the world's own. */
    public int hour = -1;
    /**
     * A death put off: {@link Coop#DOWN} while the player lies, the name of their game mode while they watch a fight they
     * fell in. Whoever leaves the game like that dies on coming back.
     */
    public String owed = "";
    /** The heaps of ash the player has taken the shard from, by {@link #key}. */
    public final Set<String> shards = new HashSet<>();
    /** What is left for the player in the chests they have opened, by {@link #key}. */
    public final Map<String, ItemContainerContents> chests = new HashMap<>();

    /** Whether the charms an older version of the mod lost have been given back ({@link OwnLoot#returnCharms}); done once. */
    public boolean charmsReturned;

    public static PlayerOwn of(Player player) {
        return player.getData(Dushi.PLAYER_OWN);
    }

    public static String key(Level level, BlockPos pos) {
        return prefix(level) + pos.asLong();
    }

    static String prefix(Level level) {
        return level.dimension().identifier() + "|";
    }
}
