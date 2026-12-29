package com.ultramega.playershells.mixin;

import com.ultramega.playershells.utils.ChestOwner;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.tigereye.chestcavity.ui.ChestCavityScreenHandler", remap = false)
public abstract class MixinChestCavityScreenHandler implements ChestOwner {
    @Unique
    private LivingEntity playershells$target;

    @Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/tigereye/chestcavity/interfaces/ChestCavityEntity;)V",
        at = @At("RETURN"), require = 1)
    private void playershells$rememberTarget(int syncId, Inventory inventory, @Coerce Object target, CallbackInfo ci) {
        if (target instanceof LivingEntity entity) this.playershells$target = entity;
    }

    @Override
    public LivingEntity playershells$owner() {
        return this.playershells$target;
    }
}
