package com.immersivecinematics.some_cinematics.analysis;

import java.util.List;

public final class RiverAxis {
    private RiverAxis() {
    }

    public record Point(double x, double y, double z, double width) {
    }

    public static List<Point> find(Terrain terrain) {
        for (Waterways.Route route : Waterways.find(terrain)) {
            if (route.kind() == Waterways.Kind.RIVER) {
                return route.points();
            }
        }
        return List.of();
    }
}
