package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class DeathMenuMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void someCinematics$beforeScreen(Screen screen, CallbackInfo callback) {
        if (SomeCinematicsClient.deferDeathMenu(screen)) callback.cancel();
    }
}
