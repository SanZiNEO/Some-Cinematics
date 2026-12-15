package com.immersivecinematics.some_cinematics.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.Director.Point;
import com.immersivecinematics.some_cinematics.generation.Director.View;
import com.immersivecinematics.some_cinematics.generation.Shot.Source;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;

public final class CameraRails {
    @FunctionalInterface
    public interface CurveFactory {
        DoubleFunction<Point> bind(JsonObject geometry, JsonObject timing, Point start, Point end);
    }

    private final Terrain terrain;
    private final CaptureRequest request;
    private final CurveFactory curves;

    CameraRails(Terrain terrain, CaptureRequest request, CurveFactory curves) {
        this.terrain = terrain;
        this.request = request;
        this.curves = java.util.Objects.requireNonNull(curves);
    }

    private record Fit(JsonObject shape, JsonObject timing, DoubleFunction<Point> sample) {}

    Shot plan(String id, String name, double duration, String caption, DoubleFunction<View> guide) {
        View first = guide.apply(0), last = guide.apply(1);
        boolean moving = first.eye().distance(last.eye()) > 0.01 || first.eye().distance(guide.apply(0.5).eye()) > 0.02;
        boolean passage = name.startsWith("cave_") || name.startsWith("distantCave");
        boolean water = name.startsWith("river") || name.startsWith("shore") || name.startsWith("lake");
        boolean landscape = water || name.startsWith("edge_") || name.startsWith("biome_");
        boolean remote = name.startsWith("distant");
        boolean home = name.equals("return_home");
        boolean descent = name.startsWith("descend_");
        boolean entity = request.subject() != null && request.subject().identity() != null;
        Source origin = Source.WORLD, focus = Source.WORLD;
        if (descent) {
            origin = Source.PLAYER;
            focus = name.equals("descend_return") ? Source.MANUAL : Source.PLAYER;
        } else if (name.startsWith("portrait") || name.startsWith("tableau_")) {
            origin = name.startsWith("portrait") ? Source.PLAYER : Source.WORLD;
            focus = Source.PLAYER;
        } else if (entity && (name.startsWith("subject_") || name.startsWith("life_"))) {
            origin = name.endsWith("_still") ? Source.WORLD : Source.ENTITY;
            focus = Source.ENTITY;
        } else if (entity && name.startsWith("shoulder_")) {
            origin = Source.PLAYER;
            focus = Source.ENTITY;
        } else if (entity && name.startsWith("reverse_")) {
            origin = Source.ENTITY;
            focus = Source.PLAYER;
        } else if (name.startsWith("pan_") || name.startsWith("interior_") || home) {
            focus = Source.MANUAL;
        }

        double length = 0;
        Point previous = first.eye();
        for (int index = 1; moving && index <= 12; index++) {
            Point point = guide.apply(index / 12.0).eye();
            length += previous.distance(point);
            previous = point;
        }
        int spans = !moving ? 0 : Math.max(1, Math.min(14, (int) Math.ceil(length / (passage ? 1.8 : landscape ? 4.0 : 8.0))));
        int count = moving ? spans + 3 : 1;
        Point[] controls = new Point[count];
        for (int index = 0; index < count; index++) {
            double fraction = !moving ? 0 : index == 0 ? 0 : index == count - 1 ? 1
                    : index == 1 ? 1.0 / (3 * spans) : index == count - 2 ? 1 - 1.0 / (3 * spans) : (index - 1.0) / spans;
            controls[index] = guide.apply(fraction).eye();
        }
        boolean orbit = moving && (name.startsWith("portraitArc") || name.matches("subject_(entity|group|ride|duel)"));
        JsonObject timing = moving ? timing(home || name.equals("death_pull"), passage || landscape, descent) : null;
        Fit fit = fit(controls, orbit ? first.focus() : null, timing);
        int samples = moving ? Math.min(192, Math.max(12, (int) Math.ceil(length * 3))) : 1;
        if (!remote) {
            for (int attempt = 0; attempt < 4; attempt++) {
                int blocked = firstBlocked(fit.sample, samples);
                if (blocked < 0) break;
                if (descent || name.equals("death_pull") || attempt == 3 || !bend(controls, fit.sample, blocked / (double) samples, home)) return null;
                fit = fit(controls, null, timing);
            }
            var cast = Visibility.cast(request, focus, name);
            if (!cast.isEmpty() && !descent) {
                boolean close = name.startsWith("subject_detail") || name.startsWith("portraitLock");
                fit = improveView(fit, controls, cast, close, guide, samples);
                if (fit == null) return null;
            }
        }
        if (request.intent().mode() == CaptureMode.AFK && !remote && !name.startsWith("horizon")) {
            for (int index = 0; index <= samples; index++) {
                Point eye = fit.sample.apply(index / (double) samples);
                if (Math.hypot(eye.x() - request.x(), eye.z() - request.z()) > request.radius()) return null;
            }
        }
        if (moving && landscape && !name.contains("Bank") && !name.contains("Descend") && level(controls)) {
            focus = name.contains("Reverse") ? Source.REVERSE : Source.TANGENT;
        }
        var rig = new Shot.Rig(origin, focus, fit.shape, fit.timing);
        int steps = name.endsWith("_still") ? 1 : Math.max(4, Math.min(28, (int) Math.ceil(duration * (passage ? 3 : 1.5))));
        List<CameraFrame> frames = new ArrayList<>(steps + 1);
        double yaw = request.yaw();
        for (int index = 0; index <= steps; index++) {
            double fraction = (double) index / steps;
            View view = guide.apply(fraction);
            Point eye = fit.sample.apply(fraction);
            Point target = view.focus();
            if (passage && !name.contains("Structure") && moving) {
                Point ahead = fit.sample.apply(Math.min(1, fraction + 3.5 / Math.max(4, length)));
                double blend = Math.min(1, eye.distance(ahead) / 2.5);
                target = target.mix(ahead, blend * 0.38);
            }
            yaw += Math.IEEEremainder(Math.toDegrees(eye.angle(target)) - yaw, 360);
            double pitch = Math.toDegrees(Math.atan2(eye.y() - target.y(), Math.hypot(eye.x() - target.x(), eye.z() - target.z())));
            frames.add(new CameraFrame(duration * fraction, eye.x(), eye.y(), eye.z(), yaw, pitch, view.roll(), view.fov(),
                    target.x(), target.y(), target.z()));
        }
        return new Shot(id, duration, frames, caption, name, rig);
    }

