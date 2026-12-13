package com.immersivecinematics.some_cinematics.mixin.scene;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class WorldLoadMixin {
    @Inject(method = "doWorldLoad", at = @At("RETURN"))
    private void someCinematics$world(String name, LevelStorageSource.LevelStorageAccess storage, PackRepository packs,
                                     WorldStem stem, boolean created, CallbackInfo callback) {
        SomeCinematicsClient.newSave(created);
    }
}
