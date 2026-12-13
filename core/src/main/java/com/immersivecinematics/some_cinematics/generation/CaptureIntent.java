package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.api.CaptureMode;

import java.util.Objects;

public record CaptureIntent(CaptureMode mode, long seed) {
    public CaptureIntent {
        Objects.requireNonNull(mode, "mode");
    }
}
