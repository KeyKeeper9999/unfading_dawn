package com.keykeeper.dushi.client;

import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.SoulMechanics;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Where the game's own screens are given the mod's looks: its menu and its screen of death are put in place of the game's
 * (only of the game's very own: another mod's are left alone), the pause gets its word, and the hearts and the food give way
 * to the bars of {@link SoulsHud}. The buttons, fields, lists and the hotbar are only pictures, made by {@code tools/gen_menu.py}.
 */
@EventBusSubscriber(modid = Dushi.MODID, value = Dist.CLIENT)
public final class Look {
    private static final Identifier GREY = Dushi.id("grey");

    private Look() {}

    /** The picture of some words of the menus, in the language of the game if there is one. */
    static Identifier words(String what) {
        boolean russian = Minecraft.getInstance().getLanguageManager().getSelected().startsWith("ru");
        return Dushi.id("textures/gui/menu/" + what + (russian ? "_ru_ru.png" : "_en_us.png"));
    }

    @SubscribeEvent
    static void onOpening(ScreenEvent.Opening event) {
        Screen screen = event.getNewScreen();
        if (screen == null) {
            return;
        }
        if (screen.getClass() == TitleScreen.class) {
            event.setNewScreen(new MenuScreen());
        } else if (screen.getClass() == DeathScreen.class && Minecraft.getInstance().player != null) {
            DeathScreen death = (DeathScreen) screen;
            event.setNewScreen(new FallenScreen(death.causeOfDeath, death.hardcore, Minecraft.getInstance().player));
        }
        if (event.getNewScreen() instanceof FallenScreen) {
            Minecraft.getInstance().gameRenderer.setSpectatedEntityPostEffect(GREY);
        }
    }

    /** The colours come back when the player does (the question whether to leave for the menu keeps the world grey). */
    @SubscribeEvent
    static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (GREY.equals(minecraft.gameRenderer.spectatedEntityPostEffect()) && (minecraft.player == null || minecraft.player.isAlive())) {
            minecraft.gameRenderer.clearSpectatedEntityPostEffect();
        }
    }

    @SubscribeEvent
    static void onInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof PauseScreen pause && pause.showsPauseMenu()) {
            for (var child : java.util.List.copyOf(event.getListenersList())) {
                if (child instanceof StringWidget) {
                    event.removeListener(child);
                }
            }
        }
    }

    @SubscribeEvent
    static void onRender(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof PauseScreen pause && pause.showsPauseMenu()) {
            int top = pause.height;
            for (var child : pause.children()) {
                if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
                    top = Math.min(top, widget.getY());
                }
            }
            event.getGuiGraphics().blit(RenderPipelines.GUI_TEXTURED, words("pause"), pause.width / 2 - 80, Math.max(2, top - 44), 0.0F, 0.0F, 160, 36, 160, 36);
        }
    }

    @SubscribeEvent
    static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH) || event.getName().equals(VanillaGuiLayers.FOOD_LEVEL)) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && SoulMechanics.plays(minecraft.player)) {
                event.setCanceled(true);
            }
        }
    }
}
