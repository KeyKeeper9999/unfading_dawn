package com.keykeeper.dushi.client;

import java.util.ArrayList;
import java.util.List;

import com.keykeeper.dushi.Net;
import com.keykeeper.dushi.PlayerSoul;
import com.keykeeper.dushi.Shop;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * A trader's wares: a grid of what he has laid out, each thing with its price in souls, and a word if he keeps something back. A click buys.
 * The other tab is what the player has on them, slot by slot, with what the trader gives for it: a click picks a thing, a second one sells it.
 */
public class ShopScreen extends Screen {
    private static final int COLUMNS = 7;
    private static final int CELL_WIDTH = 34;
    private static final int SELL_COLUMNS = 9;
    private static final int SELL_ROWS = 4;
    private static final int SELL_WIDTH = 33;
    private static final int CELL_HEIGHT = 36;
    private static final int FRAME = 0xFF16120E;
    private static final int FRAME_LIGHT = 0xFF6B5A40;
    private static final int BACK = 0xE61A1510;
    private static final int GOLD = 0xFFE8C873;
    private static final int SOULS = 0xFF9FE3FF;
    private static final int RED = 0xFFD06A5A;

    private static final int GREY = 0xFF9A8F7C;

    private final Net.OpenShop shop;
    private final List<Shop.Ware> wares = new ArrayList<>();
    /** Whether there is more in his list than he has laid out. */
    private final boolean more;
    private Button[] buttons;
    private ItemStack[] stacks;
    /** Whether the player's own things are shown and not the wares. */
    private boolean selling;
    /** The slot of what was clicked once, or -1. */
    private int picked = -1;
    private ItemStack pickedStack = ItemStack.EMPTY;

    public ShopScreen(Net.OpenShop shop) {
        super(Component.translatable("screen.unfading_dawn.shop." + shop.trader()));
        this.shop = shop;
        List<Shop.Ware> all = Shop.wares(shop.trader());
        for (int index : shop.open()) {
            this.wares.add(all.get(index));
        }
        this.more = this.wares.size() < all.size();
    }

    /** Opens on the tab where the player sells. */
    public ShopScreen selling() {
        this.selling = true;
        return this;
    }

    private int columns() {
        return this.selling ? SELL_COLUMNS : COLUMNS;
    }

    private int cellWidth() {
        return this.selling ? SELL_WIDTH : CELL_WIDTH;
    }

    /** The inventory's slot shown in a cell: the three rows of the bag, then the belt, as the inventory itself shows them. */
    private static int slot(int cell) {
        return cell < 27 ? cell + 9 : cell - 27;
    }

    private int rows() {
        return this.selling ? SELL_ROWS : (this.wares.size() + COLUMNS - 1) / COLUMNS;
    }

    private int panelWidth() {
        return this.columns() * this.cellWidth() + 16;
    }

    private int panelHeight() {
        return this.rows() * CELL_HEIGHT + 70 + (this.more || this.selling ? 14 : 0);
    }

    private int left() {
        return (this.width - this.panelWidth()) / 2;
    }

    private int top() {
        return Math.max(4, (this.height - this.panelHeight()) / 2);
    }

