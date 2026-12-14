package com.immersivecinematics.some_cinematics.generation;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Objects;

public record Shot(String id, double duration, List<CameraFrame> frames, String caption, String family, Rig rig) {
    public enum Source { WORLD, PLAYER, ENTITY, TANGENT, REVERSE, MANUAL }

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
