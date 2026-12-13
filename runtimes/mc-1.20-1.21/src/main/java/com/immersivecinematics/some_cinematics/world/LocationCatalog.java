package com.immersivecinematics.some_cinematics.world;

import com.immersivecinematics.immersive_cinematics.editor.shared.RegistryService;
import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.analysis.Terrain;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

final class LocationCatalog {
    private final Map<String, String> labels = new HashMap<>();
    private final CompletableFuture<List<Terrain.Structure>> nearby;

    LocationCatalog(ClientLevel level, int centerX, int centerZ, int radius) {
        for (String biome : ids("biome")) label("biome", biome);
        for (String kind : List.of("house", "tower", "bridge", "complex", "mountain", "ridge", "valley", "cave")) {
            labels.put(kind, I18n.get("some_cinematics.shot." + kind));
        }
        var server = Minecraft.getInstance().getSingleplayerServer();
        var dimension = level.dimension();
        Set<String> structures = ids("structure");
        if (server == null || structures.isEmpty()) {
            nearby = CompletableFuture.completedFuture(List.of());
        } else {
            nearby = server.submit(() -> loaded(server.getLevel(dimension), centerX, centerZ, radius, structures))
                    .exceptionally(error -> {
                        SomeCinematics.LOGGER.warn("Local structure snapshot unavailable", error);
                        return List.of();
                    });
        }
    }

    private static Set<String> ids(String kind) {
        var ids = RegistryService.allForSnapshot(kind);
        return ids == null ? Set.of() : Set.copyOf(ids);
    }

    private void label(String kind, String id) {
        String translation = kind + "." + id.replace(':', '.').replace('/', '.');
        String simple = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        labels.put(kind + ":" + id, I18n.exists(translation) ? I18n.get(translation) : simple);
    }

    Map<String, String> labels() { return Map.copyOf(labels); }

    boolean ready() { return nearby.isDone(); }

    void finish(Terrain.Builder builder) {
        for (var structure : nearby.getNow(List.of())) {
            builder.structure(structure);
            label("structure", structure.id());
        }
    }

    private static List<Terrain.Structure> loaded(ServerLevel level, int centerX, int centerZ, int radius, Set<String> ids) {
        if (level == null) return List.of();
        var source = level.getChunkSource();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Set<Long> starts = new HashSet<>();
        for (int chunkX = (centerX - radius) >> 4; chunkX <= (centerX + radius) >> 4; chunkX++) {
            for (int chunkZ = (centerZ - radius) >> 4; chunkZ <= (centerZ + radius) >> 4; chunkZ++) {
                var chunk = source.getChunkNow(chunkX, chunkZ);
                if (chunk == null) continue;
                if (!chunk.getAllStarts().isEmpty()) starts.add(chunk.getPos().toLong());
                for (var references : chunk.getAllReferences().values()) starts.addAll(references);
            }
        }
        Set<Terrain.Structure> result = new HashSet<>();
        for (long startPos : starts) {
            var chunk = source.getChunkNow(ChunkPos.getX(startPos), ChunkPos.getZ(startPos));
            if (chunk == null) continue;
            for (var start : chunk.getAllStarts().values()) {
                if (!start.isValid()) continue;
                var key = registry.getKey(start.getStructure());
                if (key == null || !ids.contains(key.toString())) continue;
                var bounds = start.getBoundingBox();
                int offsetX = Math.max(0, Math.max(bounds.minX() - centerX, centerX - bounds.maxX()));
                int offsetZ = Math.max(0, Math.max(bounds.minZ() - centerZ, centerZ - bounds.maxZ()));
                if (Math.hypot(offsetX, offsetZ) <= radius) {
                    result.add(new Terrain.Structure(key.toString(), bounds.minX(), bounds.minY(), bounds.minZ(),
                            bounds.maxX(), bounds.maxY(), bounds.maxZ()));
                }
            }
        }
        return result.stream().sorted(Comparator.comparing(Terrain.Structure::id).thenComparingInt(Terrain.Structure::minX)
                .thenComparingInt(Terrain.Structure::minZ).thenComparingInt(Terrain.Structure::minY)
                .thenComparingInt(Terrain.Structure::maxX).thenComparingInt(Terrain.Structure::maxZ)
                .thenComparingInt(Terrain.Structure::maxY)).limit(32).toList();
    }
}
