package com.immersivecinematics.some_cinematics.generation;

public final class Framing {
    private static final double LETTERBOX_ASPECT = 2.12;

    private Framing() {}

    public record Box(double length, double width, double height, double axis) {
        double edge(double azimuth) {
            double along = Math.abs(Math.cos(axis - azimuth));
            double across = Math.abs(Math.sin(axis - azimuth));
            return 0.5 * Math.min(length / Math.max(0.001, along), width / Math.max(0.001, across));
        }
    }

    public static double distance(Box box, double azimuth, double elevation, double fov,
                                  double aspect, boolean letterbox, double fill) {
        return project(box, azimuth, elevation, fov, aspect, letterbox, fill, true);
    }

    public static double coverage(Box box, double azimuth, double elevation, double fov,
                                  double aspect, boolean letterbox, double distance) {
        return project(box, azimuth, elevation, fov, aspect, letterbox, distance, false);
    }

    private static double project(Box box, double azimuth, double elevation, double fov,
                                  double aspect, boolean letterbox, double target, boolean solveDistance) {
        if (box == null || !(box.length() > 0 && box.width() > 0 && box.height() > 0 && fov > 0 && fov < 180
                && aspect > 0 && target > 0 && Double.isFinite(target))) return Double.POSITIVE_INFINITY;
        double sine = Math.sin(box.axis() - azimuth), cosine = Math.cos(box.axis() - azimuth);
        double tiltSine = Math.sin(elevation), tiltCosine = Math.cos(elevation);
        double visibleHeight = letterbox ? Math.min(1, aspect / LETTERBOX_ASPECT) : 1;
        double tangent = Math.tan(Math.toRadians(fov) / 2);
        double result = 0;
        for (int corner = 0; corner < 8; corner++) {
            double along = box.length() * ((corner & 1) == 0 ? -0.5 : 0.5);
            double side = box.width() * ((corner & 2) == 0 ? -0.5 : 0.5);
            double up = box.height() * ((corner & 4) == 0 ? -0.5 : 0.5);
            double flat = along * cosine + side * sine;
            double towards = flat * tiltCosine + up * tiltSine;
            double horizontal = side * cosine - along * sine;
            double vertical = up * tiltCosine - flat * tiltSine;
            double extent = Math.max(Math.abs(horizontal) / aspect, Math.abs(vertical) / visibleHeight) / tangent;
            if (!solveDistance && target <= towards) return Double.POSITIVE_INFINITY;
            result = Math.max(result, solveDistance ? towards + Math.max(0.35, extent / target) : extent / (target - towards));
        }
        return Double.isFinite(result) ? result : Double.POSITIVE_INFINITY;
    }
}
