package com.ultramega.playershells.utils;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public interface ChestOwner {
    LivingEntity playershells$owner();

    static void closeViewers(Player target) {
        if (!(target instanceof ServerPlayer player)) return;
        for (ServerPlayer viewer : player.server.getPlayerList().getPlayers()) {
            if (viewer.containerMenu instanceof ChestOwner chest && chest.playershells$owner() == target) {
                viewer.closeContainer();
            }
        }
    }
}
