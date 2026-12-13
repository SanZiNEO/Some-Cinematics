package com.immersivecinematics.some_cinematics.fabric;

import com.immersivecinematics.some_cinematics.network.SurveyPackets;
import com.immersivecinematics.some_cinematics.server.DimensionSurvey;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class SomeCinematicsFabric implements ModInitializer {
    @Override public void onInitialize() {
        ServerPlayNetworking.registerGlobalReceiver(SurveyPackets.CHANNEL, (server, player, handler, buffer, sender) -> {
            var request = SurveyPackets.Request.read(buffer);
            server.execute(() -> DimensionSurvey.request(player, request, response -> {
                if (!ServerPlayNetworking.canSend(player, SurveyPackets.CHANNEL)) return;
                var payload = PacketByteBufs.create();
                response.write(payload);
                ServerPlayNetworking.send(player, SurveyPackets.CHANNEL, payload);
            }));
        });
        ServerTickEvents.END_SERVER_TICK.register(DimensionSurvey::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> DimensionSurvey.clear());
    }
}
