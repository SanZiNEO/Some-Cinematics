package com.immersivecinematics.some_cinematics.mixin.ic;

import com.immersivecinematics.immersive_cinematics.control.CompletionReason;
import com.immersivecinematics.immersive_cinematics.trigger.client.ClientScriptReceiver;
import com.immersivecinematics.immersive_cinematics.trigger.client.ServerPlaybackReceiptObserver;
import com.immersivecinematics.some_cinematics.integration.ic.IcLocalPlayback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerPlaybackReceiptObserver.class, remap = false)
public class ServerPlaybackReceiptObserverMixin {

    @Inject(method = "onPlaybackStarted", at = @At("HEAD"), cancellable = true, remap = false)
    private void someCinematics$skipStartedReceipt(String scriptId, String instanceId, boolean editorDriven,
                                                   CallbackInfo callbackInfo) {
        if (editorDriven || !IcLocalPlayback.owns(scriptId, instanceId)) {
            return;
        }
        callbackInfo.cancel();
    }

    @Inject(method = "onPlaybackFinished", at = @At("HEAD"), cancellable = true, remap = false)
    private void someCinematics$skipFinishedReceipt(String scriptId, String instanceId, CompletionReason reason,
                                                    boolean editorDriven, CallbackInfo callbackInfo) {
        if (editorDriven || !IcLocalPlayback.owns(scriptId, instanceId)) {
            return;
        }
        ClientScriptReceiver.resetSkipVote(scriptId, instanceId);
        callbackInfo.cancel();
    }
}
