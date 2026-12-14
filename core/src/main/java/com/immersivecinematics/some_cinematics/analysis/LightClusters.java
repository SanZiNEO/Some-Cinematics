package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class LightClusters {
    private LightClusters() {}

    public static List<Terrain.Light> isolated(byte[] intensity, int minX, int minY, int minZ, int width, int height) {
        int plane = width * width;
        int[] queue = new int[intensity.length];
        List<Terrain.Light> result = new ArrayList<>();
        for (int start = 0; start < intensity.length; start++) {
            if (intensity[start] <= 0) continue;
            int count = 1, brightest = intensity[start], focal = start;
            boolean cropped = false;
            queue[0] = start;
            intensity[start] = 0;
            for (int index = 0; index < count; index++) {
                int cell = queue[index];
                int east = cell % width, up = cell / plane, south = cell / width % width;
                if (east == 0 || south == 0 || up == 0 || east == width - 1 || south == width - 1 || up == height - 1) cropped = true;
                for (int row = Math.max(0, south - 1); row <= Math.min(width - 1, south + 1); row++) {
                    for (int layer = Math.max(0, up - 1); layer <= Math.min(height - 1, up + 1); layer++) {
                        for (int column = Math.max(0, east - 1); column <= Math.min(width - 1, east + 1); column++) {
                            int next = layer * plane + row * width + column;
                            if (intensity[next] <= 0) continue;
                            if (intensity[next] > brightest) { brightest = intensity[next]; focal = next; }
                            intensity[next] = 0;
                            queue[count++] = next;
                        }
                    }
                }
            }
            if (cropped || count > 4) continue;
            result.add(new Terrain.Light(minX + focal % width + 0.5, minY + focal / plane + 0.5,
                    minZ + focal / width % width + 0.5, brightest, count));
        }
        result.sort(Comparator.comparingDouble(light -> {
            double east = light.x() - minX - width / 2.0, south = light.z() - minZ - width / 2.0;
            return Math.hypot(east, south) + 4 * light.size() - 0.35 * light.emission();
        }));
        return List.copyOf(result.subList(0, Math.min(16, result.size())));
    }
}
