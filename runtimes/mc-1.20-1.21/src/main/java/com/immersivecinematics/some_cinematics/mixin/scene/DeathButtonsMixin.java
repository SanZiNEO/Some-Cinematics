package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.gui.screens.DeathScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
public abstract class DeathButtonsMixin {
    @Shadow private int delayTicker;
    @Invoker("setButtonsActive") protected abstract void someCinematics$enable(boolean active);

    @Inject(method = "init", at = @At("RETURN"))
    private void someCinematics$elapsed(CallbackInfo callback) {
        int elapsed = SomeCinematicsClient.deathDelay((DeathScreen) (Object) this);
        if (elapsed == 0) return;
        delayTicker = elapsed;
        if (delayTicker == 20) someCinematics$enable(true);
    }
}
