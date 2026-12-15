package com.immersivecinematics.some_cinematics.world;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.SplittableRandom;

final class HorizonSurvey {
    private final ClientLevel level;
    private final int centerX, centerZ, near, reach, width;
    private final SplittableRandom random;
    private final Terrain.Vista[] sectors = new Terrain.Vista[16];
    private int cursor;

    HorizonSurvey(ClientLevel level, int centerX, int centerZ, int near, long seed) {
        this.level = level;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.near = near;
        reach = Minecraft.getInstance().options.getEffectiveRenderDistance();
        width = reach * 2 + 1;
        random = new SplittableRandom(seed);
    }

    boolean advance(long deadline) {
        int stop = Math.min(width * width, cursor + 384);
        while (cursor < stop && System.nanoTime() < deadline) {
            int chunkX = (centerX >> 4) + cursor % width - reach;
            int chunkZ = (centerZ >> 4) + cursor / width - reach;
            cursor++;
            int east = (chunkX << 4) + 8;
            int south = (chunkZ << 4) + 8;
            double distance = Math.hypot(east - centerX, south - centerZ);
            if (distance <= near || distance >= reach * 16) continue;
            int ring = distance < (near + reach * 16) * 0.5 ? 0 : 1;
            int sector = (int) Math.floor((Math.atan2(south - centerZ, east - centerX) + Math.PI) * 4 / Math.PI) & 7;
            int slot = ring * 8 + sector;
            LevelChunk chunk = loaded(east, south);
            if (chunk == null) continue;
            double angle = Math.atan2(east - centerX, centerZ - south);
            int targetX = east - (int) Math.round(26 * Math.sin(angle));
            int targetZ = south + (int) Math.round(26 * Math.cos(angle));
            LevelChunk target = loaded(targetX, targetZ);
            if (target == null) continue;
            int floor = top(chunk, east, south);
            int goal = top(target, targetX, targetZ);
            if (Math.min(floor, goal) <= level.getMinBuildHeight() || Math.abs(floor - goal) > 46) continue;
            int high = floor, low = floor;
            for (int offsetX = -6; offsetX <= 6; offsetX += 3) {
                for (int offsetZ = -6; offsetZ <= 6; offsetZ += 3) {
                    int height = top(chunk, east + offsetX, south + offsetZ);
                    high = Math.max(high, height);
                    low = Math.min(low, height);
                }
            }
            int eye = Math.max(high + 5, goal + 6);
            boolean clear = true;
            for (int step = 1; step <= 5; step++) {
                int worldX = east + (targetX - east) * step / 6;
                int worldZ = south + (targetZ - south) * step / 6;
                var between = loaded(worldX, worldZ);
                if (between == null || top(between, worldX, worldZ) > eye + (goal + 2 - eye) * step / 6) {
                    clear = false;
                    break;
                }
            }
            if (!clear) continue;
            var biome = target.getNoiseBiome(targetX >> 2, goal >> 2, targetZ >> 2).unwrapKey();
            if (biome.isEmpty()) continue;
            double relief = Math.min(1, (high - low + Math.abs(floor - goal)) / 20.0);
            double score = 0.18 + relief * 0.6 + random.nextDouble(0.38);
            if (sectors[slot] == null || score > sectors[slot].score()) {
                sectors[slot] = new Terrain.Vista(biome.get().location().toString(), ring, east + 0.5, eye, south + 0.5,
                        angle, eye - goal - 2, score);
            }
        }
        return cursor >= width * width;
    }

    void finish(Terrain.Builder builder) {
        for (var vista : sectors) {
            if (vista != null && loaded((int) Math.floor(vista.x()), (int) Math.floor(vista.z())) != null) builder.vista(vista);
        }
    }

    private LevelChunk loaded(int east, int south) {
        return level.getChunkSource().getChunk(east >> 4, south >> 4, ChunkStatus.FULL, false);
    }

    private int top(LevelChunk chunk, int east, int south) {
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, east & 15, south & 15) + 1;
    }
}
