package com.immersivecinematics.some_cinematics.mixin.ic;

import com.immersivecinematics.some_cinematics.integration.ic.IcLocalPlayback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.immersivecinematics.immersive_cinematics.camera.PlaybackLedger", remap = false)
public class PlaybackLedgerMixin {

    @Inject(method = "sendPausePacket", at = @At("HEAD"), cancellable = true, remap = false)
    private void someCinematics$skipPausePacket(String scriptId, String instanceId, boolean paused, float clipStart,
                                                float offset, CallbackInfo callbackInfo) {
        if (!IcLocalPlayback.owns(scriptId, instanceId)) {
            return;
        }
        callbackInfo.cancel();
    }

    @Inject(method = "sendSeekPacket", at = @At("HEAD"), cancellable = true, remap = false)
    private void someCinematics$skipSeekPacket(String scriptId, String instanceId, double targetSeconds,
                                               CallbackInfo callbackInfo) {
        if (!IcLocalPlayback.owns(scriptId, instanceId)) {
            return;
        }
        callbackInfo.cancel();
    }
}
