package com.ultramega.playershells.utils;

import net.minecraft.nbt.CompoundTag;

public interface ShellPlayer {
    void playershells$applyData(CompoundTag tag, PositionReference posReference);

    CompoundTag playershells$getData();

    boolean playershells$isInfLifeShell();

    void playershells$setInfLifeShell(boolean isInf);

    void playershells$setPlayerType(String playerType);

    String playershells$getPlayerType();
}
