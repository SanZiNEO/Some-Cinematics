package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.api.CaptureMode;

import java.util.ArrayList;
import java.util.List;

final class CameraLanguage {
    private CameraLanguage() {}

    static Shot express(Shot shot, Shot.Decision decision, CaptureMode mode, boolean reduced, double intensity, int phase) {
        Shot neutral = new Shot(shot.id(), shot.duration(), shot.frames(), shot.caption(), shot.family(), shot.rig(), decision);
        if (reduced || intensity > 0.12 || shot.duration() < 3.8 || decision.points() < 4) return neutral;
        if (decision.intent().equals("loss")) {
            if (shot.family().startsWith("portraitDolly")) {
                Shot zoom = zoom(neutral, "dolly_zoom");
                if (zoom != null) return zoom;
            }
            if (shot.family().startsWith("portraitArc")) return tilt(neutral, 5.5);
        }
        boolean landmark = (mode == CaptureMode.AFK || mode == CaptureMode.TOUR || mode == CaptureMode.MANUAL)
                && decision.points() >= 8 && decision.novelty() >= 0.86 && distance(shot.frames().get(0)) > 32;
        if (decision.intent().equals("scale") && decision.points() >= 6 && decision.novelty() > 0.55
                && (landmark || mode == CaptureMode.DIMENSION_INTRO || mode == CaptureMode.TRAVEL || mode == CaptureMode.WORLD_INTRO)
                && shot.family().contains("Wide")) {
            Shot zoom = zoom(neutral, "dolly_zoom");
            if (zoom != null) return zoom;
        }
        if (mode == CaptureMode.TRAVEL && phase > 8 && decision.intent().equals("explore")) return tilt(neutral, 3.5);
        return neutral;
    }

    private static Shot tilt(Shot shot, double degrees) {
        var frames = new ArrayList<CameraFrame>();
        for (CameraFrame frame : shot.frames()) {
            double wave = Math.sin(Math.PI * frame.time() / shot.duration());
            frames.add(lens(frame, frame.fov(), frame.roll() + degrees * wave * wave));
        }
        return stylize(shot, frames, "dutch");
    }

    private static double distance(CameraFrame frame) {
        return Math.hypot(frame.y() - frame.targetY(), Math.hypot(frame.x() - frame.targetX(), frame.z() - frame.targetZ()));
    }

    private static Shot zoom(Shot shot, String technique) {
        CameraFrame first = shot.frames().get(0);
        double start = distance(first);
        double end = distance(shot.frames().get(shot.frames().size() - 1));
        if (start < 3 || end > start * 0.91 || end < 2) return null;
        double scale = start * Math.tan(Math.toRadians(first.fov() / 2));
        var frames = new ArrayList<CameraFrame>();
        double previous = start;
        for (CameraFrame frame : shot.frames()) {
            double distance = distance(frame);
            double fov = Math.toDegrees(2 * Math.atan(scale / distance));
            if (distance > previous + 0.03 || fov < 30 || fov > 78) return null;
            frames.add(lens(frame, fov, frame.roll()));
            previous = distance;
        }
        return stylize(shot, frames, technique);
    }

    static void progression(List<Shot> shots) {
        for (int start = 0; start + 2 < shots.size(); start++) {
            List<Shot> phrase = new ArrayList<>();
            double lastScale = 0;
            for (int index = start; index < start + 3; index++) {
                Shot shot = shots.get(index);
                if (!shot.family().contains("Wide") || shot.decision().points() < 5 || shot.duration() < 4) break;
                double scale = distance(shot.frames().get(0));
                if (scale < lastScale * 1.2) break;
                Shot zoom = zoom(shot, "scale_progression");
                if (zoom == null) break;
                phrase.add(zoom);
                lastScale = scale;
            }
            if (phrase.size() == 3) {
                for (int offset = 0; offset < phrase.size(); offset++) shots.set(start + offset, phrase.get(offset));
                return;
            }
        }
    }

    private static Shot stylize(Shot shot, List<CameraFrame> frames, String technique) {
        var old = shot.decision();
        var decision = new Shot.Decision(old.scene(), old.candidate(), old.points(), old.intent(), technique, old.novelty());
        return new Shot(shot.id(), shot.duration(), frames, shot.caption(), shot.family(), shot.rig(), decision);
    }

    private static CameraFrame lens(CameraFrame frame, double fov, double roll) {
        return new CameraFrame(frame.time(), frame.x(), frame.y(), frame.z(), frame.yaw(), frame.pitch(), roll, fov,
                frame.targetX(), frame.targetY(), frame.targetZ());
    }
}
