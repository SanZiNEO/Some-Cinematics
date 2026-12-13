package com.immersivecinematics.some_cinematics.generation;

import java.util.List;
import java.util.Objects;

public record Shot(String id, double duration, List<CameraFrame> frames, String caption) {

    public Shot(String id, double duration, List<CameraFrame> frames) {
        this(id, duration, frames, null);
    }

    public Shot {
        Objects.requireNonNull(id, "id");
        frames = List.copyOf(frames);
    }
}
