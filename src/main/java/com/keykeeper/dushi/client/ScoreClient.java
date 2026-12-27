package com.keykeeper.dushi.client;

import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.Score;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.Musics;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;

/**
 * Plays what the server says this player ought to hear ({@link Score}), and sees to how one piece gives way to another: a lord's comes
 * in at once, a place's slowly. A place's piece is played through and then the place is quiet for a while before it comes again; if a
 * hearth or a crowd of the dead comes between, it goes on unheard and is there again afterwards. While the mod's music has the word the
 * game's own is kept silent.
 */
@EventBusSubscriber(modid = Dushi.MODID, value = Dist.CLIENT)
public final class ScoreClient {
    /** Pieces that are played through, with quiet after them. */
    private static final Set<String> PLACES = Set.of("borough", "stockade", "quarry", "mire", "firwood", "wharf", "stubble", "under_sky", "after");
    /** Pieces that are played once. */
    private static final Set<String> ONCE = Set.of("victory", "end_bell", "end_seat");
    /** What comes over a place's piece for a while without ending it. */
    private static final Set<String> OVER = Set.of("hearth", "danger", "fallen");
    /** Quiet between two playings of a place's piece, ticks: at least, and as much again at most. */
    private static final int QUIET = 45 * 20;
    private static final boolean TOLD = System.getenv("DUSHI_MAPTEST") != null || System.getenv("DUSHI_CLIENTTEST") != null;

    private static String wanted = Score.NONE;
    private static Piece playing;
    /** A place's piece going on unheard. */
    private static Piece held;
    private static final List<Piece> leaving = new ArrayList<>();
    /** Ticks until {@link #wanted} is begun (again), while nothing plays. */
    private static int wait;

    private static Music menu;

    private ScoreClient() {}

    /** One playing of one piece, whose loudness moves to where it is wanted. */
    private static final class Piece extends AbstractTickableSoundInstance {
        final String track;
        final float full;
        private float goal;
        private float step;
        private boolean ends;
        int age;

        Piece(String track, int fadeIn) {
            super(Dushi.sound("music." + track), SoundSource.MUSIC, SoundInstance.createUnseededRandom());
            this.track = track;
            this.full = track.startsWith("boss_") || track.equals("hideout") ? 0.85F : 1.0F;
            this.looping = !PLACES.contains(track) && !ONCE.contains(track);
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.volume = 0.01F;
            this.rise(fadeIn);
        }

        void rise(int ticks) {
            this.goal = this.full;
            this.step = this.full / Math.max(1, ticks);
            this.ends = false;
        }

        void sink(int ticks, boolean end) {
            this.goal = 0.0F;
            this.step = this.full / Math.max(1, ticks);
            this.ends = end;
        }

