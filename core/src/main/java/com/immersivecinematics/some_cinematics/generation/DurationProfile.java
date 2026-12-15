package com.immersivecinematics.some_cinematics.generation;

public record DurationProfile(double introSeconds, double travelSeconds, double tourSeconds,
                              double deathSeconds, double respawnSeconds, double afkSegmentSeconds,
                              double sceneSeconds) {
    public static final DurationProfile DEFAULT = new DurationProfile(90, 18, 45, 3, 2.6, 30, 15);

    public DurationProfile {
        introSeconds = clamp(introSeconds, 60, 120);
        travelSeconds = clamp(travelSeconds, 8, 40);
        tourSeconds = clamp(tourSeconds, 20, 90);
        deathSeconds = clamp(deathSeconds, 1, 15);
        respawnSeconds = clamp(respawnSeconds, 1, 8);
        afkSegmentSeconds = clamp(afkSegmentSeconds, 15, 60);
        sceneSeconds = clamp(sceneSeconds, 8, 30);
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
