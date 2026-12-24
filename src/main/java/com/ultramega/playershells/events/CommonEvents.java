package com.ultramega.playershells.events;

import com.ultramega.playershells.Hunt;
import com.ultramega.playershells.gui.ShellSelectionOverlay;
import com.ultramega.playershells.storage.ShellSavedData;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber
public final class CommonEvents {
    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !Hunt.canTravel(player, event.getDimension())) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("status_msg.kubejs.dimension_denied"), true);
        }
    }

    @SubscribeEvent
    public static void onArrival(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Hunt.finishExit(player);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Hunt.onLogin(player);
    }

    @SubscribeEvent
    public static void onPlayerJoinLevel(final EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            ShellSavedData.getShellData(serverLevel).syncToClient();
        }
    }

    @SubscribeEvent
    public static void onPlayerLeaveLevel(final EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player && ShellSelectionOverlay.INSTANCE.isOpened()) {
            ShellSelectionOverlay.INSTANCE.close(false);
        }
    }
}