    @Override
    protected void init() {
        int cells = this.selling ? SELL_COLUMNS * SELL_ROWS : this.wares.size();
        this.buttons = new Button[cells];
        this.stacks = new ItemStack[cells];
        this.picked = -1;
        Button buy = this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.shop.buy"), button -> this.turn(false))
                .bounds(this.left() + 8, this.top() + 17, 56, 14).build());
        Button sell = this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.shop.sell"), button -> this.turn(true))
                .bounds(this.left() + 66, this.top() + 17, 56, 14).build());
        buy.active = this.selling;
        sell.active = !this.selling;
        for (int i = 0; this.selling && i < cells; i++) {
            int cell = i;
            this.stacks[i] = ItemStack.EMPTY;
            this.buttons[i] = this.addRenderableWidget(Button.builder(Component.empty(), button -> this.sell(cell))
                    .bounds(this.left() + 8 + (i % SELL_COLUMNS) * SELL_WIDTH + 1, this.top() + 36 + (i / SELL_COLUMNS) * CELL_HEIGHT, SELL_WIDTH - 2, CELL_HEIGHT - 2).build());
        }
        for (int i = 0; !this.selling && i < cells; i++) {
            int index = this.shop.open().get(i);
            this.stacks[i] = this.wares.get(i).stack().get();
            this.buttons[i] = this.addRenderableWidget(Button.builder(Component.empty(),
                    button -> ClientPacketDistributor.sendToServer(new Net.Buy(this.shop.entityId(), index)))
                    .bounds(this.left() + 8 + (i % COLUMNS) * CELL_WIDTH + 1, this.top() + 36 + (i / COLUMNS) * CELL_HEIGHT, CELL_WIDTH - 2, CELL_HEIGHT - 2).build());
        }
        this.addRenderableWidget(Button.builder(Component.translatable("screen.unfading_dawn.shop.leave"), button -> this.onClose())
                .bounds(this.width / 2 - 60, this.top() + this.panelHeight() - 26, 120, 20).build());
        this.updateButtons();
    }

    private void turn(boolean selling) {
        this.selling = selling;
        this.rebuildWidgets();
    }

    /** A first click picks the thing, a second one on it sells: all of the stack, or one with shift held. */
    private void sell(int cell) {
        ItemStack stack = this.stacks[cell];
        if (stack.isEmpty()) {
            return;
        }
        if (this.picked != cell) {
            this.picked = cell;
            this.pickedStack = stack.copy();
            return;
        }
        int count = this.minecraft.hasShiftDown() ? 1 : stack.getCount();
        ClientPacketDistributor.sendToServer(new Net.Sell(this.shop.entityId(), slot(cell), BuiltInRegistries.ITEM.getId(stack.getItem()), count));
        if (count == stack.getCount()) {
            this.picked = -1;
        }
    }

    private void updateButtons() {
        if (this.minecraft.player == null || this.buttons == null) {
            return;
        }
        if (this.selling) {
            for (int i = 0; i < this.buttons.length; i++) {
                this.stacks[i] = this.minecraft.player.getInventory().getItem(slot(i));
                this.buttons[i].active = Shop.gives(this.stacks[i], 1) > 0 || Shop.gives(this.stacks[i], this.stacks[i].getCount()) > 0;
            }
            if (this.picked >= 0 && !ItemStack.isSameItemSameComponents(this.stacks[this.picked], this.pickedStack)) {
                this.picked = -1;
            }
            return;
        }
        int souls = PlayerSoul.of(this.minecraft.player).souls;
        boolean free = this.minecraft.player.isCreative();
        for (int i = 0; i < this.buttons.length; i++) {
            this.buttons[i].active = free || souls >= this.wares.get(i).price();
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.updateButtons();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        int left = this.left();
        int top = this.top();
        int right = left + this.panelWidth();
        int bottom = top + this.panelHeight();
        graphics.fill(left - 2, top - 2, right + 2, bottom + 2, FRAME);
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, FRAME_LIGHT);
        graphics.fill(left, top, right, bottom, BACK);
        graphics.centeredText(this.font, this.title, this.width / 2, top + 8, GOLD);
        if (this.minecraft.player != null) {
            Component souls = Component.translatable("screen.unfading_dawn.hearth.souls", PlayerSoul.of(this.minecraft.player).souls);
            graphics.text(this.font, souls, right - 10 - this.font.width(souls), top + 21, SOULS);
        }
        graphics.fill(left + 8, top + 32, right - 8, top + 33, FRAME_LIGHT);
        if (this.selling) {
            graphics.centeredText(this.font, Component.translatable(this.picked < 0 ? "screen.unfading_dawn.shop.sell_hint" : "screen.unfading_dawn.shop.sell_again"),
                    this.width / 2, bottom - 40, this.picked < 0 ? GREY : GOLD);
        } else if (this.more) {
            graphics.centeredText(this.font, Component.translatable("screen.unfading_dawn.shop.more"), this.width / 2, bottom - 40, GREY);
        }
    }

    /** The wares are drawn over their buttons: the thing itself, and its price under it. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (this.buttons == null || this.minecraft.player == null) {
            return;
        }
        if (this.selling) {
            this.drawOwn(graphics, mouseX, mouseY);
            return;
        }
        int souls = PlayerSoul.of(this.minecraft.player).souls;
        for (int i = 0; i < this.buttons.length; i++) {
            Button button = this.buttons[i];
            int x = button.getX() + (button.getWidth() - 16) / 2;
            int y = button.getY() + 3;
            graphics.item(this.stacks[i], x, y);
            graphics.itemDecorations(this.font, this.stacks[i], x, y);
            String price = String.valueOf(this.wares.get(i).price());
            boolean enough = souls >= this.wares.get(i).price() || this.minecraft.player.isCreative();
            graphics.text(this.font, price, button.getX() + (button.getWidth() - this.font.width(price)) / 2, button.getY() + 23, enough ? SOULS : RED, true);
            if (button.isHovered()) {
                graphics.setTooltipForNextFrame(this.font, this.stacks[i], mouseX, mouseY);
            }
        }
    }

    private void drawOwn(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        for (int i = 0; i < this.buttons.length; i++) {
            ItemStack stack = this.stacks[i];
            if (stack.isEmpty()) {
                continue;
            }
            Button button = this.buttons[i];
            int x = button.getX() + (button.getWidth() - 16) / 2;
            int y = button.getY() + 3;
            if (i == this.picked) {
                graphics.fill(button.getX() + 1, button.getY() + 1, button.getX() + button.getWidth() - 1, button.getY() + button.getHeight() - 1, 0x80E8C873);
            }
            graphics.item(stack, x, y);
            graphics.itemDecorations(this.font, stack, x, y);
            if (button.active) {
                String price = String.valueOf(Shop.gives(stack, this.minecraft.hasShiftDown() ? 1 : stack.getCount()));
                graphics.text(this.font, price, button.getX() + (button.getWidth() - this.font.width(price)) / 2, button.getY() + 23, SOULS, true);
            } else {
                graphics.fill(button.getX() + 1, button.getY() + 1, button.getX() + button.getWidth() - 1, button.getY() + button.getHeight() - 1, 0xA01A1510);
            }
            if (button.isHovered()) {
                graphics.setTooltipForNextFrame(this.font, stack, mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
