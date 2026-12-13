package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class PositionMixin {
    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void someCinematics$position(CallbackInfo callback) {
        SomeCinematicsClient.positioned();
    }
}
