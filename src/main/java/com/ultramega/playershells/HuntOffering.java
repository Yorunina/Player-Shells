package com.ultramega.playershells;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

final class HuntOffering extends Display.ItemDisplay {
    private final int slot;
    private final ItemStack source;
    private final ItemStack sample;
    private final BlockState altar;
    final Function<CompoundTag, Entity> spawn;
    private int remaining = 24;

    HuntOffering(ServerPlayer player, BlockPos pos, Function<CompoundTag, Entity> spawn) {
        super(EntityType.ITEM_DISPLAY, player.serverLevel());
        this.spawn = spawn;
        slot = player.getInventory().selected;
        source = player.getMainHandItem();
        sample = source.copyWithCount(1);
        altar = level().getBlockState(pos);
        final CompoundTag tag = new CompoundTag();
        tag.put("item", sample.save(new CompoundTag()));
        tag.putString("billboard", "vertical");
        tag.putString("item_display", "ground");
        readAdditionalSaveData(tag);
        setPos(pos.getX() + 0.5, pos.getY() + 1.29, pos.getZ() + 0.5);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    boolean valid(ServerPlayer player, BlockPos pos) {
        return !isRemoved() && player.level() == level() && level().hasChunkAt(pos)
            && level().getBlockState(pos) == altar && level().isEmptyBlock(pos.above())
            && player.blockPosition().distSqr(pos) <= 25 && player.getInventory().getItem(slot) == source
            && !source.isEmpty() && ItemStack.isSameItemSameTags(source, sample);
    }

    boolean ready(ServerLevel level, BlockPos pos) {
        if (remaining == 24 || remaining == 12)
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, remaining == 24 ? 0.8F : 1.2F);
        if (remaining % 6 == 0)
            level.sendParticles(ParticleTypes.GLOW, pos.getX() + 0.5, pos.getY() + 1.16, pos.getZ() + 0.5, 1, 0.10, 0.045, 0.10, 0.005);
        return --remaining == 0;
    }

    void consume() {
        source.shrink(1);
        discard();
    }
}
