package com.keykeeper.dushi.client;

import com.keykeeper.dushi.Coop;
import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.PlayerSoul;
import com.keykeeper.dushi.SoulMechanics;
import com.keykeeper.dushi.item.FlaskItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * What the mod adds to the screen: the bars of health, stamina and food in the top left corner (the game's hearts and food are hidden by {@link Look}), the souls carried and the flask in the bottom
 * right one, and the big lines of text that mark a victory or a lit hearth.
 */
@EventBusSubscriber(modid = Dushi.MODID, value = Dist.CLIENT)
public final class SoulsHud {
    private static final int BAR_X = 10;
    private static final int BAR_Y = 10;
    private static final int BAR_HEIGHT = 5;
    /** Pixels of bar per point of stamina, and the longest the bar may get. */
    private static final float BAR_SCALE = 0.9F;
    private static final int BAR_MAX_WIDTH = 240;
    private static final int HEALTH_HEIGHT = 7;
    private static final int FOOD_HEIGHT = 3;
    private static final int FRAME = 0xFF16120E;
    private static final int FRAME_LIGHT = 0xFF6B5A40;
    private static final int BAR_BACK = 0xC0100C08;
    private static final int STAMINA = 0xFF4E9E3C;
    private static final int STAMINA_LIGHT = 0xFF7FCB5E;
    private static final int STAMINA_LOW = 0xFFB8862B;
    private static final int STAMINA_TRAIL = 0xFFD9C36A;

    private static final int[] BANNER_COLORS = {0xE8C873, 0xD2ECFF, 0xB01A1A};
    private static final int BANNER_IN = 8;
    private static final int BANNER_HOLD = 56;
    private static final int BANNER_OUT = 24;

    private static String bannerKey;
    private static int bannerStyle;
    private static int bannerAge;

    /** The yellow tail that shows how much stamina has just been spent. */
    private static float trail;
    /** The same of health: what the last blows took, there for a moment before it runs out. */
    private static float wound;
    private static int woundHeld;
    private static float healthBefore;
    private static int shownSouls = -1;
    private static int gained;
    private static int gainedAge;

    private SoulsHud() {}

    public static void showBanner(String key, int style) {
        bannerKey = key;
        bannerStyle = Mth.clamp(style, 0, BANNER_COLORS.length - 1);
        bannerAge = 0;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            shownSouls = -1;
            bannerKey = null;
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        if (bannerKey != null && ++bannerAge > BANNER_IN + BANNER_HOLD + BANNER_OUT) {
            bannerKey = null;
        }
        PlayerSoul soul = PlayerSoul.of(player);
        trail = soul.stamina >= trail ? soul.stamina : Math.max(soul.stamina, trail - 2.5F);
        float health = player.getHealth();
        if (health < healthBefore) {
            woundHeld = 14;
        }
        healthBefore = health;
        if (health >= wound || player.isDeadOrDying()) {
            wound = health;
        } else if (--woundHeld <= 0) {
            wound = Math.max(health, wound - Math.max(0.2F, player.getMaxHealth() * 0.02F));
        }
        // The counter runs up to the real number instead of jumping, and the last gain floats above it for a while.
        if (shownSouls < 0) {
            shownSouls = soul.souls;
        } else if (shownSouls != soul.souls) {
            int difference = soul.souls - shownSouls;
            if (difference > 0) {
                if (gainedAge > 40) {
                    gained = 0;
                }
                gained += Math.max(1, Math.min(difference, Math.max(1, difference / 6)));
                gainedAge = 0;
            } else {
                gained = 0;
            }
            int step = Math.max(1, Math.abs(difference) / 6);
            shownSouls += difference > 0 ? Math.min(step, difference) : Math.max(-step, difference);
        }
        if (gained > 0 && ++gainedAge > 60 && shownSouls == soul.souls) {
            gained = 0;
        }
    }

    /** The stamina bar is drawn before the game's own pieces, so that a lord's bar, which is drawn later, lies over it. */
    @SubscribeEvent
    static void onRenderGuiFirst(RenderGuiEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gui.hud.isHidden()) {
            return;
        }
        if (SoulMechanics.plays(player)) {
            bars(event.getGuiGraphics(), minecraft.font, player, PlayerSoul.of(player));
        }
    }

    @SubscribeEvent
    static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gui.hud.isHidden()) {
            return;
        }
        GuiGraphicsExtractor graphics = event.getGuiGraphics();
        PlayerSoul soul = PlayerSoul.of(player);
        if (!player.isSpectator()) {
            souls(graphics, minecraft.font, player, soul);
        }
        together(graphics, minecraft.font, soul);
        if (bannerKey != null) {
            banner(graphics, minecraft.font, event.getPartialTick().getGameTimeDeltaPartialTick(true));
        }
    }

    /** A frame, the bar in it, and the tail behind the bar; every bar ends before the place of a lord's bar in the middle of the screen. */
    private static void frame(GuiGraphicsExtractor graphics, int y, int width, int height, float share, float tail, int color, int light, int tailColor) {
        int filled = Math.round(width * Mth.clamp(share, 0.0F, 1.0F));
        int tailed = Math.round(width * Mth.clamp(tail, 0.0F, 1.0F));
        graphics.fill(BAR_X - 2, y - 2, BAR_X + width + 2, y + height + 2, FRAME);
        graphics.fill(BAR_X - 1, y - 1, BAR_X + width + 1, y + height + 1, FRAME_LIGHT);
        graphics.fill(BAR_X, y, BAR_X + width, y + height, 0xFF100C08);
        if (tailed > filled) {
            graphics.fill(BAR_X + filled, y, BAR_X + tailed, y + height, tailColor);
        }
        if (filled > 0) {
            graphics.fill(BAR_X, y, BAR_X + filled, y + height, color);
            graphics.fill(BAR_X, y, BAR_X + filled, y + 1, light);
        }
    }

    private static void bars(GuiGraphicsExtractor graphics, Font font, LocalPlayer player, PlayerSoul soul) {
        int most = Mth.clamp(graphics.guiWidth() / 2 - 91 - 8 - BAR_X, 90, BAR_MAX_WIDTH);
        float maxHealth = Math.max(1.0F, player.getMaxHealth());
        int width = Math.min(most, Math.round(72.0F + maxHealth * 1.1F));
        int y = BAR_Y;
        // what is wrong with the blood is seen in its colour
        int color = 0xFF96221C;
        int light = 0xFFD05442;
        if (player.hasEffect(MobEffects.WITHER)) {
            color = 0xFF3A3236;
            light = 0xFF6E6268;
        } else if (player.hasEffect(MobEffects.POISON)) {
            color = 0xFF6F7A1E;
            light = 0xFFA9B544;
        } else if (player.isFullyFrozen()) {
            color = 0xFF4A7FA0;
            light = 0xFF9CCBE2;
        }
        frame(graphics, y, width, HEALTH_HEIGHT, player.getHealth() / maxHealth, wound / maxHealth, color, light, 0xFFD9A05A);
        if (player.getAbsorptionAmount() > 0.0F) {
            int gold = Math.max(1, Math.round(width * Mth.clamp(player.getAbsorptionAmount() / maxHealth, 0.0F, 1.0F)));
            graphics.fill(BAR_X, y + HEALTH_HEIGHT - 2, BAR_X + gold, y + HEALTH_HEIGHT, 0xFFE0B83C);
        }
        y += HEALTH_HEIGHT + 5;
        float max = soul.maxStamina();
        boolean low = soul.stamina < 20.0F;
        frame(graphics, y, Math.min(most, Math.round(max * BAR_SCALE)), BAR_HEIGHT, soul.stamina / max, trail / max, low ? STAMINA_LOW : STAMINA, low ? STAMINA_TRAIL : STAMINA_LIGHT, STAMINA_TRAIL);
        y += BAR_HEIGHT + 5;
        boolean hungry = player.hasEffect(MobEffects.HUNGER);
        frame(graphics, y, 60, FOOD_HEIGHT, player.getFoodData().getFoodLevel() / 20.0F, 0.0F, hungry ? 0xFF7A7A2E : 0xFFB07832, hungry ? 0xFFA8A850 : 0xFFDEAA5A, 0);
    }

    private static void souls(GuiGraphicsExtractor graphics, Font font, LocalPlayer player, PlayerSoul soul) {
        int right = graphics.guiWidth() - 8;
        int bottom = graphics.guiHeight() - 8;
        String text = String.valueOf(Math.max(0, shownSouls));
        int boxWidth = Math.max(54, font.width(text) + 26);
        int left = right - boxWidth;
        int top = bottom - 16;
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, FRAME);
        graphics.fill(left, top, right, bottom, 0xB0100C08);
        graphics.fill(left, top, right, top + 1, FRAME_LIGHT);
        graphics.fill(left, bottom - 1, right, bottom, FRAME_LIGHT);
        graphics.fakeItem(new ItemStack(Dushi.SOUL_STAIN_ITEM.get()), left + 1, top);
        graphics.text(font, text, right - 4 - font.width(text), top + 4, 0xFFE8F4FF, true);
        if (gained > 0) {
            String plus = "+" + gained;
            int alpha = gainedAge < 45 ? 255 : Math.max(0, 255 - (gainedAge - 45) * 17);
            if (alpha > 8) {
                graphics.text(font, plus, right - 4 - font.width(plus), top - 11, (alpha << 24) | 0x9FE3FF, true);
            }
        }
        // The charm worn, to the left of where the flask is.
        com.keykeeper.dushi.Charm charm = com.keykeeper.dushi.Charm.byId(soul.charm);
        if (charm != null) {
            int x = left - 44;
            graphics.fill(x - 2, top - 1, x + 18, bottom + 1, FRAME);
            graphics.fill(x - 1, top, x + 17, bottom, 0xB0100C08);
            graphics.fakeItem(new ItemStack(Dushi.CHARMS.get(charm).get()), x, top);
        }
        // The flask and its gulps, to the left of the souls.
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof FlaskItem) {
                int x = left - 22;
                graphics.fill(x - 2, top - 1, x + 18, bottom + 1, FRAME);
                graphics.fill(x - 1, top, x + 17, bottom, 0xB0100C08);
                graphics.fakeItem(stack, x, top);
                String count = String.valueOf(FlaskItem.charges(stack));
                graphics.text(font, count, x + 17 - font.width(count), top + 8, FlaskItem.charges(stack) > 0 ? 0xFFFFC870 : 0xFF8A8A8A, true);
                break;
            }
        }
        if (soul.lostSouls > 0) {
            String lost = Component.translatable("hud.unfading_dawn.lost", soul.lostSouls).getString();
            graphics.text(font, lost, right - font.width(lost), bottom + 0 - 28 - (gained > 0 ? 10 : 0), 0xC0B8C8D8, true);
        }
    }

    /** What a player who lies, raises somebody or watches has to know: how long it still takes, and what can be done. */
    private static void together(GuiGraphicsExtractor graphics, Font font, PlayerSoul soul) {
        int y = graphics.guiHeight() * 3 / 5;
        if (soul.down > 0) {
            boolean raised = soul.lift > 0;
            line(graphics, font, Component.translatable(raised ? "hud.unfading_dawn.coop.raised" : "hud.unfading_dawn.coop.down"), y, 0xFFE8D8B8);
            bar(graphics, y + 14, raised ? soul.lift / (float) Coop.LIFT_TICKS : soul.down / (float) Coop.DOWN_TICKS, raised ? 0xFFFFB050 : 0xFFB01A1A);
            if (!raised) {
                line(graphics, font, Component.translatable("hud.unfading_dawn.coop.give_up", Minecraft.getInstance().options.keyJump.getTranslatedKeyMessage(),
                        (soul.down + 19) / 20), y + 24, 0xFFA8A098);
            }
        } else if (soul.helping > 0) {
            line(graphics, font, Component.translatable("hud.unfading_dawn.coop.helping"), y, 0xFFE8D8B8);
            bar(graphics, y + 14, soul.helping / (float) Coop.LIFT_TICKS, 0xFFFFB050);
        } else if (soul.fallen) {
            line(graphics, font, Component.translatable("hud.unfading_dawn.coop.watching"), graphics.guiHeight() - 40, 0xFFE8D8B8);
            line(graphics, font, Component.translatable("hud.unfading_dawn.coop.next", Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage()),
                    graphics.guiHeight() - 28, 0xFFA8A098);
        }
    }

    private static void line(GuiGraphicsExtractor graphics, Font font, Component text, int y, int color) {
        graphics.text(font, text, (graphics.guiWidth() - font.width(text)) / 2, y, color, true);
    }

    private static void bar(GuiGraphicsExtractor graphics, int y, float share, int color) {
        int width = 120;
        int x = (graphics.guiWidth() - width) / 2;
        graphics.fill(x - 2, y - 2, x + width + 2, y + 6, FRAME);
        graphics.fill(x - 1, y - 1, x + width + 1, y + 5, FRAME_LIGHT);
        graphics.fill(x, y, x + width, y + 4, BAR_BACK);
        graphics.fill(x, y, x + Math.round(width * Mth.clamp(share, 0.0F, 1.0F)), y + 4, color);
    }

    private static void banner(GuiGraphicsExtractor graphics, Font font, float partialTick) {
        float age = bannerAge + partialTick;
        float alpha;
        if (age < BANNER_IN) {
            alpha = age / BANNER_IN;
        } else if (age < BANNER_IN + BANNER_HOLD) {
            alpha = 1.0F;
        } else {
            alpha = 1.0F - (age - BANNER_IN - BANNER_HOLD) / BANNER_OUT;
        }
        alpha = Mth.clamp(alpha, 0.0F, 1.0F);
        if (alpha <= 0.03F) {
            return;
        }
        int width = graphics.guiWidth();
        int centreY = graphics.guiHeight() * 2 / 5;
        int shade = (int) (alpha * 150.0F);
        // A dark band that fades out towards its upper and lower edges.
        graphics.fillGradient(0, centreY - 30, width, centreY - 8, 0x00000000, shade << 24);
        graphics.fill(0, centreY - 8, width, centreY + 14, shade << 24);
        graphics.fillGradient(0, centreY + 14, width, centreY + 36, shade << 24, 0x00000000);
        Component text = Component.translatable(bannerKey);
        float scale = 2.5F + 0.25F * Math.min(1.0F, age / (BANNER_IN + BANNER_HOLD));
        int color = ((int) (alpha * 255.0F) << 24) | BANNER_COLORS[bannerStyle];
        graphics.pose().pushMatrix();
        graphics.pose().translate(width / 2.0F, centreY + 3.0F);
        graphics.pose().scale(scale, scale);
        graphics.text(font, text, -font.width(text) / 2, -font.lineHeight / 2, color, true);
        graphics.pose().popMatrix();
    }
}