        @Override
        public void tick() {
            if (this.volume < this.goal) {
                this.volume = Math.min(this.goal, this.volume + this.step);
            } else if (this.volume > this.goal) {
                this.volume = Math.max(this.goal, this.volume - this.step);
            }
            if (this.ends && this.volume <= 0.0F) {
                this.stop();
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }

    /** From the server: what is to be heard from now on. */
    static void hear(String track) {
        if (track.equals(wanted)) {
            return;
        }
        wanted = track;
        if (TOLD) {
            System.out.println("DUSHI MUSIC " + (track.isEmpty() ? "the game's own" : track));
        }
        if (playing == null || !playing.track.startsWith("end_")) {        // (the music of an ending is heard out, whatever happens under it)
            turn();
        }
    }

    /** For the tests: what is wanted, what plays, and whether the game's sound engine is at it. */
    static String now() {
        return wanted + ", playing " + (playing == null ? "nothing" : playing.track
                + (Minecraft.getInstance().getSoundManager().isActive(playing) ? "" : " (not sounding)"));
    }

    /** The music of an ending, from its cutscene. */
    static void ending(String track) {
        drop(playing, 30);
        drop(held, 5);
        held = null;
        start(track, 10);
    }

    /** What is playing gives way to what is wanted. */
    private static void turn() {
        boolean lord = wanted.startsWith("boss_") || wanted.equals("hideout");
        if (playing != null) {
            if (PLACES.contains(playing.track) && OVER.contains(wanted)) {
                drop(held, 5);
                held = playing;
                held.sink(40, false);
            } else {
                boolean lordWas = playing.track.startsWith("boss_");
                drop(playing, wanted.equals(Score.SILENCE) ? 25 : lord ? (lordWas ? 30 : 12) : lordWas ? 40 : 60);
            }
            playing = null;
        }
        if (held != null && !OVER.contains(wanted)) {
            if (held.track.equals(wanted) && Minecraft.getInstance().getSoundManager().isActive(held)) {
                playing = held;
                playing.rise(80);
                held = null;
                return;
            }
            drop(held, 5);
            held = null;
        }
        // A lord is heard at once; what comes back after something else lets that die away first.
        wait = lord ? 0 : wanted.equals("victory") ? 25 : PLACES.contains(wanted) ? 50 : 15;
        if (wait == 0) {
            begin();
        }
    }

    private static void begin() {
        if (wanted.equals(Score.NONE) || wanted.equals(Score.SILENCE)) {
            return;
        }
        start(wanted, wanted.endsWith("_2") ? 14 : wanted.startsWith("boss_") || wanted.equals("hideout") ? 5 : ONCE.contains(wanted) ? 4 : wanted.equals("danger") ? 20 : 50);
    }

    private static void start(String track, int fadeIn) {
        if (!Dushi.hasSound("music." + track)) {
            return;
        }
        playing = new Piece(track, fadeIn);
        Minecraft.getInstance().getSoundManager().play(playing);
    }

    private static void drop(Piece piece, int ticks) {
        if (piece != null) {
            piece.sink(ticks, true);
            leaving.add(piece);
        }
    }

    private static void silence() {
        Minecraft minecraft = Minecraft.getInstance();
        for (Piece piece : leaving) {
            minecraft.getSoundManager().stop(piece);
        }
        leaving.clear();
        if (held != null) {
            minecraft.getSoundManager().stop(held);
        }
        if (playing != null) {
            minecraft.getSoundManager().stop(playing);
        }
        held = null;
        playing = null;
        wanted = Score.NONE;
        wait = 0;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.isPaused()) {
            return;
        }
        leaving.removeIf(Piece::isStopped);
        if (playing != null) {
            // (a piece is looked after only once it has had time to be read from the disk)
            if (++playing.age > 40 && !minecraft.getSoundManager().isActive(playing)) {
                Piece over = playing;
                playing = null;
                if (!over.track.equals(wanted)) {
                    turn();                                // an ending's: what has been wanted meanwhile
                } else if (over.age < 200) {
                    wait = 100;                            // it never sounded (the music turned off in the options): tried again now and then
                } else if (PLACES.contains(over.track)) {
                    wait = QUIET + minecraft.level.getRandom().nextInt(QUIET);
                } else {
                    wait = ONCE.contains(over.track) ? Integer.MAX_VALUE : 20;
                }
            }
        } else if (wait > 0 && wait != Integer.MAX_VALUE && --wait == 0) {
            begin();
        }
    }

    /** The game's own music is not begun, and stops, while the mod's has the word; the menu has the mod's theme. */
    @SubscribeEvent
    static void onSelectMusic(SelectMusicEvent event) {
        if (Minecraft.getInstance().level != null) {
            if (!wanted.equals(Score.NONE) || playing != null) {
                event.overrideMusic(null);
            }
        } else if (event.getOriginalMusic() == Musics.MENU) {
            if (menu == null) {
                menu = new Music(Holder.direct(Dushi.sound("music.title")), 60, 600, true);
            }
            event.setMusic(menu);
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        silence();
    }
}
