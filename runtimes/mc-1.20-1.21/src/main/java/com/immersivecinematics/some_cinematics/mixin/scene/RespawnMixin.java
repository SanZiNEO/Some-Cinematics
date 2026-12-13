package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class RespawnMixin {
    @Inject(method = "respawn", at = @At("RETURN"))
    private void someCinematics$confirmed(CallbackInfo callback) {
        SomeCinematicsClient.respawnSent();
    }
}
