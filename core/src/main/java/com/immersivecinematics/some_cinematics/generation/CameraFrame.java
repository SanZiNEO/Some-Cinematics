package com.immersivecinematics.some_cinematics.generation;

public record CameraFrame(
        double time,
        double x,
        double y,
        double z,
        double yaw,
        double pitch,
        double roll,
        double fov,
        double targetX,
        double targetY,
        double targetZ) {
}
