package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.generation.Director.Candidate;
import com.immersivecinematics.some_cinematics.generation.Director.Point;
import com.immersivecinematics.some_cinematics.generation.Director.View;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleFunction;

public final class CameraMemory {
    public record Atmosphere(long dayTime, boolean rain, boolean thunder, boolean sky) {
        int phase() {
            if (!sky) return 0;
            long ticks = Math.floorMod(dayTime, 24000);
            int light = ticks < 1000 || ticks >= 22500 ? 1 : ticks < 11000 ? 2 : ticks < 13500 ? 3 : 4;
            return light + (thunder ? 8 : rain ? 4 : 0);
        }
    }

    record Image(String scene, String candidate, String region, String family, Point anchor,
                 Set<Long> trail, Set<Long> field, double distance) {
        double overlap(Image other) {
            return Math.max(shared(field, other.field), shared(other.field, field));
        }

        double repetition(Image other) {
            double view = overlap(other);
            double path = Math.max(shared(trail, other.trail), shared(other.trail, trail));
            double penalty = 6 * view * view + 4 * path * path;
            if (candidate.equals(other.candidate)) penalty += 7;
            if (scene.equals(other.scene)) penalty += 5;
            else if (anchor.distance(other.anchor) < 9) penalty += 2.4;
            else if (region.equals(other.region)) penalty += 0.85;
            if (family.equals(other.family)) penalty += 1.5;
            return penalty;
        }

        private static double shared(Set<Long> first, Set<Long> second) {
            int common = 0;
            for (long cell : first) if (second.contains(cell)) common++;
            return common / (double) Math.max(1, first.size());
        }
    }

    private record Exposure(Image image, int phase, double end, double duration, int points) {}
    record Recall(double novelty, double penalty, boolean cooling) {}
    private final ArrayDeque<Exposure> history = new ArrayDeque<>();
    private final Map<String, Integer> blockedUntil = new HashMap<>();

    public synchronized void blocked(Shot shot, int segment) {
        var decision = shot.decision();
        if (decision == null) return;
        blockedUntil.entrySet().removeIf(entry -> entry.getValue() < segment);
        blockedUntil.put(decision.scene(), segment + 6);
        blockedUntil.put(decision.candidate(), segment + 15);
    }

    synchronized boolean blocked(Image image, int segment) {
        return blockedUntil.getOrDefault(image.scene(), -1) >= segment
                || blockedUntil.getOrDefault(image.candidate(), -1) >= segment;
    }
    private double clock;
    private double intensity;
    private int credit;

    int credit() { return credit; }
    double intensity() { return intensity; }
    int lastPoints() { return history.isEmpty() ? 0 : history.getLast().points; }
    Image last() { return history.isEmpty() ? null : history.getLast().image; }

    double sinceDistant() {
        var iterator = history.descendingIterator();
        while (iterator.hasNext()) {
            Exposure past = iterator.next();
            if (past.image.family.startsWith("distant")) return clock - past.end;
        }
        return clock + 35;
    }

    Recall recall(Image image, int phase) {
        double peak = 0, exposure = 0;
        boolean cooling = false;
        Set<Long> familiar = new HashSet<>();
        var iterator = history.descendingIterator();
        while (iterator.hasNext()) {
            Exposure past = iterator.next();
            double age = clock - past.end;
            boolean changed = phase != past.phase && age > 18;
            double recency = (changed ? 0.42 : 1) / (1 + age / 35);
            Image prior = past.image;
            if (!changed) for (long cell : image.field) if (prior.field.contains(cell)) familiar.add(cell);
            double penalty = image.repetition(prior);
            boolean same = image.scene.equals(prior.scene);
            if (age < 16 && (same || penalty >= 6) || age < 55 && !changed && (same || image.candidate.equals(prior.candidate)
                    || image.overlap(prior) >= 0.7 || sharedRoute(image, prior))) cooling = true;
            peak = Math.max(peak, penalty * recency);
            if (same || penalty >= 3) exposure += recency * Math.min(1.5, past.duration / 6);
        }
        return new Recall(1 - familiar.size() / (double) Math.max(1, image.field.size()), peak + exposure, cooling);
    }

