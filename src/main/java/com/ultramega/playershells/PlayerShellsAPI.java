package com.ultramega.playershells;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity.ShellStates;
import com.ultramega.playershells.blocks.AbstractMultiblockBlock;
import com.ultramega.playershells.blocks.ShellForgeBlock;
import com.ultramega.playershells.registry.ModBlocks;

import java.util.UUID;
import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.common.util.FakePlayerFactory;

import static com.ultramega.playershells.utils.MathUtils.EMPTY_UUID;

/**
 * Static helpers intended for KubeJS {@code Java.loadClass} calls.
 */
public final class PlayerShellsAPI {
    private PlayerShellsAPI() {
    }

    public static CompoundTag createFreshPlayerData(final ServerLevel level) {
        return FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PlayerShells"))
            .saveWithoutId(new CompoundTag());
    }

    @Nullable
    public static UUID createForgeWithShell(final ServerLevel level, final BlockPos pos, final Direction facing, final UUID ownerUuid, @Nullable final CompoundTag playerData) {

        final BlockPos lowerPos = pos.immutable();
        level.getChunkAt(lowerPos);
        level.getChunkAt(lowerPos.above());

        if (!ensureForge(level, lowerPos, facing)) {
            return null;
        }

        if (!(level.getBlockEntity(lowerPos) instanceof ShellForgeBlockEntity shellForge)) {
            return null;
        }
        if (shellForge.isGateway() || shellForge.getShellState() != ShellStates.CREATE) {
            return null;
        }

        if (playerData == null) {
            shellForge.createShellByUUID(ownerUuid);
        } else {
            shellForge.createShellByData(ownerUuid, playerData.copy());
        }

        final UUID shellUuid = shellForge.getShellUuid();
        return EMPTY_UUID.equals(shellUuid) ? null : shellUuid;
    }

    public static boolean markGateway(final LevelAccessor level, final BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ShellForgeBlockEntity shellForge) {
            shellForge.setGateway(true);
            return true;
        }
        return false;
    }

    private static boolean ensureForge(final ServerLevel level, final BlockPos lowerPos, final Direction facing) {
        if (isCompleteForge(level, lowerPos)) {
            return true;
        }

        final BlockPos upperPos = lowerPos.above();
        if (level.getBlockEntity(lowerPos) instanceof ShellForgeBlockEntity shellForge
            && shellForge.getShellState() != ShellStates.CREATE) {
            return false;
        }

        final BlockState lowerState = ModBlocks.SHELL_FORGE.get().defaultBlockState()
                .setValue(AbstractMultiblockBlock.FACING, facing)
                .setValue(AbstractMultiblockBlock.HALF, DoubleBlockHalf.LOWER)
                .setValue(ShellForgeBlock.OPEN, false);
        if (!lowerState.canSurvive(level, lowerPos)) {
            return false;
        }
        final BlockState upperState = lowerState.setValue(AbstractMultiblockBlock.HALF, DoubleBlockHalf.UPPER);

        // Place the lower half without neighbor updates first, otherwise updateShape turns it into air.
        if (!level.setBlock(lowerPos, lowerState, Block.UPDATE_CLIENTS)) {
            return false;
        }
        if (!level.setBlock(upperPos, upperState, Block.UPDATE_ALL)) {
            level.removeBlock(lowerPos, false);
            return false;
        }
        return level.getBlockEntity(lowerPos) instanceof ShellForgeBlockEntity;
    }

    private static boolean isCompleteForge(final ServerLevel level, final BlockPos lowerPos) {
        final BlockState lowerState = level.getBlockState(lowerPos);
        final BlockState upperState = level.getBlockState(lowerPos.above());
        return lowerState.is(ModBlocks.SHELL_FORGE.get())
                && AbstractMultiblockBlock.isBottomHalf(lowerState)
                && upperState.is(ModBlocks.SHELL_FORGE.get())
                && !AbstractMultiblockBlock.isBottomHalf(upperState);
    }
}
