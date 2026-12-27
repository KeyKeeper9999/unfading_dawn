package com.keykeeper.dushi;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Everything the mod remembers about one player: the souls carried, the six trained stats and the stamina.
 * Saved with the player, kept through death and sent to the player's own client.
 */
public final class PlayerSoul {
    public static final int VITALITY = 0;
    public static final int ENDURANCE = 1;
    public static final int STRENGTH = 2;
    public static final int DEXTERITY = 3;
    public static final int INTELLECT = 4;
    public static final int FAITH = 5;
    public static final int STAT_COUNT = 6;
    public static final String[] STAT_KEYS = {"vitality", "endurance", "strength", "dexterity", "intellect", "faith"};
    /** No stat can be trained beyond this. */
    public static final int STAT_CAP = 40;

    public static final float BASE_STAMINA = 100.0F;
    public static final float STAMINA_PER_ENDURANCE = 5.0F;
    /** Stamina that comes back every tick once the pause after the last effort is over. */
    public static final float STAMINA_REGEN = 2.2F;
    /** Ticks without recovery after stamina has been spent. */
    public static final int REGEN_PAUSE = 22;
    /** Hearts (two health points) per point of vitality. */
    private static final double HEALTH_PER_VITALITY = 3.0;
    /** Extra damage per point of strength or dexterity, for a weapon that scales fully with it. */
    public static final float WEAPON_BONUS = 0.05F;
    private static final Identifier VITALITY_MODIFIER = Identifier.fromNamespaceAndPath(Dushi.MODID, "vitality");
    private static final Identifier CHARM_MODIFIER = Identifier.fromNamespaceAndPath(Dushi.MODID, "charm");

