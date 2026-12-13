package com.immersivecinematics.some_cinematics.forge;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.network.SurveyPackets;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Request;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Reply;
import com.immersivecinematics.some_cinematics.server.DimensionSurvey;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.function.Consumer;

@Mod(SomeCinematics.MOD_ID)
public final class SomeCinematicsForge {
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(SurveyPackets.CHANNEL, () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));
    static Consumer<Reply> receiver = reply -> {};

    public SomeCinematicsForge() {
        CHANNEL.messageBuilder(Request.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Request::write).decoder(Request::read).consumerMainThread((request, context) -> {
                    var player = context.get().getSender();
                    if (player != null) DimensionSurvey.request(player, request,
                            reply -> CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), reply));
                }).add();
        CHANNEL.messageBuilder(Reply.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Reply::write).decoder(Reply::read).consumerMainThread((reply, context) -> receiver.accept(reply)).add();
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::stop);
    }

    private void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) DimensionSurvey.tick(event.getServer());
    }

    private void stop(ServerStoppedEvent event) { DimensionSurvey.clear(); }
}