    static boolean sharedRoute(Image first, Image second) {
        return first.trail.size() >= 3 && second.trail.size() >= 3
                && Math.max(Image.shared(first.trail, second.trail), Image.shared(second.trail, first.trail)) >= 0.66;
    }

    double sequencePenalty(String previous, String next) {
        if (previous == null) return 0;
        String before = null;
        double penalty = 0;
        for (Exposure past : history) {
            if (previous.equals(before) && next.equals(past.image.family)) penalty += 1.8 / (1 + (clock - past.end) / 50);
            before = past.image.family;
        }
        return Math.min(4, penalty);
    }

    void finish(List<Shot> shots, Terrain terrain, double aspect, int phase, int remaining) {
        credit = Math.min(3, Math.max(0, remaining));
        for (Shot shot : shots) {
            clock += shot.duration();
            intensity = Math.max(0, intensity - shot.duration() / 55);
            var decision = shot.decision();
            if (decision == null) continue;
            if (!decision.technique().equals("neutral")) intensity = 1;
            Image image = sample(terrain, aspect, decision.scene(), decision.candidate(), shot.family().split("_", 2)[0], shot::view);
            history.addLast(new Exposure(image, phase, clock, shot.duration(), decision.points()));
            while (history.size() > 96) history.removeFirst();
        }
    }

    static String address(Point point, int size) {
        return (long) Math.floor(point.x() / size) + ":" + (long) Math.floor(point.y() / size) + ":" + (long) Math.floor(point.z() / size);
    }

    static Image inspect(Candidate option, Terrain terrain, double aspect) {
        View middle = option.path().apply(0.5);
        String scene = switch (option.category()) {
            case PORTRAIT -> "player";
            case TOUR -> switch (option.family()) {
                case "life" -> option.place();
                case "tableau" -> "player";
                default -> "vista:" + address(middle.focus(), 14);
            };
            default -> option.place();
        };
        String id = scene + "/" + option.family() + "/" + option.place();
        return sample(terrain, aspect, scene, id, option.family(), option.path());
    }

    private static Image sample(Terrain terrain, double aspect, String scene, String id, String family, DoubleFunction<View> path) {
        Set<Long> field = new HashSet<>(), trail = new HashSet<>();
        View middle = path.apply(0.5);
        Point anchor = middle.focus();
        String region = address(anchor, 40);
        for (Terrain.Structure area : terrain.structures()) {
            if (anchor.x() >= area.minX() - 4 && anchor.x() <= area.maxX() + 4 && anchor.z() >= area.minZ() - 4
                    && anchor.z() <= area.maxZ() + 4 && anchor.y() >= area.minY() - 8 && anchor.y() <= area.maxY() + 8) {
                region = area.id() + ":" + area.minX() + ":" + area.minZ();
                break;
            }
        }
        for (int step = 0; step <= 8; step++) {
            View view = path.apply(step / 8.0);
            Point eye = view.eye();
            trail.add(cell(eye, 6));
            if (step % 4 != 0) continue;
            double angle = eye.angle(view.focus());
            double span = Math.tan(Math.toRadians(view.fov() / 2));
            double slope = (view.focus().y() - eye.y()) / Math.max(1, Math.hypot(view.focus().x() - eye.x(), view.focus().z() - eye.z()));
            for (int column = -2; column <= 2; column++) {
                double yaw = angle + Math.atan(column * 0.38 * span * aspect);
                for (double tilt : new double[]{0, -0.46}) {
                    double rise = slope + tilt * span;
                    Point hit = eye;
                    for (double distance = 1; distance <= 45; distance += 1.5) {
                        hit = eye.offset(yaw, distance, distance * rise);
                        if (terrain.occupied(hit.x(), hit.y(), hit.z())) break;
                    }
                    field.add(cell(hit, 10));
                }
            }
        }
        return new Image(scene, id, region, family, anchor, trail, field, middle.eye().distance(anchor));
    }

    private static long cell(Point point, int size) {
        return ((long) Math.floor(point.x() / size) << 40) | (((long) Math.floor(point.z() / size) & 0xffffff) << 16)
                | ((long) Math.floor(point.y() / size) & 0xffff);
    }
}
