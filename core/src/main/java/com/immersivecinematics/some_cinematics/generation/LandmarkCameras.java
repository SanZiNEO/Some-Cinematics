package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.BiomeEdges;
import com.immersivecinematics.some_cinematics.analysis.Buildings;
import com.immersivecinematics.some_cinematics.analysis.Relief;
import com.immersivecinematics.some_cinematics.analysis.RiverAxis;
import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.Director.Candidate;
import com.immersivecinematics.some_cinematics.generation.Director.Point;
import com.immersivecinematics.some_cinematics.generation.Director.View;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.DoubleFunction;

final class LandmarkCameras {
    private final Terrain terrain;
    private final Point player;
    private final Map<String, String> labels;
    private final double aspect;
    private final boolean still;
    private final int direction;
    private final long seed;

    LandmarkCameras(Terrain terrain, Point player, Map<String, String> labels, CaptureRequest request, int direction, long seed) {
        this.terrain = terrain;
        this.player = player;
        this.labels = labels;
        aspect = Math.max(0.5, request.aspect());
        still = request.reducedMotion();
        this.direction = direction;
        this.seed = seed;
    }

    void collect(List<Candidate> results, boolean enclosed) {
        if (!enclosed) {
            for (var feature : Relief.find(terrain)) {
                String name = feature.kind() == Relief.Kind.PEAK ? "mountain" : feature.kind().name().toLowerCase(Locale.ROOT);
                if (feature.kind() == Relief.Kind.VALLEY) valley(results, feature);
                else frame(results, name, CaptureMode.MOUNTAIN, name, feature.centerX(), feature.centerZ(),
                        feature.baseY(), feature.topY(), feature.length(), feature.width(), feature.yaw(), feature.score());
            }
        }
        for (var building : Buildings.find(terrain)) {
            String name = building.kind().name().toLowerCase(Locale.ROOT);
            frame(results, name, CaptureMode.BUILDING, name, building.centerX(), building.centerZ(), building.baseY(),
                    building.topY(), building.length(), building.width(), building.yaw(), building.score());
        }
        for (var structure : terrain.structures()) structure(results, structure);
        for (var route : BiomeEdges.find(terrain)) glide(results, route);
    }

    private void structure(List<Candidate> results, Terrain.Structure structure) {
        double centerX = (structure.minX() + structure.maxX() + 1.0) / 2;
        double centerZ = (structure.minZ() + structure.maxZ() + 1.0) / 2;
        double width = structure.maxX() + 1.0 - structure.minX();
        double depth = structure.maxZ() + 1.0 - structure.minZ();
        double nearest = Double.POSITIVE_INFINITY;
        Point focus = null;
        int step = Math.max(1, (int) (Math.max(width, depth) / 20));
        for (int worldX = structure.minX(); worldX <= structure.maxX(); worldX += step) {
            for (int worldZ = structure.minZ(); worldZ <= structure.maxZ(); worldZ += step) {
                var column = terrain.at(worldX, worldZ);
                if (column == null || column.surface() > structure.maxY() + 3 || column.surface() < structure.minY() - 2) continue;
                double cost = Math.hypot(worldX - centerX, worldZ - centerZ) + 0.8 * Math.hypot(worldX - player.x(), worldZ - player.z())
                        - 3 * column.built();
                if (cost < nearest) {
                    nearest = cost;
                    focus = new Point(worldX + 0.5, column.surface(), worldZ + 0.5);
                }
            }
        }
        if (focus == null) return;
        double low = Math.max(structure.minY(), focus.y() - 8);
        double top = Math.min(structure.maxY() + 1, focus.y() + 12);
        frame(results, "structure", CaptureMode.STRUCTURE, "structure:" + structure.id(), focus.x(), focus.z(), low, top,
                Math.max(width, depth), Math.min(width, depth), width > depth ? Math.PI / 2 : 0, 0.95);
    }

