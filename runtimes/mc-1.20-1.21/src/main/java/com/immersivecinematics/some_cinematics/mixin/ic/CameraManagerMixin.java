package com.immersivecinematics.some_cinematics.mixin.ic;

import com.immersivecinematics.immersive_cinematics.camera.CameraManager;
import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CameraManager.class, remap = false)
public abstract class CameraManagerMixin {
    @Inject(method = "onRenderFrame", at = @At("RETURN"), remap = false)
    private void someCinematics$continueAfterCleanup(CallbackInfo callbackInfo) {
        SomeCinematicsClient.afterFrame();
    }
}
