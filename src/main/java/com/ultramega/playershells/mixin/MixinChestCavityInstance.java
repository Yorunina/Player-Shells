package com.ultramega.playershells.mixin;

import com.ultramega.playershells.Differentiation;
import com.ultramega.playershells.utils.ChestOwner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.tigereye.chestcavity.chestcavities.instance.ChestCavityInstance", remap = false)
public abstract class MixinChestCavityInstance implements ChestOwner {
    @Shadow public LivingEntity owner;

    @Override
    public LivingEntity playershells$owner() {
        return this.owner;
    }

    @Inject(method = "setInventoryType", at = @At("HEAD"), cancellable = true, require = 1)
    private void playershells$lockLayout(ResourceLocation layout, CallbackInfo ci) {
        if (Differentiation.locked(this.owner)) ci.cancel();
    }

    @Inject(method = "clone", at = @At("HEAD"), cancellable = true, require = 1)
    private void playershells$skipDeadBody(@Coerce Object source, CallbackInfo ci) {
        if (source instanceof ChestOwner chest && Differentiation.locked(chest.playershells$owner())
            && !Differentiation.locked(this.owner)) ci.cancel();
    }
}
