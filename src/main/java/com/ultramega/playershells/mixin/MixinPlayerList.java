package com.ultramega.playershells.mixin;

import com.ultramega.playershells.utils.ShellPlayer;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerList.class)
public abstract class MixinPlayerList {
    @Inject(method = "respawn", at = @At("RETURN"), require = 1)
    private void playershells$afterRespawn(ServerPlayer old, boolean alive, CallbackInfoReturnable<ServerPlayer> ci) {
        if (!alive) ((ShellPlayer) ci.getReturnValue()).playershells$releasePendingOrgans();
    }
}
