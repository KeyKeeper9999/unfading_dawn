package com.keykeeper.dushi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.keykeeper.dushi.block.ShardBlock;
import com.keykeeper.dushi.entity.OwnDropEntity;
import com.keykeeper.dushi.entity.SoulsMob;
import com.keykeeper.dushi.item.CharmItem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/**
 * Every player finds their own things, each with their own luck: in the mod's chests, in the heaps of ash, and in what the
 * dead leave. The world holds one chest; what lies in it for whom is kept with the player ({@link PlayerOwn}).
 */
@EventBusSubscriber(modid = Dushi.MODID)
public final class OwnLoot {
    /** Whoever is this far from one of the dead when it falls gets nothing of it; a lord's share comes to them wherever they are. */
    private static final double SHARE_RANGE = 64.0;

    private OwnLoot() {}

    // ------------------------------------------------------------------ chests

    /** How many are looking into each chest: its lid is up while anybody is. */
    private static final Map<GlobalPos, Integer> LOOKING = new HashMap<>();

    /** The chest at {@code pos} if it is one the mod has filled and nobody has emptied for everyone, or null. */
    private static ChestBlockEntity chest(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof ChestBlock && level.getBlockEntity(pos) instanceof ChestBlockEntity chest
                && chest.getLootTable() != null && chest.getLootTable().identifier().getNamespace().equals(Dushi.MODID) ? chest : null;
    }

