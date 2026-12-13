package com.immersivecinematics.some_cinematics.generation;

import java.util.List;
import java.util.Objects;

public record Shot(String id, double duration, List<CameraFrame> frames, String caption, String family) {

    public Shot(String id, double duration, List<CameraFrame> frames) {
        this(id, duration, frames, null, id);
    }

    public Shot(String id, double duration, List<CameraFrame> frames, String caption) {
        this(id, duration, frames, caption, id);
    }

    public Shot {
        Objects.requireNonNull(id, "id");
        if (family == null || family.isBlank()) family = id;
        frames = List.copyOf(frames);
    }
}
