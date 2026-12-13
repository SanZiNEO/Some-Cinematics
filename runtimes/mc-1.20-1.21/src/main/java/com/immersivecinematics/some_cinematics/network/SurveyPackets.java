package com.immersivecinematics.some_cinematics.network;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.analysis.Location;
import com.immersivecinematics.some_cinematics.analysis.Tunnels;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SurveyPackets {
    public static final ResourceLocation CHANNEL = ResourceLocation.tryBuild(SomeCinematics.MOD_ID, "survey_v1");
    public static final int MAX_SITES = 12;
    public enum Kind { DIMENSION, STRUCTURE, BIOME, CANCEL }

    private SurveyPackets() {}

    public record Request(UUID token, Kind kind) {
        public static Request read(FriendlyByteBuf buffer) {
            return new Request(buffer.readUUID(), buffer.readEnum(Kind.class));
        }

        public void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(token);
            buffer.writeEnum(kind);
        }
    }

    public record Reply(UUID token, ResourceLocation dimension, List<Location> sites) {
        public Reply {
            if (sites.size() > MAX_SITES) throw new IllegalArgumentException("Too many locations");
            sites = List.copyOf(sites);
        }

        public static Reply read(FriendlyByteBuf buffer) {
            UUID token = buffer.readUUID();
            ResourceLocation dimension = buffer.readResourceLocation();
            int count = buffer.readUnsignedByte();
            if (count > MAX_SITES) throw new IllegalArgumentException("Invalid survey size");
            List<Location> sites = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                sites.add(new Location(buffer.readUtf(256), buffer.readBoolean(), buffer.readDouble(), buffer.readDouble(),
                        buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), readRoute(buffer)));
            }
            return new Reply(token, dimension, sites);
        }

        private static List<Tunnels.Point> readRoute(FriendlyByteBuf buffer) {
            int count = buffer.readUnsignedByte();
            if (count > Location.MAX_POINTS) throw new IllegalArgumentException("Invalid route size");
            List<Tunnels.Point> route = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                route.add(new Tunnels.Point(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
            }
            return route;
        }

        public void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(token);
            buffer.writeResourceLocation(dimension);
            buffer.writeByte(sites.size());
            for (var site : sites) {
                buffer.writeUtf(site.id(), 256);
                buffer.writeBoolean(site.structure());
                buffer.writeDouble(site.centerX());
                buffer.writeDouble(site.centerY());
                buffer.writeDouble(site.centerZ());
                buffer.writeDouble(site.length());
                buffer.writeDouble(site.width());
                buffer.writeDouble(site.height());
                buffer.writeDouble(site.angle());
                buffer.writeDouble(site.score());
                buffer.writeByte(site.route().size());
                for (var point : site.route()) {
                    buffer.writeDouble(point.x());
                    buffer.writeDouble(point.y());
                    buffer.writeDouble(point.z());
                }
            }
        }
    }
}
