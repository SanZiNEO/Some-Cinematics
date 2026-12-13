package com.immersivecinematics.some_cinematics.camera;

import com.immersivecinematics.some_cinematics.generation.CameraFrame;
import com.immersivecinematics.some_cinematics.generation.Shot;
import com.immersivecinematics.some_cinematics.world.CaveBounds;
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
    private static final double MAX_VERTICAL_OFFSET = 1.5;
    private static final double PLAN_OFFSET_STEP = 0.5;
    private static final double PLAN_FORWARD_STEP = 1.0;
    private static final double RETURN_RATE = 6.0;
    private static final double MIN_OFFSET = 0.005;
    private static final double MIN_VIEW_DEPTH = 0.85;
    private static final double LOOKAHEAD_SECONDS = 5.0;
    private static final double LOOKAHEAD_STEP = 0.2;
    private static final double LOOKAHEAD_LEAD = 1.5;
    private static final double LOOKAHEAD_CLEAR = 0.5;
    private static final double PLAN_INTERVAL = 0.15;
    private static final double MAX_PREDICTION_RAY = 32.0;
    private static final double STATIC_EPSILON = 0.03;
    private static final double SEEK_THRESHOLD = 0.5;
    private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);

    private Vec3 lastSafe;
    private int preferredSide;
    private double longitudinalOffset;
    private double sideOffset;
    private double verticalOffset;
    private double desiredLongitudinalOffset;
    private double desiredSideOffset;
    private double desiredVerticalOffset;
    private double lastSeconds = Double.NaN;
    private double lastLocal = Double.NaN;
    private double lastPlanLocal = Double.NaN;
    private double obscuredSince = Double.NaN;
    private Shot activeShot;
    private boolean staticShot;

    public LiveCamera() {}

    public void reset() {
        lastSafe = null;
        preferredSide = 0;
        longitudinalOffset = 0.0;
        sideOffset = 0.0;
        verticalOffset = 0.0;
        desiredLongitudinalOffset = 0.0;
        desiredSideOffset = 0.0;
        desiredVerticalOffset = 0.0;
        lastSeconds = Double.NaN;
        lastLocal = Double.NaN;
        lastPlanLocal = Double.NaN;
        obscuredSince = Double.NaN;
        activeShot = null;
        staticShot = false;
    }

    public Vec3 correct(ClientLevel level, Shot shot, double local, Vec3 anchorShift, boolean anchored,
                        Vec3 eye, Vec3 forward, Vec3 right, Vec3 target, boolean keepVisible,
                        boolean reveal, double seconds) {
        if (shot == null || !isFinite(anchorShift) || !Double.isFinite(local)
                || !isFinite(eye) || !isFinite(forward) || !isFinite(right)) return null;
        if (shot != activeShot || !Double.isFinite(lastLocal) || local < lastLocal
                || local - lastLocal > SEEK_THRESHOLD) {
            reset();
            activeShot = shot;
            staticShot = !anchored && isStatic(shot);
        }
        lastLocal = local;
        double deltaSeconds = 0.0;
        if (Double.isFinite(seconds)) {
            if (Double.isFinite(lastSeconds)) {
                deltaSeconds = Mth.clamp(seconds - lastSeconds, 0.0, 0.1);
            }
            lastSeconds = seconds;
        }
        if (!staticShot && (Double.isNaN(lastPlanLocal) || local - lastPlanLocal >= PLAN_INTERVAL)) {
            planOffsets(level, shot, local, anchorShift, anchored, forward, right, keepVisible, reveal);
            lastPlanLocal = local;
        }
        longitudinalOffset = settle(longitudinalOffset, desiredLongitudinalOffset, deltaSeconds);
        sideOffset = settle(sideOffset, desiredSideOffset, deltaSeconds);
        verticalOffset = settle(verticalOffset, desiredVerticalOffset, deltaSeconds);
        Vec3 result = eye.add(forward.scale(longitudinalOffset)).add(right.scale(sideOffset)).add(UP.scale(verticalOffset));
        if (!isPositionSafe(level, result) || !isTransitionSafe(level, lastSafe, result)) {
            Vec3 fallback = isPositionSafe(level, eye) && isTransitionSafe(level, lastSafe, eye)
                    ? eye : findForward(level, eye, forward);
            if (fallback == null) {
                longitudinalOffset = desiredLongitudinalOffset = 0.0;
                sideOffset = desiredSideOffset = 0.0;
                verticalOffset = desiredVerticalOffset = 0.0;
                return null;
            }
            longitudinalOffset = fallback.subtract(eye).dot(forward);
            desiredLongitudinalOffset = 0;
            sideOffset = desiredSideOffset = 0.0;
            verticalOffset = desiredVerticalOffset = 0.0;
            result = fallback;
        }
        boolean obstructed = keepVisible && !reveal && !isClear(level, result, target, ClipContext.Block.VISUAL);
        if (obstructed) {
            Vec3 lateral = findLateral(level, result, right, target);
            if (lateral != null) {
                desiredSideOffset = Mth.clamp(sideOffset + lateral.subtract(result).dot(right),
                        -MAX_LATERAL_OFFSET, MAX_LATERAL_OFFSET);
                if (lastSafe == null) {
                    sideOffset = desiredSideOffset;
                    result = lateral;
                }
                obstructed = false;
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
        lastSafe = result;
        return result;
    }

    private void planOffsets(ClientLevel level, Shot shot, double local, Vec3 anchorShift, boolean anchored,
                             Vec3 forward, Vec3 right, boolean keepVisible, boolean reveal) {
        double horizon = Math.min(shot.duration(), local + LOOKAHEAD_SECONDS);
        double issueTime = findIssue(level, shot, local, horizon, anchorShift, anchored, keepVisible, reveal);
        if (!Double.isFinite(issueTime) || issueTime - local > LOOKAHEAD_LEAD) {
            desiredLongitudinalOffset = 0.0;
            desiredSideOffset = 0.0;
            desiredVerticalOffset = 0.0;
            return;
        }
        double end = Math.min(horizon, issueTime + LOOKAHEAD_CLEAR);
        Vec3 retained = right.scale(sideOffset).add(forward.scale(longitudinalOffset))
                .add(UP.scale(verticalOffset));
        if (clearsPrediction(level, shot, local, end, retained, anchorShift, anchored,
                retained, keepVisible, reveal)) {
            desiredLongitudinalOffset = longitudinalOffset;
            desiredSideOffset = sideOffset;
            desiredVerticalOffset = verticalOffset;
            return;
        }
        int firstSide = preferredSide == 0 ? 1 : preferredSide;
        Vec3 selected = tryAxis(level, shot, local, issueTime, end, anchorShift, anchored,
                retained, right, firstSide, MAX_LATERAL_OFFSET, PLAN_OFFSET_STEP, keepVisible, reveal);
        if (selected == null) {
            selected = tryAxis(level, shot, local, issueTime, end, anchorShift, anchored,
                    retained, right, -firstSide, MAX_LATERAL_OFFSET, PLAN_OFFSET_STEP, keepVisible, reveal);
        }
        if (selected == null) {
            selected = tryAxis(level, shot, local, issueTime, end, anchorShift, anchored,
                    retained, UP, 1, MAX_VERTICAL_OFFSET, PLAN_OFFSET_STEP, keepVisible, reveal);
        }
        if (selected == null) {
            selected = tryAxis(level, shot, local, issueTime, end, anchorShift, anchored,
                    retained, forward, -1, MAX_FORWARD_OFFSET, PLAN_FORWARD_STEP, keepVisible, reveal);
        }
        if (selected == null) {
            selected = tryAxis(level, shot, local, issueTime, end, anchorShift, anchored,
                    retained, forward, 1, MAX_FORWARD_OFFSET, PLAN_FORWARD_STEP, keepVisible, reveal);
        }
        if (selected == null) return;
        desiredSideOffset = selected.dot(right);
        boolean vertical = Math.abs(selected.x) + Math.abs(selected.z) < 1.0e-6;
        desiredLongitudinalOffset = vertical ? 0 : selected.dot(forward);
        desiredVerticalOffset = vertical ? selected.y : 0;
        if (Math.abs(desiredSideOffset) >= MIN_OFFSET) {
            preferredSide = desiredSideOffset > 0.0 ? 1 : -1;
        }
    }

    private double findIssue(ClientLevel level, Shot shot, double local, double horizon, Vec3 anchorShift,
                             boolean anchored, boolean keepVisible, boolean reveal) {
        Vec3 previous = null;
        for (double time = local; time <= horizon + 1.0E-6; time += LOOKAHEAD_STEP) {
            Vec3 base = sample(shot, time, false);
            Vec3 focus = sample(shot, time, true);
            if (base == null || focus == null) continue;
            if (anchored) {
                base = base.add(anchorShift);
                focus = focus.add(anchorShift);
            }
            if (!isLoaded(level, base)) {
                previous = null;
                continue;
            }
            Vec3 view = focus.subtract(base);
            boolean bodyBlocked = !isPositionSafe(level, base)
                    || (previous != null && !isClear(level, previous, base, ClipContext.Block.COLLIDER));
            boolean intentional = reveal && time < Math.min(1.1, shot.duration() * 0.28);
            boolean viewBlocked = !intentional && view.lengthSqr() > 1.0E-8
                    && !isClear(level, base, base.add(view.normalize().scale(MIN_VIEW_DEPTH)),
                    ClipContext.Block.VISUAL);
            boolean targetBlocked = keepVisible && !intentional && isLoaded(level, focus)
                    && !isClearLimited(level, base, focus);
            if (bodyBlocked || viewBlocked || targetBlocked) return time;
            previous = base;
        }
        return Double.NaN;
    }

    private Vec3 tryAxis(ClientLevel level, Shot shot, double local, double issueTime, double end,
                         Vec3 anchorShift, boolean anchored, Vec3 retained, Vec3 axis, int direction, double maximum,
                         double step, boolean keepVisible, boolean reveal) {
        for (double distance = step; distance <= maximum + 1.0E-6; distance += step) {
            Vec3 offset = axis.scale(distance * direction);
            if (!clearsPrediction(level, shot, issueTime, issueTime, offset, anchorShift, anchored,
                    offset, keepVisible, reveal)) continue;
            if (!clearsPrediction(level, shot, local, end, issueTime <= local ? offset : retained, anchorShift, anchored,
                    offset, keepVisible, reveal)) continue;
            return offset;
        }
        return null;
    }

    private boolean clearsPrediction(ClientLevel level, Shot shot, double start, double end, Vec3 initial,
                                     Vec3 anchorShift, boolean anchored, Vec3 offset, boolean keepVisible,
                                     boolean reveal) {
        Vec3 previous = null;
        double time = start;
        while (true) {
            Vec3 base = sample(shot, time, false);
            Vec3 focus = sample(shot, time, true);
            if (base == null || focus == null) return false;
            if (anchored) {
                base = base.add(anchorShift);
                focus = focus.add(anchorShift);
            }
            Vec3 candidate = base.add(offset.lerp(initial, Math.exp(-(time - start) * RETURN_RATE)));
            if (isLoaded(level, candidate)) {
                if (!isPositionSafe(level, candidate)
                        || (previous != null && !isClear(level, previous, candidate, ClipContext.Block.COLLIDER))) {
                    return false;
                }
                Vec3 view = focus.subtract(candidate);
                boolean intentional = reveal && time < Math.min(1.1, shot.duration() * 0.28);
                if (!intentional && view.lengthSqr() > 1.0E-8
                        && !isClear(level, candidate, candidate.add(view.normalize().scale(MIN_VIEW_DEPTH)),
                        ClipContext.Block.VISUAL)) {
                    return false;
                }
                if (keepVisible && !intentional && isLoaded(level, focus)
                        && !isClearLimited(level, candidate, focus)) {
                    return false;
                }
                previous = candidate;
            } else {
                if (isLoaded(level, base)) return false;
                previous = null;
            }
            if (time >= end - 1.0E-6) break;
            time = Math.min(end, time + LOOKAHEAD_STEP);
        }
        return true;
    }

    private static boolean isStatic(Shot shot) {
        var frames = shot.frames();
        if (frames.size() < 2) return true;
        CameraFrame first = frames.get(0);
        for (int index = 1; index < frames.size(); index++) {
            CameraFrame frame = frames.get(index);
            if (Math.abs(frame.x() - first.x()) > STATIC_EPSILON
                    || Math.abs(frame.y() - first.y()) > STATIC_EPSILON
                    || Math.abs(frame.z() - first.z()) > STATIC_EPSILON
                    || Math.abs(frame.targetX() - first.targetX()) > STATIC_EPSILON
                    || Math.abs(frame.targetY() - first.targetY()) > STATIC_EPSILON
                    || Math.abs(frame.targetZ() - first.targetZ()) > STATIC_EPSILON) return false;
        }
        return true;
    }

    private static Vec3 sample(Shot shot, double time, boolean target) {
        var frames = shot.frames();
        if (frames.isEmpty()) return null;
        CameraFrame first = frames.get(0);
        if (time <= first.time()) return framePoint(first, target);
        CameraFrame last = frames.get(frames.size() - 1);
        if (time >= last.time()) return framePoint(last, target);
        int next = 1, high = frames.size() - 1;
        while (next < high) {
            int middle = (next + high) >>> 1;
            if (frames.get(middle).time() < time) next = middle + 1;
            else high = middle;
        }
        CameraFrame before = frames.get(next - 1);
        CameraFrame after = frames.get(next);
        double span = after.time() - before.time();
        double weight = span <= 0.0 ? 0.0 : (time - before.time()) / span;
        Vec3 start = framePoint(before, target);
        Vec3 finish = framePoint(after, target);
        return start.add(finish.subtract(start).scale(weight));
    }

    private static Vec3 framePoint(CameraFrame frame, boolean target) {
        return target ? new Vec3(frame.targetX(), frame.targetY(), frame.targetZ())
                : new Vec3(frame.x(), frame.y(), frame.z());
    }

    private static boolean isLoaded(ClientLevel level, Vec3 position) {
        return isFinite(position) && level.hasChunkAt(BlockPos.containing(position.x, position.y, position.z));
    }

    private static boolean isClearLimited(ClientLevel level, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double distance = delta.length();
        if (distance <= 1.0E-6) return true;
        Vec3 end = distance > MAX_PREDICTION_RAY
                ? from.add(delta.scale(MAX_PREDICTION_RAY / distance)) : to;
        return isClear(level, from, end, ClipContext.Block.VISUAL);
    }

    private static double settle(double current, double desired, double deltaSeconds) {
        double smoothed = desired + (current - desired) * Math.exp(-deltaSeconds * RETURN_RATE);
        return Math.abs(smoothed) < MIN_OFFSET ? 0.0 : smoothed;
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
        CaveBounds bounds = CaveBounds.of(level);
        if (body.minY < bounds.bottom() || body.maxY >= bounds.top()) return false;
        for (BlockPos probe : BlockPos.betweenClosed(
                Mth.floor(body.minX), Mth.floor(body.minY), Mth.floor(body.minZ),
                Mth.floor(body.maxX), Mth.floor(body.maxY), Mth.floor(body.maxZ))) {
            if (level.isOutsideBuildHeight(probe) || !level.hasChunkAt(probe)) return false;
            BlockState state = level.getBlockState(probe);
            if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return false;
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
