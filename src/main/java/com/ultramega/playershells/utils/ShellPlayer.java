package com.ultramega.playershells.utils;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public interface ShellPlayer {
    void playershells$travelTo(ServerLevel level, PositionReference target);

    boolean playershells$allowsTravel(ResourceKey<Level> destination);

    void playershells$applyData(CompoundTag tag, PositionReference posReference);

    CompoundTag playershells$getData();

    void playershells$releasePendingOrgans();

    boolean playershells$isInfLifeShell();

    void playershells$setInfLifeShell(boolean isInf);

    void playershells$setPlayerType(String playerType);

    String playershells$getPlayerType();
}
