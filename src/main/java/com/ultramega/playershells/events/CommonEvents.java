package com.ultramega.playershells.events;

import com.ultramega.playershells.Differentiation;
import com.ultramega.playershells.Hunt;
import com.ultramega.playershells.gui.ShellSelectionOverlay;
import com.ultramega.playershells.storage.ShellSavedData;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber
public final class CommonEvents {
    @SubscribeEvent
    public static void onExtract(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof ServerPlayer player && Differentiation.locked(player)
            && BuiltInRegistries.ITEM.getKey(event.getItem().getItem()).toString().equals("kubejs:empty_injection")) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("gui.playershells.shell_forge.locked"), true);
        }
    }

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
        if (event.getEntity() instanceof ServerPlayer player) {
            Hunt.onLogin(player);
            if (!player.hasDisconnected()) ShellSavedData.getShellData(player.serverLevel()).syncToClient(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLeaveLevel(final EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player && ShellSelectionOverlay.INSTANCE.isOpened()) {
            ShellSelectionOverlay.INSTANCE.close(false);
        }
    }
}