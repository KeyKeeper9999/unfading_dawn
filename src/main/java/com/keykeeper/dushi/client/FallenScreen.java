package com.keykeeper.dushi.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

/** The game's screen of death in the mod's looks: the world goes grey ({@link Look}), a dark band, the words, and why. What its buttons do is the game's. */
public class FallenScreen extends DeathScreen {
    private final Component why;
    private final long opened = Util.getMillis();

    public FallenScreen(Component why, boolean hardcore, LocalPlayer player) {
        super(why, hardcore, player);
        this.why = why;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int shade = (int) (110.0F * this.shown());
        int middle = this.height / 4 + 14;
        graphics.fill(0, 0, this.width, this.height, shade << 24);
        graphics.fillGradient(0, middle - 44, this.width, middle, 0x00000000, shade + 30 << 24);
        graphics.fillGradient(0, middle, this.width, middle + 50, shade + 30 << 24, 0x00000000);
    }

    private float shown() {
        return Mth.clamp((Util.getMillis() - this.opened) / 900.0F, 0.0F, 1.0F);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int alpha = Math.max(8, (int) (this.shown() * 255.0F)) << 24;
        int y = this.height / 4 - 12;
        graphics.blit(RenderPipelines.GUI_TEXTURED, Look.words("death"), this.width / 2 - 160, y, 0.0F, 0.0F, 320, 52, 320, 52, alpha | 0xFFFFFF);
        if (this.why != null) {
            graphics.centeredText(this.font, this.why, this.width / 2, y + 60, alpha | 0xB8A890);
        }
        for (Renderable renderable : this.renderables) {
            renderable.extractRenderState(graphics, mouseX, mouseY, a);
        }
    }
}
