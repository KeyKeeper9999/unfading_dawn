package com.keykeeper.dushi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.keykeeper.dushi.entity.FolkEntity;
import com.keykeeper.dushi.entity.KeykeeperEntity;
import com.keykeeper.dushi.item.SoulItem;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/**
 * What the keykeeper and the folk ({@link Folk}) sell for souls. A trader has the plain things of his place from the first,
 * and lays out better ones when a lord of it has fallen ({@link Ware#after}, read off {@link ClockState#slain}). The lists are the
 * same on both sides; a purchase is named by the trader and its index in his whole list, and which of them are laid out is
 * for the server to say ({@link #open}). Every one of them buys, too, and all at the same price ({@link #gives}).
 */
public final class Shop {
    public static final String KEYKEEPER = "keykeeper";

    /** @param after the lord who has to fall before this is laid out, or null */
    public record Ware(Supplier<ItemStack> stack, int price, String after) {}

    private static Map<String, List<Ware>> traders;

    private Shop() {}

    /** The whole list of a trader, what he keeps back included; empty for one who does not trade. */
    public static List<Ware> wares(String trader) {
        if (traders == null) {
            Map<String, List<Ware>> all = new HashMap<>();
            all.put(KEYKEEPER, keykeeper());
            all.put(Folk.CANDLEWIFE.id, candlewife());
            all.put(Folk.DEBTOR.id, debtor());
            all.put(Folk.CARVER.id, carver());
            all.put(Folk.FERRYMAN.id, ferryman());
            all.put(Folk.CELLARER.id, cellarer());
            traders = Map.copyOf(all);
        }
        return traders.getOrDefault(trader, List.of());
    }

    /** Whose list this one sells from. */
    public static String trader(Entity entity) {
        return entity instanceof KeykeeperEntity ? KEYKEEPER : entity instanceof FolkEntity folk ? folk.who().id : "";
    }

    /** The places in his list of what he has laid out by now. */
    public static List<Integer> open(ServerLevel level, String trader) {
        return open(trader, lord -> Clock.slain(level, lord));
    }

