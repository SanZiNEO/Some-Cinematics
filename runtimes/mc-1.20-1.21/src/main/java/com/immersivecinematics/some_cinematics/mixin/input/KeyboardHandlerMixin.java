package com.immersivecinematics.some_cinematics.mixin.input;

import com.immersivecinematics.some_cinematics.integration.ic.GameInput;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = KeyboardHandler.class, priority = 900)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void someCinematics$key(long window, int key, int scan, int action, int modifiers, CallbackInfo callback) {
        GameInput.key(window, key, scan, action, modifiers);
    }
}
