package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.integration.ic.IcLocalPlayback;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class RemoteViewMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void someCinematics$requirePlayerTerrain(CallbackInfo callback) {
        if (!IcLocalPlayback.followsCamera()) return;
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (!player.clientLevel.getChunkSource().hasChunk(player.getBlockX() >> 4, player.getBlockZ() >> 4)) callback.cancel();
    }
}
