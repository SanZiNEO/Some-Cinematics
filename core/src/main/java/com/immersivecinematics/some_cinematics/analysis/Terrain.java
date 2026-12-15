package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

public final class Terrain {
    public static final int DRY = Integer.MIN_VALUE;

    private final int centerX;
    private final int centerZ;
    private final int radius;
    private final Column[] columns;
    private final List<Structure> structures;
    private final Volume volume;
    private final Volume solids;
    private final Volume foliage;
    private final BitSet openSky;
    private final BitSet waterCells;
    private final BitSet lavaCells;
    private final List<Light> lights;
    private final List<Vista> vistas;
    private final boolean enclosed;

    private Terrain(Builder snapshot) {
        centerX = snapshot.centerX;
        centerZ = snapshot.centerZ;
        radius = snapshot.radius;
        columns = snapshot.columns.clone();
        structures = List.copyOf(snapshot.structures);
        volume = snapshot.volume;
        solids = snapshot.solids;
        foliage = snapshot.foliage;
        enclosed = snapshot.enclosed;
        openSky = snapshot.openSky;
        waterCells = snapshot.waterCells;
        lavaCells = snapshot.lavaCells;
        lights = List.copyOf(snapshot.lights);
        vistas = List.copyOf(snapshot.vistas);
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

    public boolean enclosed() { return enclosed; }

    public record Light(double x, double y, double z, int emission, int size) {}

    public List<Light> lights() { return lights; }

    public record Vista(String biome, int ring, double x, double y, double z, double yaw, double drop, double score) {}

    public List<Vista> vistas() { return vistas; }

    public boolean reachableLight(double east, double height, double south, Light source) {
        double distance = Math.hypot(Math.hypot(source.x - east, source.z - south), source.y - height);
        for (double step = 0; step < distance - 0.4; step += 0.35) {
            double weight = step / distance;
            double worldX = east + (source.x - east) * weight;
            double worldY = height + (source.y - height) * weight;
            double worldZ = south + (source.z - south) * weight;
            if (Math.floor(worldX) == Math.floor(source.x) && Math.floor(worldY) == Math.floor(source.y)
                    && Math.floor(worldZ) == Math.floor(source.z)) break;
            if (occupied(worldX, worldY, worldZ)) return false;
        }
        return true;
    }

    public boolean occupied(double worldX, double worldY, double worldZ) {
        int blockX = (int) Math.floor(worldX), blockZ = (int) Math.floor(worldZ);
        if (volume != null && volume.contains(blockX - centerX, (int) Math.floor(worldY), blockZ - centerZ)) {
            return !clear(worldX, worldY, worldZ);
        }
        Column column = at(blockX, blockZ);
        if (column == null) return false;
        if (solids != null) {
            int localX = blockX - centerX + solids.width / 2, localZ = blockZ - centerZ + solids.width / 2;
            int localY = (int) Math.floor(worldY) - solids.baseY;
            if (localX >= 0 && localX < solids.width && localZ >= 0 && localZ < solids.width && localY >= 0 && localY < solids.height) {
                return solids.air.get((localY * solids.width + localZ) * solids.width + localX);
            }
        }
        if (enclosed && volume != null) return !clear(worldX, worldY, worldZ);
        if (worldY >= column.floor && worldY < column.ceiling) return false;
        return enclosed || worldY < column.surface;
    }

    public boolean foliageAt(double worldX, double worldY, double worldZ) {
        int east = (int) Math.floor(worldX), height = (int) Math.floor(worldY), south = (int) Math.floor(worldZ);
        if (foliage != null && foliage.contains(east - centerX, height, south - centerZ)) {
            int localX = east - centerX + foliage.width / 2, localZ = south - centerZ + foliage.width / 2;
            return foliage.air.get(((height - foliage.baseY) * foliage.width + localZ) * foliage.width + localX);
        }
        Column column = at(east, south);
        if (column == null || column.foliageMask == 0) return false;
        int layer = column.canopy - 1 - height;
        return layer >= 0 && layer < 32 && (column.foliageMask & (1 << layer)) != 0;
    }

    public boolean clear(double worldX, double worldY, double worldZ) {
        if (volume == null) return false;
        int localX = (int) Math.floor(worldX) - centerX + volume.width / 2;
        int localZ = (int) Math.floor(worldZ) - centerZ + volume.width / 2;
        int localY = (int) Math.floor(worldY) - volume.baseY;
        return localX >= 0 && localX < volume.width && localZ >= 0 && localZ < volume.width
                && localY >= 0 && localY < volume.height
                && volume.air.get((localY * volume.width + localZ) * volume.width + localX);
    }

    public boolean waterAt(double worldX, double worldY, double worldZ) {
        int east = (int) Math.floor(worldX), height = (int) Math.floor(worldY), south = (int) Math.floor(worldZ);
        if (volume != null && volume.contains(east - centerX, height, south - centerZ)) {
            int localX = east - centerX + volume.width / 2, localZ = south - centerZ + volume.width / 2;
            return waterCells.get(((height - volume.baseY) * volume.width + localZ) * volume.width + localX);
        }
        Column column = at(east, south);
        return !enclosed && column != null && worldY < column.water && worldY >= column.surface;
    }

    private record Volume(int baseY, int width, int height, BitSet air) {
        boolean contains(int east, int level, int south) {
            return Math.abs(east) <= width / 2 && Math.abs(south) <= width / 2 && level >= baseY && level - baseY < height;
        }
    }

    public List<Tunnels.Route> tunnels(double originX, double originY, double originZ) {
        if (volume == null) return List.of();
        return Tunnels.find(centerX - volume.width / 2, volume.baseY, centerZ - volume.width / 2,
                volume.width, volume.height, volume.width, volume.air, openSky, waterCells, lavaCells, originX, originY, originZ);
    }

    public record Structure(String id, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    public record Column(int floor, int ceiling, int surface, int water, int canopy, boolean sky,
                         String biome, int built, int glow, int foliageMask) {
        public Column(int floor, int ceiling, int surface, int water, int canopy, boolean sky,
                      String biome, int built, int glow) {
            this(floor, ceiling, surface, water, canopy, sky, biome, built, glow, 0);
        }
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
        private Volume volume;
        private Volume solids;
        private Volume foliage;
        private BitSet openSky = new BitSet(), waterCells = new BitSet(), lavaCells = new BitSet();
        private final List<Light> lights = new ArrayList<>();
        private final List<Vista> vistas = new ArrayList<>();
        private boolean enclosed;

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

        public Builder volume(int baseY, int width, int height, BitSet air) {
            volume = new Volume(baseY, width, height, (BitSet) air.clone());
            return this;
        }

        public Builder solids(int baseY, int width, int height, BitSet occupied) {
            solids = new Volume(baseY, width, height, (BitSet) occupied.clone());
            return this;
        }

        public Builder foliage(int baseY, int width, int height, BitSet cells) {
            foliage = new Volume(baseY, width, height, (BitSet) cells.clone());
            return this;
        }

        public Builder media(BitSet sky, BitSet water, BitSet lava) {
            openSky = (BitSet) sky.clone();
            waterCells = (BitSet) water.clone();
            lavaCells = (BitSet) lava.clone();
            return this;
        }

        public Builder light(Light light) {
            lights.add(light);
            return this;
        }

        public Builder vista(Vista vista) {
            vistas.add(vista);
            return this;
        }

        public Builder enclosed(boolean value) {
            enclosed = value;
            return this;
        }

        public Terrain build() {
            return new Terrain(this);
        }
    }
}
