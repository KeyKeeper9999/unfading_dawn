package com.keykeeper.dushi.entity;

import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;

/** A thing left by the dead for one player among several: nobody else sees it or can pick it up. */
public class OwnDropEntity extends ItemEntity {
    private final UUID heir;

    /** @param lasting whether it lies there for good (what a lord leaves) */
    public OwnDropEntity(ItemEntity drop, ServerPlayer heir, boolean lasting) {
        super(drop.level(), drop.getX(), drop.getY(), drop.getZ(), drop.getItem().copy(), drop.getDeltaMovement().x, drop.getDeltaMovement().y,
                drop.getDeltaMovement().z);
        this.heir = heir.getUUID();
        this.setTarget(this.heir);
        this.setDefaultPickUpDelay();
        if (lasting) {
            this.setUnlimitedLifetime();
        }
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return player.getUUID().equals(this.heir) && super.broadcastToPlayer(player);
    }
}