    @SubscribeEvent
    static void onUseChest(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) {
            return;
        }
        ServerLevel level = player.level();
        ChestBlockEntity chest = chest(level, event.getPos());
        if (chest == null) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!ChestBlock.isChestBlockedAt(level, event.getPos()) && chest.canOpen(player)) {
            Container box = box(player, level, chest);
            player.openMenu(new SimpleMenuProvider((id, inventory, who) -> ChestMenu.threeRows(id, inventory, box), chest.getDisplayName()));
        }
    }

    /** What lies in {@code chest} for this player; filled the first time they look, and remembered as they leave it. */
    static Container box(ServerPlayer player, ServerLevel level, ChestBlockEntity chest) {
        PlayerOwn own = PlayerOwn.of(player);
        BlockPos pos = chest.getBlockPos();
        String key = PlayerOwn.key(level, pos);
        Box box = new Box(own, key, level, chest);
        ItemContainerContents left = own.chests.get(key);
        if (left != null) {
            left.copyInto(box.getItems());
        } else {
            fill(player, level, chest, box);
            box.setChanged();
        }
        return box;
    }

    private static void fill(ServerPlayer player, ServerLevel level, ChestBlockEntity chest, Container into) {
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(chest.getBlockPos()))
                .withParameter(LootContextParams.THIS_ENTITY, player).create(LootContextParamSets.CHEST);
        level.getServer().reloadableRegistries().getLootTable(chest.getLootTable()).fill(into, params, level.getRandom().nextLong());
    }

    private static final class Box extends SimpleContainer {
        private final PlayerOwn own;
        private final String key;
        private final ServerLevel level;
        private final ChestBlockEntity chest;

        Box(PlayerOwn own, String key, ServerLevel level, ChestBlockEntity chest) {
            super(27);
            this.own = own;
            this.key = key;
            this.level = level;
            this.chest = chest;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            this.own.chests.put(this.key, ItemContainerContents.fromItems(this.getItems()));
        }

        @Override
        public boolean stillValid(Player player) {
            return Container.stillValidBlockEntity(this.chest, player);
        }

        @Override
        public void startOpen(ContainerUser user) {
            this.lid(1);
        }

        @Override
        public void stopOpen(ContainerUser user) {
            this.lid(-1);
        }

        private void lid(int change) {
            BlockPos pos = this.chest.getBlockPos();
            GlobalPos at = GlobalPos.of(this.level.dimension(), pos);
            int before = LOOKING.getOrDefault(at, 0);
            int now = Math.max(0, before + change);
            if (now == 0) {
                LOOKING.remove(at);
            } else {
                LOOKING.put(at, now);
            }
            BlockState state = this.level.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock block) {
                this.level.blockEvent(pos, block, 1, now);
                if ((before == 0) != (now == 0)) {
                    SoundEvent sound = now > 0 ? block.getOpenChestSound() : block.getCloseChestSound();
                    this.level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.5F, this.level.getRandom().nextFloat() * 0.1F + 0.9F);
                }
            }
        }
    }

    /** Whoever breaks a chest they have looked into gets what was left in it for them, and not the whole of it once more. */
    @SubscribeEvent
    static void onBreakChest(BreakBlockEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ChestBlockEntity chest = chest(level, event.getPos());
        ItemContainerContents left = chest == null ? null : PlayerOwn.of(player).chests.remove(PlayerOwn.key(level, event.getPos()));
        if (left != null) {
            chest.setLootTable(null);
            left.nonEmptyItemCopyStream().forEach(stack -> Block.popResource(level, event.getPos(), stack));
        }
    }

    // ------------------------------------------------------------------ charms lost

    /** Whose fall leaves a charm. */
    private static final Map<String, Charm> LEFT_BY = Map.of("shatun", Charm.SHATUN_CLAW, "capsized", Charm.TIDE_PEARL, "first_hewn", Charm.FIRST_CHISEL,
            "old_lanky", Charm.BOG_HEART, "hangman", Charm.HANGING_ROPE);

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !PlayerOwn.of(player).charmsReturned) {
            returnCharms(player);
        }
    }

    /**
     * Until 1.1.2 a charm put on over another wiped that other one out. Once for every player: whatever charm they have taken
     * out of a chest of the map, or were left by a lord, and neither wear nor carry, comes back to them. (One they have put away
     * somewhere comes a second time: only one is worn, so it gives them nothing.) Returns how many came back.
     */
    static int returnCharms(ServerPlayer player) {
        PlayerOwn own = PlayerOwn.of(player);
        own.charmsReturned = true;
        ServerLevel level = player.level().getServer().overworld();
        String here = PlayerOwn.prefix(level);
        List<Item> lost = new ArrayList<>();
        for (Map.Entry<String, ItemContainerContents> entry : own.chests.entrySet()) {
            if (!entry.getKey().startsWith(here)) {
                continue;
            }
            BlockPos pos = BlockPos.of(Long.parseLong(entry.getKey().substring(here.length())));
            ChestBlockEntity chest = chest(level, pos);
            if (chest == null || !chest.getLootTable().identifier().getPath().startsWith("chests/map/")) {
                continue;
            }
            SimpleContainer whole = new SimpleContainer(27);
            fill(player, level, chest, whole);
            for (ItemStack stack : whole.getItems()) {
                if (stack.getItem() instanceof CharmItem charm && entry.getValue().nonEmptyItemCopyStream().noneMatch(left -> left.is(charm))) {
                    lost.add(charm);
                }
            }
        }
        if (!own.chests.isEmpty()) {
            LEFT_BY.forEach((lord, charm) -> {
                if (Clock.slain(level, lord)) {
                    lost.add(Dushi.CHARMS.get(charm).get());
                }
            });
        }
        Charm worn = Charm.worn(player);
        lost.removeIf(item -> Forge.count(player, item) > 0 || worn != null && Dushi.CHARMS.get(worn).get() == item);
        for (Item item : lost) {
            ItemStack stack = new ItemStack(item);
            player.sendSystemMessage(Component.translatable("message.unfading_dawn.charm_returned", stack.getHoverName()));
            if (!player.getInventory().add(stack)) {
                player.spawnAtLocation(player.level(), stack);
            }
        }
        return lost.size();
    }

    // ------------------------------------------------------------------ shards in the ash

    public static boolean taken(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return PlayerOwn.of(player).shards.contains(PlayerOwn.key(level, pos));
    }

    /** Marks the shard at {@code pos} as taken by this player. From now on they see ash there, and everybody else a shard. */
    public static void take(ServerPlayer player, ServerLevel level, BlockPos pos) {
        PlayerOwn.of(player).shards.add(PlayerOwn.key(level, pos));
        hide(player, pos);
    }

    /**
     * Shows this player the heap at {@code pos} without its shard - a moment later: the game answers every click on a block
     * by sending the block as it is, and that answer would come after.
     */
    public static void hide(ServerPlayer player, BlockPos pos) {
        PlayerSoul.of(player).coop.hide.put(pos.immutable(), 3);
    }

    /** Every tick of a player: the heaps due to be shown empty. */
    static void tick(ServerPlayer player, PlayerSoul soul) {
        if (!soul.coop.hide.isEmpty()) {
            soul.coop.hide.replaceAll((pos, wait) -> wait - 1);
            soul.coop.hide.entrySet().removeIf(entry -> {
                if (entry.getValue() > 0) {
                    return false;
                }
                show(player, player.level(), entry.getKey());
                return true;
            });
        }
    }

    private static void show(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (level.isLoaded(pos) && level.getBlockState(pos).is(Dushi.SHARD_HEAP.get())) {
            player.connection.send(new ClientboundBlockUpdatePacket(pos, level.getBlockState(pos).setValue(ShardBlock.TAKEN, true)));
        }
    }

    @SubscribeEvent
    static void onChunkSent(ChunkWatchEvent.Sent event) {
        String here = PlayerOwn.prefix(event.getLevel());
        for (String key : PlayerOwn.of(event.getPlayer()).shards) {
            if (key.startsWith(here)) {
                BlockPos pos = BlockPos.of(Long.parseLong(key.substring(here.length())));
                if (pos.getX() >> 4 == event.getPos().getMinBlockX() >> 4 && pos.getZ() >> 4 == event.getPos().getMinBlockZ() >> 4) {
                    hide(event.getPlayer(), pos);
                }
            }
        }
    }

    @SubscribeEvent
    static void onHitHeap(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && taken(player, player.level(), event.getPos())) {
            hide(player, event.getPos());
        }
    }

    // ------------------------------------------------------------------ what the dead leave

    /** With several playing, each gets their own throw of what one of the dead leaves. */
    @SubscribeEvent
    static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof SoulsMob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        List<ServerPlayer> party = Coop.party(level.getServer());
        if (party.size() < 2) {
            return;
        }
        List<ServerPlayer> heirs = new ArrayList<>();
        for (ServerPlayer player : party) {
            if (mob.isBoss() || near(player, mob)) {
                heirs.add(player);
            }
        }
        if (heirs.isEmpty()) {
            return;
        }
        List<ItemEntity> first = new ArrayList<>(event.getDrops());
        event.getDrops().clear();
        for (int i = 0; i < heirs.size(); i++) {
            ServerPlayer heir = heirs.get(i);
            Collection<ItemEntity> share = i == 0 ? first : mob.rollDrops(level, event.getSource(), event.isRecentlyHit());
            for (ItemEntity drop : share) {
                if (heir.isAlive() && near(heir, mob)) {
                    event.getDrops().add(new OwnDropEntity(drop, heir, mob.isBoss()));
                } else {
                    ItemStack stack = drop.getItem().copy();
                    heir.sendSystemMessage(Component.translatable("message.unfading_dawn.coop.share", stack.getCount(), stack.getHoverName()));
                    if (!heir.getInventory().add(stack)) {
                        heir.spawnAtLocation(heir.level(), stack);
                    }
                }
            }
        }
    }

    private static boolean near(ServerPlayer player, SoulsMob mob) {
        return player.level() == mob.level() && player.distanceToSqr(mob) <= SHARE_RANGE * SHARE_RANGE;
    }
}
