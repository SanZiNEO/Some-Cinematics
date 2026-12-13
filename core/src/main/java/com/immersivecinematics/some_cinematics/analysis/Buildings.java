package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class Buildings {
    public enum Kind { HOUSE, TOWER, BRIDGE, COMPLEX }

    public record Feature(Kind kind, double centerX, double centerZ, double baseY, double topY, double length, double width, double yaw, double score) {}

    private static final int[] NEIGHBOR_COLUMNS = {-1, 0, 1, -1, 1, -1, 0, 1};
    private static final int[] NEIGHBOR_ROWS = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final int MIN_CELLS = 8, MAX_FEATURES = 8, MAX_SURFACE_STEP = 3;
    private static final Comparator<Candidate> CANDIDATE_ORDER = Comparator
            .comparingDouble((Candidate candidate) -> candidate.feature().score()).reversed()
            .thenComparing(Comparator.comparingInt(Candidate::area).reversed());

    private Buildings() {}

    public static List<Feature> find(Terrain terrain) {
        if (terrain == null) return List.of();
        int radius = terrain.radius();
        int width = radius * 2 + 1;
        int cellCount = width * width;
        boolean[] visited = new boolean[cellCount];
        int[] queue = new int[cellCount];
        int[] surfaces = new int[cellCount];
        int[] samples = new int[cellCount];
        List<Candidate> candidates = new ArrayList<>();
        for (int row = 0; row < width; row++) {
            for (int column = 0; column < width; column++) {
                int start = row * width + column;
                if (visited[start] || !usable(terrain.at(terrain.centerX() + column - radius,
                        terrain.centerZ() + row - radius))) {
                    continue;
                }
                int head = 0, tail = 0;
                queue[tail++] = start;
                visited[start] = true;
                while (head < tail) {
                    int current = queue[head++];
                    int currentRow = current / width;
                    int currentColumn = current % width;
                    int currentSurface = terrain.at(terrain.centerX() + currentColumn - radius,
                            terrain.centerZ() + currentRow - radius).surface();
                    for (int direction = 0; direction < NEIGHBOR_COLUMNS.length; direction++) {
                        int neighborRow = currentRow + NEIGHBOR_ROWS[direction];
                        int neighborColumn = currentColumn + NEIGHBOR_COLUMNS[direction];
                        if (neighborRow < 0 || neighborRow >= width || neighborColumn < 0
                                || neighborColumn >= width) continue;
                        int neighborIndex = neighborRow * width + neighborColumn;
                        if (visited[neighborIndex]) continue;
                        Terrain.Column neighbor = terrain.at(terrain.centerX() + neighborColumn - radius,
                                terrain.centerZ() + neighborRow - radius);
                        if (!usable(neighbor) || Math.abs(neighbor.surface() - currentSurface) > MAX_SURFACE_STEP) continue;
                        visited[neighborIndex] = true;
                        queue[tail++] = neighborIndex;
                    }
                }
                if (tail < MIN_CELLS) continue;
                Feature feature = feature(terrain, queue, tail, width, surfaces, samples);
                if (feature != null) candidates.add(new Candidate(feature, tail));
            }
        }
        candidates.sort(CANDIDATE_ORDER);
        return candidates.stream().limit(MAX_FEATURES).map(Candidate::feature).toList();
    }

    private static Feature feature(Terrain terrain, int[] queue, int area, int width,
                                   int[] surfaces, int[] samples) {
        int radius = terrain.radius();
        int minWorldX = Integer.MAX_VALUE, maxWorldX = Integer.MIN_VALUE;
        int minWorldZ = Integer.MAX_VALUE, maxWorldZ = Integer.MIN_VALUE;
        int glowMaximum = 0, waterCount = 0, waterMinimum = Integer.MAX_VALUE;
        long builtTotal = 0, floorTotal = 0;
        int floorCount = 0;
        double sumX = 0.0, sumZ = 0.0, sumXX = 0.0, sumZZ = 0.0, sumXZ = 0.0;
        for (int position = 0; position < area; position++) {
            int cell = queue[position];
            int cellRow = cell / width;
            int cellColumn = cell % width;
            int worldX = terrain.centerX() + cellColumn - radius;
            int worldZ = terrain.centerZ() + cellRow - radius;
            Terrain.Column column = terrain.at(worldX, worldZ);
            int surface = column.surface();
            surfaces[position] = surface;
            minWorldX = Math.min(minWorldX, worldX); maxWorldX = Math.max(maxWorldX, worldX);
            minWorldZ = Math.min(minWorldZ, worldZ); maxWorldZ = Math.max(maxWorldZ, worldZ);
            builtTotal += column.built();
            glowMaximum = Math.max(glowMaximum, column.glow());
            if (column.water() != Terrain.DRY) {
                waterCount++; waterMinimum = Math.min(waterMinimum, column.water());
            }
            if (column.floor() != Terrain.DRY && column.floor() <= surface) {
                floorTotal += column.floor(); floorCount++;
            }
            double centerX = worldX + 0.5;
            double centerZ = worldZ + 0.5;
            sumX += centerX; sumZ += centerZ; sumXX += cellColumn * cellColumn;
            sumZZ += cellRow * cellRow; sumXZ += cellColumn * cellRow;
        }
        Arrays.sort(surfaces, 0, area);
        double topMinimum = surfaces[0];
        double topMedian = surfaces[area / 2];
        double topMaximum = surfaces[area - 1];
        double meanX = sumX / area;
        double meanZ = sumZ / area;
        double localX = meanX - terrain.centerX() + radius - 0.5;
        double localZ = meanZ - terrain.centerZ() + radius - 0.5;
        double covarianceXX = sumXX / area - localX * localX;
        double covarianceZZ = sumZZ / area - localZ * localZ;
        double covarianceXZ = sumXZ / area - localX * localZ;
        double angle = 0.5 * Math.atan2(2.0 * covarianceXZ, covarianceXX - covarianceZZ);
        double longX = Math.cos(angle);
        double longZ = Math.sin(angle);
        double normalX = -longZ;
        double normalZ = longX;
        double longMinimum = Double.POSITIVE_INFINITY, longMaximum = Double.NEGATIVE_INFINITY;
        double normalMinimum = Double.POSITIVE_INFINITY, normalMaximum = Double.NEGATIVE_INFINITY;
        for (int position = 0; position < area; position++) {
            int cell = queue[position];
            int cellRow = cell / width;
            int cellColumn = cell % width;
            int worldX = terrain.centerX() + cellColumn - radius;
            int worldZ = terrain.centerZ() + cellRow - radius;
            double projectedLong = (worldX + 0.5) * longX + (worldZ + 0.5) * longZ;
            double projectedNormal = (worldX + 0.5) * normalX + (worldZ + 0.5) * normalZ;
            longMinimum = Math.min(longMinimum, projectedLong);
            longMaximum = Math.max(longMaximum, projectedLong);
            normalMinimum = Math.min(normalMinimum, projectedNormal);
            normalMaximum = Math.max(normalMaximum, projectedNormal);
        }
        double centerX = meanX;
        double centerZ = meanZ;
        double centerLong = meanX * longX + meanZ * longZ;
        double centerNormal = meanX * normalX + meanZ * normalZ;
        double fullLong = longMaximum - longMinimum + 1.0;
        double fullNormal = normalMaximum - normalMinimum + 1.0;
        int diagonalCells = 0;
        for (int position = 0; position < area; position++) {
            int cell = queue[position];
            int cellRow = cell / width;
            int cellColumn = cell % width;
            double pointX = terrain.centerX() + cellColumn - radius + 0.5;
            double pointZ = terrain.centerZ() + cellRow - radius + 0.5;
            double relativeLong = (pointX * longX + pointZ * longZ - centerLong) / (fullLong * 0.5);
            double relativeNormal = (pointX * normalX + pointZ * normalZ - centerNormal)
                    / (fullNormal * 0.5);
            if (Math.abs(relativeLong) > 0.5 && Math.abs(relativeNormal) > 0.5) diagonalCells++;
        }
        if (fullNormal > fullLong) {
            longX = normalX; longZ = normalZ;
            double heldExtent = fullLong; fullLong = fullNormal; fullNormal = heldExtent;
        }
        if (longZ < -1.0e-9 || (Math.abs(longZ) <= 1.0e-9 && longX < 0.0)) {
            longX = -longX; longZ = -longZ;
        }
        double length = Math.max(1.0, fullLong);
        double breadth = Math.max(1.0, fullNormal);
        double yaw = Math.atan2(-longX, longZ);
        int margin = 3 + (int) Math.min(8.0, Math.sqrt(area) / 3.0);
        int groundCount = collectGround(terrain, minWorldX, maxWorldX, minWorldZ, maxWorldZ,
                margin, samples);
        double groundMedian;
        double groundLow;
        if (groundCount > 0) {
            Arrays.sort(samples, 0, groundCount);
            groundMedian = samples[groundCount / 2];
            groundLow = samples[Math.max(0, (int) Math.floor(groundCount * 0.15))];
        } else if (floorCount > 0) {
            groundMedian = floorTotal / (double) floorCount;
            groundLow = groundMedian;
        } else {
            return null;
        }
        double medianElevation = topMedian - groundMedian;
        double lowElevation = topMedian - groundLow;
        double aspect = length / breadth;
        double fill = area / (length * breadth);
        double diagonalFraction = diagonalCells / (double) area;
        double roundness = clamp(1.0 - (aspect - 1.0) / 0.8, 0.0, 1.0)
                * clamp(1.0 - Math.abs(fill - Math.PI / 4.0) / 0.4, 0.0, 1.0)
                * clamp(diagonalFraction / 0.12, 0.0, 1.0);
        double waterFraction = waterCount / (double) area;
        boolean bridgeGap = aspect >= 3.4 && (waterFraction >= 0.08 || lowElevation >= 2.0);
        if (medianElevation < 1.5 && !bridgeGap) return null;
        Kind kind = classify(length, breadth, area, aspect, fill, roundness, diagonalFraction,
                medianElevation, lowElevation, topMaximum - topMinimum, waterFraction);
        double baseY = kind == Kind.BRIDGE ? groundLow : groundMedian;
        if (kind == Kind.BRIDGE && waterMinimum != Integer.MAX_VALUE) baseY = Math.min(baseY, waterMinimum);
        double topY = topMaximum;
        double height = topY - baseY;
        double evidence = clamp(builtTotal / (3.0 * area), 0.0, 1.0);
        double glow = glowMaximum / 15.0;
        double elevation = clamp(height / 12.0, 0.0, 1.0);
        double consistency = 1.0 - clamp((topMaximum - topMinimum) / Math.max(4.0, height), 0.0, 1.0);
        double score = clamp(0.46 * evidence + 0.20 * glow + 0.18 * elevation
                + 0.11 * consistency + 0.05 * clamp(area / 40.0, 0.0, 1.0), 0.0, 1.0);
        return new Feature(kind, centerX, centerZ, baseY, topY, length, breadth, yaw, score);
    }

    private static int collectGround(Terrain terrain, int minWorldX, int maxWorldX, int minWorldZ,
                                     int maxWorldZ, int margin, int[] samples) {
        int radius = terrain.radius();
        int startX = Math.max(terrain.centerX() - radius, minWorldX - margin);
        int endX = Math.min(terrain.centerX() + radius, maxWorldX + margin);
        int startZ = Math.max(terrain.centerZ() - radius, minWorldZ - margin);
        int endZ = Math.min(terrain.centerZ() + radius, maxWorldZ + margin);
        int count = 0;
        for (int worldZ = startZ; worldZ <= endZ; worldZ++) {
            for (int worldX = startX; worldX <= endX; worldX++) {
                Terrain.Column column = terrain.at(worldX, worldZ);
                if (column == null || column.built() > 0) continue;
                int ground = column.water() != Terrain.DRY ? column.water() : column.surface();
                if (ground != Terrain.DRY) samples[count++] = ground;
            }
        }
        return count;
    }

    private static Kind classify(double length, double breadth, int area, double aspect, double fill,
                                 double roundness, double diagonalFraction, double elevation,
                                 double lowElevation, double spread, double waterFraction) {
        boolean tower = aspect <= 1.65 && roundness >= 0.5 && elevation >= 5.5;
        if (tower) return Kind.TOWER;
        boolean bridge = aspect >= 3.4 && (waterFraction >= 0.08 || lowElevation >= 2.0)
                && elevation <= Math.max(18.0, breadth * 2.4);
        if (bridge) return Kind.BRIDGE;
        boolean complex = area >= 24 && aspect < 3.0
                && (fill < 0.68 || spread >= 4.0 || diagonalFraction < 0.08);
        return complex ? Kind.COMPLEX : Kind.HOUSE;
    }

    private static boolean usable(Terrain.Column column) {
        return column != null && column.built() > 0 && column.surface() != Terrain.DRY;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private record Candidate(Feature feature, int area) {}
}