    private Fit improveView(Fit initial, Point[] controls, List<CaptureRequest.Member> cast, boolean close,
                            DoubleFunction<View> guide, int samples) {
        double score = obstruction(initial, cast, close);
        if (score < 0.24) return initial;
        Fit best = initial;
        Point target = guide.apply(0.5).focus();
        Point center = initial.sample.apply(0.5);
        double radius = Math.max(0.5, Math.hypot(center.x() - target.x(), center.z() - target.z()));
        for (double side : new double[]{-0.65, 0.65, -1.45, 1.45, -2.4, 2.4}) {
            double angle = Math.max(-0.7, Math.min(0.7, side / radius));
            Point[] trial = new Point[controls.length];
            for (int index = 0; index < trial.length; index++) {
                Point point = controls[index];
                double distance = Math.hypot(point.x() - target.x(), point.z() - target.z());
                trial[index] = target.offset(target.angle(point) + angle, distance, point.y() - target.y());
            }
            Fit candidate = fit(trial, null, initial.timing);
            if (firstBlocked(candidate.sample, samples) >= 0) continue;
            double cost = obstruction(candidate, cast, close) + Math.abs(angle) * 0.2;
            if (cost < score) { score = cost; best = candidate; }
            if (score < 0.12) break;
        }
        return score > 0.79 && cast.size() == 1 ? null : best;
    }

    private double obstruction(Fit fit, List<CaptureRequest.Member> cast, boolean close) {
        double weighted = 0, total = 0, longest = 0, run = 0;
        for (int index = 0; index <= 16; index++) {
            double fraction = index / 16.0;
            Point eye = fit.sample.apply(fraction);
            double sum = 0, worst = 0;
            for (var member : cast) {
                double covered = Visibility.occlusion(eye.x(), eye.z(), member, close,
                        (east, height, south) -> blockedLine(eye, new Point(east, height, south)));
                sum += covered;
                worst = Math.max(worst, covered);
            }
            double weight = Visibility.importance(fraction, close);
            double amount = 0.58 * sum / cast.size() + 0.42 * worst;
            run = amount > 0.57 ? run + weight : 0;
            longest = Math.max(longest, run);
            weighted += amount * weight;
            total += weight;
        }
        return (weighted + longest * 0.42) / total;
    }

    private boolean blockedLine(Point eye, Point target) {
        int steps = Math.min(80, (int) Math.ceil(eye.distance(target) * 2.5));
        double leaves = 0;
        for (int index = 1; index < steps; index++) {
            Point point = eye.mix(target, index / (double) steps);
            if (terrain.foliageAt(point.x(), point.y(), point.z())) leaves += eye.distance(target) / steps;
            if (leaves > 1.6 || terrain.occupied(point.x(), point.y(), point.z())) return true;
        }
        return false;
    }

