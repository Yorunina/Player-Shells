package com.ultramega.playershells.container;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity.ShellStates;

import net.minecraft.world.entity.player.Player;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;

public class ShellSlotItemHandler extends SlotItemHandler {
    private final ShellForgeBlockEntity shellForge;

    public ShellSlotItemHandler(final IItemHandler itemHandler, final int index, final int x, final int y, final ShellForgeBlockEntity shellForge) {
        super(itemHandler, index, x, y);
        this.shellForge = shellForge;
    }

    @Override
    public boolean mayPickup(final Player player) {
        return this.isActive() && super.mayPickup(player);
    }

    @Override
    public boolean isActive() {
        return this.shellForge.getShellState() == ShellStates.CREATE;
    }
}
