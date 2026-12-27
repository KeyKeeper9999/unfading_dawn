package com.keykeeper.dushi.item;

import java.util.function.Consumer;

import com.keykeeper.dushi.SpellSchool;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * Held in one hand, it lets the spells of its school in the other hand be cast. Does nothing by itself; the better ones make
 * a spell stronger, or cheaper, or stronger and dearer.
 */
public class CatalystItem extends Item {
    public final SpellSchool school;
    /** What the strength of a spell is multiplied by. */
    public final float power;
    /** What the stamina a spell costs is multiplied by. */
    public final float cost;

    public CatalystItem(Item.Properties properties, SpellSchool school) {
        this(properties, school, 1.0F, 1.0F);
    }

    public CatalystItem(Item.Properties properties, SpellSchool school, float power, float cost) {
        super(properties);
        this.school = school;
        this.power = power;
        this.cost = cost;
    }

    /** The catalyst of {@code school} the player holds, or null. */
    public static CatalystItem held(Player player, SpellSchool school) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).getItem() instanceof CatalystItem catalyst && catalyst.school == school) {
                return catalyst;
            }
        }
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
        builder.accept(Component.translatable("tooltip.unfading_dawn.catalyst." + this.school.key()).withStyle(ChatFormatting.GRAY));
        if (this.power != 1.0F) {
            builder.accept(Component.translatable("tooltip.unfading_dawn.catalyst_power", Math.round((this.power - 1.0F) * 100.0F)).withStyle(ChatFormatting.DARK_AQUA));
        }
        if (this.cost != 1.0F) {
            builder.accept(Component.translatable(this.cost < 1.0F ? "tooltip.unfading_dawn.catalyst_cheaper" : "tooltip.unfading_dawn.catalyst_dearer",
                    Math.round(Math.abs(this.cost - 1.0F) * 100.0F)).withStyle(this.cost < 1.0F ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_RED));
        }
        builder.accept(Component.translatable("tooltip.unfading_dawn.catalyst_use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