    private static boolean level(Point[] controls) {
        for (Point control : controls) if (Math.abs(control.y() - controls[0].y()) > 0.02) return false;
        return true;
    }

    private Fit fit(Point[] controls, Point center, JsonObject timing) {
        Point start = controls[0], end = controls[controls.length - 1];
        if (controls.length == 1) return new Fit(null, null, ignored -> start);
        JsonObject geometry = new JsonObject();
        if (center != null) {
            Point pivot = new Point(center.x(), start.y(), center.z());
            double first = Math.atan2(pivot.z() - start.z(), start.x() - pivot.x());
            double last = Math.atan2(pivot.z() - end.z(), end.x() - pivot.x());
            geometry.addProperty("type", "arc");
            geometry.add("center", relative(start, pivot));
            geometry.addProperty("radius", pivot.distance(start));
            geometry.addProperty("start_angle", Math.toDegrees(first));
            geometry.addProperty("end_angle", Math.toDegrees(first + Math.IEEEremainder(last - first, 2 * Math.PI)));
        } else {
            JsonArray points = new JsonArray();
            for (int index = 1; index < controls.length - 1; index++) points.add(relative(start, controls[index]));
            geometry.addProperty("type", points.size() == 2 ? "bezier" : "bspline");
            geometry.add("control_points", points);
        }
        return new Fit(geometry, timing, curves.bind(geometry, timing, start, end));
    }

    private static JsonObject relative(Point base, Point point) {
        JsonObject value = new JsonObject();
        value.addProperty("dx", point.x() - base.x());
        value.addProperty("dy", point.y() - base.y());
        value.addProperty("dz", point.z() - base.z());
        return value;
    }

    private static JsonObject timing(boolean home, boolean cruise, boolean descent) {
        JsonObject result = new JsonObject();
        result.addProperty("type", "keyframes");
        JsonArray points = new JsonArray();
        for (int index = 0; index <= 16; index++) {
            double time = index / 16.0;
            double progress = descent ? time * (0.72 + 0.28 * time)
                    : home ? time * (2 - time) : time + (cruise ? 0.18 : 0.64) * time * (1 - time) * (2 * time - 1);
            JsonObject point = new JsonObject();
            point.addProperty("t", time);
            point.addProperty("s", progress);
            points.add(point);
        }
        result.add("points", points);
        return result;
    }

    private boolean blocked(Point point) {
        for (int corner = 0; corner < 8; corner++) {
            if (terrain.occupied(point.x() + ((corner & 1) == 0 ? -0.24 : 0.24),
                    point.y() + ((corner & 2) == 0 ? -0.24 : 0.24), point.z() + ((corner & 4) == 0 ? -0.24 : 0.24))) return true;
        }
        return false;
    }

    private int firstBlocked(DoubleFunction<Point> path, int samples) {
        for (int index = 0; index <= samples; index++) if (blocked(path.apply((double) index / samples))) return index;
        return -1;
    }

    private boolean bend(Point[] controls, DoubleFunction<Point> path, double time, boolean fixedEnd) {
        Point center = path.apply(time);
        double heading = path.apply(Math.max(0, time - 0.08)).angle(path.apply(Math.min(1, time + 0.08)));
        Point best = null;
        double bestCost = Double.POSITIVE_INFINITY;
        for (double distance = 0.5; distance <= 3; distance += 0.5) {
            for (int side : new int[]{1, -1, 0}) {
                Point test = side == 0 ? center.lift(distance) : center.offset(heading + Math.PI / 2, side * distance, 0);
                if (blocked(test)) continue;
                double cost = distance * distance * (side == 0 ? 1.4 : 1);
                for (double offset : new double[]{-0.12, 0.12, 0.24}) {
                    Point sample = path.apply(Math.max(0, Math.min(1, time + offset)));
                    if (blocked(shift(sample, center, test, 1))) cost += 3;
                }
                if (cost < bestCost) { bestCost = cost; best = test; }
            }
        }
        if (best == null) return false;
        for (int index = 0; index < controls.length - (fixedEnd ? 1 : 0); index++) {
            double distance = controls[index].distance(center);
            controls[index] = shift(controls[index], center, best, 1.12 * Math.exp(-distance * distance / 25));
        }
        return true;
    }

    private static Point shift(Point point, Point from, Point to, double weight) {
        return new Point(point.x() + (to.x() - from.x()) * weight, point.y() + (to.y() - from.y()) * weight,
                point.z() + (to.z() - from.z()) * weight);
    }
}
