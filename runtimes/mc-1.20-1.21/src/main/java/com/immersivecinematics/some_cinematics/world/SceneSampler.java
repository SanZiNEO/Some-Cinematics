package com.immersivecinematics.some_cinematics.world;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.analysis.LightClusters;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

public final class SceneSampler {
    private static final int MAX_LOCAL_FLOOR_DROP = 64;
    private static final int MAX_LOCAL_CEILING_RISE = 64;
    private static final int MAX_COLUMN_DESCENT = 32;
    private static final int MAX_ANCHOR_RISE = 2;

    private final ClientLevel level;
    private final int centerX;
    private final int centerZ;
    private final double originY;
    private final Terrain.Builder terrainBuilder;
    private final LocationCatalog catalog;
    private final HorizonSurvey horizon;
    private final Map<BlockState, Integer> materials = new java.util.IdentityHashMap<>();
    private final boolean underground;
    private final CaveBounds bounds;
    private final BitSet air = new BitSet();
    private final BitSet skyCells = new BitSet(), waterCells = new BitSet(), lavaCells = new BitSet();
    private final int scanWidth;
    private final byte[] emitters;
    private static final int LOCAL_WIDTH = 25;
    private static final int LOCAL_HEIGHT = 19;
    private final BitSet occupied = new BitSet();
    private final BitSet foliage = new BitSet();
    private final int tunnelRadius;
    private static final int TUNNEL_HEIGHT = 33;
    private final int[] offsetXValues;
    private final int[] offsetZValues;
    private int nextColumn;
    private int catalogWait;
    private Terrain terrain;