    private void frame(List<Candidate> results, String family, CaptureMode category, String label, double centerX,
                       double centerZ, double base, double top, double length, double width, double axis, double score) {
        double height = Math.max(2, top - base);
        Point center = new Point(centerX, base + height * 0.57, centerZ);
        String place = place(center);
        var random = new SplittableRandom(seed ^ place.hashCode());
        double lens = still ? 51 : random.nextDouble(43, 56);
        double extent = Math.max(height, length / aspect);
        double fullDistance = 0.6 * extent / Math.tan(Math.toRadians(lens * 0.5)) + 0.45 * width;
        double distance = Math.min(terrain.radius() * 0.85, Math.max(5, fullDistance));
        double arc = (still ? 0.08 : Math.min(0.85, 16 / distance)) * direction;
        double best = Double.NEGATIVE_INFINITY;
        DoubleFunction<View> chosen = null;
        boolean tower = family.equals("tower");
        boolean lateral = family.equals("bridge") || family.equals("ridge") || length > width * 2.1;
        for (int index = 0; index < 16; index++) {
            double angle = axis + index * Math.PI / 8;
            double lift = Math.max(0.8, 0.32 * height + 0.13 * distance);
            Point origin = center.offset(angle, distance, lift);
            DoubleFunction<View> path = progress -> {
                double swing = arc * (progress - 0.5);
                double rise = tower && !still ? (progress - 0.5) * 0.55 * height : 0;
                Point eye = lateral ? origin.offset(angle + Math.PI / 2, swing * distance, 0)
                        : center.offset(angle + swing, distance, lift + rise);
                return new View(eye, center.lift(rise * 0.45), lens, 0);
            };
            if (!usable(path)) continue;
            double viewScore = Math.abs(Math.sin(angle - axis)) * (lateral ? 0.7 : 0.15) + random.nextDouble(0.32);
            Point summit = center.lift(0.43 * height);
            for (int sample = 1; sample < 8; sample++) {
                Point probe = origin.mix(summit, sample / 10.0);
                var column = at(probe);
                if (column == null || column.canopy() > probe.y()) viewScore -= 0.42;
            }
            if (viewScore > best) {
                best = viewScore;
                chosen = path;
            }
        }
        if (chosen != null) results.add(new Candidate(family, place, category, text(label),
                0.4 + score * 0.84 + Math.min(0.25, best * 0.35), chosen));
    }

    private void valley(List<Candidate> results, Relief.Feature feature) {
        Point center = new Point(feature.centerX(), feature.baseY(), feature.centerZ());
        double travel = Math.min(still ? 5 : 24, feature.length() * 0.65);
        double angle = feature.yaw() + (direction < 0 ? Math.PI : 0);
        double lift = Math.min(11, (feature.topY() - feature.baseY()) * 0.7);
        DoubleFunction<View> path = progress -> {
            double dive = still ? 0 : lift * Math.pow(1 - progress, 2);
            Point eye = center.offset(angle, (progress - 0.5) * travel, 4.5 + dive);
            return new View(eye, eye.offset(angle, 14, -1 - dive * 0.6), still ? 56 : 61 + progress * 5,
                    still ? 0 : direction * 2.8 * Math.sin(Math.PI * progress));
        };
        if (usable(path)) results.add(new Candidate("valley", place(center), CaptureMode.VALLEY, text("valley"), 0.45 + feature.score(), path));
    }

    private void glide(List<Candidate> results, BiomeEdges.Route route) {
        boolean edge = route.neighbor() != null;
        var random = new SplittableRandom(seed ^ route.biome().hashCode() ^ route.points().size());
        var points = route.points().stream().map(point -> new RiverAxis.Point(point.x(), point.y(), point.z(), 8)).toList();
        GlideRail rail = new GlideRail(points, random.nextBoolean());
        if (rail.length() < 5) return;
        double travel = Math.min(still ? 6 : 22, rail.length() * 0.77);
        double start = (rail.length() - travel) * random.nextDouble(0.05, 0.82);
        double highest = Double.NEGATIVE_INFINITY;
        for (int step = 0; step <= 20; step++) {
            Point sample = rail.at(start + travel * step / 20);
            var column = at(sample);
            if (column == null) return;
            highest = Math.max(highest, Math.max(sample.y(), Math.max(column.canopy(), column.water()) + 1.8));
        }
        double height = highest;
        double pitch = random.nextDouble(0.025, 0.15);
        DoubleFunction<View> path = progress -> {
            double position = start + travel * progress;
            Point base = rail.at(position);
            Point eye = new Point(base.x(), height, base.z());
            double heading = rail.at(position - 3).angle(rail.at(position + 8));
            return new View(eye, eye.offset(heading, 16, -pitch * 16), 61, 0);
        };
        if (!usable(path)) return;
        String label = text("biome:" + route.biome()) + (edge ? " / " + text("biome:" + route.neighbor()) : "");
        String place = "b" + Integer.toUnsignedString((route.biome() + "|" + route.neighbor()).hashCode(), 36);
        results.add(new Candidate(edge ? "edge" : "biome", place, edge ? CaptureMode.EDGE : CaptureMode.BIOME,
                label, (edge ? 0.45 : 0.08) + 0.8 * route.score(), path));
    }

    private String text(String key) {
        return labels.getOrDefault(key, key.substring(key.lastIndexOf(':') + 1).replace('_', ' '));
    }

    private String place(Point point) {
        return "p" + Math.round((point.x() - player.x() + 128) / 6) + "z" + Math.round((point.z() - player.z() + 128) / 6);
    }

    private Terrain.Column at(Point point) {
        return terrain.at((int) Math.floor(point.x()), (int) Math.floor(point.z()));
    }

    private boolean usable(DoubleFunction<View> path) {
        for (int step = 0; step <= 10; step++) {
            Point eye = path.apply(step / 10.0).eye();
            var column = at(eye);
            if (column == null || eye.y() < Math.max(column.canopy(), column.water()) + 0.6
                    || !column.sky() && column.ceiling() > column.surface() && eye.y() > column.ceiling() - 0.4) return false;
        }
        return true;
    }
}
