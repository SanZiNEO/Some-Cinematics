package com.immersivecinematics.some_cinematics.mixin.ic;

import com.immersivecinematics.immersive_cinematics.camera.CameraManager;
import com.immersivecinematics.immersive_cinematics.camera.PlaybackInstance;
import com.immersivecinematics.immersive_cinematics.trigger.client.CameraCenterReporter;
import com.immersivecinematics.some_cinematics.integration.ic.IcLocalPlayback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CameraCenterReporter.class, remap = false)
public class CameraCenterReporterMixin {

    @Shadow(remap = false)
    private void releaseIfNeeded() {
        throw new AssertionError();
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private void someCinematics$suppressLocalCameraCenter(CallbackInfo callbackInfo) {
        PlaybackInstance top = CameraManager.INSTANCE.activeInstance();
        if (top == null || top.isEditorDriven() || IcLocalPlayback.followsCamera() || !IcLocalPlayback.owns(top.scriptId(), top.instanceId())) {
            return;
        }
        releaseIfNeeded();
        callbackInfo.cancel();
    }
}
