package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class DeathCameraMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void move(double forward, double up, double left);
    @Invoker("getMaxZoom") protected abstract double someCinematics$zoom(double distance);

    @Inject(method = "setup", at = @At("TAIL"))
    private void someCinematics$pullBack(BlockGetter level, Entity viewer, boolean thirdPerson, boolean reverse,
                                        float partialTick, CallbackInfo callback) {
        if (viewer != Minecraft.getInstance().player || viewer.isAlive() || thirdPerson) return;
        float progress = SomeCinematicsClient.deathProgress();
        if (progress < 0) return;
        detached = true;
        setRotation(viewer.getViewYRot(partialTick) + 12 * progress, 12 + 48 * progress);
        move(-someCinematics$zoom(0.45 + 5.5 * progress), 0, 0);
    }
}
