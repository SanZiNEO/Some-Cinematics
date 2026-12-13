package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.List;

public final class Terrain {
    public static final int DRY = Integer.MIN_VALUE;

    private final int centerX;
    private final int centerZ;
    private final int radius;
    private final Column[] columns;
    private final List<Structure> structures;

    private Terrain(int centerX, int centerZ, int radius, Column[] columns, List<Structure> structures) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.radius = radius;
        this.columns = columns;
        this.structures = List.copyOf(structures);
    }

    public static Builder builder(int centerX, int centerZ, int radius) {
        return new Builder(centerX, centerZ, radius);
    }

    public int centerX() {
        return centerX;
    }

    public int centerZ() {
        return centerZ;
    }

    public int radius() {
        return radius;
    }

    public Column at(int worldX, int worldZ) {
        long offsetX = (long) worldX - centerX;
        long offsetZ = (long) worldZ - centerZ;
        if (Math.abs(offsetX) > radius || Math.abs(offsetZ) > radius
                || offsetX * offsetX + offsetZ * offsetZ > (long) radius * radius) {
            return null;
        }
        int row = (int) offsetZ + radius;
        int column = (int) offsetX + radius;
        long index = (long) row * (radius * 2 + 1) + column;
        return columns[(int) index];
    }

    public List<Structure> structures() { return structures; }

    public record Structure(String id, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    public record Column(int floor, int ceiling, int surface, int water, int canopy, boolean sky,
                         String biome, int built, int glow) {
        public Column(int floor, int ceiling, int surface, int water, int canopy, boolean sky) {
            this(floor, ceiling, surface, water, canopy, sky, null, 0, 0);
        }
    }

    public static final class Builder {
        private final int centerX;
        private final int centerZ;
        private final int radius;
        private final int width;
        private final Column[] columns;
        private final List<Structure> structures = new ArrayList<>();

        private Builder(int centerX, int centerZ, int radius) {
            if (radius < 0 || radius > 1024) throw new IllegalArgumentException("invalid sampling radius");
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.radius = radius;
            this.width = radius * 2 + 1;
            this.columns = new Column[width * width];
        }

        public Builder set(int worldX, int worldZ, Column column) {
            long offsetX = (long) worldX - centerX;
            long offsetZ = (long) worldZ - centerZ;
            if (Math.abs(offsetX) > radius || Math.abs(offsetZ) > radius
                    || offsetX * offsetX + offsetZ * offsetZ > (long) radius * radius) {
                throw new IllegalArgumentException("position is outside terrain radius");
            }
            int row = (int) offsetZ + radius;
            columns[row * width + (int) offsetX + radius] = column;
            return this;
        }

        public Builder structure(Structure value) {
            structures.add(value);
            return this;
        }

        public Terrain build() {
            return new Terrain(centerX, centerZ, radius, columns.clone(), structures);
        }
    }
}
