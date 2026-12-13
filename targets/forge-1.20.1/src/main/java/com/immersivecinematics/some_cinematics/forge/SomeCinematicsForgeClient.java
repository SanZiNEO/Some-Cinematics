package com.immersivecinematics.some_cinematics.forge;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import com.immersivecinematics.some_cinematics.client.SurveyClient;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = SomeCinematics.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SomeCinematicsForgeClient {
    private SomeCinematicsForgeClient() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            SomeCinematicsClient.init();
            SomeCinematicsForge.receiver = SurveyClient::receive;
            SurveyClient.connect(request -> {
                var connection = Minecraft.getInstance().getConnection();
                if (connection == null || !SomeCinematicsForge.CHANNEL.isRemotePresent(connection.getConnection())) return false;
                SomeCinematicsForge.CHANNEL.sendToServer(request);
                return true;
            });
        });
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(SomeCinematicsClient.CAPTURE);
        event.register(SomeCinematicsClient.SETTINGS);
        event.register(SomeCinematicsClient.SUBJECT);
        event.register(SomeCinematicsClient.LIBRARY);
    }

    @Mod.EventBusSubscriber(modid = SomeCinematics.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        @SubscribeEvent
        public static void onCommands(RegisterClientCommandsEvent event) {
            SomeCinematicsClient.registerCommands(event.getDispatcher());
        }

        @SubscribeEvent
        public static void onHud(RenderGuiEvent.Post event) {
            SomeCinematicsClient.hud(event.getGuiGraphics());
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {
                SomeCinematicsClient.tick();
            }
        }
    }
}
