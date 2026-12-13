package com.immersivecinematics.some_cinematics.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class LiveCamera {
    private static final double BODY_MARGIN = 0.18;
    private static final double OFFSET_STEP = 0.25;
    private static final double MAX_FORWARD_OFFSET = 4.0;
    private static final double MAX_LATERAL_OFFSET = 2.0;
    private static final double RETURN_RATE = 6.0;
    private static final double MIN_OFFSET = 0.005;
    private static final double MIN_VIEW_DEPTH = 0.85;

    private Vec3 lastSafe;
    private int preferredSide;
    private double longitudinalOffset;
    private double sideOffset;
    private double lastSeconds = Double.NaN;
    private double obscuredSince = Double.NaN;

    public LiveCamera() {}

    public void reset() {
        lastSafe = null;
        preferredSide = 0;
        longitudinalOffset = 0.0;
        sideOffset = 0.0;
        lastSeconds = Double.NaN;
        obscuredSince = Double.NaN;
    }

    public Vec3 correct(ClientLevel level, Vec3 eye, Vec3 forward, Vec3 right, Vec3 target, boolean keepVisible, boolean reveal, double seconds) {
        if (!isFinite(eye) || !isFinite(forward) || !isFinite(right)) return null;
        double deltaSeconds = 0.0;
        if (Double.isFinite(seconds)) {
            if (Double.isFinite(lastSeconds)) deltaSeconds = Math.max(0.0, seconds - lastSeconds);
            lastSeconds = seconds;
        }
        Vec3 bodyPosition = resolveBody(level, eye, forward, deltaSeconds);
        if (bodyPosition == null) {
            longitudinalOffset = 0.0;
            return null;
        }
        Vec3 result = bodyPosition;
        boolean obstructed = keepVisible && !isClear(level, bodyPosition, target, ClipContext.Block.VISUAL);
        if (obstructed) {
            Vec3 lateral = findLateral(level, bodyPosition, right, target);
            if (lateral != null) {
                result = lateral;
                obstructed = false;
            }
        }
        double offset = result.subtract(bodyPosition).dot(right);
        if (Math.abs(offset) < Math.abs(sideOffset) && offset * sideOffset >= 0 && keepVisible) {
            double smooth = offset + (sideOffset - offset) * Math.exp(-deltaSeconds * RETURN_RATE);
            Vec3 candidate = bodyPosition.add(right.scale(smooth));
            if (Math.abs(smooth) > MIN_OFFSET && isLateralSafe(level, bodyPosition, candidate)
                    && isClear(level, candidate, target, ClipContext.Block.VISUAL)) {
                result = candidate;
                offset = smooth;
            }
        }
        Entity viewer = Minecraft.getInstance().player;
        if (viewer == null) return null;
        if (!keepVisible && !reveal && !isClear(level, result, result.add(forward.scale(1.6)), ClipContext.Block.VISUAL)) {
            Vec3 front = result.add(forward.scale(1.6));
            obstructed = !isClear(level, result, front.add(right), ClipContext.Block.VISUAL)
                    && !isClear(level, result, front.subtract(right), ClipContext.Block.VISUAL);
        }
        if (!obstructed) obscuredSince = Double.NaN;
        else if (Double.isNaN(obscuredSince)) obscuredSince = seconds;
        else if (seconds - obscuredSince >= 0.25) return null;
        var ahead = level.clip(new ClipContext(result, result.add(forward.scale(MIN_VIEW_DEPTH)),
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer));
        if (!reveal && ahead.getType() != HitResult.Type.MISS) {
            double retreat = MIN_VIEW_DEPTH - ahead.getLocation().distanceTo(result);
            Vec3 backed = result.subtract(forward.scale(retreat));
            if (!isPositionSafe(level, backed) || !isTransitionSafe(level, lastSafe, backed)
                    || !isTransitionSafe(level, result, backed) || eye.distanceToSqr(backed) > 5.76) return null;
            result = backed;
            longitudinalOffset -= retreat;
        }
        sideOffset = offset;
        lastSafe = result;
        return result;
    }

    private Vec3 resolveBody(ClientLevel level, Vec3 eye, Vec3 forward, double deltaSeconds) {
        if (!isPositionSafe(level, eye) || !isTransitionSafe(level, lastSafe, eye)) {
            Vec3 candidate = findForward(level, eye, forward);
            if (candidate == null) return null;
            longitudinalOffset = candidate.subtract(eye).dot(forward);
            return candidate;
        }
        if (longitudinalOffset == 0.0) return eye;
        double smoothed = longitudinalOffset * Math.exp(-deltaSeconds * RETURN_RATE);
        if (Math.abs(smoothed) < MIN_OFFSET) {
            longitudinalOffset = 0.0;
            return eye;
        }
        Vec3 candidate = eye.add(forward.scale(smoothed));
        if (!isPositionSafe(level, candidate) || !isTransitionSafe(level, lastSafe, candidate)) {
            longitudinalOffset = 0.0;
            return eye;
        }
        longitudinalOffset = smoothed;
        return candidate;
    }

    private Vec3 findForward(ClientLevel level, Vec3 eye, Vec3 forward) {
        int steps = (int) Math.round(MAX_FORWARD_OFFSET / OFFSET_STEP);
        for (int step = 1; step <= steps; step++) {
            double distance = step * OFFSET_STEP;
            Vec3 ahead = eye.add(forward.scale(distance));
            if (isPositionSafe(level, ahead) && isTransitionSafe(level, lastSafe, ahead)) return ahead;
            Vec3 behind = eye.add(forward.scale(-distance));
            if (isPositionSafe(level, behind) && isTransitionSafe(level, lastSafe, behind)) return behind;
        }
        return null;
    }

    private Vec3 findLateral(ClientLevel level, Vec3 base, Vec3 right, Vec3 target) {
        int steps = (int) Math.round(MAX_LATERAL_OFFSET / OFFSET_STEP);
        int firstSide = preferredSide == 0 ? 1 : preferredSide;
        int secondSide = -firstSide;
        for (int step = 1; step <= steps; step++) {
            double distance = step * OFFSET_STEP;
            Vec3 first = base.add(right.scale(distance * firstSide));
            if (isLateralSafe(level, base, first) && isClear(level, first, target, ClipContext.Block.VISUAL)) {
                preferredSide = firstSide;
                return first;
            }
            Vec3 second = base.add(right.scale(distance * secondSide));
            if (isLateralSafe(level, base, second) && isClear(level, second, target, ClipContext.Block.VISUAL)) {
                preferredSide = secondSide;
                return second;
            }
        }
        return null;
    }

    private boolean isLateralSafe(ClientLevel level, Vec3 base, Vec3 candidate) {
        return isPositionSafe(level, candidate)
                && isTransitionSafe(level, lastSafe, candidate)
                && isTransitionSafe(level, base, candidate);
    }

    private static boolean isPositionSafe(ClientLevel level, Vec3 position) {
        if (!isFinite(position) || !level.getWorldBorder().isWithinBounds(position.x, position.z)) return false;
        AABB body = AABB.ofSize(position, BODY_MARGIN * 2.0, BODY_MARGIN * 2.0, BODY_MARGIN * 2.0);
        if (body.minY < level.getMinBuildHeight() || body.maxY > level.getMaxBuildHeight()) return false;
        for (BlockPos probe : BlockPos.betweenClosed(
                Mth.floor(body.minX), Mth.floor(body.minY), Mth.floor(body.minZ),
                Mth.floor(body.maxX), Mth.floor(body.maxY), Mth.floor(body.maxZ))) {
            if (level.isOutsideBuildHeight(probe) || !level.hasChunkAt(probe)) return false;
            BlockState state = level.getBlockState(probe);
            if (!state.isAir()) {
                VoxelShape shape = state.getCollisionShape(level, probe);
                for (AABB part : shape.toAabbs()) {
                    if (part.move(probe.getX(), probe.getY(), probe.getZ()).intersects(body)) return false;
                }
            }
        }
        return true;
    }

    private static boolean isTransitionSafe(ClientLevel level, Vec3 from, Vec3 to) {
        if (from == null) return true;
        double distanceSquared = from.distanceToSqr(to);
        return distanceSquared <= 1.0E-12 || !isPositionSafe(level, from)
                || isClear(level, from, to, ClipContext.Block.COLLIDER);
    }

    private static boolean isClear(ClientLevel level, Vec3 from, Vec3 to, ClipContext.Block block) {
        Entity viewer = Minecraft.getInstance().player;
        if (viewer == null) return true;
        return level.clip(new ClipContext(from, to, block, ClipContext.Fluid.NONE, viewer)).getType()
                == HitResult.Type.MISS;
    }

    private static boolean isFinite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
