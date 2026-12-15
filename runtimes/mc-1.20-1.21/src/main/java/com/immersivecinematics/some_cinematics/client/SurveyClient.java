package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.analysis.Location;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Kind;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Reply;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Request;
import com.immersivecinematics.some_cinematics.server.DimensionSurvey;
import com.immersivecinematics.some_cinematics.world.CaveBounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

public final class SurveyClient {
    private static Predicate<Request> send = request -> false;
    private static SurveyClient pending;
    private final UUID token = UUID.randomUUID();
    private final ClientLevel level;
    private List<Location> sites = List.of();
    private boolean supported;

    public static void connect(Predicate<Request> sender) { send = sender; }

    SurveyClient(ClientLevel level, CaptureMode mode, boolean refresh) {
        this.level = level;
        Kind kind = switch (mode) {
            case DIMENSION_INTRO, WORLD_INTRO, TOUR -> Kind.DIMENSION;
            case AFK -> refresh ? Kind.DIMENSION : null;
            case STRUCTURE -> Kind.STRUCTURE;
            case BIOME -> Kind.BIOME;
            default -> null;
        };
        if (kind == null) return;
        pending = this;
        supported = dispatch(new Request(token, kind));
        if (!supported) pending = null;
    }

    private boolean dispatch(Request request) {
        var client = Minecraft.getInstance();
        if (client.level != level || client.player == null || client.getConnection() == null) return false;
        var server = client.getSingleplayerServer();
        if (server == null) return send.test(request);
        var viewer = client.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(viewer);
            if (player != null) DimensionSurvey.request(player, request, reply -> client.execute(() -> receive(reply)));
        });
        return true;
    }

    public static void receive(Reply reply) {
        var active = pending;
        if (active == null || !active.token.equals(reply.token()) || active.level != Minecraft.getInstance().level
                || !active.level.dimension().location().equals(reply.dimension())) return;
        pending = null;
        var bounds = CaveBounds.of(active.level);
        active.sites = active.level.dimensionType().hasCeiling() ? reply.sites().stream()
                .filter(site -> !site.route().isEmpty() && bounds.contains(site.centerY())
                        && site.route().stream().allMatch(point -> bounds.contains(point.y())))
                .toList() : reply.sites();
    }

    void cancel() {
        if (pending != this) return;
        pending = null;
        dispatch(new Request(token, Kind.CANCEL));
    }

    boolean waiting() { return pending == this; }
    boolean supported() { return supported; }

    List<Location> resolve(Map<String, String> labels, List<Location> cached) {
        List<Location> selected = sites.isEmpty() ? cached : sites;
        for (var site : selected) {
            String key = site.key().replace(':', '.').replace('/', '.');
            String shortName = site.id().substring(site.id().indexOf(':') + 1).replace('_', ' ');
            labels.put(site.key(), I18n.exists(key) ? I18n.get(key) : shortName);
        }
        return selected;
    }
}
