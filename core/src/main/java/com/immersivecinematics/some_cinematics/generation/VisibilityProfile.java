package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.Terrain;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.Director.Candidate;
import com.immersivecinematics.some_cinematics.generation.Director.Point;
import com.immersivecinematics.some_cinematics.generation.Director.View;

import java.util.function.DoubleFunction;

record VisibilityProfile(String intent, double score, double change, double water, double blocked) {
    static final VisibilityProfile NEUTRAL = new VisibilityProfile(null, 0, 0, 0, 0);
    private static final int STEPS = 12;
    private record Reading(double clarity, double cover, double water, boolean submerged) {}

    static double foliageScore(Terrain terrain, DoubleFunction<View> path, double seconds, double length) {
        int steps = Math.min(80, Math.max(16, (int) Math.ceil(length * 2)));
        double exposure = 0, longest = 0, run = 0;
        for (int index = 0; index < steps; index++) {
            double progress = (index + 0.5) / steps;
            Point eye = path.apply(progress).eye();
            if (!terrain.foliageAt(eye.x(), eye.y(), eye.z())) {
                run = 0;
                continue;
            }
            run += seconds / steps;
            longest = Math.max(longest, run);
            exposure += (0.35 + Visibility.importance(progress, false)) * seconds / steps;
        }
        return -Math.min(7, 1.1 * Math.max(0, exposure - 0.38) + 1.7 * Math.max(0, longest - 0.5));
    }

    static boolean applicable(Candidate option) {
        return !option.family().startsWith("distant") && (option.box() != null || option.category() == CaptureMode.LIGHT
                || option.category() == CaptureMode.CAVE || option.family().equals("reveal"));
    }

    static VisibilityProfile measure(Terrain terrain, Framing.Box box, DoubleFunction<View> path, int phase) {
        double first = 0, last = 0, peak = 0, movement = 0, wet = 0, cover = 0, middle = 0;
        int crossings = 0;
        Reading prior = null;
        for (int index = 0; index <= STEPS; index++) {
            Reading current = read(terrain, box, path.apply(index / (double) STEPS), phase);
            if (current == null) return NEUTRAL;
            if (prior != null) {
                if (current.submerged != prior.submerged) crossings++;
                movement += Math.abs(current.clarity - prior.clarity);
            }
            if (index <= 2) first += current.clarity / 3;
            if (index >= STEPS - 2) last += current.clarity / 3;
            if (index >= 4 && index <= 8) middle += current.clarity / 5;
            wet = Math.max(wet, current.water);
            cover += current.cover / (STEPS + 1);
            peak = Math.max(peak, current.clarity);
            prior = current;
        }
        double delta = last - first;
        double glimpse = Math.max(0, middle - Math.max(first, last));
        double change = Math.abs(delta) + 2 * glimpse;
        double flicker = Math.max(0, movement - change * 1.35 - 0.12);
        double score = Math.min(0.65, change * 1.45) - Math.min(1.4, flicker * 0.85)
                - 3.5 * Math.max(0, cover - 0.45) - 0.6 * Math.max(0, crossings - 1);
        String intent = null;
        if (cover < 0.75 && crossings <= 1) {
            if (crossings == 1) intent = prior.submerged ? "descend_into_water" : "surface";
            else if (glimpse > 0.16) intent = "glimpse";
            else if (delta > 0.11) intent = wet > 2 ? "emerge_from_depth" : "reveal";
            else if (delta < -0.11) intent = wet > 2 ? "recede_into_depth" : "conceal";
            else if (wet > 5 && peak < 0.48 && cover < 0.25) intent = "silhouette";
        }
        return new VisibilityProfile(intent, score, change, wet, cover);
    }

    private static Reading read(Terrain terrain, Framing.Box box, View view, int phase) {
        Point eye = view.eye(), focus = view.focus();
        var target = terrain.at((int) Math.floor(focus.x()), (int) Math.floor(focus.z()));
        var origin = terrain.at((int) Math.floor(eye.x()), (int) Math.floor(eye.z()));
        if (target == null || origin == null) return null;
        double distance = eye.distance(focus);
        double angle = eye.angle(focus);
        double width = 1, thickness = 0.4;
        if (box != null) {
            double across = Math.abs(Math.sin(box.axis() - angle)), along = Math.abs(Math.cos(box.axis() - angle));
            width = across * box.length() + along * box.width();
            thickness = Math.min(distance * 0.75, box.edge(angle));
        }
        if (!Double.isFinite(distance) || distance < 0.5) return null;
        int count = Math.max(1, (int) Math.ceil((distance - thickness) / 0.65));
        int blocked = 0;
        double water = 0;
        for (int side = -1; side <= 1; side++) {
            Point aim = focus.offset(angle + Math.PI / 2, width * 0.23 * side, box == null ? 0 : box.height() * 0.12);
            double step = (1 - thickness / distance) / count;
            double leaves = 0;
            for (int index = 0; index < count; index++) {
                Point sample = eye.mix(aim, (index + 0.5) * step);
                if (terrain.at((int) Math.floor(sample.x()), (int) Math.floor(sample.z())) == null) return null;
                if (terrain.foliageAt(sample.x(), sample.y(), sample.z())) leaves += distance * step;
                if (leaves > 1.6 || terrain.occupied(sample.x(), sample.y(), sample.z())) {
                    blocked++;
                    break;
                }
                if (terrain.waterAt(sample.x(), sample.y(), sample.z())) water += distance * step / 3;
            }
        }
        boolean submerged = terrain.waterAt(eye.x(), eye.y(), eye.z());
        double depth = (submerged ? Math.max(0, origin.water() - eye.y()) : 0) + Math.max(0, target.water() - focus.y());
        double light = Math.min(1, target.glow() / 15.0);
        double dim = phase % 4 == 0 ? 1 : phase != 2 ? 0.5 : 0;
        double transmission = Math.exp(-water / 17 - Math.min(48, depth) / 70 * (1 - light));
        double size = Math.min(1, Math.sqrt(width / Math.max(0.1, distance * Math.tan(Math.toRadians(view.fov() / 2)))));
        double clarity = (1 - blocked / 3.0) * size * transmission * (1 - dim * 0.23 * (1 - light));
        return new Reading(clarity, blocked / 3.0, water, submerged);
    }
}
