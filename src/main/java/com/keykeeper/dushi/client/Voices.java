package com.keykeeper.dushi.client;

import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.Folk;
import com.keykeeper.dushi.Net;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The voices of the folk ({@link Net.Speak}): the lines of a topic one after another, from where the speaker stands, under the game's own
 * "voice" slider. One speaks at a time: a new click, on the same one or another, cuts the old speech short; so does walking away. The voices are
 * Russian whatever language the texts are in. They are made by tools/voices and are in {@code sounds.json}, but are not registered: the
 * server never plays them.
 */
@EventBusSubscriber(modid = Dushi.MODID, value = Dist.CLIENT)
public final class Voices {
    /** Ticks of silence between two lines. */
    private static final int GAP = 8;
    /** How far off the speaker is still listened to, blocks. */
    private static final double HEARD = 20.0;
    /** The same for a lord, whose cries ({@link com.keykeeper.dushi.Cries}) are for everybody in the fight. */
    private static final double HEARD_LORD = 48.0;

    private static final boolean TOLD = System.getenv("DUSHI_CLIENTTEST") != null;

    private static final Deque<String> lines = new ArrayDeque<>();
    private static int speaker;
    private static Line playing;
    private static int wait;
    /** Whoever speaks now, kept: a lord is gone from the world before his last words are over. */
    private static Entity mouth;
    /** What a lord cries, over the hotbar for as long as it sounds. */
    private static net.minecraft.network.chat.Component written;

    private Voices() {}

    /** One line, spoken from where the speaker is, or was last seen. */
    private static final class Line extends AbstractTickableSoundInstance {
        private final Entity who;
        int age;

        Line(String line, Entity who) {
            super(SoundEvent.createVariableRangeEvent(Dushi.id("voice." + line)), SoundSource.VOICE, SoundInstance.createUnseededRandom());
            this.who = who;
            this.tick();
        }

        @Override
        public void tick() {
            this.x = this.who.getX();
            this.y = this.who.getEyeY();
            this.z = this.who.getZ();
        }

        void cut() {
            this.stop();
        }
    }

    static void speak(Net.Speak said) {
        hush();
        speaker = said.entity();
        mouth = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(speaker);
        // His roar as the second phase begins and his fall are heard first, his words after them.
        wait = lord(said.topic()) && said.topic().endsWith(".death") ? 30 : said.topic().endsWith(".phase") ? 14 : 0;
        for (int n = said.first(); n < said.first() + said.count(); n++) {
            lines.add(said.topic() + "." + n);
        }
    }

    private static boolean lord(String line) {
        return com.keykeeper.dushi.Cries.who().contains(line.substring(0, line.indexOf('.')));
    }

    private static void hush() {
        lines.clear();
        wait = 0;
        written = null;
        if (playing != null) {
            playing.cut();
            playing = null;
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (playing == null && lines.isEmpty() || minecraft.isPaused()) {
            return;
        }
        if (minecraft.level == null || minecraft.player == null) {
            hush();
            return;
        }
        if (playing != null) {
            if (minecraft.player.distanceToSqr(playing.getX(), playing.getY(), playing.getZ()) > (written != null ? HEARD_LORD * HEARD_LORD : HEARD * HEARD)) {
                hush();
            } else if (++playing.age > 10 && !minecraft.getSoundManager().isActive(playing)) {
                playing = null;
                written = null;
                wait = GAP;
            } else if (written != null && playing.age % 30 == 0) {
                minecraft.player.sendOverlayMessage(written);
            }
            return;
        }
        if (--wait > 0) {
            return;
        }
        Entity who = mouth != null ? mouth : minecraft.level.getEntity(speaker);
        if (who == null) {
            hush();
            return;
        }
        String line = lines.poll();
        if (TOLD) {
            System.out.println("DUSHI VOICE " + line + " at " + System.currentTimeMillis() % 1000000 + " ms");
        }
        if (lord(line)) {
            written = net.minecraft.network.chat.Component.translatable("dialogue.unfading_dawn." + line).withStyle(net.minecraft.ChatFormatting.GOLD, net.minecraft.ChatFormatting.ITALIC);
            minecraft.player.sendOverlayMessage(written);
        }
        playing = new Line(line, who);
        minecraft.getSoundManager().play(playing);
    }

    /** For the test: whether the game knows a sound for every line; the nearest of the folk then says his first. */
    static String check() {
        Minecraft minecraft = Minecraft.getInstance();
        int known = 0;
        StringBuilder missing = new StringBuilder();
        for (Folk who : Folk.values()) {
            for (Folk.Topic topic : who.topics) {
                known += count(who.key(topic), topic.lines(), missing);
            }
            known += count(who.id + ".idle", who.idle, missing);
        }
        for (Folk.Topic topic : Folk.KEEPER_TOPICS) {
            known += count(Folk.KEEPER + "." + topic.id(), topic.lines(), missing);
        }
        for (String lord : com.keykeeper.dushi.Cries.who()) {
            known += count(lord + ".fight", com.keykeeper.dushi.Cries.FIGHT, missing);
            for (String when : new String[] {"meet", "phase", "kill", "death"}) {
                known += count(lord + "." + when, 1, missing);
            }
        }
        Entity nearest = null;
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof com.keykeeper.dushi.entity.FolkEntity
                    && (nearest == null || entity.distanceToSqr(minecraft.player) < nearest.distanceToSqr(minecraft.player))) {
                nearest = entity;
            }
        }
        if (nearest != null) {
            speak(new Net.Speak(nearest.getId(), Folk.BELLMAN.id + ".first", 0, 3));
        }
        return known + " lines known" + (missing.isEmpty() ? "" : ", MISSING" + missing);
    }

    private static int count(String topic, int count, StringBuilder missing) {
        int known = 0;
        for (int n = 0; n < count; n++) {
            if (Minecraft.getInstance().getSoundManager().getSoundEvent(Dushi.id("voice." + topic + "." + n)) != null) {
                known++;
            } else {
                missing.append(' ').append(topic).append('.').append(n);
            }
        }
        return known;
    }

    /** For the test: the nearest of the lords cries the first line of {@code topic}. */
    static String cry(String topic) {
        Entity nearest = null;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (entity instanceof com.keykeeper.dushi.entity.SoulsMob mob && mob.isBoss() && mob.isAlive()
                    && (nearest == null || mob.distanceToSqr(Minecraft.getInstance().player) < nearest.distanceToSqr(Minecraft.getInstance().player))) {
                nearest = mob;
            }
        }
        if (nearest == null) {
            return "nobody to cry it";
        }
        speak(new Net.Speak(nearest.getId(), topic, 0, 1));
        return topic + " begins";
    }

    static String now() {
        return playing == null ? "nobody speaks, " + lines.size() + " lines left"
                : "speaking" + (Minecraft.getInstance().getSoundManager().isActive(playing) ? "" : " (not sounding)") + ", " + lines.size() + " lines left";
    }
}
