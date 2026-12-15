package com.immersivecinematics.some_cinematics.generation;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Objects;

public record Shot(String id, double duration, List<CameraFrame> frames, String caption, String family, Rig rig, Decision decision) {
    public record Decision(String scene, String candidate, int points, String intent, String technique, double novelty) {}

    public Shot(String id, double duration, List<CameraFrame> frames, String caption, String family, Rig rig) {
        this(id, duration, frames, caption, family, rig, null);
    }

    public enum Source { WORLD, ACTIVATION, PLAYER, ENTITY, TANGENT, REVERSE, MANUAL }

    Director.View view(double fraction) {
        var frame = frames.get((int) Math.round(fraction * (frames.size() - 1)));
        return new Director.View(new Director.Point(frame.x(), frame.y(), frame.z()),
                new Director.Point(frame.targetX(), frame.targetY(), frame.targetZ()), frame.fov(), frame.roll());
    }

    public record Rig(Source origin, Source focus, JsonObject geometry, JsonObject timing) {
        public Rig {
            Objects.requireNonNull(origin);
            Objects.requireNonNull(focus);
        }
    }

    public Shot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(family);
        Objects.requireNonNull(rig);
        frames = List.copyOf(frames);
    }
}
