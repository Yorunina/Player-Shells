package com.ultramega.playershells;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = PlayerShells.MODID, value = Dist.CLIENT)
public final class HuntTideView {
    private static int lastGate = -10;

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        if (event.getBossEvent().getName().getString().startsWith("GATEWAY_ID")) {
            lastGate = Minecraft.getInstance().gui.getGuiTicks();
        }
    }

    public static boolean gateVisible() {
        int elapsed = Minecraft.getInstance().gui.getGuiTicks() - lastGate;
        return elapsed >= 0 && elapsed <= 3;
    }
}
