package com.immersivecinematics.some_cinematics.analysis;

import java.util.List;

public record Location(String id, boolean structure, double centerX, double centerY, double centerZ,
                       double length, double width, double height, double angle, double score, List<Tunnels.Point> route) {
    public static final int MAX_POINTS = 32;

    public Location(String id, boolean structure, double centerX, double centerY, double centerZ,
                    double length, double width, double height, double angle, double score) {
        this(id, structure, centerX, centerY, centerZ, length, width, height, angle, score, List.of());
    }

    public Location {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.length() > 256
                || !(Math.abs(centerX) <= 30_000_000 && Math.abs(centerZ) <= 30_000_000 && Math.abs(centerY) <= 4096)
                || !(length > 0 && length <= 512 && width > 0 && width <= 512 && height > 0 && height <= 512)
                || !Double.isFinite(angle) || !(score >= 0 && score <= 1)) throw new IllegalArgumentException("Invalid location");
        route = List.copyOf(route);
        if (route.size() == 1 || route.size() > MAX_POINTS) throw new IllegalArgumentException("Invalid route size");
        for (var point : route) {
            if (!(Math.abs(point.x() - centerX) <= 384 && Math.abs(point.z() - centerZ) <= 384
                    && Math.abs(point.y() - centerY) <= 128)) throw new IllegalArgumentException("Invalid route point");
        }
    }

    public String key() { return (structure ? "structure:" : "biome:") + id; }
}
