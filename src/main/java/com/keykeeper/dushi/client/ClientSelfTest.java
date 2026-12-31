package com.keykeeper.dushi.client;

import java.util.ArrayList;
import java.util.List;

import com.keykeeper.dushi.ArmorSet;
import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.Gear;
import com.keykeeper.dushi.Net;
import com.keykeeper.dushi.PlayerSoul;
import com.keykeeper.dushi.Shop;
import com.keykeeper.dushi.block.MobMarkBlockEntity;
import com.keykeeper.dushi.entity.CarrionHoundEntity;
import com.keykeeper.dushi.entity.ChaplainEntity;
import com.keykeeper.dushi.entity.GravediggerEntity;
import com.keykeeper.dushi.entity.OverseerEntity;
import com.keykeeper.dushi.entity.RustKnightEntity;
import com.keykeeper.dushi.entity.SoulsMob;
import com.keykeeper.dushi.entity.WitheredEntity;
import com.keykeeper.dushi.world.Plan;
import com.keykeeper.dushi.world.PlanPiece;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Only runs in the automated build (when the DUSHI_CLIENTTEST environment variable is set): starts a world by itself,
 * lines the mobs, blocks and items up in front of the camera, takes screenshots and quits. The pictures are how the look
 * of the mod is checked without anybody at the keyboard.
 */
@EventBusSubscriber(modid = Dushi.MODID, value = Dist.CLIENT)
public final class ClientSelfTest {
    private static final boolean ENABLED = System.getenv("DUSHI_CLIENTTEST") != null;
    /** The stage is a stone floor built high in the air of an ordinary world; things stand on it at this height. */
    private static final int GROUND = 180;
    private static final AABB ARENA = new AABB(-40, GROUND - 5, -40, 40, GROUND + 30, 40);

    private static int stage;
    private static int wait;
    private static int waited;
    private static int step;
    /** While not negative, every mob of the mod is kept at this tick of its move, so a picture of it cannot be missed. */
    private static int holdTime = -1;
    private static final List<Runnable> STEPS = new ArrayList<>();
    /** What to photograph: empty for everything, or words of {@code .ci/client} - a place ("depths"), "base", or the beginning of a picture's name. */
    private static final String ONLY = System.getenv("DUSHI_CLIENTONLY") == null ? "" : System.getenv("DUSHI_CLIENTONLY").trim();
    /** Where each picture's steps end in {@link #STEPS}, in order, and the picture's name. */
    private static final List<Integer> SHOT_END = new ArrayList<>();
    private static final List<String> SHOT_NAME = new ArrayList<>();
    /** The steps that make the stage itself: kept whatever is asked for. */
    private static int stageBuilt;

