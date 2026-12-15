package com.immersivecinematics.some_cinematics.generation;

public record DurationProfile(double introSeconds, double travelSeconds, double tourSeconds,
                              double deathSeconds, double respawnSeconds, double afkSegmentSeconds,
                              double sceneSeconds, double takeSeconds) {
    public static final int MIN_TAKE = 5, MAX_TAKE = 120;
    public static final DurationProfile DEFAULT = new DurationProfile(90, 18, 45, 3, 2.6, 30, 15);

    public DurationProfile(double introSeconds, double travelSeconds, double tourSeconds, double deathSeconds,
                           double respawnSeconds, double afkSegmentSeconds, double sceneSeconds) {
        this(introSeconds, travelSeconds, tourSeconds, deathSeconds, respawnSeconds, afkSegmentSeconds, sceneSeconds, 0);
    }

    public DurationProfile forTake(double seconds) {
        return new DurationProfile(introSeconds, travelSeconds, tourSeconds, deathSeconds, respawnSeconds,
                afkSegmentSeconds, sceneSeconds, seconds);
    }

    public DurationProfile {
        introSeconds = clamp(introSeconds, 60, 120);
        travelSeconds = clamp(travelSeconds, 8, 40);
        tourSeconds = clamp(tourSeconds, 20, 90);
        deathSeconds = clamp(deathSeconds, 1, 15);
        respawnSeconds = clamp(respawnSeconds, 1, 8);
        afkSegmentSeconds = clamp(afkSegmentSeconds, 15, 60);
        sceneSeconds = clamp(sceneSeconds, 8, 30);
        takeSeconds = Double.isFinite(takeSeconds) && takeSeconds > 0 ? clamp(takeSeconds, MIN_TAKE, MAX_TAKE) : 0;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