    public static final MapCodec<PlayerSoul> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT.fieldOf("souls").forGetter(soul -> soul.souls),
            Codec.INT.fieldOf("vitality").forGetter(soul -> soul.stats[VITALITY]),
            Codec.INT.fieldOf("endurance").forGetter(soul -> soul.stats[ENDURANCE]),
            Codec.INT.fieldOf("strength").forGetter(soul -> soul.stats[STRENGTH]),
            Codec.INT.fieldOf("dexterity").forGetter(soul -> soul.stats[DEXTERITY]),
            Codec.INT.fieldOf("intellect").forGetter(soul -> soul.stats[INTELLECT]),
            Codec.INT.fieldOf("faith").forGetter(soul -> soul.stats[FAITH]),
            Codec.INT.fieldOf("stain").forGetter(soul -> soul.stainGeneration),
            Codec.INT.optionalFieldOf("lost", 0).forGetter(soul -> soul.lostSouls),
            Codec.BOOL.optionalFieldOf("flask", false).forGetter(soul -> soul.flaskGiven),
            Codec.BOOL.optionalFieldOf("keykeeper", false).forGetter(soul -> soul.metKeykeeper),
            Codec.INT.optionalFieldOf("hour", -1).forGetter(soul -> soul.hearthHour),
            Codec.STRING.listOf().optionalFieldOf("places_seen", List.of()).forGetter(soul -> List.copyOf(soul.placesSeen)),
            Rest.CODEC.listOf().optionalFieldOf("hearths", List.of()).forGetter(soul -> soul.rests),
            Codec.STRING.optionalFieldOf("charm", "").forGetter(soul -> soul.charm),
            Codec.STRING.listOf().optionalFieldOf("heard", List.of()).forGetter(soul -> List.copyOf(soul.heard)))
            .apply(instance, (souls, vit, end, str, dex, intel, faith, stain, lost, flask, keykeeper, hour, places, rests, charm, heard) -> {
                PlayerSoul soul = new PlayerSoul();
                soul.souls = souls;
                soul.stats[VITALITY] = vit;
                soul.stats[ENDURANCE] = end;
                soul.stats[STRENGTH] = str;
                soul.stats[DEXTERITY] = dex;
                soul.stats[INTELLECT] = intel;
                soul.stats[FAITH] = faith;
                soul.stainGeneration = stain;
                soul.lostSouls = lost;
                soul.flaskGiven = flask;
                soul.metKeykeeper = keykeeper;
                soul.hearthHour = hour;
                soul.placesSeen.addAll(places);
                soul.rests.addAll(rests);
                soul.charm = charm;
                soul.heard.addAll(heard);
                soul.stamina = soul.maxStamina();
                return soul;
            }));

    public static final StreamCodec<ByteBuf, PlayerSoul> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PlayerSoul decode(ByteBuf buffer) {
            PlayerSoul soul = new PlayerSoul();
            soul.souls = ByteBufCodecs.VAR_INT.decode(buffer);
            for (int i = 0; i < STAT_COUNT; i++) {
                soul.stats[i] = ByteBufCodecs.VAR_INT.decode(buffer);
            }
            soul.stamina = ByteBufCodecs.FLOAT.decode(buffer);
            soul.regenPause = ByteBufCodecs.VAR_INT.decode(buffer);
            soul.lostSouls = ByteBufCodecs.VAR_INT.decode(buffer);
            // The roll travels too: the copy that arrives replaces the client's own, and must not cut its roll short.
            soul.rollTicks = ByteBufCodecs.VAR_INT.decode(buffer);
            soul.rollCooldown = ByteBufCodecs.VAR_INT.decode(buffer);
            soul.charm = ByteBufCodecs.STRING_UTF8.decode(buffer);
            soul.down = ByteBufCodecs.VAR_INT.decode(buffer);
            soul.lift = ByteBufCodecs.VAR_INT.decode(buffer);
            soul.helping = ByteBufCodecs.VAR_INT.decode(buffer);
            soul.fallen = ByteBufCodecs.BOOL.decode(buffer);
            return soul;
        }

        @Override
        public void encode(ByteBuf buffer, PlayerSoul soul) {
            ByteBufCodecs.VAR_INT.encode(buffer, soul.souls);
            for (int i = 0; i < STAT_COUNT; i++) {
                ByteBufCodecs.VAR_INT.encode(buffer, soul.stats[i]);
            }
            ByteBufCodecs.FLOAT.encode(buffer, soul.stamina);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.regenPause);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.lostSouls);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.rollTicks);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.rollCooldown);
            ByteBufCodecs.STRING_UTF8.encode(buffer, soul.charm);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.down);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.lift);
            ByteBufCodecs.VAR_INT.encode(buffer, soul.helping);
            ByteBufCodecs.BOOL.encode(buffer, soul.fallen);
        }
    };

    public int souls;
    public final int[] stats = new int[STAT_COUNT];
    public float stamina = BASE_STAMINA;
    /** Ticks left before stamina starts to come back. */
    public int regenPause;
    /** Counts the player's soul stains: only the stain with this number is still theirs. */
    public int stainGeneration;
    /** Souls lying in the player's current stain (0 if there is none); only for the hint on the screen. */
    public int lostSouls;

    /** The charm worn (the id of a {@link Charm}), or nothing. One is worn at a time. */
    public String charm = "";

    /** Whether a hearth has already given this player their flask. */
    public boolean flaskGiven;
    /** Whether the keykeeper has already given this player his gift. */
    public boolean metKeykeeper;

    /** Whether the player stands by a hearth: the dead do not take notice of them there. Not saved, server only. */
    public boolean atHearth;

    /** The places whose names the player has been shown (see PlaceNameBlock): a name is shown once, on finding the place. */
    public final Set<String> placesSeen = new LinkedHashSet<>();
    /** What the folk have already told this player, as {@code <who>.<topic>} (see {@link Folk}). Saved with the player. */
    public final Set<String> heard = new LinkedHashSet<>();

    /** Marks the place as found; true if it was not known before. */
    public boolean discover(String place) {
        return this.placesSeen.add(place);
    }

    /**
     * A hearth the player has rested at, and can come back to from any other: the world it is in, where it stands, where
     * the player sat by it and which way they faced, what it is called (see HearthBlock.Site) and the hour that was there.
     */
    public record Rest(String dimension, long hearth, long seat, float yaw, String site, int hour) {
        public static final Codec<Rest> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("dimension").forGetter(Rest::dimension),
                Codec.LONG.fieldOf("hearth").forGetter(Rest::hearth),
                Codec.LONG.fieldOf("seat").forGetter(Rest::seat),
                Codec.FLOAT.fieldOf("yaw").forGetter(Rest::yaw),
                Codec.STRING.fieldOf("site").forGetter(Rest::site),
                Codec.INT.fieldOf("hour").forGetter(Rest::hour)).apply(instance, Rest::new));
    }

    /** The hearths rested at, in the order they were found. Server only: the client is told of them when the hearth's screen opens. */
    public final List<Rest> rests = new ArrayList<>();

    /** Remembers a rest at a hearth (or brings what is known of that hearth up to date); returns its place in the list. */
    public int remember(Rest rest) {
        for (int i = 0; i < this.rests.size(); i++) {
            Rest known = this.rests.get(i);
            if (known.hearth() == rest.hearth() && known.dimension().equals(rest.dimension())) {
                this.rests.set(i, rest);
                return i;
            }
        }
        this.rests.add(rest);
        return this.rests.size() - 1;
    }
    /** The hour of the place where the player last rested, in a world whose time stands still (see {@link SoulMechanics#hour}); -1 if none. */
    public int hearthHour = -1;

    /** Where the player last stood on something, for a stain left by a fall into nothing. Not saved, server only. */
    public double groundX;
    public double groundY;
    public double groundZ;
    public boolean hasGround;
    /** For how many ticks the sea of the Morning Wharf has had hold of the player (the server's count; not saved). */
    public int undertow;

    /** Ticks of the roll still to go; the first part of it cannot be hurt. Not saved. */
    public int rollTicks;
    /** Ticks until the next roll is allowed. Not saved. */
    public int rollCooldown;
    /** Whether the swing in progress was started without stamina. Not saved. */
    public boolean exhaustedSwing;

    /** Playing together (see {@link Coop}): ticks left to one who lies struck down, 0 for everyone else. Not saved. */
    public int down;
    /** For how many ticks a partner has been raising the player; and for how many the player has been raising somebody. Not saved. */
    public int lift;
    public int helping;
    /** Whether the player fell in a fight with a lord and watches a partner go on with it. Not saved. */
    public boolean fallen;
    public final Coop.State coop = new Coop.State();

    public static PlayerSoul of(Player player) {
        return player.getData(Dushi.PLAYER_SOUL);
    }

    public int level() {
        int level = 1;
        for (int stat : this.stats) {
            level += stat;
        }
        return level;
    }

    /**
     * Souls needed to train one more point at the current level: it grows with the square of the level, not by a share of
     * itself. (It used to grow by a tenth every level: the same up to the thirties, and out of all reach of what the dead
     * leave from the fifties on.) What the map's places pay is tuned to this: see tools/balance.py.
     */
    public int levelCost() {
        return levelCost(this.level());
    }

    public static int levelCost(int level) {
        int past = level - 1;
        return 100 + 20 * past + 2 * past * past;
    }

    public float maxStamina() {
        return BASE_STAMINA + STAMINA_PER_ENDURANCE * this.stats[ENDURANCE];
    }

    /** Takes stamina away and pauses its recovery. Returns false (but still empties the bar) if there was not enough. */
    public boolean spend(float amount) {
        boolean enough = this.stamina >= amount;
        this.stamina = Math.max(0.0F, this.stamina - amount);
        this.regenPause = REGEN_PAUSE;
        return enough;
    }

    /**
     * One tick of recovery; runs the same way on the server and on the player's client.
     *
     * @param regen multiplier of the recovery, from what the player wears (see {@link Gear#staminaRegen})
     */
    public void tickStamina(boolean sprinting, boolean blocking, float regen) {
        if (this.rollTicks > 0) {
            this.rollTicks--;
        }
        if (this.rollCooldown > 0) {
            this.rollCooldown--;
        }
        if (sprinting) {
            this.stamina = Math.max(0.0F, this.stamina - 0.18F);
            this.regenPause = Math.max(this.regenPause, 8);
            return;
        }
        if (this.regenPause > 0) {
            this.regenPause--;
            return;
        }
        float max = this.maxStamina();
        if (this.stamina < max) {
            this.stamina = Math.min(max, this.stamina + (blocking ? STAMINA_REGEN * 0.25F : STAMINA_REGEN) * regen);
        }
    }

    /** Extra damage for a weapon that scales with strength and dexterity (each 0..1). */
    public float weaponBonus(float strengthScaling, float dexterityScaling) {
        return 1.0F + WEAPON_BONUS * (strengthScaling * this.stats[STRENGTH] + dexterityScaling * this.stats[DEXTERITY]);
    }

    public float spellBonus(SpellSchool school) {
        float stat = switch (school) {
            case SORCERY -> this.stats[INTELLECT];
            case MIRACLE -> this.stats[FAITH];
            case PYROMANCY -> (this.stats[INTELLECT] + this.stats[FAITH]) * 0.5F;
        };
        return 1.0F + 0.05F * stat;
    }

    /** Makes the player's maximum health match their vitality, and the charm they wear if it is one of hearts. */
    public void applyAttributes(Player player) {
        AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.removeModifier(VITALITY_MODIFIER);
            health.removeModifier(CHARM_MODIFIER);
            if (this.stats[VITALITY] > 0) {
                health.addPermanentModifier(new AttributeModifier(VITALITY_MODIFIER, HEALTH_PER_VITALITY * this.stats[VITALITY],
                        AttributeModifier.Operation.ADD_VALUE));
            }
            if (Charm.SHATUN_CLAW.id.equals(this.charm)) {
                health.addPermanentModifier(new AttributeModifier(CHARM_MODIFIER, 2.0 * Charm.SHATUN_CLAW.amount, AttributeModifier.Operation.ADD_VALUE));
            }
            if (player.getHealth() > player.getMaxHealth()) {
                player.setHealth(player.getMaxHealth());
            }
        }
    }
}
