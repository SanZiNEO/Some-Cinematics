package com.immersivecinematics.some_cinematics.fabric.client;

import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;

public final class SomeCinematicsFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SomeCinematicsClient.init();
        KeyBindingHelper.registerKeyBinding(SomeCinematicsClient.CAPTURE);
        KeyBindingHelper.registerKeyBinding(SomeCinematicsClient.SETTINGS);
        KeyBindingHelper.registerKeyBinding(SomeCinematicsClient.SUBJECT);
        KeyBindingHelper.registerKeyBinding(SomeCinematicsClient.LIBRARY);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> SomeCinematicsClient.registerCommands(dispatcher));
        HudRenderCallback.EVENT.register((graphics, partialTick) -> SomeCinematicsClient.hud(graphics));
        ClientTickEvents.END_CLIENT_TICK.register(client -> SomeCinematicsClient.tick());
    }
}
