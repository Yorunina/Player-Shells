package com.ultramega.playershells.packet.c2s;

import com.ultramega.playershells.utils.PositionReference;
import com.ultramega.playershells.utils.ShellSelectionHooks;
import com.ultramega.playershells.utils.ShellSelectionOption;

import java.util.function.Supplier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public record ShellSelectionOptionPacket(PositionReference source, ResourceLocation optionId) {
    public static void encode(final ShellSelectionOptionPacket data, final FriendlyByteBuf buf) {
        data.source.write(buf);
        buf.writeResourceLocation(data.optionId);
    }

    public static ShellSelectionOptionPacket decode(final FriendlyByteBuf buf) {
        return new ShellSelectionOptionPacket(PositionReference.read(buf), buf.readResourceLocation());
    }

    public static void handle(final ShellSelectionOptionPacket data, final Supplier<NetworkEvent.Context> contextSupplier) {
        final NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            final ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            ShellSelectionHooks.handle(player, data.source, new ShellSelectionOption(data.optionId, ""));
        });
        context.setPacketHandled(true);
    }
}
