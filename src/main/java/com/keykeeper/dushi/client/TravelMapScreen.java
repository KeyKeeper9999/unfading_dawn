package com.keykeeper.dushi.client;

import java.util.List;

import com.keykeeper.dushi.Dushi;
import com.keykeeper.dushi.Net;
import com.keykeeper.dushi.TravelMap;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The way from hearth to hearth over a picture of the country (tools/gen_travel_map.py draws it from the map's own blocks): a
 * light on it for every hearth the player has rested at, mist over every place whose gate still stands. A click on a light
 * is the way there. What lies under other things - the quarry's drifts, the Sky Beneath - is a second picture.
 */
public class TravelMapScreen extends Screen {
    private static final int MARGIN = 8;
    private static final int HEAD = 20;
    private static final int FOOT = 28;
    private static final int FRAME = 0xFF16120E;
    private static final int FRAME_LIGHT = 0xFF6B5A40;
    private static final int BACK = 0xE61A1510;
    private static final int GOLD = 0xFFE8C873;
    private static final int DIM = 0xFF9A8F7C;
    private static final float CLOSEST = 3.0F;
    /** How near a light the cursor must be to be on it. */
    private static final double TOUCH = 7.0;
    private static final Identifier[] PICTURES = {Dushi.id("textures/gui/travel/ground.png"), Dushi.id("textures/gui/travel/under.png")};

    private final List<Net.Stop> stops = HearthScreen.stops;
    private final int open = HearthScreen.open;
    private int layer;
    /** The point of the picture in the middle of the view, and how many of the screen's points a block takes; 0 until the view is first laid out. */
    private double centreX;
    private double centreY;
    private float zoom;
    /** The light the button went down on (-1: none), and whether the map has been moved since. */
    private int pressed = -1;
    private boolean holding;
    private double dragged;
    private int ticks;
    /** For the test of the map: where the cursor is taken to be. */
    double[] pointer;

    public TravelMapScreen() {
        super(Component.translatable("screen.unfading_dawn.travel"));
        for (Net.Stop stop : this.stops) {
            if (stop.here() && stop.layer() == TravelMap.UNDER) {
                this.layer = TravelMap.UNDER;
            }
        }
    }

    // ------------------------------------------------------------------ the view

    private int viewLeft() {
        return MARGIN + 2;
    }

    private int viewTop() {
        return MARGIN + HEAD;
    }

    private int viewWidth() {
        return this.width - 2 * (MARGIN + 2);
    }

    private int viewHeight() {
        return this.height - 2 * MARGIN - HEAD - FOOT;
    }

    /** The whole country in the view. */
    private float farthest() {
        return Math.min((float) this.viewWidth() / TravelMap.width, (float) this.viewHeight() / TravelMap.height);
    }

    private boolean isOpen(int zone) {
        return (this.open & 1 << zone) != 0;
    }

    private boolean anythingUnder() {
        for (String id : TravelMap.DEEP.keySet()) {
            if (this.isOpen(TravelMap.zone(id))) {
                return true;
            }
        }
        return this.stops.stream().anyMatch(stop -> stop.layer() == TravelMap.UNDER);
    }

    /** Shows a picture from its beginning: the ground whole, what lies under it no wider than what is open of it. */
    private void show(int layer) {
        this.layer = layer;
        int left = 0;
        int top = 0;
        int right = TravelMap.width;
        int bottom = TravelMap.height;
        if (layer == TravelMap.UNDER) {
            boolean any = false;
            for (var entry : TravelMap.DEEP.entrySet()) {
                if (this.isOpen(TravelMap.zone(entry.getKey()))) {
                    int[] box = entry.getValue();
                    left = any ? Math.min(left, box[0]) : box[0];
                    top = any ? Math.min(top, box[1]) : box[1];
                    right = any ? Math.max(right, box[2]) : box[2];
                    bottom = any ? Math.max(bottom, box[3]) : box[3];
                    any = true;
                }
            }
        }
        this.centreX = (left + right) / 2.0;
        this.centreY = (top + bottom) / 2.0;
        int room = layer == TravelMap.UNDER ? 40 : 0;
        this.zoom = Math.min((float) this.viewWidth() / (right - left + room), (float) this.viewHeight() / (bottom - top + room));
        this.keepInside();
    }

    private void keepInside() {
        this.zoom = Math.max(this.farthest(), Math.min(CLOSEST, this.zoom));
        double halfX = this.viewWidth() / 2.0 / this.zoom;
        double halfY = this.viewHeight() / 2.0 / this.zoom;
        this.centreX = halfX * 2.0 >= TravelMap.width ? TravelMap.width / 2.0 : Math.max(halfX, Math.min(TravelMap.width - halfX, this.centreX));
        this.centreY = halfY * 2.0 >= TravelMap.height ? TravelMap.height / 2.0 : Math.max(halfY, Math.min(TravelMap.height - halfY, this.centreY));
    }

    private double screenX(double mapX) {
        return this.viewLeft() + this.viewWidth() / 2.0 + (mapX - this.centreX) * this.zoom;
    }

    private double screenY(double mapY) {
        return this.viewTop() + this.viewHeight() / 2.0 + (mapY - this.centreY) * this.zoom;
    }

    private double stopX(Net.Stop stop) {
        return this.screenX(stop.pos().getX() - TravelMap.originX + 0.5);
    }

    private double stopY(Net.Stop stop) {
        return this.screenY(stop.pos().getZ() - TravelMap.originZ + 0.5);
    }

    private boolean inView(double x, double y) {
        return x >= this.viewLeft() && x < this.viewLeft() + this.viewWidth() && y >= this.viewTop() && y < this.viewTop() + this.viewHeight();
    }

    /** The light nearest to a point of the screen, or -1. */
    private int stopAt(double x, double y) {
        int found = -1;
        double best = TOUCH * TOUCH;
        for (int i = 0; this.inView(x, y) && i < this.stops.size(); i++) {
            Net.Stop stop = this.stops.get(i);
            double dx = this.stopX(stop) - x;
            double dy = this.stopY(stop) - y;
            if (stop.layer() == this.layer && dx * dx + dy * dy < best) {
                best = dx * dx + dy * dy;
                found = i;
            }
        }
        return found;
    }

    // ------------------------------------------------------------------ buttons and mouse

    @Override
    protected void init() {
        if (this.zoom == 0.0F) {
            this.show(this.layer);
        } else {
            this.keepInside();
        }
        int y = this.height - MARGIN - 23;
        int left = MARGIN + 6;
        int right = this.width - MARGIN - 6;
        Button ground = this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.travel.ground"), button -> this.turnTo(TravelMap.GROUND))
                .bounds(left, y, 78, 18).build());
        Button under = this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.travel.under"), button -> this.turnTo(TravelMap.UNDER))
                .bounds(left + 82, y, 78, 18).build());
        ground.active = this.layer != TravelMap.GROUND;
        under.active = this.layer != TravelMap.UNDER && this.anythingUnder();
        this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.travel.list"), button -> this.minecraft.gui.setScreen(new TravelScreen()))
                .bounds(right - 142, y, 66, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.travel.back"), button -> this.minecraft.gui.setScreen(new HearthScreen()))
                .bounds(right - 72, y, 72, 18).build());
    }

    void turnTo(int layer) {
        this.show(layer);
        this.rebuildWidgets();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && this.inView(event.x(), event.y())) {
            this.pressed = this.stopAt(event.x(), event.y());
            this.holding = true;
            this.dragged = 0.0;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.holding) {
            this.dragged += Math.abs(dx) + Math.abs(dy);
            // (a hand that trembles on a light still means the light)
            if (this.pressed < 0 || this.dragged > 4.0) {
                this.centreX -= dx / this.zoom;
                this.centreY -= dy / this.zoom;
                this.keepInside();
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.holding && event.button() == 0) {
            this.holding = false;
            int stop = this.pressed;
            this.pressed = -1;
            if (stop >= 0 && this.dragged <= 4.0 && !this.stops.get(stop).here()) {
                this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                ClientPacketDistributor.sendToServer(new Net.Travel(stop));
                this.onClose();
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0 && this.inView(mouseX, mouseY)) {
            // what is under the cursor stays under it
            double atX = this.centreX + (mouseX - this.screenX(this.centreX)) / this.zoom;
            double atY = this.centreY + (mouseY - this.screenY(this.centreY)) / this.zoom;
            double offX = (mouseX - this.screenX(this.centreX));
            double offY = (mouseY - this.screenY(this.centreY));
            this.zoom = Math.max(this.farthest(), Math.min(CLOSEST, this.zoom * (float) Math.pow(1.25, scrollY)));
            this.centreX = atX - offX / this.zoom;
            this.centreY = atY - offY / this.zoom;
            this.keepInside();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void tick() {
        super.tick();
        this.ticks++;
    }

    /** For the test of the map: where on the screen the light of a hearth is, or null. */
    double[] lightOf(String site) {
        for (Net.Stop stop : this.stops) {
            if (stop.site().equals(site) && stop.layer() == this.layer) {
                return new double[] {this.stopX(stop), this.stopY(stop)};
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        int right = this.width - MARGIN;
        int bottom = this.height - MARGIN;
        graphics.fill(MARGIN - 2, MARGIN - 2, right + 2, bottom + 2, FRAME);
        graphics.fill(MARGIN - 1, MARGIN - 1, right + 1, bottom + 1, FRAME_LIGHT);
        graphics.fill(MARGIN, MARGIN, right, bottom, BACK);
        graphics.centeredText(this.font, this.title, this.width / 2, MARGIN + 6, GOLD);
        int left = this.viewLeft();
        int top = this.viewTop();
        graphics.fill(left - 1, top - 1, left + this.viewWidth() + 1, top + this.viewHeight() + 1, FRAME_LIGHT);
        graphics.fill(left, top, left + this.viewWidth(), top + this.viewHeight(), FRAME);
        graphics.enableScissor(left, top, left + this.viewWidth(), top + this.viewHeight());
        this.drawPicture(graphics);
        this.drawNames(graphics);
        if (this.pointer != null) {
            mouseX = (int) this.pointer[0];
            mouseY = (int) this.pointer[1];
        }
        int hovered = this.stopAt(mouseX, mouseY);
        for (int i = 0; i < this.stops.size(); i++) {
            if (this.stops.get(i).layer() == this.layer && i != hovered) {
                this.drawLight(graphics, this.stops.get(i), false);
            }
        }
        if (hovered >= 0) {
            this.drawLight(graphics, this.stops.get(hovered), true);
        }
        graphics.disableScissor();
        // between the buttons, where there is room for it
        Component hint = Component.translatable("screen.unfading_dawn.travel.map_hint");
        int from = MARGIN + 6 + 160;
        int to = right - 6 - 142;
        if (this.font.width(hint) + 8 <= to - from) {
            graphics.centeredText(this.font, hint, (from + to) / 2, bottom - 18, DIM);
        }
        if (hovered >= 0) {
            Net.Stop stop = this.stops.get(hovered);
            graphics.setComponentTooltipForNextFrame(this.font, List.of(TravelScreen.name(stop).copy().withColor(GOLD & 0xFFFFFF),
                    Component.translatable(stop.here() ? "screen.unfading_dawn.travel.here" : "screen.unfading_dawn.travel.click").withColor(DIM & 0xFFFFFF)), mouseX, mouseY);
        }
    }

    private void drawPicture(GuiGraphicsExtractor graphics) {
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) this.screenX(0.0), (float) this.screenY(0.0));
        graphics.pose().scale(this.zoom, this.zoom);
        graphics.blit(RenderPipelines.GUI_TEXTURED, PICTURES[this.layer], 0, 0, 0.0F, 0.0F, TravelMap.width, TravelMap.height, TravelMap.width, TravelMap.height);
        for (int i = 0; i < TravelMap.ZONES.size(); i++) {
            TravelMap.Zone zone = TravelMap.ZONES.get(i);
            if (zone.layer() == this.layer && !this.isOpen(i)) {
                int w = zone.right() - zone.left();
                int h = zone.bottom() - zone.top();
                graphics.blit(RenderPipelines.GUI_TEXTURED, Dushi.id("textures/gui/travel/fog_" + zone.id() + ".png"), zone.left(), zone.top(), 0.0F, 0.0F, w, h, w, h);
            }
        }
        graphics.pose().popMatrix();
    }

    /** The names of the places that are open, each on a dark strip: the country under it is too motley to read letters on. */
    private void drawNames(GuiGraphicsExtractor graphics) {
        for (int i = 0; i < TravelMap.ZONES.size(); i++) {
            TravelMap.Zone zone = TravelMap.ZONES.get(i);
            // (the quarry is on both pictures)
            if (!this.isOpen(i) || zone.layer() != this.layer && !(this.layer == TravelMap.UNDER && TravelMap.DEEP.containsKey(zone.id()))) {
                continue;
            }
            int x = zone.nameX();
            int y = zone.nameY();
            if (this.layer == TravelMap.UNDER) {
                int[] box = TravelMap.DEEP.get(zone.id());
                x = (box[0] + box[2]) / 2;
                y = box[1] - 6;
            }
            graphics.pose().pushMatrix();
            graphics.pose().translate((float) this.screenX(x), (float) this.screenY(y));
            Component name = Component.translatable("place.unfading_dawn." + zone.id());
            int half = this.font.width(name) / 2 + 4;
            graphics.fill(-half, -7, half, 7, 0xB0100C09);
            graphics.fill(-half, 6, half, 7, 0xB06B5A40);
            graphics.centeredText(this.font, name, 0, -4, 0xFFE9DFC8);
            graphics.pose().popMatrix();
        }
    }

    /** A hearth: an ember with a dark rim; the one the player sits by has a ring about it that breathes. */
    private void drawLight(GuiGraphicsExtractor graphics, Net.Stop stop, boolean hovered) {
        int x = (int) Math.round(this.stopX(stop));
        int y = (int) Math.round(this.stopY(stop));
        if (stop.here()) {
            int glow = (int) (110 + 90 * Math.sin(this.ticks * 0.15));
            disc(graphics, x, y, 7, glow << 24 | 0xFFE9B0);
        }
        int grown = hovered ? 1 : 0;
        disc(graphics, x, y, 4 + grown, 0xFF1A0E06);
        disc(graphics, x, y, 3 + grown, hovered ? 0xFFFFD98A : 0xFFE0701E);
        disc(graphics, x, y, 1 + grown, hovered ? 0xFFFFFFFF : 0xFFFFE08A);
    }

    private static void disc(GuiGraphicsExtractor graphics, int x, int y, int radius, int colour) {
        for (int row = -radius; row <= radius; row++) {
            int half = (int) Math.round(Math.sqrt((radius + 0.4) * (radius + 0.4) - row * row) - 0.5);
            graphics.fill(x - half, y + row, x + half + 1, y + row + 1, colour);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
