package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.BiomeEdges;
import com.immersivecinematics.some_cinematics.analysis.Buildings;
import com.immersivecinematics.some_cinematics.analysis.Location;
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
    private final boolean letterbox;
    private final boolean still;
    private final boolean local;
    private final int direction;
    private final long seed;

    LandmarkCameras(Terrain terrain, Point player, Map<String, String> labels, CaptureRequest request, int direction, long seed) {
        this.terrain = terrain;
        this.player = player;
        this.labels = labels;
        aspect = Math.max(0.5, request.aspect());
        letterbox = request.letterbox();
        still = request.reducedMotion();
        local = request.intent().mode() == CaptureMode.AFK || request.intent().mode() == CaptureMode.MANUAL;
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
        if (!enclosed) for (var route : BiomeEdges.find(terrain)) glide(results, route);
        if (!enclosed) for (var vista : terrain.vistas()) {
            var center = new Point(vista.x(), vista.y(), vista.z());
            String family = vista.ring() == 0 ? "horizonSlide" : "horizonRise";
            results.add(new Candidate(family, "h" + CameraMemory.address(center, 16), CaptureMode.BIOME,
                    text("biome:" + vista.biome()), vista.score(), progress -> {
                double phase = (progress - 0.5) * (still ? 0.12 : 1);
                double side = phase * direction * (vista.ring() == 0 ? 11 : 6);
                Point eye = center.offset(vista.yaw() + Math.PI / 2, side, vista.ring() * phase * 6);
                Point focus = center.offset(vista.yaw(), 26, -vista.drop()).offset(vista.yaw() + Math.PI / 2, side * 0.34, 0);
                return new View(eye, focus, vista.ring() == 0 ? 54 : 62, 0);
            }));
        }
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
                if (local && Math.max(width, depth) > terrain.radius() * 0.65 && column.built() < 1) continue;
                double cost = Math.hypot(worldX - centerX, worldZ - centerZ) + 0.8 * Math.hypot(worldX - player.x(), worldZ - player.z())
                        - 3 * column.built();
                if (cost < nearest) {
                    nearest = cost;
                    focus = new Point(worldX + 0.5, column.surface(), worldZ + 0.5);
                }
            }
        }
        if (focus == null) return;
        if (local && Math.max(width, depth) > terrain.radius() * 0.65) {
            double span = terrain.radius() * 0.5;
            frame(results, "structure", CaptureMode.STRUCTURE, "structure:" + structure.id(), focus.x(), focus.z(),
                    focus.y() - 3, focus.y() + 3, span, span, 0, 0.8);
            return;
        }
        frame(results, "structure", CaptureMode.STRUCTURE, "structure:" + structure.id(), centerX, centerZ,
                structure.minY(), structure.maxY() + 1.0,
                Math.max(width, depth), Math.min(width, depth), width > depth ? Math.PI / 2 : 0, 0.95);
    }

    void distant(List<Candidate> results, Location site) {
        if (site.structure()) {
            frame(results, "distantStructure", CaptureMode.STRUCTURE, site.key(), site.centerX(), site.centerZ(),
                    site.centerY() - site.height() / 2, site.centerY() + site.height() / 2,
                    site.length(), site.width(), site.angle(), site.score());
        } else {
            Point center = new Point(site.centerX(), site.centerY(), site.centerZ());
            double angle = site.angle();
            double run = still ? 3 : 12;
            results.add(new Candidate("distantBiome", place(center), CaptureMode.BIOME, text(site.key()), 0.6 + site.score(), progress -> {
                Point eye = center.offset(angle, (progress - 0.5) * run, 10.5 - progress * (still ? 0.25 : 2.5));
                return new View(eye, eye.offset(angle, 24, -5 + progress), 63, 0);
            }));
        }
    }

    private void frame(List<Candidate> results, String family, CaptureMode category, String label, double centerX,
                       double centerZ, double base, double top, double length, double width, double axis, double score) {
        double height = Math.max(2, top - base);
        Point center = new Point(centerX, base + height * 0.5, centerZ);
        String place = place(center);
        var random = new SplittableRandom(seed ^ place.hashCode());
        double lens = still ? 51 : random.nextDouble(43, 56);
        var box = new Framing.Box(length, width, height, axis);
        for (double fill : new double[]{0.94, 0.75, 0.5}) {
            String scale = fill > 0.9 ? "Near" : fill > 0.6 ? "Medium" : "Wide";
            composeExterior(results, family + scale, category, label, center, place, box, score, lens, fill, random);
        }
        if (!family.startsWith("distant") && !terrain.enclosed()
                && (category == CaptureMode.STRUCTURE || category == CaptureMode.BUILDING)) {
            depthViews(results, category, text(label), center, place, box, score);
        }
    }

    private void depthViews(List<Candidate> results, CaptureMode category, String label, Point center, String place,
                            Framing.Box box, double score) {
        var column = at(center);
        if (column == null || column.water() < center.y() + 2 || column.water() <= column.surface()) return;
        double surface = column.water();
        Point focus = center.lift(Math.min(box.height() * 0.15, (surface - center.y()) * 0.3));
        double depth = surface - focus.y();
        double height = Math.min(surface - 1.2, focus.y() + Math.min(depth * 0.6, 2 + box.height() * 0.24));
        double lens = Math.max(52, Math.min(69, 50 + box.length() * 0.65));
        int start = new SplittableRandom(seed ^ place.hashCode()).split().nextInt(12);
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = box.axis() + (start + attempt * 5) * Math.PI / 6;
            double edge = box.edge(angle);
            double margin = Math.max(3, Math.min(6, box.height() * 0.55));
            double near = edge + margin;
            double travel = Math.min(16, 8 + box.length() * 0.24);
            Point end = focus.offset(angle, near, height - focus.y());
            Point far = end.offset(angle, travel, Math.min(0.6, (surface - height) * 0.3));
            Point side = far.offset(angle + Math.PI / 2, direction * 3.5, 0);
            DoubleFunction<View> push = progress -> new View(side.mix(end, progress), focus, lens, 0);
            if (!still && !openWater(push, false)) continue;
            if (!still) {
                results.add(new Candidate("depthApproach", place, category, label, score, push, box));
                results.add(new Candidate("depthRetreat", place, category, label, score, progress -> push.apply(1 - progress), box));
                Point above = new Point(side.x(), surface + 3.5, side.z());
                DoubleFunction<View> dive = progress -> new View(above.mix(end, progress), focus, lens, 0);
                if (openWater(dive, true)) results.add(new Candidate("depthDive", place, category, label, score, dive, box));
            }
            Point veil = end.mix(far, 0.75);
            DoubleFunction<View> drift = progress -> new View(veil.offset(angle + Math.PI / 2,
                    (progress - 0.5) * direction * (still ? 0.6 : 7), 0), focus, lens, 0);
            if (openWater(drift, false)) results.add(new Candidate("depthDrift", place, category, label, score, drift, box));
            else if (still) continue;
            return;
        }
    }

    private boolean openWater(DoubleFunction<View> path, boolean crossesSurface) {
        boolean entered = false;
        for (int step = 0; step <= 32; step++) {
            Point eye = path.apply(step / 32.0).eye();
            var column = at(eye);
            if (column == null || eye.y() <= column.canopy() + 0.7 || column.water() <= column.surface()
                    || terrain.occupied(eye.x(), eye.y(), eye.z())) return false;
            boolean wet = terrain.waterAt(eye.x(), eye.y(), eye.z());
            if ((crossesSurface && step == 0 && wet) || (!wet && (!crossesSurface || entered))) return false;
            entered |= wet;
        }
        return entered;
    }

    private void composeExterior(List<Candidate> results, String family, CaptureMode category, String label, Point center,
                                 String place, Framing.Box box, double score, double lens, double fill, SplittableRandom random) {
        double best = Double.NEGATIVE_INFINITY;
        DoubleFunction<View> chosen = null;
        boolean lateral = box.length() > box.width() * 2.1 || family.startsWith("bridge");
        boolean vertical = family.startsWith("tower") || box.height() > 1.6 * Math.max(box.length(), box.width());
        boolean mountain = category == CaptureMode.MOUNTAIN;
        boolean establishing = family.endsWith("Wide");
        boolean distant = family.startsWith("distant");
        for (int index = 0; index < 16; index++) {
            double angle = box.axis() + index * Math.PI / 8;
            double elevation = vertical ? random.nextDouble(0.02, 0.13) : random.nextDouble(0.14, 0.33);
            double distance = Framing.distance(box, angle, elevation, lens, aspect, letterbox, fill);
            if (!Double.isFinite(distance) || distance > 384) continue;
            double arc = (still ? 0.04 : Math.min(mountain ? 0.32 : 0.48, 14 / distance)) * direction;
            double slide = Math.min(14, Math.min(box.length() * 0.42, distance * 0.42)) * (still ? 0.12 : 1);
            double lift = Math.min(box.height() * 0.42, 12) * (still ? 0.1 : 1);
            DoubleFunction<View> path = progress -> {
                double phase = progress - 0.5;
                double yaw = angle + (lateral ? 0 : arc * phase * (vertical ? 0.32 : 1));
                double push = establishing && !still ? 0.14 * (1 - progress) : 0;
                double radius = distance * (1 + push);
                double rise = vertical ? lift * phase : mountain ? lift * phase * 0.52 : 0;
                Point eye = center.offset(yaw, radius * Math.cos(elevation), radius * Math.sin(elevation) + rise);
                if (lateral) eye = eye.offset(box.axis(), slide * phase * direction, 0);
                Point focus = vertical ? center.lift(rise * 0.64) : mountain ? center.lift(0.06 * box.height()) : center;
                if (lateral) focus = focus.offset(box.axis(), slide * phase * 0.32 * direction, 0);
                return new View(eye, focus, lens, 0);
            };
            if (!distant && !usable(path, true)) continue;
            Point origin = path.apply(0.5).eye();
            double incidence = angle - box.axis();
            double viewScore = (lateral ? Math.abs(Math.sin(incidence)) * 0.8 : Math.abs(Math.sin(2 * incidence)) * 0.35)
                    + random.nextDouble(0.24);
            Point summit = center.lift(0.5 * box.height());
            for (int sample = 1; sample < 8; sample++) {
                Point probe = origin.mix(summit, sample / 10.0);
                var column = at(probe);
                if (column != null && column.canopy() > probe.y()) viewScore -= 0.42;
            }
            if (viewScore > best) {
                best = viewScore;
                chosen = path;
            }
        }
        if (chosen != null) results.add(new Candidate(family, place, category, text(label),
                0.4 + score * 0.84 + Math.min(0.25, best * 0.35), chosen, box));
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
        String place = "b" + CameraMemory.address(rail.at(start + travel * 0.5), 12);
        results.add(new Candidate(edge ? "edge" : "biome", place, edge ? CaptureMode.EDGE : CaptureMode.BIOME,
                label, (edge ? 0.45 : 0.08) + 0.8 * route.score(), path));
    }

    private String text(String key) {
        return labels.getOrDefault(key, key.substring(key.lastIndexOf(':') + 1).replace('_', ' '));
    }

    private String place(Point point) {
        return "p" + CameraMemory.address(point, 4);
    }

    private Terrain.Column at(Point point) {
        return terrain.at((int) Math.floor(point.x()), (int) Math.floor(point.z()));
    }

    private boolean usable(DoubleFunction<View> path) {
        return usable(path, false);
    }

    private boolean usable(DoubleFunction<View> path, boolean exterior) {
        for (int step = 0; step <= 10; step++) {
            Point eye = path.apply(step / 10.0).eye();
            if (local && Math.hypot(eye.x() - player.x(), eye.z() - player.z()) > terrain.radius() - 1) return false;
            if (terrain.enclosed() && !terrain.clear(eye.x(), eye.y(), eye.z())) return false;
            var column = at(eye);
            if (exterior && column == null && Math.hypot(eye.x() - player.x(), eye.z() - player.z()) > terrain.radius()) continue;
            if (column == null || eye.y() < Math.max(column.surface(), column.water()) + (exterior ? 2.15 : 0.6)
                    || !column.sky() && column.ceiling() > column.surface() && eye.y() > column.ceiling() - 0.4) return false;
        }
        return true;
    }
}
