package com.keykeeper.dushi.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.keykeeper.dushi.Clock;
import com.keykeeper.dushi.ClockState;
import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.entity.SoulsMob;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Only runs in the automated build, when DUSHI_MAPTEST names a file of views (written by tools/gen_map.py): opens the saved
 * world of the map the way a player would, reports how a newcomer starts in it, then flies to every view and takes a picture.
 */
@EventBusSubscriber(modid = Dushi.MODID, value = Dist.CLIENT)
public final class MapSelfTest {
    private static final String VIEWS = System.getenv("DUSHI_MAPTEST");
    private static final String WORLD = "High_Stockade";
    /** What to photograph: empty for everything, or words of {@code .ci/mapshots} - a place ("depths", "borough", "lords") or the beginning of a view's name. */
    private static final String ONLY = System.getenv("DUSHI_MAPONLY") == null ? "" : System.getenv("DUSHI_MAPONLY").trim();
    private static final String[] PLACED = {"quarry", "mire", "firwood", "skete", "shore", "stubble", "depths", "ways", "near_the", "after_the", "clock"};

    /** The same sorting as the sheets' (tools/ci_sheets.py): a view without a place's word is the borough's or the stockade's by its number. */
    private static boolean wanted(String name, int number) {
        if (ONLY.isEmpty()) {
            return true;
        }
        boolean placed = false;
        for (String word : PLACED) {
            placed |= name.startsWith(word);
        }
        for (String word : ONLY.split("[\\s,]+")) {
            String prefixes = switch (word) {
                case "firwood" -> "firwood skete";
                case "wharf" -> "shore";
                case "lords" -> "near_the after_the";
                default -> word;
            };
            if (word.equals("borough") && !placed && number < 26 || word.equals("stockade") && !placed && number >= 26 && number < 190) {
                return true;
            }
            for (String prefix : prefixes.split(" ")) {
                if (!prefix.isEmpty() && name.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    private record View(String name, double x, double y, double z, double toX, double toY, double toZ) {}

    private static int stage;
    private static int wait;
    private static int waited;
    private static int next;
    private static int clockWaited;
    private static final List<View> LIST = new ArrayList<>();
    /** How many of them the test has rested at, when it goes to every one. */
    private static int resting;
    /** The hearths of the map, by name: the test rests at two of them and travels from one to the other, and then at every one. */
    private static final java.util.Map<String, BlockPos> HEARTHS = new java.util.LinkedHashMap<>();

    private MapSelfTest() {}

    private static void say(String text) {
        System.out.println("DUSHI MAPTEST " + text);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (VIEWS == null || stage < 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        try {
            tick(minecraft);
        } catch (RuntimeException | IOException e) {
            say("FAILED at stage " + stage + ": " + e);
            e.printStackTrace(System.out);
            stage = -1;
            minecraft.stop();
        }
    }

    private static void tick(Minecraft minecraft) throws IOException {
        if (wait > 0) {
            wait--;
            return;
        }
        waited++;
        Screen screen = minecraft.gui.screen();
        switch (stage) {
            case 0 -> {
                if (screen != null && minecraft.isGameLoadFinished() && minecraft.gui.overlay() == null && waited > (ONLY.equals("pano") ? 120 : 40)) {
                    for (String line : Files.readAllLines(Path.of(VIEWS))) {
                        String[] p = line.trim().split("\\s+");
                        if (p[0].equals("do") || p[0].equals("look")) {
                            LIST.add(new View(line.trim(), 0, 0, 0, 0, 0, 0));       // ("do": a command of the game, map/menu.txt lights its hearth so; "look": one of the screens, see stage 31)
                            continue;
                        }
                        if (p.length == 2 && p[0].equals("time")) {
                            LIST.add(new View("time", Double.parseDouble(p[1]), 0, 0, 0, 0, 0));
                        } else if (p.length == 5 && p[0].equals("hearth")) {
                            HEARTHS.put(p[1], BlockPos.containing(Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4])));
                        } else if (p.length == 4 && p[0].equals("gate")) {
                            LIST.add(new View("gate", Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), 0, 0, 0));
                        } else if (p.length == 5 && p[0].equals("kill")) {
                            LIST.add(new View("kill " + p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]), 0, 0, 0));
                        } else if (p.length == 7) {
                            LIST.add(new View(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                                    Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6])));
                        }
                    }
                    if (minecraft.options.languageCode.startsWith("ru") || !ONLY.isEmpty()) {
                        shot(minecraft, "m00_menu");
                    }
                    say("menu reached, " + LIST.size() + " views, opening " + WORLD);
                    minecraft.options.pauseOnLostFocus = false;
                    minecraft.options.guiScale().set(2);
                    minecraft.options.tutorialStep = TutorialSteps.NONE;
                    minecraft.getTutorial().setStep(TutorialSteps.NONE);
                    minecraft.options.renderDistance().set(20);
                    minecraft.options.simulationDistance().set(8);
                    minecraft.getWindow().setWindowed(1280, 720);
                    minecraft.createWorldOpenFlows().openWorld(WORLD, () -> say("opening was cancelled"));
                    stage = 1;
                    waited = 0;
                } else if (waited > 2400) {
                    throw new IllegalStateException("never reached the title screen; screen is " + screen);
                }
            }
            case 1 -> {
                if (minecraft.player != null && minecraft.level != null && minecraft.getSingleplayerServer() != null && screen == null) {
                    MinecraftServer server = minecraft.getSingleplayerServer();
                    say("the world is called \"" + server.getWorldData().getLevelName() + "\"");
                    say("in the world: a newcomer plays " + minecraft.gameMode.getPlayerMode() + " at " + minecraft.player.blockPosition().toShortString()
                            + " looking " + Math.round(minecraft.player.getYRot()) + ", health " + minecraft.player.getHealth() + ", time "
                            + minecraft.level.getDefaultClockTime() + ", time moves " + server.overworld().getGameRules().get(GameRules.ADVANCE_TIME)
                            + ", commands allowed " + server.getPlayerList().isOp(server.getPlayerList().getPlayers().get(0).nameAndId()));
                    stage = 2;
                    wait = 300;
                } else if (screen instanceof DeathScreen && minecraft.player != null) {
                    say("FAILED: the newcomer died at " + minecraft.player.blockPosition().toShortString());
                    minecraft.player.respawn();
                    minecraft.gui.setScreen(null);
                } else if (waited % 100 == 99 && screen != null) {
                    say("waiting for the world, screen is " + screen.getClass().getName());
                    for (var child : screen.children()) {
                        if (child instanceof Button button) {
                            button.onPress(null);
                            break;
                        }
                    }
                } else if (waited > 4000) {
                    throw new IllegalStateException("the world never loaded; screen is " + screen);
                }
            }
            case 2 -> {
                // the first picture is what the newcomer sees; after it the camera is set free
                if (screen instanceof DeathScreen) {
                    say("FAILED: the newcomer died at " + minecraft.player.blockPosition().toShortString());
                    minecraft.player.respawn();
                    minecraft.gui.setScreen(null);
                    wait = 100;
                    return;
                }
                say("after a while: at " + minecraft.player.blockPosition().toShortString() + ", health " + minecraft.player.getHealth()
                        + ", on the ground " + minecraft.player.onGround());
                shot(minecraft, "m00_first_sight");
                stage = 21;
                wait = 5;
            }
            case 21 -> {
                // views named as_player_... are walked to as the newcomer is, with the screen as a player sees it
                MinecraftServer server = minecraft.getSingleplayerServer();
                while (next < LIST.size() && LIST.get(next).name.startsWith("as_player_") && !wanted("borough_" + LIST.get(next).name, 0)) {
                    next++;
                }
                if (next < LIST.size() && LIST.get(next).name.startsWith("as_player_")) {
                    View view = LIST.get(next);
                    server.execute(() -> {
                        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                        double dx = view.toX - view.x;
                        double dz = view.toZ - view.z;
                        player.connection.teleport(view.x, view.y - 1.62, view.z, (float) Math.toDegrees(Math.atan2(-dx, dz)), 0.0F);
                    });
                    stage = 22;
                    wait = 36;
                    return;
                }
                server.execute(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    say("on the server: game mode " + player.gameMode.getGameModeForPlayer() + ", respawn " + player.level().getRespawnData()
                            + ", players harm each other " + player.level().isPvpAllowed() + (player.level().isPvpAllowed() ? " FAILED" : ""));
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                });
                stage = 3;
                wait = 20;
            }
            case 22 -> {
                say(LIST.get(next).name + ": at " + minecraft.player.blockPosition().toShortString() + ", health " + minecraft.player.getHealth());
                shot(minecraft, "m00_" + LIST.get(next).name);
                next++;
                stage = 21;
                wait = 4;
            }
            case 3 -> {
                // only some places asked for: the others' views, the levers and the lords are passed over, and so is the travelling after
                while (!ONLY.isEmpty() && next < LIST.size() && !LIST.get(next).name.equals("time") && !LIST.get(next).name.startsWith("do ") && !LIST.get(next).name.startsWith("look ")
                        && (LIST.get(next).name.equals("gate") || LIST.get(next).name.startsWith("kill ") || !wanted(LIST.get(next).name, next + 1))) {
                    next++;
                }
                if (next >= LIST.size()) {
                    stage = ONLY.isEmpty() || (" " + ONLY + " ").contains(" travel ") ? 5 : 99;   // ("travel" in .ci/mapshots: only the travelling)
                    return;
                }
                View view = LIST.get(next);
                MinecraftServer server = minecraft.getSingleplayerServer();
                if (view.name.startsWith("look ")) {
                    if (minecraft.gui.hud.isHidden()) {
                        minecraft.gui.hud.toggle();
                    }
                    look(minecraft, view.name.substring(5));
                    stage = 31;
                    wait = 45;
                    return;
                }
                if (view.name.startsWith("do ")) {
                    server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), view.name.substring(3)));
                    next++;
                    wait = 5;
                    return;
                }
                if (view.name.startsWith("kill ")) {
                    // a lord of the place falls: the seal he kept must lift
                    String type = view.name.substring(5);
                    BlockPos seal = BlockPos.containing(view.x, view.y, view.z);
                    server.execute(() -> {
                        String before = server.overworld().getBlockState(seal).toString();
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "kill @e[type=" + type + "]");
                        say("killed " + type + ": the seal at " + seal.toShortString() + " was " + before + ", is " + server.overworld().getBlockState(seal));
                    });
                    next++;
                    wait = 20;
                    return;
                }
                if (view.name.endsWith("_rouse")) {
                    // a lord is hurt to under half, so that what it is from then on can be looked at
                    net.minecraft.world.phys.AABB near = new net.minecraft.world.phys.AABB(view.x - 24.0, view.y - 12.0, view.z - 24.0, view.x + 24.0, view.y + 24.0, view.z + 24.0);
                    server.execute(() -> {
                        for (SoulsMob lord : server.overworld().getEntitiesOfClass(SoulsMob.class, near, SoulsMob::isBoss)) {
                            lord.setHealth(lord.getMaxHealth() * 0.4F);
                            say("roused " + lord.getType().toShortString() + " at " + lord.blockPosition().toShortString() + ", phase " + lord.phase());
                        }
                    });
                    next++;
                    wait = 5;
                    return;
                }
                if (view.name.endsWith("_stray")) {
                    // a lord is set down away from where it stands (with nobody to fight it does not go there itself), so that what is behind it can be seen
                    net.minecraft.world.phys.AABB near = new net.minecraft.world.phys.AABB(view.x - 24.0, view.y - 12.0, view.z - 24.0, view.x + 24.0, view.y + 24.0, view.z + 24.0);
                    server.execute(() -> {
                        for (SoulsMob lord : server.overworld().getEntitiesOfClass(SoulsMob.class, near, SoulsMob::isBoss)) {
                            lord.teleportTo(view.toX, view.toY, view.toZ);
                            say("set " + lord.getType().toShortString() + " down at " + lord.blockPosition().toShortString() + ", phase " + lord.phase());
                        }
                    });
                    next++;
                    wait = 5;
                    return;
                }
                if (minecraft.gui.screen() instanceof EndingScreen && !view.name.equals("clock_end")) {
                    minecraft.gui.setScreen(null);
                }
                if (view.name.startsWith("clock_")) {
                    if (view.name.startsWith("clock_up") || view.name.equals("clock_rope") || view.name.equals("clock_seat_a")) {
                        // the tower stands only after the rumble and all its layers: wait for it (with a player near, which these views are);
                        // asked for alone (without clock_rise_a) they start the clock themselves
                        ClockState begun = server.overworld().getData(Dushi.CLOCK);
                        if (!begun.started) {
                            begun.keys = ClockState.ALL;
                            begun.started = true;
                            begun.rise = -1;
                            say(view.name + ": the clock started by hand");
                        }
                        if (!server.overworld().getData(Dushi.CLOCK).raised && clockWaited++ < 80) {
                            wait = 20;
                            return;
                        }
                        say(view.name + ": the tower stands=" + server.overworld().getData(Dushi.CLOCK).raised + (server.overworld().getData(Dushi.CLOCK).raised ? "" : " FAILED"));
                        clockWaited = 0;
                    }
                }
                if (view.name.equals("gate")) {
                    // a locked gate of the map: shut to one who has not its key, open - all of it - to one who has
                    BlockPos gate = BlockPos.containing(view.x, view.y, view.z);
                    server.execute(() -> {
                        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                        ServerLevel level = server.overworld();
                        BlockState state = level.getBlockState(gate);
                        if (!(state.getBlock() instanceof com.keykeeper.dushi.block.LockedGateBlock)) {
                            say("gate at " + gate.toShortString() + " is " + state + " FAILED");
                            return;
                        }
                        net.minecraft.world.level.GameType was = player.gameMode.getGameModeForPlayer();
                        player.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);
                        net.minecraft.world.item.Item key = state.getValue(com.keykeeper.dushi.block.LockedGateBlock.LOCK).key();
                        player.getInventory().clearContent();
                        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(gate), Direction.EAST, gate, false);
                        state.useWithoutItem(level, player, hit);
                        boolean held = level.getBlockState(gate).getBlock() instanceof com.keykeeper.dushi.block.LockedGateBlock;
                        player.getInventory().add(new net.minecraft.world.item.ItemStack(key));
                        state.useWithoutItem(level, player, hit);
                        boolean open = level.getBlockState(gate).isAir() && level.getBlockState(gate.above(2)).isAir();
                        player.setGameMode(was);
                        say("gate at " + gate.toShortString() + ": holds without its key=" + held + ", opens with it=" + open + (held && open ? "" : " FAILED"));
                    });
                    next++;
                    wait = 10;
                    return;
                }
                if (view.name.equals("lever")) {
                    // a lever is thrown the way a player throws it: the door it bars must open
                    BlockPos lever = BlockPos.containing(view.x, view.y, view.z);
                    BlockPos door = BlockPos.containing(view.toX, view.toY, view.toZ);
                    server.execute(() -> {
                        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                        ServerLevel level = server.overworld();
                        BlockState state = level.getBlockState(lever);
                        String before = level.getBlockState(door).toString();
                        Object result = state.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(lever), Direction.UP, lever, false));
                        say("lever at " + lever.toShortString() + " is " + state.getBlock() + ", thrown: " + result + "; the door at " + door.toShortString()
                                + " was " + before + ", is " + level.getBlockState(door));
                    });
                    next++;
                    wait = 5;
                    return;
                }
                if (view.name.equals("time")) {
                    long time = (long) view.x;
                    server.execute(() -> {
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "time set " + time);
                        com.keykeeper.dushi.SoulMechanics.hour(server.getPlayerList().getPlayers().get(0), (int) time);
                    });
                    say("time set to " + time);
                    next++;
                    wait = 60;
                    return;
                }
                if (view.name.startsWith("clock_scene_") || view.name.equals("clock_end") || view.name.startsWith("clock_seat_") && !view.name.equals("clock_seat_a")) {
                    // the cutscene has the camera: nothing to fly to, only a time to wait (ticks after the one before)
                    stage = 4;
                    wait = switch (view.name) {
                        case "clock_scene_a" -> 140;
                        case "clock_scene_e" -> 100;
                        case "clock_end" -> 100;
                        case "clock_seat_b" -> 140;
                        case "clock_seat_c", "clock_seat_d" -> 180;
                        default -> 150;
                    };
                    return;
                }
                if (view.name.equals("clock_seat_a")) {
                    Cinema.clearFigure();                                        // (the figure of the bell's ending is not the seat's)
                }
                if (view.name.startsWith("clock_figure") && !Cinema.hasFigure()) {
                    // (asked for without the bell: the figure is put up standing, as it is for a player who comes into the world after it)
                    var at = Clock.figureSite();
                    if (at != null) {
                        Cinema.colossus(new com.keykeeper.dushi.Net.Colossus(at.getX(), at.getY(), at.getZ(), 90.0F, 800));
                        say("the figure put up by hand at " + at.toShortString());
                    }
                }
                server.execute(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    double dx = view.toX - view.x;
                    double dy = view.toY - view.y;
                    double dz = view.toZ - view.z;
                    float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                    float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                    player.connection.teleport(view.x, view.y - 1.62, view.z, yaw, pitch);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    if (view.name.equals("clock_rise_a")) {
                        // the seventh key goes in: the clock runs and, with a player this near, the tower comes up
                        ClockState clock = server.overworld().getData(Dushi.CLOCK);
                        clock.keys = ClockState.ALL;
                        clock.started = true;
                        clock.rise = -1;
                        say("the clock started by hand: tower site " + Clock.towerSite());
                    } else if (view.name.equals("clock_seat_a")) {
                        // the day of the bell taken back, and the seat taken instead: the other ending, and its cutscene
                        ClockState clock = server.overworld().getData(Dushi.CLOCK);
                        clock.ending = ClockState.NO_ENDING;
                        clock.endingTick = 0;
                        Clock.takeSeat(server.overworld(), player, BlockPos.containing(view.toX, view.toY, view.toZ));
                        say("the seat taken: ending " + clock.ending + (clock.ending == ClockState.SEAT ? "" : " FAILED"));
                    } else if (view.name.equals("clock_rope")) {
                        Clock.pullRope(server.overworld(), player, BlockPos.containing(view.toX, view.toY, view.toZ));
                        ClockState clock = server.overworld().getData(Dushi.CLOCK);
                        say("the rope pulled: ending " + clock.ending + (clock.ending == ClockState.BELL ? "" : " FAILED"));
                    }
                });
                stage = 4;
                wait = view.name.equals("clock_rope") ? 100 : view.name.equals("clock_seat_a") ? 60 : 110;
            }
            case 31 -> {
                shot(minecraft, "m" + String.format("%02d", next + 1) + "_screen_" + LIST.get(next).name.substring(5));
                if (screen != null && !(screen instanceof DeathScreen)) {
                    minecraft.gui.setScreen(null);
                }
                next++;
                stage = 3;
                wait = 6;
            }
            case 4 -> {
                if (!minecraft.gui.hud.isHidden()) {
                    minecraft.gui.hud.toggle();
                    wait = 6;
                    return;
                }
                int mobs = 0;
                for (Entity entity : minecraft.level.entitiesForRendering()) {
                    if (entity instanceof SoulsMob && entity.distanceToSqr(minecraft.player) < 48.0 * 48.0) {
                        mobs++;
                    }
                }
                say(LIST.get(next).name + ": " + mobs + " of the dead within 48 blocks; the music is " + ScoreClient.now());
                if (LIST.get(next).name.startsWith("clock_")) {
                    Entity eye = minecraft.getCameraEntity();
                    say(LIST.get(next).name + ": camera " + eye.getClass().getSimpleName() + String.format(" at %.1f %.1f %.1f, yaw %.0f pitch %.0f; ", eye.getX(), eye.getEyeY(), eye.getZ(), eye.getYRot(), eye.getXRot())
                            + Cinema.describe() + "; render distance " + minecraft.options.renderDistance().get());
                }
                if (LIST.get(next).name.startsWith("depths_tear")) {
                    // the Coming's hall: which way it is, and the eyes that are open in the rock round it
                    StringBuilder seen = new StringBuilder();
                    int eyes = 0;
                    for (Entity entity : minecraft.level.entitiesForRendering()) {
                        if (entity instanceof com.keykeeper.dushi.entity.WallEyeEntity eye) {
                            eyes++;
                            if (eye.great()) {
                                seen.append("; the great eye at ").append(String.format("%.2f %.2f %.2f", eye.getX(), eye.getY(), eye.getZ())).append(" looking ").append(Math.round(eye.getYRot()))
                                        .append(", ").append(eye.tickCount).append(" ticks old, open ").append(eye.lid(eye.tickCount));
                            }
                        } else if (entity instanceof com.keykeeper.dushi.entity.ComingEntity coming) {
                            seen.append("; the Coming at ").append(String.format("%.2f %.2f %.2f", coming.getX(), coming.getY(), coming.getZ())).append(" looking ").append(Math.round(coming.getYRot()))
                                    .append(", phase ").append(coming.phase()).append(", move ").append(coming.attackId()).append(", ").append(coming.getBbWidth()).append(" wide");
                        }
                    }
                    say(LIST.get(next).name + ": " + eyes + " eyes in the rock" + seen);
                }
                if (LIST.get(next).name.startsWith("pano_")) {
                    // the six sides of the menu's background (tools/gen_menu.py makes the textures of them)
                    java.io.File folder = new java.io.File(minecraft.gameDirectory, LIST.get(next).name);
                    folder.mkdirs();
                    minecraft.grabPanoramixScreenshot(folder);
                    say("panorama " + LIST.get(next).name);
                    wait = 40;
                }
                shot(minecraft, "m" + String.format("%02d", next + 1) + "_" + LIST.get(next).name);
                next++;
                stage = 3;
                wait = Math.max(wait, 4);
            }
            case 5 -> {
                // from hearth to hearth: a rest in the yard by night, a rest in the gatehouse by evening, and back
                // (the endings of the clock were the last views: whatever of their cutscenes and screens is left is put away)
                Cinema.skip();
                if (minecraft.gui.screen() instanceof EndingScreen) {
                    minecraft.gui.setScreen(null);
                }
                if (minecraft.gui.hud.isHidden()) {
                    minecraft.gui.hud.toggle();
                }
                if (!HEARTHS.containsKey("yard") || !HEARTHS.containsKey("keeper")) {
                    stage = 56;
                    return;
                }
                sit(minecraft.getSingleplayerServer(), "yard", 18000);
                stage = 51;
                wait = 40;
            }
            case 51 -> {
                minecraft.gui.setScreen(null);
                sit(minecraft.getSingleplayerServer(), "keeper", 12350);
                stage = 52;
                wait = 40;
            }
            case 52 -> {
                say("travel: the client knows of " + HearthScreen.stops.size() + " hearths, screen is "
                        + (screen == null ? "none" : screen.getClass().getSimpleName()));
                if (screen instanceof HearthScreen) {
                    minecraft.gui.setScreen(HearthScreen.travel());
                }
                sayMap(minecraft, "the borough and the stockade");
                stage = 520;
                wait = 20;
            }
            case 520 -> {
                shot(minecraft, "m970_travel_screen_begun");
                stage = 521;
                wait = 8;
            }
            case 521 -> {
                minecraft.gui.setScreen(new TravelScreen());
                stage = 522;
                wait = 10;
            }
            case 522 -> {
                shot(minecraft, "m971_travel_screen_list");
                stage = 523;
                wait = 8;
            }
            case 523 -> {
                // a rest in the quarry's sump: the pieces up to it come out of the mist, on both pictures, and nothing ahead of it does
                minecraft.gui.setScreen(null);
                MinecraftServer server = minecraft.getSingleplayerServer();
                sit(server, "sump", 18000);
                stage = 524;
                wait = 60;
            }
            case 524 -> {
                minecraft.gui.setScreen(HearthScreen.travel());
                sayMap(minecraft, "the quarry up to the sump");
                stage = 525;
                wait = 20;
            }
            case 525 -> {
                shot(minecraft, "m972_travel_screen_under");
                stage = 526;
                wait = 8;
            }
            case 526 -> {
                if (minecraft.gui.screen() instanceof TravelMapScreen map) {
                    map.turnTo(com.keykeeper.dushi.TravelMap.GROUND);
                }
                stage = 527;
                wait = 10;
            }
            case 527 -> {
                shot(minecraft, "m973_travel_screen_quarry");
                minecraft.gui.setScreen(null);
                resting = 0;
                // the hearth that is not in the plan: the Mother's seal goes, somebody comes near, and it stands there
                MinecraftServer server = minecraft.getSingleplayerServer();
                BlockPos grove = com.keykeeper.dushi.TravelMap.SITES.get("grove").pos();
                server.execute(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    player.connection.teleport(grove.getX() + 0.5, grove.getY(), grove.getZ() + 2.5, 0.0F, 0.0F);
                });
                stage = 5271;
                wait = 100;
            }
            case 5271 -> {
                MinecraftServer server = minecraft.getSingleplayerServer();
                BlockPos grove = com.keykeeper.dushi.TravelMap.SITES.get("grove").pos();
                server.execute(() -> {
                    ServerLevel level = server.overworld();
                    say("travel: with the Mother alive there stands " + level.getBlockState(grove).getBlock() + (level.getBlockState(grove).isAir() ? "" : " FAILED"));
                    com.keykeeper.dushi.block.FogGateBlock.lift(level, grove, 30);
                });
                stage = 5272;
                wait = 100;
            }
            case 5272 -> {
                MinecraftServer server = minecraft.getSingleplayerServer();
                BlockPos grove = com.keykeeper.dushi.TravelMap.SITES.get("grove").pos();
                server.execute(() -> {
                    BlockState state = server.overworld().getBlockState(grove);
                    say("travel: with her seal gone there stands " + state + (state.is(com.keykeeper.dushi.Dushi.HEARTH.get()) ? "" : " FAILED"));
                    // (and the two lords behind whom the last pieces lie are down)
                    for (com.keykeeper.dushi.TravelMap.Piece piece : com.keykeeper.dushi.TravelMap.PIECES) {
                        if (piece.seal() != null) {
                            com.keykeeper.dushi.block.FogGateBlock.lift(server.overworld(), piece.seal(), 6);
                        }
                    }
                });
                HEARTHS.put("grove", grove);
                shot(minecraft, "m9731_travel_screen_grove");
                stage = 528;
                wait = 20;
            }
            case 528 -> {
                // and a rest at every hearth there is
                List<String> names = new ArrayList<>(HEARTHS.keySet());
                if (resting < names.size()) {
                    minecraft.gui.setScreen(null);
                    sit(minecraft.getSingleplayerServer(), names.get(resting++), 18000);
                    wait = 25;
                    if (names.get(resting - 1).equals("mill")) {
                        stage = 5281;
                        wait = 40;
                    }
                } else {
                    minecraft.gui.setScreen(HearthScreen.travel());
                    sayMap(minecraft, "everything");
                    if (minecraft.gui.screen() instanceof TravelMapScreen map) {
                        map.turnTo(com.keykeeper.dushi.TravelMap.UNDER);
                    }
                    stage = 529;
                    wait = 20;
                }
            }
            case 5281 -> {
                minecraft.gui.setScreen(HearthScreen.travel());
                sayMap(minecraft, "as far as the mill");
                stage = 5282;
                wait = 20;
            }
            case 5282 -> {
                shot(minecraft, "m9732_travel_screen_mill");
                stage = 528;
                wait = 8;
            }
            case 529 -> {
                shot(minecraft, "m974_travel_screen_under_all");
                stage = 530;
                wait = 8;
            }
            case 530 -> {
                if (minecraft.gui.screen() instanceof TravelMapScreen map) {
                    map.turnTo(com.keykeeper.dushi.TravelMap.GROUND);
                }
                stage = 531;
                wait = 10;
            }
            case 531 -> {
                shot(minecraft, "m975_travel_screen_all");
                stage = 532;
                wait = 8;
            }
            case 532 -> {
                if (minecraft.gui.screen() instanceof TravelMapScreen map) {
                    double[] at = map.lightOf("smithy");
                    if (at != null) {
                        map.mouseScrolled(at[0], at[1], 0.0, 4.0);
                        map.pointer = map.lightOf("smithy");
                    }
                }
                stage = 533;
                wait = 10;
            }
            case 533 -> {
                shot(minecraft, "m976_travel_screen_near");
                stage = 54;
                wait = 8;
            }
            case 54 -> {
                // the way itself, by the road a real mouse takes: the game's own handler is told that the cursor moved and the button went down and up
                boolean clicked = false;
                if (minecraft.gui.screen() instanceof TravelMapScreen map) {
                    map.turnTo(com.keykeeper.dushi.TravelMap.GROUND);
                    double[] at = map.lightOf("yard");
                    if (at != null) {
                        var window = minecraft.getWindow();
                        double x = (at[0] + 1.0) * window.getScreenWidth() / window.getGuiScaledWidth();
                        double y = (at[1] - 1.0) * window.getScreenHeight() / window.getGuiScaledHeight();
                        var left = new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
                        minecraft.mouseHandler.onMove(window.handle(), x - 1.0, y, 0.0, 0.0);
                        minecraft.mouseHandler.onMove(window.handle(), x, y, 0.0, 0.0);
                        minecraft.mouseHandler.onButton(window.handle(), left, 1);
                        minecraft.mouseHandler.onButton(window.handle(), left, 0);
                        clicked = minecraft.gui.screen() == null;   // (the map closes behind whoever sets out)
                    }
                }
                say("travel: the light of the yard clicked: " + clicked + (clicked ? "" : " FAILED"));
                stage = 540;
                wait = 40;
            }
            case 540 -> {
                MinecraftServer server = minecraft.getSingleplayerServer();
                server.execute(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    double away = Math.sqrt(player.blockPosition().distSqr(HEARTHS.get("yard")));
                    int hour = com.keykeeper.dushi.SoulMechanics.hourNow(player);
                    say("travel: now at " + player.blockPosition().toShortString() + ", " + Math.round(away) + " from the yard's hearth, time " + hour
                            + (away < 3.0 && hour == 18000 ? "" : " FAILED"));
                });
                stage = 55;
                wait = 60;
            }
            case 55 -> {
                shot(minecraft, "m98_after_travel");
                stage = 56;
                wait = 8;
            }
            case 56 -> {
                minecraft.gui.setScreen(new ForgeScreen());
                stage = 6;
                wait = 20;
            }
            case 6 -> {
                shot(minecraft, "m99_forge_screen");
                stage = 7;
                wait = 10;
            }
            default -> {
                say("done");
                stage = -1;
                minecraft.stop();
            }
        }
    }

    /** What the map to travel by was told, and whether it is that screen that opened. */
    private static void sayMap(Minecraft minecraft, String when) {
        StringBuilder open = new StringBuilder();
        for (int i = 0; i < com.keykeeper.dushi.TravelMap.PIECES.size(); i++) {
            if ((HearthScreen.open & 1 << i) != 0) {
                open.append(' ').append(com.keykeeper.dushi.TravelMap.PIECES.get(i).id());
            }
        }
        long shown = HearthScreen.stops.stream().filter(stop -> stop.layer() >= 0).count();
        say("travel: " + when + ": open are" + open + "; " + shown + " of " + HearthScreen.stops.size() + " hearths on the map"
                + (minecraft.gui.screen() instanceof TravelMapScreen && shown == HearthScreen.stops.size() ? "" : " FAILED"));
    }

    /** Sets the hour, puts the player beside the hearth of that name and has them rest at it. */
    private static void sit(MinecraftServer server, String name, int hour) {
        BlockPos hearth = HEARTHS.get(name);
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            ServerLevel level = server.overworld();
            com.keykeeper.dushi.SoulMechanics.hour(player, hour);
            player.setGameMode(GameType.ADVENTURE);
            BlockPos seat = hearth.east();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (level.getBlockState(hearth.relative(side)).isAir() && level.getBlockState(hearth.relative(side).above()).isAir()) {
                    seat = hearth.relative(side);
                    break;
                }
            }
            player.connection.teleport(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, 0.0F, 0.0F);
            BlockState state = level.getBlockState(hearth);
            Object result = state.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(hearth), Direction.UP, hearth, false));
            say("travel: rested at " + name + " " + hearth.toShortString() + " (" + state.getBlock() + "), seat " + seat.toShortString() + ": " + result);
        });
    }

    /** The screens that wear the mod's looks (client/Look), put up one after another. */
    private static void look(Minecraft minecraft, String what) {
        MinecraftServer server = minecraft.getSingleplayerServer();
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        switch (what) {
            case "hud" -> server.execute(() -> {
                player.setGameMode(GameType.ADVENTURE);
                player.getFoodData().setFoodLevel(15);
                player.setHealth(player.getMaxHealth() * 0.7F);
                player.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Dushi.id("longsword"))));
            });
            case "pause" -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true));
            case "options" -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(null, minecraft.options));
            case "video" -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.SoundOptionsScreen(null, minecraft.options));
            case "worlds" -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(minecraft.gui.screen()));
            case "death" -> server.execute(() -> {
                player.setGameMode(GameType.ADVENTURE);
                player.setHealth(0.0F);
                player.die(player.damageSources().generic());
            });
            default -> say("no such screen: " + what + " FAILED");
        }
    }

    private static void shot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.gameRenderer.mainRenderTarget(), 1, message -> say("shot " + name));
    }
}
