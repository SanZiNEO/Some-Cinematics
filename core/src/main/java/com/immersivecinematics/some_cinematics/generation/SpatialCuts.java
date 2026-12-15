package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.Director.Point;
import com.immersivecinematics.some_cinematics.generation.Director.View;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;

final class SpatialCuts {
    private final CaptureRequest request;
    private final Terrain terrain;
    private final CameraRails rails;
    private final Point feet, eye;
    private final double bearing;

    SpatialCuts(CaptureRequest request, Terrain terrain, CameraRails rails) {
        this.request = request;
        this.terrain = terrain;
        this.rails = rails;
        feet = new Point(request.x(), request.y(), request.z());
        eye = feet.lift(Math.max(0.32, request.eyeHeight()));
        bearing = Math.toRadians(request.yaw());
    }

    private Point look() {
        double pitch = Math.toRadians(request.pitch());
        return eye.offset(bearing, 5 * Math.cos(pitch), -5 * Math.sin(pitch));
    }

    private boolean open(Point spot) {
        return terrain.at((int) Math.floor(spot.x()), (int) Math.floor(spot.z())) != null
                && !terrain.occupied(spot.x(), spot.y(), spot.z());
    }

    Shot depart(double duration) {
        Point target = feet.lift(0.45);
        double range = request.reducedMotion() ? 1.6 : Math.min(8, 3.4 + 1.4 * duration);
        double best = -1;
        Point end = eye;
        for (int sector = 0; sector < 12; sector++) {
            double turn = sector * Math.PI / 6;
            for (double rise : new double[]{0.8, 0.25, 0.04, 1.45}) {
                for (double distance = 0.4; distance <= range; distance += 0.4) {
                    Point test = eye.offset(bearing + turn, -distance, distance * rise);
                    if (!open(test) || !open(test.lift(0.26)) || !open(test.lift(-0.26))) break;
                    double score = distance * (0.65 + 0.35 * Math.cos(turn) - 0.21 * Math.abs(rise - 0.8));
                    if (terrain.foliageAt(test.x(), test.y(), test.z())) score *= 0.35;
                    if (score > best) { best = score; end = test; }
                }
            }
        }
        Point forward = look();
        for (double scale : new double[]{1, 0.7, 0.35, 0}) {
            Point stop = eye.mix(end, scale);
            Shot shot = rails.plan("departure", "death_pull", duration, null, progress -> {
                double turn = Math.min(1, progress * 2.4);
                Point aim = forward.mix(target, turn * turn * (3 - 2 * turn));
                return new View(eye.mix(stop, progress), aim, request.normalFov(), 0);
            });
            if (shot != null) return shot;
        }
        throw new Director.NoSubject(request.intent().mode());
    }

    List<Shot> descend(double seconds) {
        var shots = new ArrayList<Shot>(3);
        double high = 0, middle = 0;
        if (!request.reducedMotion()) {
            for (int height = 75; height >= 28; height--) {
                if (dive(shots, "region", height, height - Math.min(20, height * 0.3), 100, seconds * 7 / 26)) {
                    high = shots.get(0).duration();
                    break;
                }
            }
            for (int height = 20; height >= 8; height--) {
                if (dive(shots, "place", height, Math.max(6.5, height * 0.6), 80, (seconds - high) / 2)) {
                    middle = shots.get(shots.size() - 1).duration();
                    break;
                }
            }
        }
        var bed = request.intent().mode() == CaptureMode.DREAM ? request.subject() : null;
        Point forward = look();
        for (double height : new double[]{6, 4, 3, 2.4, 1.9, request.eyeHeight()}) {
            if (request.reducedMotion() && height > 2.4) continue;
            double distance = Math.min(1.6, Math.max(0, height - request.eyeHeight()));
            Point start = feet.offset(bearing, -distance, height);
            if (bed != null && distance > 0.5) start = start.mix(new Point(bed.centerX(), start.y(), bed.centerZ()), 0.6);
            if (!open(start)) continue;
            Point finish = eye.offset(bearing, -0.24, Math.min(0.75, distance * 0.45));
            if (!open(finish) || height < finish.y() - feet.y()) finish = eye;
            Point from = start, to = finish;
            DoubleFunction<View> guide = progress -> {
                double turn = progress * progress * (3 - 2 * progress);
                return new View(from.mix(to, progress), eye.mix(forward, turn), request.normalFov(), 0);
            };
            Shot shot = rails.plan("arrival", "descend_return", seconds - high - middle, null, guide);
            if (shot != null) { shots.add(shot); return shots; }
        }
        throw new Director.NoSubject(request.intent().mode());
    }

    private boolean dive(List<Shot> shots, String scale, double top, double bottom, double fov, double seconds) {
        Point start = feet.offset(bearing, -top * 0.055, top);
        Point end = feet.offset(bearing, -bottom * 0.055, bottom);
        int steps = (int) Math.ceil(top - bottom);
        for (int step = 0; step <= steps; step++) {
            Point point = start.mix(end, (double) step / steps);
            if (!open(point) || terrain.foliageAt(point.x(), point.y(), point.z())) return false;
        }
        Shot shot = rails.plan(scale, "descend_" + scale, seconds, null,
                progress -> new View(start.mix(end, progress), eye, fov, 0));
        if (shot == null) return false;
        shots.add(shot);
        return true;
    }
}