    public static Terrain transition(ClientLevel level, BlockPos center, boolean descent) {
        int radius = 9, width = radius * 2 + 1, height = descent ? 84 : 14;
        int base = center.getY() - 2;
        var bounds = CaveBounds.of(level);
        var snapshot = Terrain.builder(center.getX(), center.getZ(), radius).enclosed(level.dimensionType().hasCeiling());
        var solids = new BitSet(width * width * height);
        var leaves = new BitSet(width * width * height);
        var probe = new BlockPos.MutableBlockPos();
        for (int east = -radius; east <= radius; east++) {
            for (int south = -radius; south <= radius; south++) {
                if (east * east + south * south > radius * radius) continue;
                int worldX = center.getX() + east, worldZ = center.getZ() + south;
                var chunk = level.getChunkSource().getChunk(worldX >> 4, worldZ >> 4, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                int ceiling = bounds.top();
                for (int layer = 0; layer < height; layer++) {
                    int index = (layer * width + south + radius) * width + east + radius;
                    int worldY = base + layer;
                    if (!bounds.contains(worldY)) {
                        solids.set(index);
                        continue;
                    }
                    BlockState state = blockAt(chunk, probe, worldX, worldY, worldZ);
                    if (CameraMaterial.foliage(state)) leaves.set(index);
                    if (CameraMaterial.permeable(state) || state.getCollisionShape(level, probe).isEmpty()) continue;
                    solids.set(index);
                    if (worldY >= center.getY() + 2) ceiling = Math.min(ceiling, worldY);
                }
                snapshot.set(worldX, worldZ, new Terrain.Column(center.getY(), ceiling, center.getY(), Terrain.DRY,
                        center.getY(), ceiling == bounds.top()));
            }
        }
        return snapshot.solids(base, width, height, solids).foliage(base, width, height, leaves).build();
    }

    public SceneSampler(ClientLevel level, Vec3 origin, int radius, boolean landmarks, boolean cave, boolean wide, long seed) {
        this.level = Objects.requireNonNull(level, "level");
        Vec3 originValue = Objects.requireNonNull(origin, "origin");
        if (radius < 0) {
            throw new IllegalArgumentException("radius must be non-negative");
        }
        this.centerX = Mth.floor(originValue.x);
        this.centerZ = Mth.floor(originValue.z);
        this.originY = originValue.y;
        this.bounds = CaveBounds.of(level);
        this.catalog = landmarks ? new LocationCatalog(level, centerX, centerZ, radius) : null;
        this.underground = level.dimensionType().hasCeiling() || belowSurface(level, centerX, centerZ, originY);
        this.horizon = wide && !underground ? new HorizonSurvey(level, centerX, centerZ, radius, seed) : null;
        this.terrainBuilder = Terrain.builder(centerX, centerZ, radius).enclosed(underground);
        this.tunnelRadius = landmarks && (cave || underground || roofAbove(level, origin)) ? Math.min(28, radius) : 0;
        this.scanWidth = landmarks ? 2 * Math.max(tunnelRadius, Math.min(16, radius)) + 1 : 0;
        this.emitters = new byte[scanWidth * scanWidth * TUNNEL_HEIGHT];
        Offsets offsets = buildOffsets(radius);
        this.offsetXValues = offsets.offsetXValues();
        this.offsetZValues = offsets.offsetZValues();
    }

    private static boolean belowSurface(ClientLevel level, int centerX, int centerZ, double originY) {
        var chunk = level.getChunkSource().getChunk(centerX >> 4, centerZ >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return false;
        int top = heightmapTop(chunk, Heightmap.Types.MOTION_BLOCKING, centerX & 15, centerZ & 15, level.getMinBuildHeight());
        var probe = new BlockPos.MutableBlockPos();
        while (top > originY + 16 && CameraMaterial.permeable(blockAt(chunk, probe, centerX, top, centerZ))) top--;
        return top > originY + 16;
    }

    private static boolean roofAbove(ClientLevel level, Vec3 origin) {
        var position = BlockPos.containing(origin);
        if (!level.hasChunkAt(position)) return false;
        for (int offset = 2; offset <= 16; offset++) {
            var state = level.getBlockState(position.above(offset));
            if (CameraMaterial.barrier(state)) return true;
        }
        return false;
    }

    public Map<String, String> labels() { return catalog == null ? Map.of() : catalog.labels(); }

    public boolean advance(int maxColumns, long budgetNanos) {
        if (terrain != null) {
            return true;
        }
        if (maxColumns <= 0 || budgetNanos <= 0) {
            return false;
        }
        int minBuildHeight = bounds.bottom();
        int maxBuildHeight = bounds.top();
        int highestBlockY = Math.max(minBuildHeight, maxBuildHeight - 1);
        int originBlockY = Mth.clamp(Mth.floor(originY), minBuildHeight, highestBlockY);
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        long startedNanos = System.nanoTime();
        int processed = 0;
        while (nextColumn < offsetXValues.length && processed < maxColumns) {
            if (processed > 0 && System.nanoTime() - startedNanos >= budgetNanos) {
                break;
            }
            int worldX = centerX + offsetXValues[nextColumn];
            int worldZ = centerZ + offsetZValues[nextColumn];
            Terrain.Column column = sampleColumn(worldX, worldZ, originBlockY, minBuildHeight, maxBuildHeight, probe);
            if (column != null) {
                terrainBuilder.set(worldX, worldZ, column);
            }
            nextColumn++;
            processed++;
        }
        if (nextColumn >= offsetXValues.length) {
            if (horizon != null && !horizon.advance(startedNanos + budgetNanos)) return false;
            if (catalog != null && !catalog.ready() && catalogWait++ < 5) return false;
            if (horizon != null) horizon.finish(terrainBuilder);
            if (catalog != null) catalog.finish(terrainBuilder);
            terrainBuilder.solids(originBlockY - LOCAL_HEIGHT / 2, LOCAL_WIDTH, LOCAL_HEIGHT, occupied);
            terrainBuilder.foliage(originBlockY - LOCAL_HEIGHT / 2, LOCAL_WIDTH, LOCAL_HEIGHT, foliage);
            int base = originBlockY - TUNNEL_HEIGHT / 2;
            if (!air.isEmpty()) terrainBuilder.volume(base, scanWidth, TUNNEL_HEIGHT, air).media(skyCells, waterCells, lavaCells);
            if (scanWidth > 0) LightClusters.isolated(emitters, centerX - scanWidth / 2, base, centerZ - scanWidth / 2,
                    scanWidth, TUNNEL_HEIGHT).forEach(terrainBuilder::light);
            terrain = terrainBuilder.build();
        }
        return terrain != null;
    }

    public Terrain result() {
        if (terrain == null) {
            throw new IllegalStateException("sampling is not complete");
        }
        return terrain;
    }

    private Terrain.Column sampleColumn(
            int worldX,
            int worldZ,
            int originBlockY,
            int minBuildHeight,
            int maxBuildHeight,
            BlockPos.MutableBlockPos probe) {
        int chunkX = worldX >> 4;
        int chunkZ = worldZ >> 4;
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null || !bounds.contains(originY)) {
            return null;
        }
        int localX = worldX & 15;
        int localZ = worldZ & 15;
        int absentTopBlockY = minBuildHeight - 1;
        int motionTopBlock = heightmapTop(chunk, Heightmap.Types.MOTION_BLOCKING, localX, localZ, absentTopBlockY);
        int nearX = worldX - centerX + LOCAL_WIDTH / 2, nearZ = worldZ - centerZ + LOCAL_WIDTH / 2;
        boolean near = nearX >= 0 && nearX < LOCAL_WIDTH && nearZ >= 0 && nearZ < LOCAL_WIDTH;
        if (near || scanWidth > 0 && Math.abs(worldX - centerX) <= scanWidth / 2 && Math.abs(worldZ - centerZ) <= scanWidth / 2) {
            int cell = (worldZ - centerZ + scanWidth / 2) * scanWidth + worldX - centerX + scanWidth / 2;
            int roof = level.dimensionType().hasCeiling() ? maxBuildHeight : heightmapTop(chunk, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    localX, localZ, motionTopBlock);
            for (int layer = 0; layer < TUNNEL_HEIGHT; layer++) {
                int height = originBlockY - TUNNEL_HEIGHT / 2 + layer;
                if (height < minBuildHeight || height >= maxBuildHeight) continue;
                BlockState state = blockAt(chunk, probe, worldX, height, worldZ);
                int index = layer * scanWidth * scanWidth + cell;
                if (scanWidth > 0 && !state.isAir()) emitters[index] = (byte) state.getLightEmission();
                int localLayer = height - originBlockY + LOCAL_HEIGHT / 2;
                boolean local = near && localLayer >= 0 && localLayer < LOCAL_HEIGHT;
                if (!local && tunnelRadius == 0) continue;
                boolean solid = !CameraMaterial.permeable(state) && !state.getCollisionShape(level, probe).isEmpty();
                if (local) {
                    int slot = (localLayer * LOCAL_WIDTH + nearZ) * LOCAL_WIDTH + nearX;
                    if (solid) occupied.set(slot);
                    else if (CameraMaterial.foliage(state)) foliage.set(slot);
                }
                if (tunnelRadius > 0 && !solid) {
                    air.set(index);
                    if (height > roof) skyCells.set(index);
                    if (state.getFluidState().is(FluidTags.WATER)) waterCells.set(index);
                    if (state.getFluidState().is(FluidTags.LAVA)) lavaCells.set(index);
                }
            }
        }
        int worldSurfaceTopBlock = heightmapTop(chunk, Heightmap.Types.WORLD_SURFACE, localX, localZ, absentTopBlockY);
        int searchTopBlockY = Math.max(worldSurfaceTopBlock, motionTopBlock);
        searchTopBlockY = Math.min(maxBuildHeight - 1, Math.max(absentTopBlockY, searchTopBlockY));

        int canopyBlockY = Integer.MIN_VALUE;
        int surfaceBlockY = Integer.MIN_VALUE;
        int waterBlockY = Integer.MIN_VALUE;
        int built = 0, glow = 0, foliageMask = 0;
        if (!underground && searchTopBlockY >= minBuildHeight) {
            int searchBottomBlockY = Math.max(minBuildHeight, searchTopBlockY - MAX_COLUMN_DESCENT + 1);
            for (int blockY = searchTopBlockY; blockY >= searchBottomBlockY; blockY--) {
                BlockState blockState = blockAt(chunk, probe, worldX, blockY, worldZ);
                if (catalog != null && !blockState.isAir()) {
                    glow = Math.max(glow, blockState.getLightEmission());
                    built = Math.max(built, materials.computeIfAbsent(blockState, SceneSampler::material));
                }
                if (CameraMaterial.foliage(blockState)) {
                    if (canopyBlockY == Integer.MIN_VALUE) {
                        canopyBlockY = blockY;
                    }
                    foliageMask |= 1 << (canopyBlockY - blockY);
                    continue;
                }
                FluidState fluidState = blockState.getFluidState();
                if (waterBlockY == Integer.MIN_VALUE && !blockState.blocksMotion() && fluidState.is(FluidTags.WATER)) {
                    waterBlockY = blockY;
                }
                if (surfaceBlockY == Integer.MIN_VALUE
                        && !blockState.isAir()
                        && fluidState.isEmpty()
                        && blockState.blocksMotion()) {
                    surfaceBlockY = blockY;
                }
                if (surfaceBlockY != Integer.MIN_VALUE) {
                    break;
                }
            }
        }

        int surface = surfaceBlockY == Integer.MIN_VALUE
                ? Math.max(minBuildHeight, searchTopBlockY + 1)
                : surfaceBlockY + 1;
        int canopyCandidate = canopyBlockY == Integer.MIN_VALUE ? surface : canopyBlockY + 1;
        int canopy = Math.max(surface, canopyCandidate);
        int water = waterBlockY == Integer.MIN_VALUE || canopyBlockY != Integer.MIN_VALUE && canopyBlockY - waterBlockY < 3
                ? Terrain.DRY : waterBlockY + 1;

        int layerBlockY = originBlockY;
        for (int step = 0; step <= MAX_ANCHOR_RISE; step++) {
            BlockState layerState = blockAt(chunk, probe, worldX, layerBlockY, worldZ);
            if (!CameraMaterial.barrier(layerState)) {
                break;
            }
            if (layerBlockY + 1 >= maxBuildHeight) {
                break;
            }
            layerBlockY++;
        }
        BlockState layerState = blockAt(chunk, probe, worldX, layerBlockY, worldZ);
        if (CameraMaterial.barrier(layerState)) {
            if (underground) return null;
            return new Terrain.Column(layerBlockY + 1, layerBlockY, surface, water, canopy, false,
                    biome(chunk, worldX, Math.max(surface, water), worldZ), built, glow, foliageMask);
        }

        int floorBlockY = Integer.MIN_VALUE;
        int lowestFloorBlockY = Math.max(minBuildHeight, layerBlockY - MAX_LOCAL_FLOOR_DROP);
        for (int blockY = layerBlockY - 1; blockY >= lowestFloorBlockY; blockY--) {
            BlockState below = blockAt(chunk, probe, worldX, blockY, worldZ);
            if (underground && water == Terrain.DRY && below.getFluidState().is(FluidTags.WATER)) water = blockY + 1;
            if (CameraMaterial.barrier(below)) {
                if (underground && catalog != null) {
                    built = materials.computeIfAbsent(below, SceneSampler::material);
                    glow = below.getLightEmission();
                }
                floorBlockY = blockY;
                break;
            }
        }

        int ceilingBlockY = Integer.MIN_VALUE;
        int highestCeilingBlockY = Math.min(searchTopBlockY, layerBlockY + MAX_LOCAL_CEILING_RISE);
        for (int blockY = layerBlockY + 1; blockY <= highestCeilingBlockY; blockY++) {
            if (CameraMaterial.barrier(blockAt(chunk, probe, worldX, blockY, worldZ))) {
                ceilingBlockY = blockY;
                break;
            }
        }

        int floor;
        if (floorBlockY != Integer.MIN_VALUE) {
            floor = floorBlockY + 1;
        } else if (layerBlockY >= surface - 1) {
            floor = surface;
        } else {
            floor = minBuildHeight;
        }
        int ceiling = ceilingBlockY == Integer.MIN_VALUE ? maxBuildHeight : ceilingBlockY;
        if (underground) {
            if (floorBlockY == Integer.MIN_VALUE || ceiling - floor < 3) return null;
            surface = canopy = floor;
        } else if (catalog != null && built > 0 && water == Terrain.DRY && surface > floor + 1) {
            for (int sampleY = surface - 2; sampleY >= Math.max(floor - 1, surface - 9); sampleY--) {
                BlockState below = blockAt(chunk, probe, worldX, sampleY, worldZ);
                if (below.getFluidState().is(FluidTags.WATER) && !below.blocksMotion()) {
                    water = sampleY + 1;
                    break;
                }
                if (below.blocksMotion()) break;
            }
        }
        boolean sky = !underground && ceilingBlockY == Integer.MIN_VALUE && layerBlockY >= surface - 1;
        return new Terrain.Column(floor, ceiling, surface, water, canopy, sky,
                biome(chunk, worldX, underground ? layerBlockY : Math.max(surface, water), worldZ), built, glow, foliageMask);
    }

    private String biome(LevelChunk chunk, int worldX, int height, int worldZ) {
        if (catalog == null) return null;
        return chunk.getNoiseBiome(worldX >> 2, height >> 2, worldZ >> 2).unwrapKey()
                .map(key -> key.location().toString()).orElse(null);
    }

    private static int material(BlockState state) {
        if (state.is(BlockTags.DOORS) || state.is(BlockTags.BEDS) || state.is(BlockTags.SIGNS)
                || state.is(BlockTags.RAILS) || state.is(BlockTags.TRAPDOORS)) return 3;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS)
                || state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) || state.is(BlockTags.WOOL)
                || state.is(BlockTags.STONE_BRICKS)) return 2;
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (path.contains("glass") || path.contains("brick") || path.contains("concrete") || path.endsWith("_tiles")
                || path.contains("lantern") || path.startsWith("polished_") || path.startsWith("stripped_")) return 2;
        return path.endsWith("cobblestone") || path.endsWith("_planks") ? 1 : 0;
    }

    private static int heightmapTop(
            LevelChunk chunk,
            Heightmap.Types type,
            int localX,
            int localZ,
            int fallback) {
        for (Map.Entry<Heightmap.Types, Heightmap> entry : chunk.getHeightmaps()) {
            if (entry.getKey() == type) {
                return entry.getValue().getHighestTaken(localX, localZ);
            }
        }
        return fallback;
    }

    private static BlockState blockAt(
            LevelChunk chunk,
            BlockPos.MutableBlockPos probe,
            int worldX,
            int blockY,
            int worldZ) {
        return chunk.getBlockState(probe.set(worldX, blockY, worldZ));
    }

    private static Offsets buildOffsets(int radius) {
        long widthValue = (long) radius * 2L + 1L;
        long cellCount = widthValue * widthValue;
        if (cellCount > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("radius is too large");
        }
        int capacity = (int) cellCount;
        int[] offsetXValues = new int[capacity];
        int[] offsetZValues = new int[capacity];
        int count = 0;
        for (int ring = 0; ring <= radius; ring++) {
            if (ring == 0) {
                offsetXValues[count] = 0;
                offsetZValues[count] = 0;
                count++;
                continue;
            }
            for (int offsetX = -ring; offsetX <= ring; offsetX++) {
                count = appendOffset(offsetXValues, offsetZValues, count, offsetX, -ring, radius);
                count = appendOffset(offsetXValues, offsetZValues, count, offsetX, ring, radius);
            }
            for (int offsetZ = -ring + 1; offsetZ <= ring - 1; offsetZ++) {
                count = appendOffset(offsetXValues, offsetZValues, count, -ring, offsetZ, radius);
                count = appendOffset(offsetXValues, offsetZValues, count, ring, offsetZ, radius);
            }
        }
        return new Offsets(Arrays.copyOf(offsetXValues, count), Arrays.copyOf(offsetZValues, count));
    }

    private static int appendOffset(
            int[] offsetXValues,
            int[] offsetZValues,
            int count,
            int offsetX,
            int offsetZ,
            int radius) {
        if ((long) offsetX * offsetX + (long) offsetZ * offsetZ <= (long) radius * radius) {
            offsetXValues[count] = offsetX;
            offsetZValues[count] = offsetZ;
            return count + 1;
        }
        return count;
    }

    private record Offsets(int[] offsetXValues, int[] offsetZValues) {
    }
}
