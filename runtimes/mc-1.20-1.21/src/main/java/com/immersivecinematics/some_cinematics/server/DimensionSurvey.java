package com.immersivecinematics.some_cinematics.server;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.analysis.Location;
import com.immersivecinematics.some_cinematics.network.SurveyPackets;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Kind;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Reply;
import com.immersivecinematics.some_cinematics.network.SurveyPackets.Request;
import com.immersivecinematics.some_cinematics.world.CaveBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class DimensionSurvey {
    private static final int REACH = 1536;
    private static final int SAMPLES = 36;
    private static final int START_LIMIT = 12;
    private static final Map<UUID, DimensionSurvey> jobs = new HashMap<>();
    private static final Map<UUID, Integer> nextAllowed = new HashMap<>();
    private static final Comparator<Location> BEST = Comparator.comparingDouble(Location::score).reversed()
            .thenComparing(Location::id).thenComparingDouble(Location::centerX).thenComparingDouble(Location::centerZ);
    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos origin;
    private final Request request;
    private final Consumer<Reply> reply;
    private final Map<String, Location> sites = new HashMap<>();
    private final CaveBounds cave;
    private final ArrayDeque<CaveSurvey> passages = new ArrayDeque<>();
    private CaveSurvey activePassage;
    private final ArrayDeque<ChunkPos> candidates = new ArrayDeque<>();
    private final List<CompletableFuture<ChunkAccess>> pending = new ArrayList<>();
    private int samples;
    private int ticks;
    private volatile boolean cancelled;

    private DimensionSurvey(ServerPlayer player, Request request, Consumer<Reply> reply) {
        this.player = player;
        level = player.serverLevel();
        cave = level.dimensionType().hasCeiling() ? CaveBounds.generated(level) : null;
        origin = player.blockPosition();
        this.request = request;
        this.reply = reply;
    }

    public static void request(ServerPlayer player, Request request, Consumer<Reply> reply) {
        UUID id = player.getUUID();
        var active = jobs.get(id);
        if (request.kind() == Kind.CANCEL) {
            if (active != null && active.request.token().equals(request.token())) {
                jobs.remove(id);
                active.cancelled = true;
            }
            return;
        }
        int now = player.serverLevel().getServer().getTickCount();
        if (active != null || jobs.size() >= 8 || now < nextAllowed.getOrDefault(id, 0) || !player.isAlive()) {
            reply.accept(new Reply(request.token(), player.level().dimension().location(), List.of()));
            return;
        }
        nextAllowed.put(id, now + 40);
        jobs.put(id, new DimensionSurvey(player, request, reply));
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 100 == 0) nextAllowed.values().removeIf(time -> time <= server.getTickCount());
        var iterator = jobs.values().iterator();
        while (iterator.hasNext()) {
            var job = iterator.next();
            if (server.getPlayerList().getPlayer(job.player.getUUID()) != job.player || job.player.serverLevel() != job.level
                    || !job.player.isAlive() || !job.origin.closerThan(job.player.blockPosition(), 8)) {
                job.cancelled = true;
                iterator.remove();
                continue;
            }
            try {
                if (!job.advance()) continue;
                job.reply.accept(new Reply(job.request.token(), job.level.dimension().location(), job.ranked()));
            } catch (RuntimeException problem) {
                SomeCinematics.LOGGER.warn("Unable to finish dimension survey", problem);
            }
            job.cancelled = true;
            iterator.remove();
        }
    }

    public static void clear() {
        jobs.values().forEach(job -> job.cancelled = true);
        jobs.clear();
        nextAllowed.clear();
    }

    private boolean advance() {
        if (ticks++ == 0) {
            if (request.kind() != Kind.BIOME && level.structureManager().shouldGenerateStructures()) findPlacements();
            if (request.kind() == Kind.STRUCTURE) samples = SAMPLES;
        }
        for (var iterator = pending.iterator(); iterator.hasNext();) {
            var future = iterator.next();
            if (!future.isDone()) continue;
            iterator.remove();
            var chunk = future.getNow(null);
            if (chunk != null) inspect(chunk);
        }
        if (!candidates.isEmpty() && pending.size() < 2) {
            var pos = candidates.removeFirst();
            var source = level.getChunkSource();
            var present = source.getChunkNow(pos.x, pos.z);
            if (present != null) inspect(present);
            else pending.add(CompletableFuture.completedFuture(pos).thenComposeAsync(sample -> {
                if (cancelled) return CompletableFuture.completedFuture(null);
                return source.getChunkFuture(sample.x, sample.z, ChunkStatus.STRUCTURE_STARTS, true)
                        .thenApply(result -> result.left().orElse(null));
            }).exceptionally(failure -> null));
        }
        long budget = System.nanoTime() + 1_500_000;
        for (int step = 0; step < (cave == null ? 2 : 5); step++) {
            if (samples < SAMPLES && (step == 0 || cave == null || activePassage == null && passages.isEmpty())) sampleBiome(samples++);
            else if (cave != null && (activePassage != null || !passages.isEmpty())) advancePassage();
            else break;
            if (System.nanoTime() >= budget) break;
        }
        return ticks >= 38 || samples >= SAMPLES && activePassage == null && passages.isEmpty()
                && (pending.isEmpty() && candidates.isEmpty() || ticks >= 25 && hasStructure());
    }

    private void advancePassage() {
        if (activePassage == null) activePassage = passages.removeFirst();
        if (!activePassage.advance(level)) return;
        Location site = activePassage.result();
        activePassage = null;
        if (site == null) return;
        if (!site.structure()) {
            var point = site.route().get(site.route().size() / 2);
            String biome = biomeAt((int) Math.floor(point.x()), (int) Math.floor(point.y()), (int) Math.floor(point.z()));
            if (biome == null) return;
            site = new Location(biome, false, point.x(), point.y(), point.z(), 1, 1, 1, site.angle(), site.score(), site.route());
        }
        remember(site);
        passages.removeIf(passage -> sites.containsKey(passage.key()));
    }

    private boolean hasStructure() { return sites.values().stream().anyMatch(Location::structure); }

    private void findPlacements() {
        var state = level.getChunkSource().getGeneratorState();
        var center = new ChunkPos(origin);
        var positions = new LinkedHashSet<ChunkPos>();
        var sets = state.possibleStructureSets().stream().sorted(Comparator.comparing(holder ->
                holder.unwrapKey().map(key -> key.location().toString()).orElse(""))).limit(128).toList();
        for (int ring = 0; ring < 3 && positions.size() < START_LIMIT; ring++) {
            for (var holder : sets) {
                var placement = holder.value().placement();
                if (placement instanceof RandomSpreadStructurePlacement spread) {
                    int offset = ring == 0 ? 0 : ring == 1 ? 1 : -1;
                    ChunkPos pos = spread.getPotentialStructureChunk(state.getLevelSeed(), center.x + offset * spread.spacing(), center.z);
                    if (within(pos) && spread.isStructureChunk(state, pos.x, pos.z)) positions.add(pos);
                } else if (ring == 0 && placement instanceof ConcentricRingsStructurePlacement rings) {
                    var known = state.getRingPositionsFor(rings);
                    if (known != null) known.stream().filter(this::within).limit(1).forEach(positions::add);
                }
                if (positions.size() >= START_LIMIT) break;
            }
        }
        candidates.addAll(positions);
    }

    private boolean within(ChunkPos pos) {
        double distance = Math.hypot(pos.getMiddleBlockX() - origin.getX(), pos.getMiddleBlockZ() - origin.getZ());
        return distance > 80 && distance < REACH && level.getWorldBorder().isWithinBounds(pos);
    }

    private void inspect(ChunkAccess chunk) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var start : chunk.getAllStarts().values()) {
            if (!start.isValid()) continue;
            var id = registry.getKey(start.getStructure());
            if (id == null) continue;
            var bounds = start.getBoundingBox();
            int length = bounds.getZSpan(), width = bounds.getXSpan(), height = bounds.getYSpan();
            if (Math.max(width, length) > 210 || height > 150 || height < 4) continue;
            var center = bounds.getCenter();
            if (cave == null) {
                double ground = sampleFloor(center.getX(), center.getZ());
                if (!Double.isFinite(ground) || ground > bounds.maxY() + 3 || ground < bounds.minY() - 16) continue;
            } else if (!cave.contains(center.getY())) continue;
            double score = Math.min(1, 0.35 + Math.sqrt(width * length) / 120.0 + height / 150.0);
            var site = new Location(id.toString(), true, bounds.minX() + width * 0.5, bounds.minY() + height * 0.5,
                    bounds.minZ() + length * 0.5, length, width, height, 0, score);
            if (cave == null) remember(site);
            else if (!sites.containsKey(site.key()) && passages.stream().noneMatch(passage -> passage.key().equals(site.key()))) {
                passages.addFirst(new CaveSurvey(site, cave, width >= length ? 0 : 1));
                passages.addLast(new CaveSurvey(site, cave, width >= length ? 2 : 3));
            }
        }
    }

    private void sampleBiome(int index) {
        double angle = index * 2.399963229728653;
        double radius = 112 + (REACH - 160) * Math.sqrt((index + 1.0) / SAMPLES);
        int east = origin.getX() + (int) Math.round(Math.cos(angle) * radius);
        int south = origin.getZ() + (int) Math.round(Math.sin(angle) * radius);
        if (!level.getWorldBorder().isWithinBounds(east, south, -42)) return;
        if (cave != null) {
            int height = cave.bottom() + (cave.top() - cave.bottom()) * (2 + index % 3) / 6;
            String biome = biomeAt(east, height, south);
            if (biome == null) return;
            var site = new Location(biome, false, east + 0.5, height, south + 0.5, 1, 1, 1, angle, 0.8);
            if (!sites.containsKey(site.key()) && (activePassage == null || !activePassage.key().equals(site.key()))
                    && passages.stream().noneMatch(passage -> passage.key().equals(site.key()))) {
                passages.addLast(new CaveSurvey(site, cave, index % 2));
            }
            return;
        }
        double ground = sampleFloor(east, south);
        if (!Double.isFinite(ground)) return;
        int height = (int) ground + 1;
        String biome = biomeAt(east, height, south);
        if (biome == null) return;
        int matches = 0;
        for (int step = 0; step < 8; step++) {
            double direction = step * Math.PI / 4;
            if (biome.equals(biomeAt(east + (int) (Math.cos(direction) * 28), height, south + (int) (Math.sin(direction) * 28)))) matches++;
        }
        double score = 0.25 + 0.55 * matches / 8.0 + Math.min(0.2, Math.abs(ground - origin.getY()) / 200.0);
        remember(new Location(biome, false, east + 0.5, ground, south + 0.5, 1, 1, 1, angle, score));
    }

    private String biomeAt(int east, int height, int south) {
        var source = level.getChunkSource();
        return source.getGenerator().getBiomeSource().getNoiseBiome(east >> 2, height >> 2, south >> 2,
                source.randomState().sampler()).unwrapKey().map(key -> key.location().toString()).orElse(null);
    }

    private double sampleFloor(int east, int south) {
        var source = level.getChunkSource();
        var column = source.getGenerator().getBaseColumn(east, south, level, source.randomState());
        int open = 0;
        for (int height = level.getMaxBuildHeight() - 1; height >= level.getMinBuildHeight(); height--) {
            if (column.getBlock(height).isAir()) {
                open++;
                continue;
            }
            if (open >= 15) return height + 1;
            open = 0;
        }
        return Double.NaN;
    }

    private void remember(Location site) {
        sites.merge(site.key(), site, (first, second) -> BEST.compare(first, second) <= 0 ? first : second);
    }

    private List<Location> ranked() {
        List<Location> ranked = new ArrayList<>();
        sites.values().stream().filter(Location::structure).sorted(BEST).limit(4).forEach(ranked::add);
        sites.values().stream().filter(site -> !site.structure()).sorted(BEST)
                .limit(SurveyPackets.MAX_SITES - ranked.size()).forEach(ranked::add);
        return ranked;
    }
}
