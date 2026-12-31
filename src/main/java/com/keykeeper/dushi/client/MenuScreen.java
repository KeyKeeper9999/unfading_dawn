package com.keykeeper.dushi.client;

import java.util.ArrayList;
import java.util.List;

import com.keykeeper.dushi.Dushi;

import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.neoforged.fml.ModList;

/**
 * The main menu: the game's own, its buttons said as plain lines on the left, before a dark place of the map with a hearth
 * burning in it (the six sides of it are the game's own files of the background, made by {@code tools/gen_menu.py}).
 * What the lines do is asked of the game's buttons themselves, so that whatever the game changes about them stays true.
 */
public class MenuScreen extends TitleScreen {
    /** The game's buttons that become lines, in this order; Realms, where no mod can be played, is left out. */
    private static final String[] LINES = {"menu.singleplayer", "menu.multiplayer", "fml.menu.mods", "menu.options", "menu.quit"};
    private static final Identifier SHADE = Dushi.id("textures/gui/menu/shade.png");
    private static final int LEFT = 24;
    private static final int STEP = 19;
    private static final int GOLD = 0xE8C873;
    private static final int PALE = 0xD8D0C0;
    private static final int DIM = 0x9A8F7C;
    private static final int SPARKS = 34;
    private static final long FADE = 1600L;

    /** Only the first menu after the start comes out of the dark slowly. */
    private static boolean seen;

    private final long opened = Util.getMillis();
    private final boolean slow = !seen;

    public MenuScreen() {
        super(false);
        seen = true;
    }

    private int titleY() {
        return Math.max(12, this.height / 12);
    }

    private int linesY() {
        return Math.max(this.titleY() + 92, this.height / 2 - 14);
    }

    private static boolean says(AbstractWidget widget, String key) {
        return widget.getMessage().getContents() instanceof TranslatableContents text && text.getKey().equals(key);
    }

    @Override
    protected void init() {
        super.init();
        List<AbstractWidget> given = new ArrayList<>();
        for (var child : this.children()) {
            if (child instanceof AbstractWidget widget) {
                given.add(widget);
            }
        }
        this.clearWidgets();
        int y = this.linesY();
        for (String key : LINES) {
            for (AbstractWidget widget : given) {
                if (widget instanceof Button button && says(button, key)) {
                    this.addRenderableWidget(new Line(LEFT, y, button));
                    y += STEP;
                    break;
                }
            }
        }
        // the small ones with a picture (friends, language, accessibility) go into the lower right corner, over the credits
        int x = this.width - 6;
        for (AbstractWidget widget : given) {
            if (widget instanceof PlainTextButton) {
                this.addRenderableWidget(widget);
            } else if (widget.getWidth() == 20 && !says(widget, "fml.menu.mods") && widget.getMessage().getContents() instanceof TranslatableContents) {
                x -= 20;
                widget.setPosition(x, this.height - 36);
                x -= 4;
                this.addRenderableWidget(widget);
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        long age = Util.getMillis() - this.opened;
        float shown = this.slow ? Mth.clamp(age / (float) FADE, 0.0F, 1.0F) : 1.0F;
        float words = this.slow ? Mth.clamp((age - FADE * 0.6F) / FADE, 0.0F, 1.0F) : 1.0F;
        this.extractPanorama(graphics, a);
        graphics.blit(RenderPipelines.GUI_TEXTURED, SHADE, 0, 0, 0.0F, 0.0F, this.width, this.height, 160, 90, 160, 90);
        // the fire is not still: its light goes up and down a little over everything
        double t = Util.getMillis() / 1000.0;
        double flame = 0.5 + 0.22 * Math.sin(t * 5.3) + 0.16 * Math.sin(t * 8.9 + 1.7) + 0.12 * Math.sin(t * 2.1 + 0.6);
        graphics.fill(0, 0, this.width, this.height, (int) (26.0 * Mth.clamp(flame, 0.0, 1.0)) << 24);
        this.sparks(graphics, t);
        if (shown < 1.0F) {
            graphics.fill(0, 0, this.width, this.height, (int) ((1.0F - shown) * 255.0F) << 24);
        }
        if (words <= 0.03F) {
            return;
        }
        int alpha = Math.max(8, (int) (words * 255.0F)) << 24;
        graphics.blit(RenderPipelines.GUI_TEXTURED, Look.words("title"), LEFT - 2, this.titleY(), 0.0F, 0.0F, 224, 80, 224, 80, alpha | 0xFFFFFF);
        graphics.fill(LEFT, this.linesY() - 10, LEFT + 150, this.linesY() - 9, (int) (words * 130.0F) << 24 | GOLD);
        this.fadeWidgets(words);
        for (var child : this.children()) {
            if (child instanceof PlainTextButton credits) {
                credits.setAlpha(words * 0.45F);
            }
        }
        for (Renderable renderable : this.renderables) {
            renderable.extractRenderState(graphics, mouseX, mouseY, a);
        }
        String version = "Minecraft " + SharedConstants.getCurrentVersion().name() + "  ·  "
                + ModList.get().getModContainerById(Dushi.MODID).map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
        graphics.text(this.font, version, 4, this.height - 10, alpha | DIM);
    }

    /** Sparks of the fire going up past the eyes, each on a way of its own that begins again when it has gone out. */
    private void sparks(GuiGraphicsExtractor graphics, double t) {
        for (int i = 0; i < SPARKS; i++) {
            double life = 5.0 + (i * 37 % 50) / 10.0;
            double turn = (t + i * 1.713) / life;
            double age = turn - Math.floor(turn);
            double seed = Math.abs(Math.sin((Math.floor(turn) + 1.0) * 12.9898 + i * 78.233) * 43758.5453) % 1.0;
            double x = seed * this.width + Math.sin(t * 0.9 + i) * 9.0 + age * 14.0;
            double y = this.height * (1.04 - age * (0.45 + seed * 0.4));
            double light = Math.sin(age * Math.PI) * (0.55 + 0.45 * Math.sin(t * 9.0 + i * 3.1));
            int alpha = (int) (190.0 * Mth.clamp(light, 0.0, 1.0));
            if (alpha > 8) {
                graphics.fill((int) x, (int) y, (int) x + 1, (int) y + 1, alpha << 24 | (i % 3 == 0 ? 0xFFD27A : 0xF08A3A));
            }
        }
    }

    /** One line of the menu: words with nothing round them, gold with a light behind them under the mouse. */
    private static final class Line extends Button {
        private final Button what;

        Line(int x, int y, Button what) {
            super(x, y, 150, 17, what.getMessage(), button -> {}, DEFAULT_NARRATION);
            this.what = what;
            this.active = what.active;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.what.onPress(input);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            boolean lit = this.active && this.isHoveredOrFocused();
            int alpha = Math.max(8, Mth.ceil(this.alpha * 255.0F));
            int x = this.getX();
            int y = this.getY();
            if (lit) {
                for (int i = 0; i < 25; i++) {
                    graphics.fill(x + i * 6, y, x + i * 6 + 6, y + this.getHeight(), alpha * (75 - i * 3) / 255 << 24 | 0xE8AA50);
                }
                graphics.fill(x, y, x + 1, y + this.getHeight(), alpha << 24 | GOLD);
            }
            Component text = this.getMessage();
            graphics.text(net.minecraft.client.Minecraft.getInstance().font, text, x + 8, y + 5, alpha << 24 | (lit ? GOLD : this.active ? PALE : 0x6E665A));
        }
    }
}