    public static List<Integer> open(String trader, Predicate<String> slain) {
        List<Integer> open = new ArrayList<>();
        List<Ware> list = wares(trader);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).after() == null || slain.test(list.get(i).after())) {
                open.add(i);
            }
        }
        return open;
    }

    // ------------------------------------------------------------------ what they buy

    /** The share of a thing's worth a trader gives for it. */
    private static final float GIVES = 0.25F;

    private static Map<Item, Float> worth;

    /**
     * What one of each thing is worth: the least it can be had for, bought or made at the anvil - so that nothing is ever bought
     * or made to be sold again. What is in neither list is priced here; what has no price nobody takes (keys, the flask, souls).
     */
    private static Map<Item, Float> worth() {
        if (worth == null) {
            Map<Item, Float> map = new HashMap<>();
            map.put(Dushi.BROKEN_SWORD.get(), 80.0F);
            map.put(Dushi.LEAD_LINE.get(), 9000.0F);
            map.put(Dushi.SHATUN_HIDE.get(), 900.0F);
            map.put(Dushi.CRAB_SHELL.get(), 600.0F);
            map.put(Dushi.RYE_STRAW.get(), 600.0F);
            map.put(Dushi.FLOUR_SACK.get(), 500.0F);
            map.put(Dushi.CLOCK_BRASS.get(), 900.0F);
            map.put(Dushi.DUSK_SLIVER.get(), 900.0F);
            Dushi.CHARMS.values().forEach(charm -> map.put(charm.get(), 1600.0F));
            for (String trader : List.of(KEYKEEPER, Folk.CANDLEWIFE.id, Folk.DEBTOR.id, Folk.CARVER.id, Folk.FERRYMAN.id, Folk.CELLARER.id)) {
                for (Ware ware : wares(trader)) {
                    ItemStack stack = ware.stack().get();
                    map.merge(stack.getItem(), (float) ware.price() / stack.getCount(), Math::min);
                }
            }
            for (Forge.Recipe recipe : Forge.recipes()) {
                float cost = recipe.souls();
                for (Forge.Part part : recipe.parts()) {
                    Item item = part.item().get().asItem();
                    cost += part.count() * (item instanceof SoulItem soul ? soul.souls : map.getOrDefault(item, 0.0F));
                }
                ItemStack made = recipe.result().get();
                map.merge(made.getItem(), cost / made.getCount(), Math::min);
            }
            worth = map;
        }
        return worth;
    }

    /** What any trader gives for {@code count} of the thing in {@code stack}; 0 if he does not take it. */
    public static int gives(ItemStack stack, int count) {
        return stack.isEmpty() ? 0 : (int) (worth().getOrDefault(stack.getItem(), 0.0F) * count * GIVES);
    }

    // ------------------------------------------------------------------ what they sell

    /** Only what a newcomer needs to start with. Better arms are taken from the dead, found, bought further on, or made at an anvil. */
    private static List<Ware> keykeeper() {
        List<Ware> list = new ArrayList<>();
        add(list, Dushi.CLUB, 1, 150);
        add(list, Dushi.SHORTSWORD, 1, 300);
        add(list, Dushi.SHORT_BOW, 1, 500);
        add(list, () -> Items.ARROW, 16, 100);
        add(list, Dushi.PLANK_SHIELD, 1, 200);
        add(list, Dushi.ROUND_SHIELD, 1, 500);
        suit(list, ArmorSet.PRISONER, null, 100, 150, 120, 80);
        add(list, Dushi.SCHOLAR_STAFF, 1, 500);
        add(list, Dushi.SPELLS.get(Spell.SOUL_SHARD), 1, 600);
        add(list, Dushi.EMBER_GLOVE, 1, 500);
        add(list, Dushi.SPELLS.get(Spell.FLARE), 1, 700);
        add(list, Dushi.TAR_POT, 3, 150);
        add(list, Dushi.RETURN_EMBER, 1, 200);
        add(list, Dushi.CHARMS.get(Charm.ASH_KNOT), 1, 800);
        add(list, Dushi.TATTERED_CLOTH, 2, 120);
        add(list, Dushi.RUST_SCRAP, 2, 200);
        return List.copyOf(list);
    }

    /** Beads, miracles, embers; the vestments once there is nobody left to serve in them. */
    private static List<Ware> candlewife() {
        List<Ware> list = new ArrayList<>();
        add(list, Dushi.PRAYER_BEADS, 1, 500);
        add(list, Dushi.SPELLS.get(Spell.MEND), 1, 1000);
        add(list, Dushi.RETURN_EMBER, 1, 200);
        add(list, Dushi.TATTERED_CLOTH, 2, 120);
        add(list, Dushi.SPELLS.get(Spell.REBUKE), 1, 1200, "gravedigger");
        add(list, Dushi.RETURN_EMBER, 5, 900, "gravedigger");
        add(list, Dushi.SPELLS.get(Spell.LAST_LIGHT), 1, 2200, "chaplain");
        suit(list, ArmorSet.CHAPLAIN, "chaplain", 1600, 2400, 2000, 1600);
        return List.copyOf(list);
    }

    /** What is passed from cell to cell; then what the guard no longer needs. */
    private static List<Ware> debtor() {
        List<Ware> list = new ArrayList<>();
        add(list, Dushi.SHIV, 1, 200);
        add(list, Dushi.SHORT_BOW, 1, 500);
        add(list, () -> Items.ARROW, 16, 100);
        add(list, Dushi.TAR_POT, 3, 150);
        add(list, Dushi.RUST_SCRAP, 2, 200);
        add(list, Dushi.DAGGER, 1, 700, "overseer");
        add(list, Dushi.SABRE, 1, 1500, "overseer");
        add(list, Dushi.GUARD_SHIELD, 1, 1500, "overseer");
        add(list, Dushi.PILLORY_SHIELD, 1, 1500, "overseer");
        add(list, () -> Items.ARROW, 64, 350, "chaplain");
        add(list, Dushi.RUST_SCRAP, 8, 750, "chaplain");
        return List.copyOf(list);
    }

    /** The tools and the clothes of his trade. */
    private static List<Ware> carver() {
        List<Ware> list = new ArrayList<>();
        add(list, Dushi.IRON_WEDGE, 2, 500);
        add(list, Dushi.POWDER_POT, 3, 600);
        add(list, Dushi.QUARRY_PICK, 1, 3000);
        suit(list, ArmorSet.MASON, null, 1800, 2600, 2200, 1800);
        add(list, Dushi.CARVER_BUCKLER, 1, 3200, "taskmaster");
        add(list, Dushi.STONE_HAMMER, 1, 3200, "taskmaster");
        add(list, Dushi.MEASURING_ROD, 1, 3200, "taskmaster");
        add(list, Dushi.SPELLS.get(Spell.SOUL_SCATTER), 1, 3800, "stone_eater");
        add(list, Dushi.IRON_WEDGE, 8, 1800, "stone_eater");
        return List.copyOf(list);
    }

    /** What the Mire grows; and from the sea, once the helmsman who called him there is down, what a boat is rigged with. */
    private static List<Ware> ferryman() {
        List<Ware> list = new ArrayList<>();
        add(list, Dushi.WITHE, 3, 700);
        add(list, Dushi.BONE_SCALE, 2, 700);
        add(list, Dushi.BOAT_HOOK, 1, 4200);
        add(list, Dushi.FISH_SPEAR, 1, 4200);
        suit(list, ArmorSet.SCALE, null, 2600, 3800, 3200, 2600);
        add(list, Dushi.SCALE_SHIELD, 1, 5000, "wallower");
        add(list, Dushi.FISH_KNIFE, 1, 4500, "wallower");
        add(list, Dushi.WEEPING_BOUGH, 1, 5000, "wallower");
        add(list, Dushi.SPELLS.get(Spell.ROOT_SNARE), 1, 5500, "weeping_mother");
        add(list, Dushi.SPELLS.get(Spell.MARSH_FIRE), 1, 5500, "weeping_mother");
        add(list, Dushi.TARRED_ROPE, 3, 1800, "helmsman");
        add(list, Dushi.SAILCLOTH, 3, 1800, "helmsman");
        add(list, Dushi.SHELL_SHIELD, 1, 8000, "capsized");
        add(list, Dushi.SPELLS.get(Spell.EBB), 1, 8500, "capsized");
        return List.copyOf(list);
    }

    /** The stores of the skete, written off one line at a time. */
    private static List<Ware> cellarer() {
        List<Ware> list = new ArrayList<>();
        add(list, Dushi.WAX, 3, 1000);
        add(list, Dushi.LINEN, 3, 1100);
        add(list, Dushi.RETURN_EMBER, 5, 900);
        suit(list, ArmorSet.VIGIL, null, 3400, 5000, 4200, 3400);
        add(list, Dushi.WAKER_BOARD, 1, 6500, "shatun");
        add(list, Dushi.WAKER_MALLET, 1, 6500, "shatun");
        add(list, Dushi.WAX_PALM, 1, 6500, "shatun");
        add(list, Dushi.VIGIL_STAFF, 1, 7000, "elder");
        add(list, Dushi.SPELLS.get(Spell.HOT_WAX), 1, 7500, "elder");
        return List.copyOf(list);
    }

    private static void suit(List<Ware> list, ArmorSet set, String after, int... prices) {
        for (int piece = 0; piece < prices.length; piece++) {
            add(list, set.pieces().get(piece), 1, prices[piece], after);
        }
    }

    private static void add(List<Ware> list, Supplier<? extends ItemLike> item, int count, int price) {
        add(list, item, count, price, null);
    }

    private static void add(List<Ware> list, Supplier<? extends ItemLike> item, int count, int price, String after) {
        list.add(new Ware(() -> new ItemStack(item.get(), count), price, after));
    }
}
