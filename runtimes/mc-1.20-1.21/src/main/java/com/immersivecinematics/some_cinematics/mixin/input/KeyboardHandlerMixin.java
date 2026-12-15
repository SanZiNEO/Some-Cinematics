package com.immersivecinematics.some_cinematics.mixin.input;

import com.immersivecinematics.some_cinematics.integration.ic.GameInput;
import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = KeyboardHandler.class, priority = 900)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void someCinematics$key(long window, int key, int scan, int action, int modifiers, CallbackInfo callback) {
        if (action == GLFW.GLFW_PRESS && key == GLFW.GLFW_KEY_ESCAPE && SomeCinematicsClient.skipDeath(window)) {
            callback.cancel();
            return;
        }
        GameInput.key(window, key, scan, action, modifiers);
    }
}
