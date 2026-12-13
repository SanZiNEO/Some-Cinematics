package com.immersivecinematics.some_cinematics.mixin.input;

import com.immersivecinematics.some_cinematics.integration.ic.GameInput;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MouseHandler.class, priority = 900)
public abstract class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void someCinematics$turn(CallbackInfo callback) {
        GameInput.turn(accumulatedDX, accumulatedDY);
    }

    @Inject(method = "onPress", at = @At("HEAD"))
    private void someCinematics$press(long window, int button, int action, int modifiers, CallbackInfo callback) {
        GameInput.button(window, button, action, modifiers);
    }

    @Inject(method = "onScroll", at = @At("HEAD"))
    private void someCinematics$scroll(long window, double horizontal, double vertical, CallbackInfo callback) {
        GameInput.scroll(window, vertical);
    }
}
