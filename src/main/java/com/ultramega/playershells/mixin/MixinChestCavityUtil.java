package com.ultramega.playershells.mixin;

import com.ultramega.playershells.Differentiation;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.tigereye.chestcavity.util.ChestCavityUtil", remap = false)
public abstract class MixinChestCavityUtil {
    @Inject(method = "canReplaceChestCavity", at = @At("HEAD"), cancellable = true, require = 1)
    private static void playershells$rejectReplacement(LivingEntity entity, ItemStack stack, CallbackInfoReturnable<Boolean> ci) {
        if (entity instanceof Player player && Differentiation.locked(player)) {
            player.displayClientMessage(Component.translatable("gui.playershells.shell_forge.locked"), true);
            ci.setReturnValue(false);
        }
    }
}
