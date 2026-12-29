package com.ultramega.playershells.mixin;

import com.ultramega.playershells.Differentiation;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.tigereye.chestcavity.compat.origins.InitChestCavityPower", remap = false)
public abstract class MixinOriginChest {
    @Inject(method = "initialize", at = @At("HEAD"), cancellable = true, require = 1)
    private static void playershells$skipInitialization(ServerPlayer player, @Coerce Object config, boolean firstPick, CallbackInfo ci) {
        if (Differentiation.locked(player)) ci.cancel();
    }

    @Inject(method = {"canMigrate", "retryExpansion"}, at = @At("HEAD"), cancellable = true, require = 2)
    private static void playershells$skipMigration(ServerPlayer player, ResourceLocation power, CallbackInfoReturnable<Boolean> ci) {
        if (Differentiation.locked(player)) ci.setReturnValue(false);
    }
}
