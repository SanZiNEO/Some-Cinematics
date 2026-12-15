package com.immersivecinematics.some_cinematics.generation;

public record CaptureRequest(CaptureIntent intent, String world, String dimension,
                             double x, double y, double z, double yaw, double pitch, double eyeHeight,
                             double aspect, Preference preference, boolean reducedMotion, boolean letterbox,
                             int segment, String previous, int radius, Subject subject, String title, Motion entrance,
                             double normalFov) {
    public CaptureRequest(CaptureIntent intent, String world, String dimension,
                          double x, double y, double z, double yaw, double pitch, double eyeHeight,
                          double aspect, Preference preference, boolean reducedMotion, boolean letterbox,
                          int segment, String previous, int radius, Subject subject, String title, Motion entrance) {
        this(intent, world, dimension, x, y, z, yaw, pitch, eyeHeight, aspect, preference, reducedMotion,
                letterbox, segment, previous, radius, subject, title, entrance, 70);
    }
    public enum Preference { BALANCED, PORTRAIT, SCENERY }

    public record Member(double x, double foot, double z, double width, double height) {}

    public record Subject(java.util.UUID identity, double originX, double originY, double originZ,
                          double centerX, double centerY, double centerZ,
                          double width, double height, double depth, double yaw, java.util.List<Member> members) {
        public Subject {
            members = members == null ? java.util.List.of() : java.util.List.copyOf(members);
        }

        public Subject(java.util.UUID identity, double originX, double originY, double originZ,
                       double centerX, double centerY, double centerZ, double width, double height, double depth, double yaw) {
            this(identity, originX, originY, originZ, centerX, centerY, centerZ, width, height, depth, yaw, java.util.List.of());
        }
    }

    public record Motion(double lateral, double vertical, double forward) {
        public static Motion between(CameraFrame first, CameraFrame second) {
            double seconds = second.time() - first.time();
            double yaw = Math.toRadians(first.yaw());
            double east = (second.x() - first.x()) / seconds;
            double south = (second.z() - first.z()) / seconds;
            double up = (second.y() - first.y()) / seconds;
            double depth = Math.max(1, Math.hypot(first.targetX() - first.x(), first.targetZ() - first.z()));
            double pan = Math.IEEEremainder(second.yaw() - first.yaw(), 360) / seconds;
            double tilt = (second.pitch() - first.pitch()) / seconds;
            return new Motion(pan - Math.toDegrees((east * Math.cos(yaw) + south * Math.sin(yaw)) / depth),
                    tilt - Math.toDegrees(up / depth), (south * Math.cos(yaw) - east * Math.sin(yaw)) / depth);
        }

        double mismatch(Motion next) {
            double sideways = Math.abs(lateral - next.lateral) / 22;
            double rise = Math.abs(vertical - next.vertical) / 25;
            return Math.min(1.3, sideways + rise + Math.abs(forward - next.forward) * 1.5);
        }
    }

    public CaptureRequest {
        radius = Math.max(24, Math.min(96, radius));
        previous = previous == null ? "" : previous;
        if (!Double.isFinite(normalFov) || normalFov <= 0) normalFov = 70;
    }

    public CaptureRequest next(String lastShot, Motion exit, Subject nextSubject) {
        return new CaptureRequest(intent, world, dimension, x, y, z, yaw, pitch, eyeHeight,
                aspect, preference, reducedMotion, letterbox, segment + 1, lastShot, radius, nextSubject, title, exit, normalFov);
    }

    public CaptureRequest withSeed(long seed) {
        return new CaptureRequest(new CaptureIntent(intent.mode(), seed), world, dimension, x, y, z, yaw,
                pitch, eyeHeight, aspect, preference, reducedMotion, letterbox, segment, previous, radius, subject, title, entrance, normalFov);
    }
}
