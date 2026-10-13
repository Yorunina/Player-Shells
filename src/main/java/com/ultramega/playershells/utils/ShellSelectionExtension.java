package com.ultramega.playershells.utils;

import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public interface ShellSelectionExtension {
    List<ShellSelectionOption> getOptions(Player player, PositionReference source);

    boolean handle(ServerPlayer player, PositionReference source, ShellSelectionOption option);
}