    /** An empty screen with what is told of a thing when the mouse rests on it. */
    private static Screen told(String thing) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(Dushi.MODID, thing)));
        return new Screen(stack.getHoverName()) {
            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
                super.extractRenderState(graphics, mouseX, mouseY, a);
                graphics.setTooltipForNextFrame(this.font, stack, this.width / 4, this.height / 3);
            }

            @Override
            public boolean isPauseScreen() {
                return false;
            }
        };
    }

    /** A trader's screen, with nobody behind it. */
    private static ShopScreen shop(String who, boolean all) {
        return new ShopScreen(new Net.OpenShop(-1, who, Shop.open(who, lord -> all)));
    }

    /** The letter a place's pictures begin with (as in tools/ci_sheets.py); "base" is everything numbered. */
    private static boolean wanted(String name) {
        for (String word : ONLY.split("[\\s,]+")) {
            String prefixes = switch (word) {
                case "borough" -> "v";
                case "quarry" -> "q";
                case "mire" -> "s";
                case "firwood" -> "f g";
                case "wharf" -> "h";
                case "stubble" -> "j";
                case "depths" -> "k";
                case "folk" -> "n";
                case "base" -> "0 1 2 3 4 5 6 7 8 9";
                default -> word;
            };
            for (String prefix : prefixes.split(" ")) {
                if (!prefix.isEmpty() && name.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Leaves only the pictures asked for: the script is cut at its pictures, and a picture goes with every step since the one
     * before it (what clears the floor after the last place, and what sets its own scene). What follows the last picture
     * (the roll, the death) is run only when everything is.
     */
    private static void keepWanted() {
        if (ONLY.isEmpty()) {
            return;
        }
        List<Runnable> kept = new ArrayList<>(STEPS.subList(0, stageBuilt));
        int from = stageBuilt;
        int pictures = 0;
        for (int i = 0; i < SHOT_END.size(); i++) {
            int to = SHOT_END.get(i);
            if (to <= from) {
                continue;
            }
            if (wanted(SHOT_NAME.get(i))) {
                kept.addAll(STEPS.subList(from, to));
                pictures++;
            }
            from = to;
        }
        say("only \"" + ONLY + "\": " + pictures + " of " + SHOT_END.size() + " pictures");
        STEPS.clear();
        STEPS.addAll(kept);
    }

    private ClientSelfTest() {}

    private static void say(String text) {
        System.out.println("DUSHI CLIENTTEST " + text);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || stage < 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        try {
            tick(minecraft);
        } catch (RuntimeException e) {
            say("FAILED at stage " + stage + " step " + step + ": " + e);
            e.printStackTrace(System.out);
            stage = -1;
            minecraft.stop();
        }
    }

    private static void tick(Minecraft minecraft) {
        if (holdTime >= 0 && minecraft.level != null) {
            for (Entity entity : minecraft.level.entitiesForRendering()) {
                if (entity instanceof SoulsMob mob && mob.attackId() != 0) {
                    mob.attackTime = holdTime;
                }
            }
        }
        if (wait > 0) {
            wait--;
            return;
        }
        waited++;
        Screen screen = minecraft.gui.screen();
        switch (stage) {
            case 0 -> {
                // Wait for the title screen, then make an ordinary creative world (the buildings of the mod must be found in it).
                // (On a first start the game shows its accessibility screen instead of the title; either will do.)
                if (screen != null && minecraft.isGameLoadFinished() && minecraft.gui.overlay() == null && waited > 40) {
                    say("menu reached (" + screen.getClass().getSimpleName() + "), creating a world");
                    minecraft.options.pauseOnLostFocus = false;
                    minecraft.options.guiScale().set(2);
                    minecraft.options.tutorialStep = TutorialSteps.NONE;
                    minecraft.getTutorial().setStep(TutorialSteps.NONE);
                    minecraft.options.renderDistance().set(8);
                    minecraft.options.simulationDistance().set(6);
                    minecraft.getWindow().setWindowed(1280, 720);
                    LevelSettings settings = new LevelSettings("dushi_test", GameType.CREATIVE,
                            new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
                    minecraft.createWorldOpenFlows().createFreshLevel("dushi_test", settings, new WorldOptions(20261004L, true, false),
                            registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(),
                            screen);
                    stage = 1;
                    waited = 0;
                } else if (waited > 2400) {
                    throw new IllegalStateException("never reached the title screen; screen is " + screen);
                }
            }
            case 1 -> {
                if (minecraft.player != null && minecraft.level != null && minecraft.getSingleplayerServer() != null && screen == null) {
                    say("in the world");
                    buildSteps(minecraft);
                    keepWanted();
                    stage = 2;
                    wait = 60;
                } else if (waited % 100 == 99 && screen != null) {
                    // Some confirmation is in the way: press its first button.
                    say("waiting for the world, screen is " + screen.getClass().getName());
                    for (var child : screen.children()) {
                        if (child instanceof Button button) {
                            button.onPress(null);
                            break;
                        }
                    }
                } else if (waited > 3000) {
                    throw new IllegalStateException("the world never loaded; screen is " + screen);
                }
            }
            case 2 -> {
                if (step >= STEPS.size()) {
                    say("done");
                    stage = -1;
                    minecraft.stop();
                    return;
                }
                STEPS.get(step++).run();
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private static void pause(int ticks) {
        STEPS.add(() -> wait = ticks);
    }

    private static void command(String... commands) {
        STEPS.add(() -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                for (String command : commands) {
                    try {
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
                    } catch (RuntimeException e) {
                        say("command failed: " + command + " : " + e);
                    }
                }
            });
        });
    }

    /** Runs something on the server thread with the overworld. */
    private static void server(java.util.function.Consumer<ServerLevel> action) {
        STEPS.add(() -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                try {
                    action.accept(server.overworld());
                } catch (RuntimeException e) {
                    say("server action failed: " + e);
                    e.printStackTrace(System.out);
                }
            });
        });
    }

    private static void client(Runnable action) {
        STEPS.add(action);
    }

    /** Waits {@code settle} ticks, then saves what is on the screen. */
    private static void shot(String name, int settle) {
        pause(settle);
        STEPS.add(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.gameRenderer.mainRenderTarget(), 1, message -> say("shot " + name));
        });
        pause(3);
        SHOT_END.add(STEPS.size());
        SHOT_NAME.add(name);
    }

    private static void shot(String name) {
        shot(name, 14);
    }

    /** Puts the player on the test floor, looking at the given angles. */
    private static String look(double x, double z, float yaw, float pitch) {
        return "tp @p " + x + " " + GROUND + " " + z + " " + yaw + " " + pitch;
    }

    /** Starts move {@code id} of every mob of the type and freezes it at tick {@code time}. */
    private static <T extends SoulsMob> void attack(Class<T> type, int id, int time) {
        client(() -> holdTime = time);
        server(level -> {
            for (T mob : level.getEntitiesOfClass(type, ARENA)) {
                mob.startAttack(id);
            }
        });
    }

    /** Puts every mob on the floor in the given phase (the kneeling get up, the sitting fly, the Elder falls asleep). */
    private static void phase(int phase) {
        server(level -> {
            for (SoulsMob mob : level.getEntitiesOfClass(SoulsMob.class, ARENA)) {
                mob.showPhase(phase);
            }
        });
    }

    /** Lets every mob go back to standing. */
    private static void rest() {
        server(level -> {
            for (SoulsMob mob : level.getEntitiesOfClass(SoulsMob.class, ARENA)) {
                mob.startAttack(0);
                mob.stopUsingItem();
            }
        });
        client(() -> holdTime = -1);
    }

    /** Runs something on the server thread with the player. */
    private static void player(java.util.function.Consumer<ServerPlayer> action) {
        server(level -> level.players().forEach(action));
    }

    /** Tells the client alone that the player lies, raises somebody or watches, for long enough to take a picture of it. */
    private static void together(java.util.function.Consumer<PlayerSoul> state) {
        for (int i = 0; i < 35; i++) {
            client(() -> {
                PlayerSoul soul = PlayerSoul.of(Minecraft.getInstance().player);
                soul.down = 0;
                soul.lift = 0;
                soul.helping = 0;
                soul.fallen = false;
                state.accept(soul);
            });
        }
    }

    private static String summon(String id, double x, double z, String extra) {
        return "summon unfading_dawn:" + id + " " + x + " " + GROUND + " " + z + " {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]" + extra + "}";
    }

    private static String held(String main, String off) {
        StringBuilder s = new StringBuilder(",equipment:{");
        if (main != null) {
            s.append("mainhand:{id:\"unfading_dawn:").append(main).append("\"}");
        }
        if (off != null) {
            s.append(main != null ? "," : "").append("offhand:{id:\"unfading_dawn:").append(off).append("\"}");
        }
        return s.append('}').toString();
    }

    // ------------------------------------------------------------------ the script

    private static void buildSteps(Minecraft minecraft) {
        String clear = "kill @e[type=!minecraft:player]";
        String gone = "tp @e[type=!minecraft:player] 0 -200 0";
        command("gamerule advance_time false", "forceload add -32 -16 32 40");
        pause(100);
        command("time set 6000", "weather clear", "fill -16 " + (GROUND - 1) + " -8 16 " + (GROUND - 1) + " 26 minecraft:stone_bricks",
                "fill -16 " + GROUND + " 12 16 " + (GROUND + 9) + " 12 minecraft:deepslate_bricks", look(0.5, 0.5, 0, 5));
        pause(40);
        stageBuilt = STEPS.size();

        // 1. the three withered: at rest, the arm raised, the blow, then shield up and bow drawn
        command(summon("withered_prisoner", -2.0, 4.5, held("broken_sword", null)), summon("withered_guard", 0.5, 4.5, held("shortsword", "guard_shield")),
                summon("withered_archer", 3.0, 4.5, held("short_bow", null)));
        shot("01_withered", 30);
        attack(WitheredEntity.class, WitheredEntity.SWING, 8);
        shot("02_withered_raise");
        attack(WitheredEntity.class, WitheredEntity.SWING, 12);
        shot("02_withered_strike");
        rest();
        server(level -> {
            for (WitheredEntity mob : level.getEntitiesOfClass(WitheredEntity.class, ARENA)) {
                if (mob.kind() == WitheredEntity.Kind.GUARD) {
                    mob.startUsingItem(InteractionHand.OFF_HAND);
                } else if (mob.kind() == WitheredEntity.Kind.ARCHER) {
                    mob.startAttack(WitheredEntity.SHOOT);
                }
            }
        });
        shot("03_withered_guard_and_bow", 30);
        command(look(-4.0, 6.5, -110, 5));
        shot("03_withered_side");
        rest();

        // the folk, in a row: the candlewife, the debtor, the carver, the ferryman, the hangman, the cellarer, the bellman
        command(gone, look(0.5, -0.5, 0, 8), summon("candlewife", -4.0, 6.5, ""), summon("debtor", -2.5, 6.5, ""), summon("carver", -1.0, 6.5, ""),
                summon("ferryman", 0.5, 6.5, ""), summon("hangman", 2.0, 6.5, ""), summon("cellarer", 3.5, 6.5, ""), summon("bellman", 5.0, 6.5, ""));
        shot("n1_folk", 30);
        command(look(-5.5, 2.5, -40, 12));
        shot("n2_folk_side");
        client(() -> say("voices: " + Voices.check()));
        pause(40);
        client(() -> say("voices: " + Voices.now()));
        pause(260);
        client(() -> say("voices, some seconds later: " + Voices.now()));
        shot("n2_folk_voice");
        // a lord's cry: written over the hotbar while it sounds
        command(gone, look(0.5, -0.5, 0, 0), summon("gravedigger", 0.5, 5.5, ""));
        pause(20);
        client(() -> say("a lord's cry: " + Voices.cry("gravedigger.phase")));
        pause(50);
        client(() -> say("a lord's cry: " + Voices.now()));
        shot("n2_lord_cry");
        // their wares: as a newcomer sees them, and with every lord fallen
        for (String who : List.of("candlewife", "debtor", "carver", "ferryman", "cellarer")) {
            client(() -> Minecraft.getInstance().gui.setScreen(shop(who, false)));
            shot("n3_shop_" + who);
            client(() -> Minecraft.getInstance().gui.setScreen(shop(who, true)));
            shot("n4_shop_" + who + "_all");
        }
        // what the player has to sell
        command("give @p unfading_dawn:grave_spade", "give @p unfading_dawn:rust_scrap 23", "give @p unfading_dawn:bone_scale 7", "give @p unfading_dawn:quarry_key",
                "give @p unfading_dawn:fetter_link", "give @p unfading_dawn:hand_bell", "give @p unfading_dawn:warden_pole");
        pause(10);
        client(() -> Minecraft.getInstance().gui.setScreen(shop("carver", false).selling()));
        shot("n5_selling");
        client(() -> Minecraft.getInstance().gui.setScreen(null));
        pause(5);
        rest();

        // 2. the rust knight and the keykeeper
        command(gone, look(0.5, 0.5, 0, 0), summon("rust_knight", -1.0, 4.5, held("rust_greatsword", "tower_shield")), summon("keykeeper", 2.5, 4.0, ""));
        shot("04_knight_keykeeper", 30);
        attack(RustKnightEntity.class, RustKnightEntity.CHOP, 13);
        shot("05_knight_chop_raise");
        attack(RustKnightEntity.class, RustKnightEntity.CHOP, 19);
        shot("05_knight_chop_strike");
        attack(RustKnightEntity.class, RustKnightEntity.LUNGE, 16);
        shot("05_knight_lunge");
        command(look(-5.0, 6.0, -115, 0));
        attack(RustKnightEntity.class, RustKnightEntity.SWEEP, 18);
        shot("06_knight_sweep_side");
        rest();
        server(level -> level.getEntitiesOfClass(RustKnightEntity.class, ARENA).forEach(mob -> mob.startUsingItem(InteractionHand.OFF_HAND)));
        shot("06_knight_guard_side", 20);
        command(look(0.5, 0.5, 0, 0));
        shot("06_knight_guard_front");
        rest();
        command(look(-1.0, 8.5, 180, 0));
        shot("07_knight_back");

        // 3. the overseer: at rest, key raised, key down, sweeping, and enraged at night
        command(gone, look(0.5, 0.5, 0, -12), summon("overseer", 0.5, 7.0, ""));
        shot("08_overseer", 30);
        attack(OverseerEntity.class, OverseerEntity.SLAM, 15);
        shot("09_overseer_raise");
        attack(OverseerEntity.class, OverseerEntity.SLAM, 23);
        shot("10_overseer_strike");
        attack(OverseerEntity.class, OverseerEntity.SWEEP, 19);
        shot("11_overseer_sweep");
        command(look(-6.0, 9.0, -110, -8));
        attack(OverseerEntity.class, OverseerEntity.SLAM, 23);
        shot("12_overseer_strike_side");
        rest();
        command(look(0.5, 12.0, 180, -12));
        shot("13_overseer_back");
        command(look(0.5, 0.5, 0, -12), "data merge entity @e[type=unfading_dawn:overseer,limit=1] {Phase:2}", "time set 18000");
        attack(OverseerEntity.class, OverseerEntity.ROAR, 25);
        shot("14_overseer_roar_night", 20);
        attack(OverseerEntity.class, OverseerEntity.CHAIN, 24);
        shot("15_overseer_chain_night");
        rest();
        command("time set 6000");

        // 4. the chaplain: at rest, spears, wrath, censer, litany, and with the black fire at night
        command(gone, look(0.5, 0.5, 0, -8), summon("chaplain", 0.5, 5.5, ""));
        shot("16_chaplain", 30);
        attack(ChaplainEntity.class, ChaplainEntity.SPEARS, 20);
        shot("17_chaplain_spears");
        attack(ChaplainEntity.class, ChaplainEntity.WRATH, 25);
        shot("18_chaplain_wrath");
        attack(ChaplainEntity.class, ChaplainEntity.CENSER, 17);
        shot("19_chaplain_censer");
        command(look(-4.0, 7.0, -110, -5));
        attack(ChaplainEntity.class, ChaplainEntity.LITANY, 40);
        shot("20_chaplain_litany_side");
        command(look(0.5, 0.5, 0, -8), "data merge entity @e[type=unfading_dawn:chaplain,limit=1] {Phase:2}", "time set 18000");
        attack(ChaplainEntity.class, ChaplainEntity.CALL, 25);
        shot("21_chaplain_call_night", 20);
        attack(ChaplainEntity.class, ChaplainEntity.SPEARS, 20);
        shot("21_chaplain_flames_gather_night");
        attack(ChaplainEntity.class, ChaplainEntity.SPEARS, ChaplainEntity.FLAMES_GATHERED + 14);
        shot("21_chaplain_flames_throw_night");
        rest();
        command("time set 6000");

        // 4a. the village: townsman, butcher, watchman and a hound; then the gravedigger
        command(gone, look(0.5, 0.5, 0, 5), summon("withered_townsman", -3.5, 4.5, held("pitchfork", null)), summon("withered_butcher", -1.0, 4.5, held("cleaver", null)),
                summon("withered_watchman", 1.5, 4.5, ",equipment:{mainhand:{id:\"unfading_dawn:pitchfork\"},offhand:{id:\"minecraft:lantern\"}}"),
                summon("carrion_hound", 4.0, 4.0, ""));
        shot("v1_village", 30);
        attack(WitheredEntity.class, WitheredEntity.CLEAVE, 12);
        shot("v2_village_cleave_draw");
        attack(WitheredEntity.class, WitheredEntity.CLEAVE, 17);
        shot("v2_village_cleave_cut");
        attack(WitheredEntity.class, WitheredEntity.THRUST, 11);
        shot("v3_village_thrust_ready");
        attack(WitheredEntity.class, WitheredEntity.THRUST, 15);
        shot("v3_village_thrust");
        attack(WitheredEntity.class, WitheredEntity.ALARM, 14);
        attack(CarrionHoundEntity.class, CarrionHoundEntity.POUNCE, 13);
        shot("v4_village_alarm_pounce");
        command(look(-6.0, 6.5, -110, 5));
        attack(WitheredEntity.class, WitheredEntity.THRUST, 11);
        shot("v5_village_side_thrust_ready");
        attack(WitheredEntity.class, WitheredEntity.THRUST, 15);
        attack(CarrionHoundEntity.class, CarrionHoundEntity.BITE, 7);
        shot("v5_village_side_thrust");
        attack(WitheredEntity.class, WitheredEntity.CLEAVE, 12);
        shot("v5_village_side_cleave_draw");
        attack(WitheredEntity.class, WitheredEntity.CLEAVE, 17);
        shot("v5_village_side_cleave_cut");
        rest();
        command(look(0.5, 9.0, 180, 5));
        shot("v6_village_back");
        command(gone, look(0.5, 0.5, 0, -10), summon("gravedigger", 0.5, 6.0, ""), "time set 18000");
        shot("v7_gravedigger_night", 30);
        command("time set 6000");
        shot("v7_gravedigger", 20);
        attack(GravediggerEntity.class, GravediggerEntity.SWEEP, 15);
        shot("v8_gravedigger_sweep");
        attack(GravediggerEntity.class, GravediggerEntity.SLAM, 13);
        shot("v8_gravedigger_slam_raise");
        attack(GravediggerEntity.class, GravediggerEntity.SLAM, 21);
        shot("v8_gravedigger_slam_strike");
        attack(GravediggerEntity.class, GravediggerEntity.DIRT, 18);
        shot("v9_gravedigger_dirt");
        command(look(-6.0, 8.0, -110, -6));
        attack(GravediggerEntity.class, GravediggerEntity.RUSH, 20);
        shot("v9_gravedigger_rush_side");
        attack(GravediggerEntity.class, GravediggerEntity.RAISE, 24);
        shot("v9_gravedigger_raise_side");
        rest();
        command(look(0.5, 11.0, 180, -10));
        shot("v9_gravedigger_back");
        command("kill @e[type=unfading_dawn:withered_townsman]");

        // 4b. the quarry: digger, barrowman, sapper - together, then each alone from the side; the crawler; the unhewn
        command(gone, look(0.5, 0.5, 0, 5), summon("withered_digger", -3.0, 4.5, held("quarry_pick", null)), summon("withered_barrowman", 0.0, 5.5, ""),
                summon("withered_sapper", 3.0, 4.5, held("powder_pot", null)));
        shot("q1_quarry_three", 30);
        command(look(0.5, 9.5, 180, 5));
        shot("q1_quarry_back");
        command(gone, look(-4.5, 4.5, -90, 5), summon("withered_digger", 0.0, 4.5, held("quarry_pick", null)));
        shot("q2_digger_side", 20);
        attack(WitheredEntity.class, WitheredEntity.PICK, 14);
        shot("q2_digger_pick_raised");
        attack(WitheredEntity.class, WitheredEntity.PICK, 19);
        shot("q2_digger_pick_struck");
        attack(WitheredEntity.class, WitheredEntity.PICK_STUCK, 21);
        shot("q2_digger_pick_stuck");
        attack(WitheredEntity.class, WitheredEntity.PICK_STUCK, 30);
        shot("q2_digger_pick_tug");
        attack(WitheredEntity.class, WitheredEntity.PICK_STUCK, 51);
        shot("q2_digger_pick_free");
        command(look(3.0, 1.5, 30, 8));
        attack(WitheredEntity.class, WitheredEntity.PICK_STUCK, 21);
        shot("q2_digger_pick_stuck_front_quarter");
        rest();
        command(gone, look(-5.0, 4.5, -90, 5), summon("withered_barrowman", 0.0, 4.5, ""));
        shot("q2_barrow_side", 20);
        attack(WitheredEntity.class, WitheredEntity.CHARGE, 10);
        shot("q2_barrow_set");
        attack(WitheredEntity.class, WitheredEntity.CHARGE, 25);
        shot("q2_barrow_run");
        attack(WitheredEntity.class, WitheredEntity.CHARGE, 42);
        shot("q2_barrow_fall");
        attack(WitheredEntity.class, WitheredEntity.RAM, 7);
        shot("q2_barrow_ram_draw");
        attack(WitheredEntity.class, WitheredEntity.RAM, 12);
        shot("q2_barrow_ram");
        rest();
        command(look(2.5, 1.5, 25, 10));
        shot("q2_barrow_front_quarter");
        command(gone, look(-4.5, 4.5, -90, 5), summon("withered_sapper", 0.0, 4.5, held("powder_pot", null)));
        shot("q2_sapper_side", 20);
        attack(WitheredEntity.class, WitheredEntity.LOB, 14);
        shot("q2_sapper_lighting");
        attack(WitheredEntity.class, WitheredEntity.LOB, 23);
        shot("q2_sapper_back");
        attack(WitheredEntity.class, WitheredEntity.LOB, 28);
        shot("q2_sapper_thrown");
        attack(WitheredEntity.class, WitheredEntity.FUSE, 9);
        shot("q2_sapper_fuse_reach");
        attack(WitheredEntity.class, WitheredEntity.FUSE, 30);
        shot("q2_sapper_fuse_run");
        rest();
        command(gone, look(0.5, 0.5, 0, 12), summon("blind_crawler", 0.5, 3.5, ""));
        shot("q3_crawler", 20);
        attack(com.keykeeper.dushi.entity.BlindCrawlerEntity.class, com.keykeeper.dushi.entity.BlindCrawlerEntity.SHRIEK, 10);
        shot("q3_crawler_shriek");
        attack(com.keykeeper.dushi.entity.BlindCrawlerEntity.class, com.keykeeper.dushi.entity.BlindCrawlerEntity.FLURRY, 8);
        shot("q3_crawler_rake_right");
        attack(com.keykeeper.dushi.entity.BlindCrawlerEntity.class, com.keykeeper.dushi.entity.BlindCrawlerEntity.FLURRY, 19);
        shot("q3_crawler_rake_both");
        command(look(-3.5, 3.5, -90, 10));
        rest();
        shot("q3_crawler_side");
        attack(com.keykeeper.dushi.entity.BlindCrawlerEntity.class, com.keykeeper.dushi.entity.BlindCrawlerEntity.SHRIEK, 10);
        shot("q3_crawler_side_shriek");
        attack(com.keykeeper.dushi.entity.BlindCrawlerEntity.class, com.keykeeper.dushi.entity.BlindCrawlerEntity.LEAP, 9);
        shot("q3_crawler_side_crouch");
        attack(com.keykeeper.dushi.entity.BlindCrawlerEntity.class, com.keykeeper.dushi.entity.BlindCrawlerEntity.LEAP, 14);
        shot("q3_crawler_side_leap");
        rest();
        command(gone, look(0.5, 0.5, 0, 0), summon("unhewn", -1.5, 5.0, ""), summon("unhewn", 2.5, 5.0, ",Phase:2"));
        shot("q3_statues", 30);
        attack(com.keykeeper.dushi.entity.UnhewnEntity.class, com.keykeeper.dushi.entity.UnhewnEntity.SMASH, 20);
        shot("q3_smash_raised");
        attack(com.keykeeper.dushi.entity.UnhewnEntity.class, com.keykeeper.dushi.entity.UnhewnEntity.SMASH, 27);
        shot("q3_smash_struck");
        attack(com.keykeeper.dushi.entity.UnhewnEntity.class, com.keykeeper.dushi.entity.UnhewnEntity.SHOVE, 17);
        shot("q3_shove");
        command(look(8.0, 5.0, 90, 0));
        shot("q3_side_shove");
        attack(com.keykeeper.dushi.entity.UnhewnEntity.class, com.keykeeper.dushi.entity.UnhewnEntity.SMASH, 27);
        shot("q3_side_smash_struck");
        rest();
        command(gone, look(0.5, 0.5, 0, -8), summon("first_hewn", -1.0, 6.5, ",Phase:2"), summon("unhewn", 3.0, 6.5, ",Phase:2"));
        shot("q3_first_hewn", 30);
        attack(com.keykeeper.dushi.entity.FirstHewnEntity.class, com.keykeeper.dushi.entity.UnhewnEntity.SMASH, 27);
        shot("q3_first_hewn_smash");
        rest();
        command(gone, look(0.5, 0.5, 0, -8), summon("taskmaster", 0.5, 6.0, ""), "time set 18000");
        shot("q4_taskmaster_night", 30);
        command("time set 6000");
        shot("q4_taskmaster", 20);
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.SLAM, 17);
        shot("q4_slam_raised");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.SLAM, 24);
        shot("q4_slam_struck");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.SWEEP, 15);
        shot("q4_sweep_drawn");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.SWEEP, 21);
        shot("q4_sweep_cut");
        command(look(-6.5, 7.0, -100, -4));
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.SLAM, 17);
        shot("q5_side_slam_raised");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.SLAM, 24);
        shot("q5_side_slam_struck");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.WEDGE, 25);
        shot("q5_side_wedge_raised");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.WEDGE, 32);
        shot("q5_side_wedge_struck");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.THROW, 14);
        shot("q5_side_throw");
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.CAVE_IN, 40);
        shot("q5_side_cave_in_call");
        rest();
        command(look(0.5, 11.0, 180, -8));
        shot("q5_taskmaster_back");
        command(gone, look(0.5, 0.5, 0, 0), summon("stone_eater", 0.5, 6.0, ""), "time set 18000");
        shot("q6_stone_eater_night", 30);
        command("time set 6000");
        shot("q6_stone_eater", 20);
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.CLAW, 10);
        shot("q6_claw_raised");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.CLAW, 15);
        shot("q6_claw_cut");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.ROAR, 22);
        shot("q6_roar");
        command(look(-9.0, 6.5, -92, 0));
        shot("q7_side_roar");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.LUNGE, 20);
        shot("q7_side_lunge");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.BURROW, 12);
        shot("q7_side_burrow_digging");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.BURROW, 40);
        shot("q7_side_burrow_under");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.BURROW, 80);
        shot("q7_side_burrow_erupt");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.TAIL, 12);
        shot("q7_side_tail_drawn");
        command(look(7.5, 11.5, 125, 5));
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.TAIL, 12);
        shot("q7_back_tail_drawn");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.TAIL, 17);
        shot("q7_back_tail_lash");
        rest();
        command(gone);

        // the Mire: its common dead in a row, then each of them from the side through its moves
        command(look(0.5, 0.5, 0, 0), summon("withered_drowned", 3.2, 5.0, held("boat_hook", null)), summon("bone_pike", 1.2, 4.5, ""),
                summon("lanky", -1.2, 5.5, ""), summon("wisp", -3.2, 5.0, ""), "time set 18000");
        shot("s1_mire_dead_night", 30);
        command("time set 6000");
        shot("s1_mire_dead", 20);
        command(gone, look(-3.5, 4.5, -90, 12), summon("bone_pike", 0.0, 4.5, ""));
        shot("s2_pike_side", 20);
        attack(com.keykeeper.dushi.entity.BonePikeEntity.class, com.keykeeper.dushi.entity.BonePikeEntity.BITE, 6);
        shot("s2_pike_bite_open");
        attack(com.keykeeper.dushi.entity.BonePikeEntity.class, com.keykeeper.dushi.entity.BonePikeEntity.BITE, 10);
        shot("s2_pike_bite_shut");
        attack(com.keykeeper.dushi.entity.BonePikeEntity.class, com.keykeeper.dushi.entity.BonePikeEntity.LEAP, 8);
        shot("s2_pike_leap_coiled");
        attack(com.keykeeper.dushi.entity.BonePikeEntity.class, com.keykeeper.dushi.entity.BonePikeEntity.LEAP, 18);
        shot("s2_pike_leap");
        attack(com.keykeeper.dushi.entity.BonePikeEntity.class, com.keykeeper.dushi.entity.BonePikeEntity.FLOUNDER, 20);
        shot("s2_pike_flounder");
        rest();
        command(gone, look(-6.5, 4.5, -90, -8), summon("lanky", 0.0, 4.5, ""));
        shot("s3_lanky_side", 20);
        attack(com.keykeeper.dushi.entity.LankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.REACH, 9);
        shot("s3_lanky_reach_drawn");
        attack(com.keykeeper.dushi.entity.LankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.REACH, 16);
        shot("s3_lanky_reach");
        attack(com.keykeeper.dushi.entity.LankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.SWEEP, 10);
        shot("s3_lanky_sweep_drawn");
        attack(com.keykeeper.dushi.entity.LankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.SWEEP, 18);
        shot("s3_lanky_sweep");
        attack(com.keykeeper.dushi.entity.LankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.SLAM, 14);
        shot("s3_lanky_slam_raised");
        attack(com.keykeeper.dushi.entity.LankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.SLAM, 23);
        shot("s3_lanky_slam");
        rest();
        command(look(2.5, 0.5, 25, -10));
        shot("s3_lanky_front_quarter");
        command(gone, look(0.5, 0.0, 0, -12), summon("old_lanky", -1.0, 6.5, ""), summon("lanky", 2.5, 6.5, ""));
        shot("s3_old_lanky", 30);
        attack(com.keykeeper.dushi.entity.OldLankyEntity.class, com.keykeeper.dushi.entity.LankyEntity.SLAM, 23);
        shot("s3_old_lanky_slam");
        rest();
        command(gone, look(0.5, 1.5, 0, 5), summon("wisp", 0.5, 4.5, ""), "time set 18000");
        shot("s4_wisp_night", 20);
        attack(com.keykeeper.dushi.entity.WispEntity.class, com.keykeeper.dushi.entity.WispEntity.BOLT, 20);
        shot("s4_wisp_flame_up");
        rest();
        command("time set 6000", gone);

        // the Wallower on a floor under the film; a clot of its sludge beside it
        command("fill -8 " + GROUND + " -3 9 " + GROUND + " 14 unfading_dawn:shallows", look(0.5, -1.5, 0, 8), summon("wallower", 0.5, 6.0, ""), "time set 18000");
        shot("s5_wallower_night", 30);
        command("time set 6000");
        server(level -> say("sludge: " + com.keykeeper.dushi.block.SludgeBlock.spill(level, new Vec3(4.5, GROUND, 2.5), 2.4) + " pools"));
        shot("s5_wallower", 20);
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.SNAP, 8);
        shot("s5_snap_drawn");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.SNAP, 13);
        shot("s5_snap");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.GULP, 40);
        shot("s5_gulp");
        command(look(-9.0, 6.5, -92, 6));
        shot("s6_side_gulp");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.GULP, 57);
        shot("s6_side_gulp_bite");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.SPIT, 20);
        shot("s6_side_spit");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.TAIL, 11);
        shot("s6_side_tail_drawn");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.TAIL, 16);
        shot("s6_side_tail");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.DIVE, 12);
        shot("s6_side_dive_going");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.DIVE, 50);
        shot("s6_side_dive_under");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.DIVE, 95);
        shot("s6_side_dive_breach");
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.DIVE, 104);
        shot("s6_side_dive_fall");
        rest();
        command(look(6.5, 12.5, 135, 10));
        shot("s6_wallower_back");
        command(gone, "fill -8 " + GROUND + " -3 9 " + GROUND + " 14 minecraft:air");

        // the Weeping Mother
        command(look(0.5, -4.5, 0, -14), summon("weeping_mother", 0.5, 7.0, ""), "time set 18000");
        shot("s7_mother_night", 30);
        command("time set 6000");
        shot("s7_mother", 20);
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.LASH_RIGHT, 9);
        shot("s7_lash_drawn");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.LASH_RIGHT, 17);
        shot("s7_lash");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.LASH_LEFT, 21);
        shot("s7_lash_left_through");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.WAIL, 26);
        shot("s7_wail");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.WHIRL, 22);
        shot("s7_whirl");
        command(look(-12.0, 7.5, -92, -6));
        shot("s8_side_whirl");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.WHIRL, 30);
        shot("s8_side_whirl_on");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.SLAM, 16);
        shot("s8_side_slam_raised");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.SLAM, 25);
        shot("s8_side_slam");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.ROOTS, 30);
        shot("s8_side_roots");
        attack(com.keykeeper.dushi.entity.WeepingMotherEntity.class, com.keykeeper.dushi.entity.WeepingMotherEntity.LASH_RIGHT, 17);
        shot("s8_side_lash");
        rest();
        command(look(6.5, 13.5, 135, -8));
        shot("s8_mother_back");
        command(gone);
        // one of her roots: the earth broken and the ends showing, then out (a root summoned by hand stands to be looked at)
        command(look(0.5, 0.5, 0, 12), "summon unfading_dawn:root 0.5 " + GROUND + " 4.5", "summon unfading_dawn:withered_townsman 2.5 " + GROUND
                + " 4.5 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}");
        shot("s9_root_warning", 9);
        shot("s9_root_up", 34);
        command(look(-3.0, 4.5, -90, 6));
        shot("s9_root_side");
        command(gone, clear);

        // the Black Firwood: the Unsleeping in a row as they are met, then on their feet, then each through its moves
        command(look(0.5, 0.5, 0, 0), summon("wakeful", 3.2, 5.0, ""), summon("waker", 1.2, 5.0, ""), summon("sleeper", -1.0, 5.0, ""),
                summon("waxen", -3.6, 5.5, ""), "time set 18000");
        shot("f1_sect_night", 30);
        command("time set 6000");
        shot("f1_sect", 20);
        phase(2);
        shot("f1_sect_up", 20);
        command(look(3.5, 9.5, 150, 0));
        shot("f1_sect_back");
        command(gone, look(-4.0, 4.5, -90, 0), summon("wakeful", 0.0, 4.5, ""));
        shot("f2_wakeful_kneeling_side", 20);
        phase(2);
        attack(com.keykeeper.dushi.entity.WakefulEntity.class, com.keykeeper.dushi.entity.WakefulEntity.RISE, 12);
        shot("f2_wakeful_rising");
        attack(com.keykeeper.dushi.entity.WakefulEntity.class, com.keykeeper.dushi.entity.WakefulEntity.STRIKE, 14);
        shot("f2_wakeful_strike_raised");
        attack(com.keykeeper.dushi.entity.WakefulEntity.class, com.keykeeper.dushi.entity.WakefulEntity.STRIKE, 21);
        shot("f2_wakeful_strike");
        attack(com.keykeeper.dushi.entity.WakefulEntity.class, com.keykeeper.dushi.entity.WakefulEntity.THRUST, 9);
        shot("f2_wakeful_thrust_drawn");
        attack(com.keykeeper.dushi.entity.WakefulEntity.class, com.keykeeper.dushi.entity.WakefulEntity.THRUST, 16);
        shot("f2_wakeful_thrust");
        rest();
        shot("f2_wakeful_side");
        command(gone, look(-4.0, 4.5, -90, 0), summon("waker", 0.0, 4.5, ""));
        shot("f3_waker_side", 20);
        attack(com.keykeeper.dushi.entity.WakerEntity.class, com.keykeeper.dushi.entity.WakerEntity.KNOCK, 8);
        shot("f3_waker_knock_drawn");
        attack(com.keykeeper.dushi.entity.WakerEntity.class, com.keykeeper.dushi.entity.WakerEntity.KNOCK, 11);
        shot("f3_waker_knock");
        attack(com.keykeeper.dushi.entity.WakerEntity.class, com.keykeeper.dushi.entity.WakerEntity.SWING, 10);
        shot("f3_waker_swing_drawn");
        attack(com.keykeeper.dushi.entity.WakerEntity.class, com.keykeeper.dushi.entity.WakerEntity.SWING, 17);
        shot("f3_waker_swing");
        attack(com.keykeeper.dushi.entity.WakerEntity.class, com.keykeeper.dushi.entity.WakerEntity.SMASH, 16);
        shot("f3_waker_smash_raised");
        attack(com.keykeeper.dushi.entity.WakerEntity.class, com.keykeeper.dushi.entity.WakerEntity.SMASH, 25);
        shot("f3_waker_smash");
        rest();
        command(look(2.0, 1.0, 20, 0));
        shot("f3_waker_front_quarter");
        command(gone, look(-4.5, 4.5, -90, 0), summon("sleeper", 0.0, 4.5, ""));
        shot("f4_sleeper_side", 20);
        attack(com.keykeeper.dushi.entity.SleeperEntity.class, com.keykeeper.dushi.entity.SleeperEntity.FLURRY, 9);
        shot("f4_sleeper_flurry_one");
        attack(com.keykeeper.dushi.entity.SleeperEntity.class, com.keykeeper.dushi.entity.SleeperEntity.FLURRY, 16);
        shot("f4_sleeper_flurry_two");
        attack(com.keykeeper.dushi.entity.SleeperEntity.class, com.keykeeper.dushi.entity.SleeperEntity.LUNGE, 12);
        shot("f4_sleeper_lunge_coiled");
        attack(com.keykeeper.dushi.entity.SleeperEntity.class, com.keykeeper.dushi.entity.SleeperEntity.LUNGE, 20);
        shot("f4_sleeper_lunge");
        attack(com.keykeeper.dushi.entity.SleeperEntity.class, com.keykeeper.dushi.entity.SleeperEntity.LUNGE_FALL, 30);
        shot("f4_sleeper_fallen");
        attack(com.keykeeper.dushi.entity.SleeperEntity.class, com.keykeeper.dushi.entity.SleeperEntity.LUNGE_FALL, 76);
        shot("f4_sleeper_getting_up");
        rest();
        command(gone, look(-5.5, 4.5, -90, 0), summon("waxen", 0.0, 4.5, ""));
        shot("f5_waxen_side", 20);
        attack(com.keykeeper.dushi.entity.WaxenEntity.class, com.keykeeper.dushi.entity.WaxenEntity.SLAM, 14);
        shot("f5_waxen_slam_raised");
        attack(com.keykeeper.dushi.entity.WaxenEntity.class, com.keykeeper.dushi.entity.WaxenEntity.SLAM, 23);
        shot("f5_waxen_slam");
        attack(com.keykeeper.dushi.entity.WaxenEntity.class, com.keykeeper.dushi.entity.WaxenEntity.SPEW, 12);
        shot("f5_waxen_spew_gathering");
        attack(com.keykeeper.dushi.entity.WaxenEntity.class, com.keykeeper.dushi.entity.WaxenEntity.SPEW, 30);
        shot("f5_waxen_spew");
        rest();
        command(look(0.5, -0.5, 0, 0), "time set 18000");
        shot("f5_waxen_night", 20);
        command("time set 6000", gone, look(0.5, 1.5, 0, 5), summon("sleep_moth", 0.5, 4.5, ""));
        shot("f6_moth_sitting", 20);
        phase(2);
        shot("f6_moth_flying", 12);
        attack(com.keykeeper.dushi.entity.SleepMothEntity.class, com.keykeeper.dushi.entity.SleepMothEntity.SHED, 26);
        shot("f6_moth_shedding");
        rest();
        command(look(-3.0, 4.5, -90, 5), "time set 18000");
        shot("f6_moth_side_night", 20);
        command("time set 6000", gone);

        // the Shatun
        command(look(0.5, -1.0, 0, 4), summon("shatun", 0.5, 6.0, ""), "time set 18000");
        shot("f7_shatun_night", 30);
        command("time set 6000");
        shot("f7_shatun", 20);
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.SWIPE, 10);
        shot("f7_swipe_drawn");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.SWIPE, 16);
        shot("f7_swipe");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.SWIPE_LEFT, 16);
        shot("f7_swipe_left");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.BITE, 12);
        shot("f7_bite_drawn");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.BITE, 19);
        shot("f7_bite");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.ROAR, 20);
        shot("f7_roar");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.REAR, 26);
        shot("f7_rear_up");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.REAR, 36);
        shot("f7_rear_slam");
        command(look(-8.5, 6.0, -90, 4));
        shot("f8_side_rear_slam");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.REAR, 26);
        shot("f8_side_rear_up");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.CHARGE, 14);
        shot("f8_side_charge_gathering");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.CHARGE, 36);
        shot("f8_side_charge");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.CRASH, 24);
        shot("f8_side_crashed");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.MAUL, 12);
        shot("f8_side_maul_one");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.MAUL, 30);
        shot("f8_side_maul_two");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.MAUL, 52);
        shot("f8_side_maul_rear");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.MAUL, 56);
        shot("f8_side_maul_slam");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.BITE, 19);
        shot("f8_side_bite");
        attack(com.keykeeper.dushi.entity.ShatunEntity.class, com.keykeeper.dushi.entity.ShatunEntity.SWIPE, 16);
        shot("f8_side_swipe");
        rest();
        shot("f8_shatun_side");
        command(look(6.5, 12.0, 135, 6));
        shot("f8_shatun_back");
        command(gone);

        // the Elder: awake, then asleep
        command(look(0.5, -1.0, 0, -8), summon("elder", 0.5, 6.0, ""), "time set 18000");
        shot("f9_elder_night", 30);
        command("time set 6000");
        shot("f9_elder", 20);
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.SWEEP, 14);
        shot("f9_sweep_drawn");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.SWEEP, 22);
        shot("f9_sweep");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.THRUST, 12);
        shot("f9_thrust_drawn");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.THRUST, 19);
        shot("f9_thrust");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.WAX_RAIN, 30);
        shot("f9_wax_rain");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.CALL, 24);
        shot("f9_call");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.SLUMBER, 30);
        shot("f9_slumber");
        command(look(-8.0, 6.0, -90, -6));
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.SWEEP, 22);
        shot("g1_side_sweep");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.THRUST, 19);
        shot("g1_side_thrust");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.WAX_RAIN, 30);
        shot("g1_side_wax_rain");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.CALL, 24);
        shot("g1_side_call");
        rest();
        phase(2);
        shot("g1_side_asleep", 20);
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.FLURRY, 12);
        shot("g1_side_flurry_one");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.FLURRY, 22);
        shot("g1_side_flurry_two");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.FLURRY, 44);
        shot("g1_side_flurry_last");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.LUNGE, 15);
        shot("g1_side_lunge");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.DREAM, 28);
        shot("g1_side_dream");
        rest();
        command(look(0.5, -1.0, 0, -8), "time set 18000");
        shot("g2_elder_asleep_night", 20);
        command("time set 6000");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.FLURRY, 22);
        shot("g2_flurry");
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.DREAM, 28);
        shot("g2_dream");
        rest();
        command(look(5.5, 11.0, 140, -6));
        shot("g2_elder_back");
        command(gone);

        // the Morning Wharf: the seamen, three and three quarters from the front
        command(look(0.5, 0.5, 0, 0), summon("dockhand", -2.5, 4.5, ""), summon("harpooner", 0.5, 4.5, ""), summon("oarsman", 3.5, 4.5, ""));
        shot("h1_seamen", 20);
        attack(com.keykeeper.dushi.entity.DockhandEntity.class, com.keykeeper.dushi.entity.DockhandEntity.HOOK, 12);
        shot("h1_hook_up");
        attack(com.keykeeper.dushi.entity.DockhandEntity.class, com.keykeeper.dushi.entity.DockhandEntity.HOOK, 17);
        shot("h1_hook_down");
        attack(com.keykeeper.dushi.entity.DockhandEntity.class, com.keykeeper.dushi.entity.DockhandEntity.RIPS, 13);
        shot("h1_rip");
        rest();
        attack(com.keykeeper.dushi.entity.HarpoonerEntity.class, com.keykeeper.dushi.entity.HarpoonerEntity.THROW, 20);
        shot("h2_throw_back");
        attack(com.keykeeper.dushi.entity.HarpoonerEntity.class, com.keykeeper.dushi.entity.HarpoonerEntity.THROW, 27);
        shot("h2_thrown");
        attack(com.keykeeper.dushi.entity.HarpoonerEntity.class, com.keykeeper.dushi.entity.HarpoonerEntity.STAB, 14);
        shot("h2_stab");
        rest();
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.SWEEP, 19);
        shot("h3_sweep_drawn");
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.SWEEP, 26);
        shot("h3_sweep");
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.SLAM, 24);
        shot("h3_slam_up");
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.SLAM, 32);
        shot("h3_slam");
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.PROD, 19);
        shot("h3_prod");
        rest();
        command(look(-6.0, 4.5, -90, 0));
        shot("h3_seamen_side", 20);
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.SWEEP, 26);
        shot("h3_side_sweep");
        attack(com.keykeeper.dushi.entity.OarsmanEntity.class, com.keykeeper.dushi.entity.OarsmanEntity.SLAM, 32);
        shot("h3_side_slam");
        rest();
        command(gone, look(0.5, 0.5, 0, 0), summon("pilot", 0.5, 4.5, ""), "time set 18000");
        shot("h4_pilot_night", 30);
        command("time set 6000");
        shot("h4_pilot", 20);
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.WHIRL, 28);
        shot("h4_whirl");
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.CAST, 16);
        shot("h4_cast_back");
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.CAST, 23);
        shot("h4_cast");
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.SOUND, 20);
        shot("h4_sound_up");
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.SOUND, 28);
        shot("h4_sound");
        rest();
        command(look(-5.0, 4.5, -90, 0));
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.CAST, 23);
        shot("h4_side_cast");
        attack(com.keykeeper.dushi.entity.PilotEntity.class, com.keykeeper.dushi.entity.PilotEntity.SOUND, 28);
        shot("h4_side_sound");
        rest();
        // what lives in the sand and over it
        command(gone, look(0.5, 1.5, 0, 14), summon("sand_crab", -1.5, 4.5, ""), summon("skua", 2.0, 4.5, ""),
                "fill -3 " + (GROUND - 1) + " 3 4 " + (GROUND - 1) + " 6 minecraft:smooth_sandstone");
        shot("h5_buried_and_sitting", 20);
        phase(2);
        shot("h5_up_and_flying", 16);
        attack(com.keykeeper.dushi.entity.SandCrabEntity.class, com.keykeeper.dushi.entity.SandCrabEntity.PINCH, 11);
        shot("h5_pinch");
        attack(com.keykeeper.dushi.entity.SkuaEntity.class, com.keykeeper.dushi.entity.SkuaEntity.STOOP, 14);
        shot("h5_stoop_hangs");
        attack(com.keykeeper.dushi.entity.SkuaEntity.class, com.keykeeper.dushi.entity.SkuaEntity.STOOP, 28);
        shot("h5_stoop_falls");
        rest();
        command(look(-3.5, 4.5, -90, 8));
        shot("h5_side", 16);
        command(gone, "fill -3 " + (GROUND - 1) + " 3 4 " + (GROUND - 1) + " 6 minecraft:stone_bricks");

        // the Helmsman
        command(look(0.5, -1.0, 0, -6), summon("helmsman", 0.5, 6.0, ""), "time set 18000");
        shot("h6_helmsman_night", 30);
        command("time set 6000");
        shot("h6_helmsman", 20);
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SWEEP, 18);
        shot("h6_sweep_drawn");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SWEEP, 26);
        shot("h6_sweep");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SLAM, 24);
        shot("h6_slam_up");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SLAM, 33);
        shot("h6_slam");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.CAST, 22);
        shot("h6_cast_back");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.CAST, 34);
        shot("h6_cast_gone");
        // the anchor in the air, as it flies when he has cast it (frozen: it keeps its way and does not fall)
        command("summon unfading_dawn:thrown_anchor 2.5 " + (GROUND + 3.0) + " 4.0 {NoGravity:1b,Motion:[0.02d,0.014d,0.004d]}");
        shot("h6_anchor_flying", 6);
        command("kill @e[type=unfading_dawn:thrown_anchor]");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.CAST, 64);
        shot("h6_haul");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SHOULDER, 18);
        shot("h6_shoulder");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.BELLOW, 16);
        shot("h6_bellow");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.WHIRL, 35);
        shot("h6_whirl");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.WHIRL, 84);
        shot("h6_giddy");
        rest();
        command(look(-8.0, 6.0, -90, -4));
        shot("h7_helmsman_side", 16);
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SWEEP, 26);
        shot("h7_side_sweep");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SLAM, 24);
        shot("h7_side_slam_up");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.SLAM, 33);
        shot("h7_side_slam");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.CAST, 22);
        shot("h7_side_cast_back");
        attack(com.keykeeper.dushi.entity.HelmsmanEntity.class, com.keykeeper.dushi.entity.HelmsmanEntity.CAST, 64);
        shot("h7_side_haul");
        rest();
        command(look(5.5, 11.0, 140, -4));
        shot("h7_helmsman_back", 16);
        command(gone);

        // the Capsized: a boat on the sand, and then not
        command(look(0.5, -1.0, 0, 6), summon("capsized", 0.5, 6.0, ""), "fill -5 " + (GROUND - 1) + " 1 6 " + (GROUND - 1) + " 11 minecraft:smooth_sandstone");
        shot("h8_boat", 30);
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.RISE, 12);
        shot("h8_rising");
        rest();
        phase(2);
        shot("h8_capsized", 20);
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SNAP, 15);
        shot("h8_snap_drawn");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SNAP, 21);
        shot("h8_snap");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SWEEP, 17);
        shot("h8_sweep_drawn");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SWEEP, 25);
        shot("h8_sweep");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SLAM, 28);
        shot("h8_slam_reared");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SLAM, 42);
        shot("h8_slam");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SPIN, 34);
        shot("h8_spin");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SPIN, 76);
        shot("h8_giddy");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.TUCK, 40);
        shot("h8_tucked");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.TUCK, 75);
        shot("h8_burst");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.BROOD, 19);
        shot("h8_brood");
        rest();
        command(look(-8.0, 6.0, -90, 4));
        shot("h9_capsized_side", 16);
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SNAP, 21);
        shot("h9_side_snap");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SLAM, 28);
        shot("h9_side_slam_reared");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.SLAM, 42);
        shot("h9_side_slam");
        attack(com.keykeeper.dushi.entity.CapsizedEntity.class, com.keykeeper.dushi.entity.CapsizedEntity.BROOD, 19);
        shot("h9_side_brood");
        rest();
        command(look(6.5, 12.0, 135, 8), "time set 18000");
        shot("h9_capsized_back_night", 20);
        command("time set 6000", gone, "fill -5 " + (GROUND - 1) + " 1 6 " + (GROUND - 1) + " 11 minecraft:stone_bricks", clear);

        // the Stubble: the fieldhands, three and three quarters from the front
        command(gone, look(0.5, 0.5, 0, 0), summon("reaper", -3.0, 4.5, ""), summon("mower", 0.0, 4.5, ""), summon("sackman", 3.0, 4.5, ""));
        shot("j1_fieldhands", 20);
        attack(com.keykeeper.dushi.entity.ReaperEntity.class, com.keykeeper.dushi.entity.ReaperEntity.DOUBLE, 10);
        shot("j1_cut_drawn");
        attack(com.keykeeper.dushi.entity.ReaperEntity.class, com.keykeeper.dushi.entity.ReaperEntity.DOUBLE, 14);
        shot("j1_cut");
        attack(com.keykeeper.dushi.entity.ReaperEntity.class, com.keykeeper.dushi.entity.ReaperEntity.LUNGE, 20);
        shot("j1_lunge");
        rest();
        attack(com.keykeeper.dushi.entity.MowerEntity.class, com.keykeeper.dushi.entity.MowerEntity.SWEEP, 19);
        shot("j2_sweep_drawn");
        attack(com.keykeeper.dushi.entity.MowerEntity.class, com.keykeeper.dushi.entity.MowerEntity.SWEEP, 26);
        shot("j2_sweep");
        attack(com.keykeeper.dushi.entity.MowerEntity.class, com.keykeeper.dushi.entity.MowerEntity.CLEAVE, 24);
        shot("j2_cleave_up");
        attack(com.keykeeper.dushi.entity.MowerEntity.class, com.keykeeper.dushi.entity.MowerEntity.CLEAVE, 32);
        shot("j2_cleave");
        rest();
        attack(com.keykeeper.dushi.entity.SackmanEntity.class, com.keykeeper.dushi.entity.SackmanEntity.THROW, 18);
        shot("j3_throw_back");
        attack(com.keykeeper.dushi.entity.SackmanEntity.class, com.keykeeper.dushi.entity.SackmanEntity.THROW, 25);
        shot("j3_thrown");
        attack(com.keykeeper.dushi.entity.SackmanEntity.class, com.keykeeper.dushi.entity.SackmanEntity.CLUB, 23);
        shot("j3_club");
        rest();
        command(look(-6.5, 4.5, -90, 0));
        shot("j3_fieldhands_side", 20);
        attack(com.keykeeper.dushi.entity.MowerEntity.class, com.keykeeper.dushi.entity.MowerEntity.SWEEP, 26);
        shot("j3_side_sweep");
        rest();
        command(look(5.5, 10.0, 150, -2));
        shot("j3_fieldhands_back", 16);
        // the scorched, by day and by night; the sungazer; the stook, standing and walking
        command(gone, look(0.5, 0.5, 0, 0), summon("scorched", -3.0, 4.5, ""), summon("sungazer", 0.0, 4.5, ""), summon("stook", 3.0, 4.5, ""), "time set 18000");
        shot("j4_night", 30);
        command("time set 6000");
        shot("j4_scorched_sungazer_stook", 20);
        phase(2);
        shot("j4_stook_walks", 16);
        attack(com.keykeeper.dushi.entity.ScorchedEntity.class, com.keykeeper.dushi.entity.ScorchedEntity.GRASP, 22);
        shot("j4_grasp");
        attack(com.keykeeper.dushi.entity.ScorchedEntity.class, com.keykeeper.dushi.entity.ScorchedEntity.FLARE, 24);
        shot("j4_flare_gathered");
        attack(com.keykeeper.dushi.entity.ScorchedEntity.class, com.keykeeper.dushi.entity.ScorchedEntity.FLARE, 32);
        shot("j4_flare");
        rest();
        attack(com.keykeeper.dushi.entity.SungazerEntity.class, com.keykeeper.dushi.entity.SungazerEntity.GAZE, 40);
        shot("j5_gaze");
        attack(com.keykeeper.dushi.entity.SungazerEntity.class, com.keykeeper.dushi.entity.SungazerEntity.LASH, 16);
        shot("j5_lash");
        rest();
        attack(com.keykeeper.dushi.entity.StookEntity.class, com.keykeeper.dushi.entity.StookEntity.FALL, 16);
        shot("j5_stook_reared");
        attack(com.keykeeper.dushi.entity.StookEntity.class, com.keykeeper.dushi.entity.StookEntity.FALL, 30);
        shot("j5_stook_fallen");
        attack(com.keykeeper.dushi.entity.StookEntity.class, com.keykeeper.dushi.entity.StookEntity.SHED, 22);
        shot("j5_stook_sheds");
        rest();
        command(look(-6.5, 4.5, -90, 0));
        shot("j5_side", 16);
        attack(com.keykeeper.dushi.entity.SungazerEntity.class, com.keykeeper.dushi.entity.SungazerEntity.GAZE, 40);
        shot("j5_side_gaze");
        rest();
        // the scarecrow: on its stake, and off it
        command(gone, look(0.5, 0.5, 0, 0), summon("scarecrow", -2.0, 4.5, ""), summon("scarecrow", 2.5, 5.5, ""));
        shot("j6_scarecrows_hung", 20);
        phase(2);
        shot("j6_scarecrows_down", 16);
        attack(com.keykeeper.dushi.entity.ScarecrowEntity.class, com.keykeeper.dushi.entity.ScarecrowEntity.TURN, 6);
        shot("j6_turn_drawn");
        attack(com.keykeeper.dushi.entity.ScarecrowEntity.class, com.keykeeper.dushi.entity.ScarecrowEntity.TURN, 12);
        shot("j6_turn");
        attack(com.keykeeper.dushi.entity.ScarecrowEntity.class, com.keykeeper.dushi.entity.ScarecrowEntity.WHIRL, 17);
        shot("j6_whirl");
        rest();
        command(look(-6.0, 4.5, -90, 0));
        shot("j6_scarecrows_side", 16);
        // the Scorched Warden: on its cross, and down, alight
        command(gone, look(0.5, -4.0, 0, -12), summon("scorched_warden", 0.5, 7.0, ""));
        shot("j7_warden", 24);
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.RAKE, 18);
        shot("j7_rake_drawn");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.RAKE, 29);
        shot("j7_rake");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.THRESH, 26);
        shot("j7_thresh_up");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.THRESH, 37);
        shot("j7_thresh");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.ROUND, 40);
        shot("j7_round");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.KINDLE, 40);
        shot("j7_kindle");
        // the shafts of the sun: the wide one that kindles the Warden, and one over a place the sun will strike
        command("summon unfading_dawn:sun_shaft 0.5 " + GROUND + " 7.0 {Width10:50,Rise:1,Strike:400,Life:600}",
                "summon unfading_dawn:sun_shaft -3.5 " + GROUND + " 3.5 {Width10:22,Rise:1,Strike:400,Life:600}");
        shot("j7_sun_shafts", 8);
        command("kill @e[type=unfading_dawn:sun_shaft]");
        rest();
        phase(2);
        command("time set 18000");
        shot("j8_warden_alight_night", 30);
        command("time set 6000");
        shot("j8_warden_alight", 20);
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.FLAIL, 22);
        shot("j8_flail");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.FALL, 22);
        shot("j8_fall_reared");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.FALL, 40);
        shot("j8_fallen");
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.EMBERS, 24);
        shot("j8_embers");
        rest();
        command(look(-9.0, 7.0, -90, -8));
        shot("j8_warden_side", 16);
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.FALL, 40);
        shot("j8_side_fallen");
        rest();
        // the Hollow Miller, with his bar and with the stone; and the stone on its beam
        command(gone, look(0.5, -1.0, 0, -6), summon("hollow_miller", 0.5, 6.0, ""), "summon unfading_dawn:millstone 4.5 " + GROUND + " 6.0");
        shot("j9_miller", 24);
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.SWING, 18);
        shot("j9_swing_drawn");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.SWING, 27);
        shot("j9_swing");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.CLEAVE, 25);
        shot("j9_cleave_up");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.CLEAVE, 34);
        shot("j9_cleave");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.HEAVE, 26);
        shot("j9_heave");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.CHECK, 22);
        shot("j9_check");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.UNSHIP, 40);
        shot("j9_unship");
        rest();
        server(level -> level.getEntitiesOfClass(com.keykeeper.dushi.entity.HollowMillerEntity.class, ARENA).forEach(mob -> mob.showPhase(2)));
        shot("j9_miller_stone", 20);
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.ROLL, 20);
        shot("j9_roll_back");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.ROLL, 50);
        shot("j9_roll");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.DROP, 30);
        shot("j9_drop_up");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.DROP, 40);
        shot("j9_drop");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.SACKS, 23);
        shot("j9_kick");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.LANTERN, 30);
        shot("j9_lantern");
        rest();
        command(look(-6.5, 6.0, -90, -4));
        shot("j9_miller_side", 16);
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.ROLL, 50);
        shot("j9_side_roll");
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.DROP, 40);
        shot("j9_side_drop");
        rest();
        command("kill @e[type=unfading_dawn:millstone]", gone);     // (a stone goes back to its post every tick: it cannot be sent away)

        // the Sky Beneath: by day, where they are not, so as to be seen; and in the dark, which is where they are
        command(gone, look(0.5, 0.5, 0, 0), summon("usher", -2.5, 5.0, ""), summon("stray_shadow", 0.5, 5.5, ""), summon("clockhand", 3.0, 5.0, ""));
        shot("k1_usher_shadow_clockhand", 24);
        command("time set 18000");
        shot("k1_night", 30);
        command("time set 6000");
        attack(com.keykeeper.dushi.entity.UsherEntity.class, com.keykeeper.dushi.entity.UsherEntity.GRASP, 26);
        shot("k1_grasp_open");
        attack(com.keykeeper.dushi.entity.UsherEntity.class, com.keykeeper.dushi.entity.UsherEntity.GRASP, 40);
        shot("k1_grasp_lift");
        attack(com.keykeeper.dushi.entity.UsherEntity.class, com.keykeeper.dushi.entity.UsherEntity.REACH, 22);
        shot("k1_reach_up");
        attack(com.keykeeper.dushi.entity.UsherEntity.class, com.keykeeper.dushi.entity.UsherEntity.REACH, 31);
        shot("k1_reach");
        rest();
        attack(com.keykeeper.dushi.entity.StrayShadowEntity.class, com.keykeeper.dushi.entity.StrayShadowEntity.RISE, 8);
        shot("k1_shadow_rising");
        attack(com.keykeeper.dushi.entity.StrayShadowEntity.class, com.keykeeper.dushi.entity.StrayShadowEntity.RISE, 17);
        shot("k1_shadow_up");
        attack(com.keykeeper.dushi.entity.StrayShadowEntity.class, com.keykeeper.dushi.entity.StrayShadowEntity.RISE, 23);
        shot("k1_shadow_claws");
        attack(com.keykeeper.dushi.entity.StrayShadowEntity.class, com.keykeeper.dushi.entity.StrayShadowEntity.SNATCH, 15);
        shot("k1_shadow_snatch");
        rest();
        attack(com.keykeeper.dushi.entity.ClockhandEntity.class, com.keykeeper.dushi.entity.ClockhandEntity.STAB, 14);
        shot("k1_stab_back");
        attack(com.keykeeper.dushi.entity.ClockhandEntity.class, com.keykeeper.dushi.entity.ClockhandEntity.STAB, 22);
        shot("k1_stab");
        attack(com.keykeeper.dushi.entity.ClockhandEntity.class, com.keykeeper.dushi.entity.ClockhandEntity.SWEEP, 22);
        shot("k1_sweep");
        attack(com.keykeeper.dushi.entity.ClockhandEntity.class, com.keykeeper.dushi.entity.ClockhandEntity.WIND, 20);
        shot("k1_wind");
        rest();
        command(look(-6.5, 5.0, -90, 0));
        shot("k1_side", 16);
        attack(com.keykeeper.dushi.entity.UsherEntity.class, com.keykeeper.dushi.entity.UsherEntity.GRASP, 26);
        shot("k1_side_grasp");
        attack(com.keykeeper.dushi.entity.StrayShadowEntity.class, com.keykeeper.dushi.entity.StrayShadowEntity.RISE, 17);
        shot("k1_side_shadow_up");
        rest();
        // the long-armed (its back to a wall), the handwalker, the deepling waiting and hunting
        command(gone, look(0.5, 0.5, 0, 0), "fill -5 " + GROUND + " 8 -1 " + (GROUND + 3) + " 8 minecraft:deepslate", summon("longarm", -2.5, 7.0, ""),
                summon("handwalker", 0.5, 5.0, ""), summon("deepling", 3.5, 5.0, ""));
        shot("k2_longarm_handwalker_deepling", 24);
        command("time set 18000");
        shot("k2_night", 30);
        command("time set 6000");
        attack(com.keykeeper.dushi.entity.LongarmEntity.class, com.keykeeper.dushi.entity.LongarmEntity.GRAB, 15);
        shot("k2_grab_hands");
        attack(com.keykeeper.dushi.entity.LongarmEntity.class, com.keykeeper.dushi.entity.LongarmEntity.GRAB, 25);
        shot("k2_grab");
        attack(com.keykeeper.dushi.entity.LongarmEntity.class, com.keykeeper.dushi.entity.LongarmEntity.RAKE, 22);
        shot("k2_rake_wide");
        attack(com.keykeeper.dushi.entity.LongarmEntity.class, com.keykeeper.dushi.entity.LongarmEntity.RAKE, 30);
        shot("k2_rake");
        rest();
        attack(com.keykeeper.dushi.entity.HandwalkerEntity.class, com.keykeeper.dushi.entity.HandwalkerEntity.LUNGE, 11);
        shot("k2_reared");
        attack(com.keykeeper.dushi.entity.HandwalkerEntity.class, com.keykeeper.dushi.entity.HandwalkerEntity.LUNGE, 20);
        shot("k2_lunge");
        attack(com.keykeeper.dushi.entity.HandwalkerEntity.class, com.keykeeper.dushi.entity.HandwalkerEntity.WHIP, 13);
        shot("k2_coil");
        attack(com.keykeeper.dushi.entity.HandwalkerEntity.class, com.keykeeper.dushi.entity.HandwalkerEntity.WHIP, 21);
        shot("k2_whip");
        rest();
        phase(2);
        shot("k2_deepling_hunting", 16);
        attack(com.keykeeper.dushi.entity.DeeplingEntity.class, com.keykeeper.dushi.entity.DeeplingEntity.GULP, 14);
        shot("k2_gape");
        attack(com.keykeeper.dushi.entity.DeeplingEntity.class, com.keykeeper.dushi.entity.DeeplingEntity.GULP, 22);
        shot("k2_bite");
        attack(com.keykeeper.dushi.entity.DeeplingEntity.class, com.keykeeper.dushi.entity.DeeplingEntity.GLARE, 32);
        shot("k2_glare");
        rest();
        command(look(-6.5, 5.5, -90, 0));
        shot("k2_side", 16);
        attack(com.keykeeper.dushi.entity.LongarmEntity.class, com.keykeeper.dushi.entity.LongarmEntity.GRAB, 25);
        shot("k2_side_grab");
        attack(com.keykeeper.dushi.entity.HandwalkerEntity.class, com.keykeeper.dushi.entity.HandwalkerEntity.LUNGE, 11);
        shot("k2_side_reared");
        attack(com.keykeeper.dushi.entity.DeeplingEntity.class, com.keykeeper.dushi.entity.DeeplingEntity.GLARE, 32);
        shot("k2_side_glare");
        rest();
        command("fill -5 " + GROUND + " 8 -1 " + (GROUND + 3) + " 8 minecraft:air");
        // the gut: shut, heaving itself forward, reared and come down, its shell open and the arms of its mouth out
        command(gone, look(0.5, -0.5, 0, 0), summon("gut", 0.5, 5.5, ""));
        shot("k3_gut", 24);
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.HEAVE, 26);
        shot("k3_drawn");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.HEAVE, 42);
        shot("k3_heave");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.SLAM, 26);
        shot("k3_reared");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.SLAM, 38);
        shot("k3_down");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.GAPE, 20);
        shot("k3_gape");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.GAPE, 36);
        shot("k3_arms");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.STAGGER, 24);
        shot("k3_stagger");
        rest();
        command(look(-6.0, 5.5, -90, 0));
        shot("k3_gut_side", 16);
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.SLAM, 26);
        shot("k3_side_reared");
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.GAPE, 36);
        shot("k3_side_arms");
        rest();
        command(look(4.5, 10.5, 150, 4));
        shot("k3_gut_back", 16);
        attack(com.keykeeper.dushi.entity.GutEntity.class, com.keykeeper.dushi.entity.GutEntity.GAPE, 36);
        shot("k3_back_arms");
        rest();
        // the Bolt: on its rod, and off it
        command(gone, look(0.5, -5.0, 0, -14), summon("bolt", 0.5, 7.0, ""));
        shot("k4_bolt", 24);
        command("time set 18000");
        shot("k4_bolt_night", 30);
        command("time set 6000");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.TOLL, 24);
        shot("k4_toll");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.WEIGHTS, 20);
        shot("k4_weights");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.GEARS, 14);
        shot("k4_gears");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.HANDS, 30);
        shot("k4_hands");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.BREAK, 30);
        shot("k4_strain");
        rest();
        phase(2);
        shot("k5_bolt_down", 20);
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.STAB, 17);
        shot("k5_stab_back");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.STAB, 26);
        shot("k5_stab");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.SWEEP, 34);
        shot("k5_sweep");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.LEAP, 20);
        shot("k5_crouch");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.LEAP, 36);
        shot("k5_air");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.LEAP, 48);
        shot("k5_crash");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.TOLL, 24);
        shot("k5_toll");
        rest();
        command(look(-9.0, 7.0, -90, -6));
        shot("k5_bolt_side", 16);
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.STAB, 17);
        shot("k5_side_stab_back");
        attack(com.keykeeper.dushi.entity.BoltEntity.class, com.keykeeper.dushi.entity.BoltEntity.STAB, 26);
        shot("k5_side_stab");
        rest();
        // its hall: a wheel as it stands in the wall and one as it runs along the floor, a weight on its chain, the light the hour is struck with
        command(gone, look(0.5, -3.0, 0, -8), "summon unfading_dawn:gear -5.5 " + GROUND + " 8.5 {Kind:0,Size10:15,Speed10:20,Rotation:[90f,0f]}",
                "summon unfading_dawn:gear -1.0 " + GROUND + " 6.0 {Kind:0,Size10:10,Speed10:60,Rotation:[40f,0f]}",
                "summon unfading_dawn:gear 2.5 " + GROUND + " 6.5 {Kind:2,Warning:500,Speed10:40}",
                "summon unfading_dawn:sun_shaft 5.5 " + GROUND + " 7.5 {Width10:17,Rise:1,Strike:400,Life:600,Hue:2}");
        shot("k5_works", 24);
        command("time set 18000");
        shot("k5_works_night", 30);
        command("time set 6000", "kill @e[type=unfading_dawn:gear]", "kill @e[type=unfading_dawn:sun_shaft]");
        // the Coming: a wall behind it with the crack in it. Under its mask it looks out of the crack - the rope with the mask on it, two arms,
        // and what has crept out along the rock; without it all of it is out, on its six arms
        String wall = "fill -14 " + GROUND + " 12 14 " + (GROUND + 17) + " 13 minecraft:deepslate";
        String[] crack = {"fill -3 " + GROUND + " 12 3 " + (GROUND + 4) + " 12 unfading_dawn:under_sky[tone=3]",
                "fill -4 " + (GROUND + 5) + " 12 4 " + (GROUND + 9) + " 12 unfading_dawn:under_sky[tone=3]",
                "fill -2 " + (GROUND + 10) + " 12 2 " + (GROUND + 11) + " 12 unfading_dawn:under_sky[tone=3]",
                "fill -1 " + (GROUND + 12) + " 12 1 " + (GROUND + 12) + " 12 unfading_dawn:under_sky[tone=3]"};
        // (the floor is widened to stand back on - with slabs: nothing of the night comes up on a slab)
        command(gone, "fill -18 " + (GROUND - 1) + " -24 18 " + (GROUND - 1) + " -9 minecraft:stone_brick_slab", "fill -26 " + (GROUND - 1) + " -8 -17 " + (GROUND - 1) + " 26 minecraft:stone_brick_slab",
                look(0.5, -13.0, 0, -14), wall, crack[0], crack[1], crack[2], crack[3],
                summon("coming", 0.5, 10.5, ""));
        shot("k6_coming", 24);
        command("time set 18000");
        shot("k6_coming_night", 30);
        command("time set 6000");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.GAZE, 34);
        shot("k6_gaze");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 30);
        shot("k6_slam_back");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 44);
        shot("k6_slam");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SWEEP, 24);
        shot("k6_sweep_drawn");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SWEEP, 40);
        shot("k6_sweep");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.CRUSH, 20);
        shot("k6_crush_up");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.CRUSH, 30);
        shot("k6_crush");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.REACH, 40);
        shot("k6_reach");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.EMERGE, 40);
        shot("k6_strain");
        rest();
        command(look(-20.0, 3.0, -90, -10));
        shot("k6_coming_side", 16);
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.GAZE, 34);
        shot("k6_side_gaze");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 30);
        shot("k6_side_slam_back");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 44);
        shot("k6_side_slam");
        rest();
        command(look(6.0, -2.0, 25, -30));
        shot("k6_coming_from_below", 16);
        // the mask goes, and it comes out: both hands thrown out into the hall, the knot dragged out of the crack, and it stands up
        command(look(0.5, -13.0, 0, -14));
        phase(2);
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.EMERGE, com.keykeeper.dushi.entity.ComingEntity.EMERGE_BREAK + 14);
        shot("k6_out_grip");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.EMERGE, com.keykeeper.dushi.entity.ComingEntity.EMERGE_BREAK + 38);
        shot("k6_out_heave");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.EMERGE, com.keykeeper.dushi.entity.ComingEntity.EMERGE_BREAK + 76);
        shot("k6_out_roar");
        rest();
        command(look(0.5, -19.0, 0, -22));
        shot("k7_bare", 20);
        command("time set 18000");
        shot("k7_bare_night", 30);
        command("time set 6000");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.GAZE, 34);
        shot("k7_gaze");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 30);
        shot("k7_slam_back");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 44);
        shot("k7_slam");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SWEEP, 24);
        shot("k7_sweep_drawn");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SWEEP, 40);
        shot("k7_sweep");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.CRUSH, 20);
        shot("k7_crush_up");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.CRUSH, 30);
        shot("k7_crush");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.REACH, 40);
        shot("k7_reach");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.PULL, 60);
        shot("k7_pull");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.PULL, 94);
        shot("k7_bite");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.RAIN, 50);
        shot("k7_rain");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.GLARE, 70);
        shot("k7_glare");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.STAMP, 16);
        shot("k7_stamp_up");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.STAMP, 30);
        shot("k7_stamp");
        rest();
        command(look(4.0, 2.0, 20, -50));
        shot("k7_bare_from_below", 16);
        command(look(-24.0, 8.0, -90, -16));
        shot("k7_bare_side", 16);
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.GAZE, 34);
        shot("k7_side_gaze");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.SLAM, 44);
        shot("k7_side_slam");
        attack(com.keykeeper.dushi.entity.ComingEntity.class, com.keykeeper.dushi.entity.ComingEntity.STAMP, 30);
        shot("k7_side_stamp");
        rest();
        command(look(13.0, -8.0, 33, -22));
        shot("k7_bare_aslant", 16);
        // the eyes that open in the rock when it is out: the great one in the crack it left, lesser ones in the rock round about
        command(gone, look(0.5, -9.0, 0, -18), wall, crack[0], crack[1], crack[2], crack[3],
                "summon unfading_dawn:wall_eye 0.5 " + (GROUND + 6.7) + " 11.92 {Great:1b,Rotation:[180f,0f]}",
                "summon unfading_dawn:wall_eye -7.5 " + (GROUND + 4.5) + " 11.94 {Size10:13,Roll:-14,Rotation:[180f,0f]}",
                "summon unfading_dawn:wall_eye -10.5 " + (GROUND + 9.5) + " 11.94 {Size10:17,Roll:20,Rotation:[180f,0f]}",
                "summon unfading_dawn:wall_eye 7.5 " + (GROUND + 8.5) + " 11.94 {Size10:15,Roll:8,Rotation:[180f,0f]}",
                "summon unfading_dawn:wall_eye 10.5 " + (GROUND + 3.5) + " 11.94 {Size10:12,Roll:-25,Rotation:[180f,0f]}");
        shot("k7_eyes", 40);
        command("time set 18000");
        shot("k7_eyes_night", 30);
        command(look(-9.0, 2.0, -40, -20));
        shot("k7_eyes_aslant_night", 16);
        // the rays: from the great eye, from a lesser one, and one straight down out of the sky - each the beam of a beacon in its sheath of light
        command("time set 6000", look(0.5, -9.0, 0, -12),
                "summon unfading_dawn:sun_shaft -4.5 " + GROUND + " 2.0 {Width10:17,Rise:1,Strike:400,Life:600,Hue:1,FromX10:50,FromY10:67,FromZ10:99}",
                "summon unfading_dawn:sun_shaft 5.5 " + GROUND + " 4.0 {Width10:17,Rise:1,Strike:400,Life:600,Hue:1,FromX10:20,FromY10:85,FromZ10:79}",
                "summon unfading_dawn:sun_shaft 0.5 " + GROUND + " -1.0 {Width10:17,Rise:1,Strike:400,Life:600,Hue:1}",
                "summon unfading_dawn:sun_shaft -9.5 " + GROUND + " 5.0 {Width10:6,Rise:1,Strike:400,Life:600,Hue:1,FromX10:100,FromY10:67,FromZ10:69}");
        shot("k7_rays", 30);
        command("time set 18000");
        shot("k7_rays_night", 30);
        command(look(-12.0, 1.0, -60, -14));
        shot("k7_rays_aslant_night", 16);
        command("time set 6000", "kill @e[type=unfading_dawn:sun_shaft]", "kill @e[type=unfading_dawn:wall_eye]");
        // what it reaches with: the hole with its fingers, the arm up out of it
        command(gone, look(0.5, -3.0, 0, -12), "fill -14 " + GROUND + " 12 14 " + (GROUND + 17) + " 13 minecraft:air",
                "fill -16 " + GROUND + " 12 16 " + (GROUND + 9) + " 12 minecraft:deepslate_bricks",
                "summon unfading_dawn:tendril -3.5 " + GROUND + " 7.0 {Warning:600}", "summon unfading_dawn:tendril 0.5 " + GROUND + " 8.0 {Warning:2,Yaw:150}");
        shot("k7_tendril", 40);
        command("time set 18000");
        shot("k7_tendril_night", 30);
        command("time set 6000", "kill @e[type=unfading_dawn:tendril]", "fill -18 " + (GROUND - 1) + " -24 18 " + (GROUND - 1) + " -9 minecraft:air",
                "fill -26 " + (GROUND - 1) + " -8 -17 " + (GROUND - 1) + " 26 minecraft:air");
        // the light it strikes with, and the sky and the water of the place: every tone of the sky in a wall, from overhead down to the horizon
        command(gone, look(0.5, -3.0, 0, -8), "fill -8 " + (GROUND - 1) + " 0 8 " + (GROUND - 1) + " 10 minecraft:black_concrete",
                "fill -8 " + GROUND + " 0 8 " + GROUND + " 10 unfading_dawn:night_shallows");
        for (int tone = 0; tone < com.keykeeper.dushi.block.UnderSkyBlock.TONES; tone++) {
            command("fill -8 " + (GROUND + 11 - tone) + " 11 8 " + (GROUND + 11 - tone) + " 11 unfading_dawn:under_sky[tone=" + tone + "]");
        }
        command("fill -8 " + (GROUND + 12) + " 2 8 " + (GROUND + 12) + " 11 unfading_dawn:under_sky[tone=0]",
                "summon unfading_dawn:sun_shaft 3.5 " + GROUND + " 6.5 {Width10:17,Rise:1,Strike:400,Life:600,Hue:1}",
                "summon unfading_dawn:sun_shaft -3.5 " + GROUND + " 8.5 {Width10:17,Rise:1,Strike:400,Life:600,Hue:1}");
        shot("k8_sky_and_water", 16);
        command("time set 18000");
        shot("k8_sky_and_water_night", 30);
        command(look(0.5, 6.0, 0, -80));
        shot("k8_sky_overhead_night", 16);
        command("time set 6000", "kill @e[type=unfading_dawn:sun_shaft]", "fill -8 " + GROUND + " 0 8 " + (GROUND + 12) + " 11 minecraft:air",
                "fill -16 " + (GROUND - 1) + " -8 16 " + (GROUND - 1) + " 26 minecraft:stone_bricks",
                "fill -16 " + GROUND + " 12 16 " + (GROUND + 9) + " 12 minecraft:deepslate_bricks", gone);

        // 5. every item of the mod as a picture in the air
        List<String> items = new ArrayList<>();
        Dushi.ITEMS.getEntries().forEach(entry -> items.add(entry.getId().toString()));
        List<String> displays = new ArrayList<>();
        int columns = 15;
        for (int i = 0; i < items.size(); i++) {
            double x = 0.5 + 4.9 - (i % columns) * 0.7;
            double y = GROUND + 5.4 - (i / columns) * 0.7;
            displays.add("summon minecraft:item_display " + x + " " + y + " 5 {item:{id:\"" + items.get(i) + "\"},item_display:\"gui\",billboard:\"center\","
                    + "transformation:{translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],scale:[0.62f,0.62f,0.62f],right_rotation:[0f,0f,0f,1f]}}");
        }
        command(gone, clear, look(0.5, 0.5, 0, -12));
        command(displays.toArray(String[]::new));
        shot("22_items", 40);

        // 6. the blocks
        command(clear, "setblock -1 " + GROUND + " 4 unfading_dawn:hearth[lit=true]", "setblock 1 " + GROUND + " 4 unfading_dawn:hearth[lit=false]",
                "fill 3 " + GROUND + " 4 4 " + (GROUND + 2) + " 4 unfading_dawn:fog_gate[axis=x]", look(0.5, 1.0, 0, 18));
        shot("23_blocks", 40);
        command("time set 18000");
        shot("24_blocks_night", 20);
        command("time set 6000", "fill -1 " + GROUND + " 4 4 " + (GROUND + 2) + " 4 minecraft:air");

        // 7. a survivor with sword and shield: the HUD, then from outside, then blocking
        command("gamemode survival @p", "item replace entity @p weapon.mainhand with unfading_dawn:longsword",
                "item replace entity @p weapon.offhand with unfading_dawn:guard_shield", "item replace entity @p hotbar.1 with unfading_dawn:warmth_flask",
                "item replace entity @p hotbar.2 with unfading_dawn:great_key", "item replace entity @p hotbar.3 with unfading_dawn:scholar_staff",
                look(0.5, 4.5, 0, 8));
        player(player -> {
            PlayerSoul soul = PlayerSoul.of(player);
            soul.souls = 1234;
            soul.stamina = 55.0F;
            soul.regenPause = 400;
            soul.charm = com.keykeeper.dushi.Charm.ASH_KNOT.id;
            player.syncData(Dushi.PLAYER_SOUL);
        });
        client(() -> SoulsHud.showBanner("banner.unfading_dawn.hearth_lit", 1));
        shot("25_first_person_hud", 20);
        player(player -> {
            PlayerSoul.of(player).regenPause = 0;
            player.syncData(Dushi.PLAYER_SOUL);
        });
        pause(90);
        camera(CameraType.THIRD_PERSON_FRONT);
        shot("26_player_front");
        camera(CameraType.THIRD_PERSON_BACK);
        shot("27_player_back");
        client(() -> Minecraft.getInstance().options.keyUse.setDown(true));
        shot("28_blocking_back", 20);
        camera(CameraType.THIRD_PERSON_FRONT);
        shot("29_blocking_front");
        camera(CameraType.FIRST_PERSON);
        shot("30_blocking_first_person");
        client(() -> Minecraft.getInstance().options.keyUse.setDown(false));
        for (String[] set : new String[][] {{"great_key", "tower_shield"}, {"rust_greatsword", "round_shield"}, {"scholar_staff", "soul_shard"},
                {"battle_axe", "plank_shield"}, {"short_bow", "prayer_beads"}, {"bear_spear", "guard_shield"}, {"great_candle", "vigil_staff"},
                {"waker_mallet", "round_shield"}, {"stone_hammer", "carver_buckler"}, {"fish_knife", "scale_shield"}, {"longsword", "waker_board"},
                {"cargo_hook", "round_shield"}, {"harpoon", "guard_shield"}, {"oar", "plank_shield"}, {"lead_line", "carver_buckler"},
                {"ship_anchor", "tower_shield"}, {"capsized_claw", "scale_shield"},
                {"reaper_sickle", "kiln_door"}, {"scythe", "round_shield"}, {"thresh_flail", "millstone_shield"}, {"warden_pole", "kiln_door"},
                {"minute_hand", "dial_shield"}, {"usher_nail", "shell_shield"}, {"bolt_bob", "rudder_shield"}, {"sabre", "pillory_shield"}, {"fish_spear", "scale_shield"},
                {"measuring_rod", "weeping_bough"}, {"dusk_wand", "hand_bell"}, {"wax_palm", "kiln_mitten"}}) {
            command("item replace entity @p weapon.mainhand with unfading_dawn:" + set[0], "item replace entity @p weapon.offhand with unfading_dawn:" + set[1]);
            camera(CameraType.THIRD_PERSON_FRONT);
            shot("31_held_" + set[0] + "_front", 20);
            camera(CameraType.FIRST_PERSON);
            shot("32_held_" + set[0] + "_first_person", 10);
        }
        command("item replace entity @p weapon.offhand with unfading_dawn:tower_shield");
        client(() -> Minecraft.getInstance().options.keyUse.setDown(true));
        shot("32_tower_shield_blocking_first_person", 20);
        camera(CameraType.THIRD_PERSON_FRONT);
        shot("32_tower_shield_blocking_front");
        client(() -> Minecraft.getInstance().options.keyUse.setDown(false));

        // 7b. the suits of armour on the player, and what the tooltips say about gear the mod did not make
        client(() -> Minecraft.getInstance().options.keyUse.setDown(false));
        for (ArmorSet set : ArmorSet.values()) {
            command("item replace entity @p weapon.mainhand with minecraft:air", "item replace entity @p weapon.offhand with minecraft:air",
                    "item replace entity @p armor.head with unfading_dawn:" + set.names[0], "item replace entity @p armor.chest with unfading_dawn:" + set.names[1],
                    "item replace entity @p armor.legs with unfading_dawn:" + set.names[2], "item replace entity @p armor.feet with unfading_dawn:" + set.names[3],
                    look(0.5, 4.5, 0, 8));
            camera(CameraType.THIRD_PERSON_FRONT);
            shot("31_armour_" + set.id + "_front", 20);
            camera(CameraType.THIRD_PERSON_BACK);
            shot("31_armour_" + set.id + "_back", 10);
        }
        // the mask of the Coming, which is worn as the thing it is: over the coat of those who wound the clock
        command("item replace entity @p armor.head with unfading_dawn:coming_mask", "item replace entity @p armor.chest with unfading_dawn:winder_coat",
                "item replace entity @p armor.legs with unfading_dawn:winder_breeches", "item replace entity @p armor.feet with unfading_dawn:winder_boots");
        camera(CameraType.THIRD_PERSON_FRONT);
        shot("31_mask_front", 20);
        camera(CameraType.THIRD_PERSON_BACK);
        shot("31_mask_back", 10);
        camera(CameraType.FIRST_PERSON);
        command("summon unfading_dawn:wave 0.5 " + GROUND + " 9.5", "summon unfading_dawn:sun_shaft -3.5 " + (GROUND + 2) + " 11.5 {Width10:3,Rise:1,Strike:400,Life:600,Hue:1,FromX10:60,FromY10:0,FromZ10:-60}");
        shot("31_spells_wave_and_ray", 30);
        command("kill @e[type=unfading_dawn:wave]", "kill @e[type=unfading_dawn:sun_shaft]");
        client(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            for (ItemStack stack : new ItemStack[] {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.BOW),
                    new ItemStack(Items.SHIELD), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(ArmorSet.GUARD.piece(1)),
                    new ItemStack(ArmorSet.CHAPLAIN.piece(0)), new ItemStack(Dushi.FLASK_SHARD.get()), new ItemStack(Dushi.LONGSWORD.get()),
                    new ItemStack(Dushi.QUARRY_KEY.get()), new ItemStack(Dushi.MOTHER_SOUL.get()), new ItemStack(Dushi.BOLT_BOB.get())}) {
                StringBuilder text = new StringBuilder();
                for (Component line : stack.getTooltipLines(Item.TooltipContext.EMPTY, player, TooltipFlag.NORMAL)) {
                    text.append(" | ").append(line.getString());
                }
                say("tooltip" + text);
            }
            say("burden in " + ArmorSet.CHAPLAIN.id + ": " + Gear.load(player) + "/" + Gear.maxLoad(PlayerSoul.of(player)) + " " + Gear.burden(player).id);
        });
        command("item replace entity @p armor.head with minecraft:netherite_helmet", "item replace entity @p armor.chest with minecraft:netherite_chestplate",
                "item replace entity @p armor.legs with minecraft:netherite_leggings", "item replace entity @p armor.feet with minecraft:netherite_boots",
                "item replace entity @p weapon.mainhand with unfading_dawn:great_key", "item replace entity @p weapon.offhand with unfading_dawn:tower_shield");
        pause(10);
        client(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            say("burden in netherite with the great key and the tower shield: " + Gear.load(player) + "/" + Gear.maxLoad(PlayerSoul.of(player)) + " "
                    + Gear.burden(player).id);
        });
        command("item replace entity @p armor.head with unfading_dawn:guard_hat", "item replace entity @p armor.chest with unfading_dawn:guard_hauberk",
                "item replace entity @p armor.legs with unfading_dawn:guard_leggings", "item replace entity @p armor.feet with unfading_dawn:guard_boots",
                "item replace entity @p weapon.mainhand with unfading_dawn:longsword", "item replace entity @p weapon.offhand with unfading_dawn:guard_shield");

        // 8. the roll, by the real key: how far it carries, and that the player stands up again afterwards
        camera(CameraType.THIRD_PERSON_BACK);
        command(look(0.5, 0.5, 0, 0));
        pause(20);
        double[] start = new double[3];
        client(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            start[0] = player.getX();
            start[1] = player.getZ();
            start[2] = PlayerSoul.of(player).stamina;
            Minecraft.getInstance().options.keyUp.setDown(true);
        });
        pause(2);
        client(() -> KeyMapping.click(DushiClient.ROLL_KEY.getKey()));
        pause(3);
        client(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            say("roll, 4 ticks in: pose=" + player.getPose() + " rollTicks=" + PlayerSoul.of(player).rollTicks);
            Minecraft.getInstance().options.keyUp.setDown(false);
        });
        shot("35_roll", 1);
        pause(30);
        client(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            PlayerSoul soul = PlayerSoul.of(player);
            say("roll: moved " + String.format("%.2f", Math.hypot(player.getX() - start[0], player.getZ() - start[1])) + " blocks, pose=" + player.getPose()
                    + " forced=" + player.getForcedPose() + " rollTicks=" + soul.rollTicks + " stamina " + start[2] + " -> " + soul.stamina);
        });
        player(player -> say("roll, server side: pose=" + player.getPose() + " forced=" + player.getForcedPose()
                + " rollTicks=" + PlayerSoul.of(player).rollTicks));

        // 9. the screens
        camera(CameraType.FIRST_PERSON);
        client(() -> Minecraft.getInstance().gui.setScreen(new HearthScreen()));
        shot("33_hearth_screen");
        client(() -> Minecraft.getInstance().gui.setScreen(shop(Shop.KEYKEEPER, false)));
        shot("34_shop_screen");
        for (String thing : List.of("quarry_key", "mother_soul", "pillory_shield", "bolt_bob", "guard_hat", "bog_heart")) {
            client(() -> Minecraft.getInstance().gui.setScreen(told(thing)));
            shot("35_told_" + thing);
        }
        client(() -> Minecraft.getInstance().gui.setScreen(null));
        pause(5);

        // 10. dying: the title, the souls left behind as a stain, and getting them back
        command(look(0.5, 0.5, 0, 10));
        player(player -> {
            PlayerSoul.of(player).souls = 777;
            player.syncData(Dushi.PLAYER_SOUL);
        });
        command("kill @p");
        shot("36_death_screen", 50);
        client(() -> {
            Minecraft.getInstance().player.respawn();
            Minecraft.getInstance().gui.setScreen(null);
        });
        pause(40);
        command("gamemode survival @p", look(0.5, -3.5, 0, 15));
        shot("37_soul_stain", 30);
        client(() -> {
            PlayerSoul soul = PlayerSoul.of(Minecraft.getInstance().player);
            LocalPlayer player = Minecraft.getInstance().player;
            say("after death: souls=" + soul.souls + " lost=" + soul.lostSouls + " main hand=" + player.getMainHandItem().getItem()
                    + " off hand=" + player.getOffhandItem().getItem() + " flask=" + player.getInventory().getItem(1).getItem());
        });
        command(look(0.5, 0.5, 0, 15));
        pause(30);
        client(() -> {
            PlayerSoul soul = PlayerSoul.of(Minecraft.getInstance().player);
            say("after walking into the stain: souls=" + soul.souls + " lost=" + soul.lostSouls);
        });
        shot("38_souls_back", 5);

        // 10a. what the lords do only against several: the blows that go all the way round
        command(gone, look(-4.0, 0.5, -30, -4), summon("overseer", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.OverseerEntity.class, com.keykeeper.dushi.entity.OverseerEntity.LANTERN, 24);
        shot("39_crowd_overseer_drawn");
        attack(com.keykeeper.dushi.entity.OverseerEntity.class, com.keykeeper.dushi.entity.OverseerEntity.LANTERN, 29);
        shot("39_crowd_overseer_quarter");
        attack(com.keykeeper.dushi.entity.OverseerEntity.class, com.keykeeper.dushi.entity.OverseerEntity.LANTERN, 32);
        shot("39_crowd_overseer_half");
        attack(com.keykeeper.dushi.entity.OverseerEntity.class, com.keykeeper.dushi.entity.OverseerEntity.LANTERN, 40);
        shot("39_crowd_overseer_round");
        command(gone, look(-4.0, 0.5, -30, -4), summon("gravedigger", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.GravediggerEntity.class, com.keykeeper.dushi.entity.GravediggerEntity.SPADE, 32);
        shot("39_crowd_gravedigger_half");
        command(gone, look(-4.0, 0.5, -30, -4), summon("taskmaster", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.TaskmasterEntity.class, com.keykeeper.dushi.entity.TaskmasterEntity.STAR, 35);
        shot("39_crowd_taskmaster_struck");
        command(gone, look(-4.0, 0.5, -30, -4), summon("stone_eater", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.THRASH, 22);
        shot("39_crowd_stone_eater_drawn");
        attack(com.keykeeper.dushi.entity.StoneEaterEntity.class, com.keykeeper.dushi.entity.StoneEaterEntity.THRASH, 30);
        shot("39_crowd_stone_eater_half");
        command(gone, look(-4.0, 0.5, -30, -4), summon("old_lanky", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.OldLankyEntity.class, com.keykeeper.dushi.entity.OldLankyEntity.REEL, 35);
        shot("39_crowd_old_lanky_half");
        command(gone, look(-4.0, 0.5, -30, -4), summon("first_hewn", 0.5, 8.0, ",Phase:2"), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.FirstHewnEntity.class, com.keykeeper.dushi.entity.FirstHewnEntity.QUAKE, 31);
        shot("39_crowd_first_hewn_struck");
        command(gone, look(-4.0, 0.5, -30, -4), summon("elder", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.ElderEntity.class, com.keykeeper.dushi.entity.ElderEntity.WAX_RING, 20);
        shot("39_crowd_elder_half");
        command(gone, look(-4.0, 0.5, -30, -4), summon("scorched_warden", 0.5, 8.0, ",Phase:2"), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.ScorchedWardenEntity.class, com.keykeeper.dushi.entity.ScorchedWardenEntity.FLARE, 27);
        shot("39_crowd_scorched_warden_struck");
        command(gone, look(-4.0, 0.5, -30, -4), summon("hollow_miller", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.HollowMillerEntity.class, com.keykeeper.dushi.entity.HollowMillerEntity.ROUND, 36);
        shot("39_crowd_hollow_miller_half");
        command(gone, look(-4.0, 0.5, -30, -4), summon("wallower", 0.5, 8.0, ""), "time set 6000");
        pause(20);
        attack(com.keykeeper.dushi.entity.WallowerEntity.class, com.keykeeper.dushi.entity.WallowerEntity.THRASH, 33);
        shot("39_crowd_wallower_half");
        rest();

        // 10b. playing together: what one who lies, raises, or watches is shown (there is nobody to play with here: the client is
        // only told so), and a heap of ash the player has taken the shard from beside one they have not
        command(gone, "gamemode survival @p", look(0.5, 0.5, 0, 10), "clear @p", "item replace entity @p armor.chest with unfading_dawn:guard_hauberk");
        camera(CameraType.THIRD_PERSON_BACK);
        together(soul -> soul.down = 430);
        shot("39_coop_lying", 1);
        together(soul -> {
            soul.down = 430;
            soul.lift = 50;
        });
        shot("39_coop_raised", 1);
        camera(CameraType.FIRST_PERSON);
        together(soul -> soul.helping = 30);
        shot("39_coop_raising", 1);
        together(soul -> soul.fallen = true);
        shot("39_coop_watching", 1);
        command(look(0.5, 0.5, 0, 35), "setblock -1 " + GROUND + " 3 unfading_dawn:shard_heap", "setblock 1 " + GROUND + " 3 unfading_dawn:shard_heap");
        pause(20);
        player(player -> {
            BlockPos heap = new BlockPos(1, GROUND, 3);
            player.level().getBlockState(heap).useWithoutItem(player.level(), player, new net.minecraft.world.phys.BlockHitResult(
                    net.minecraft.world.phys.Vec3.atCenterOf(heap), net.minecraft.core.Direction.UP, heap, false));
        });
        shot("39_shard_taken_and_not", 30);
        command("setblock -1 " + GROUND + " 3 minecraft:air", "setblock 1 " + GROUND + " 3 minecraft:air");

        // 11. the buildings, found in the world as it was generated
        command("gamemode creative @p", "time set 6000");
        building("outpost", 40);
        view("40_outpost_front", 6, 6, 26, 6, 4, 8);
        view("41_outpost_hearth", 12, 5, -6, 6, 1, 3);
        view("42_outpost_inside", 6, 2, 10, 5, 2, 6);
        building("stockade", 43);
        view("43_stockade_from_south", 36, 24, 80, 22, 2, 30);
        view("44_stockade_gate", 23, 9, 70, 22, 3, 56);
        view("45_stockade_keeper_room", 16.5, 2.6, 51.5, 10, 1.5, 53.5);
        view("46_stockade_yard", 22.5, 4, 48, 22, 3, 20);
        view("47_stockade_cells", 10.5, 2.6, 42, 8, 2, 24);
        view("48_stockade_roof", 12, 8, 43, 6, 6, 22);
        view("49_stockade_hall", 22.5, 3, 14.5, 22, 4, 4);
        view("50_stockade_chapel", 36.5, 3, 44, 36.5, 4, 24);
        view("51_stockade_from_above", 22, 60, 60, 22, 0, 26);
        player(player -> {
            int marks = MobMarkBlockEntity.resetAround((ServerLevel) player.level(), player.blockPosition(), 96);
            say("rest near the stockade: " + marks + " marks reset");
        });
    }

    /** The piece of the building the views are taken of, or null if none was found. */
    private static PlanPiece piece;

    /** Finds the nearest building of the kind in the world and stands the player next to it. */
    private static void building(String name, int number) {
        server(level -> {
            piece = null;
            ServerPlayer player = level.players().get(0);
            Holder<Structure> structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
                    .getOrThrow(ResourceKey.create(Registries.STRUCTURE, Dushi.id(name)));
            var nearest = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), BlockPos.ZERO, 100, false);
            if (nearest == null) {
                say(name + ": none within 100 chunks");
                return;
            }
            BlockPos at = nearest.getFirst();
            StructureStart start = level.structureManager().getStartForStructure(structure.value(), level.getChunk(at.getX() >> 4, at.getZ() >> 4));
            if (start == null || !start.isValid()) {
                say(name + ": located at " + at.toShortString() + " but there is no start");
                return;
            }
            piece = (PlanPiece) start.getPieces().get(0);
            say(name + ": found at " + piece.origin().toShortString() + " turned " + piece.rotation().getSerializedName());
            player.connection.teleport(piece.origin().getX() + 0.5, piece.origin().getY() + 30.0, piece.origin().getZ() + 0.5, 0.0F, 60.0F);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        });
        // the land round it has to be made and drawn before the first picture; drawing is slow here
        pause(500);
    }

    /** A picture taken from one cell of the building's plan, looking at another. */
    private static void view(String name, double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        server(level -> {
            if (piece == null) {
                return;
            }
            Plan plan = Plan.get(piece.planName());
            Vec3 from = turned(plan, fromX, fromY, fromZ);
            Vec3 to = turned(plan, toX, toY, toZ);
            double dx = to.x - from.x;
            double dy = to.y - from.y;
            double dz = to.z - from.z;
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
            ServerPlayer player = level.players().get(0);
            // the eyes are 1.62 above the feet
            player.connection.teleport(from.x, from.y - 1.62, from.z, yaw, pitch);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        });
        shot(name, 50);
    }

    /** A point given in the plan's own coordinates (y = 1 is where feet stand), where it is in the world. */
    private static Vec3 turned(Plan plan, double x, double y, double z) {
        BlockPos corner = PlanPiece.toWorld(plan, piece.origin(), piece.rotation(), 0, plan.originY, 0);
        BlockPos along = PlanPiece.toWorld(plan, piece.origin(), piece.rotation(), 1, plan.originY, 0);
        BlockPos across = PlanPiece.toWorld(plan, piece.origin(), piece.rotation(), 0, plan.originY, 1);
        double wx = corner.getX() + 0.5 + (along.getX() - corner.getX()) * x + (across.getX() - corner.getX()) * z;
        double wz = corner.getZ() + 0.5 + (along.getZ() - corner.getZ()) * x + (across.getZ() - corner.getZ()) * z;
        return new Vec3(wx, corner.getY() + y - 1.0, wz);
    }

    private static void camera(CameraType type) {
        client(() -> Minecraft.getInstance().options.setCameraType(type));
    }
}
