package com.immersivecinematics.some_cinematics.camera;

import com.immersivecinematics.immersive_cinematics.math.MathModelInstance;
import com.immersivecinematics.immersive_cinematics.math.SpringModel;
import com.immersivecinematics.immersive_cinematics.math.ValueDomain;
import com.immersivecinematics.some_cinematics.generation.Visibility;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

public final class LiveCamera {
    private static final double RADIUS = 0.18;
    private static final double INTERVAL = 0.10;
    private static final int STEPS = 12;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    public interface Space {
        double clearFraction(Vec3 from, Vec3 to, double radius);
        boolean loaded(Vec3 eye);
        boolean obstructed(Vec3 eye, Vec3 target);
        default boolean foliage(Vec3 point) { return false; }
    }

    private final Space space;
    private final MathModelInstance spring = new SpringModel(ValueDomain.VECTOR, 72, 1, 0).instantiate();
    private final double[] desired = new double[3], correction = new double[3];
    private final Vec3[] predicted = new Vec3[STEPS + 1];
    private Vec3 lastSafe, previousEye, goal = Vec3.ZERO, preferred = Vec3.ZERO;
    private double lastLocal, nextPlan, releaseAt, hiddenTime, stalled;
    private double leafTime, crossingUntil;
    private int samples;

    public LiveCamera(Space space) {
        this.space = space;
        reset();
    }

    public void reset() {
        lastSafe = previousEye = null;
        goal = preferred = Vec3.ZERO;
        lastLocal = nextPlan = releaseAt = hiddenTime = stalled = 0;
        leafTime = crossingUntil = 0;
        Arrays.fill(desired, 0);
        spring.reset();
        spring.step(0, 0, desired, correction);
    }

    public boolean stalled() { return stalled > 0.85 || leafTime > 1.25; }

    public Vec3 correct(RailPreview rail, double local, Vec3 eye, Vec3 view,
                        Vec3 targetShift, Vec3 anchorVelocity) {
        double delta = previousEye == null ? 0 : Mth.clamp(local - lastLocal, 0, 0.15);
        if (local >= nextPlan || previousEye == null) {
            Vec3 next = plan(rail, local, eye, view, targetShift, anchorVelocity);
            if (next.lengthSqr() > 1e-5) {
                goal = next;
                releaseAt = local + 0.22;
                preferred = goal.normalize();
            } else if (local >= releaseAt) {
                goal = Vec3.ZERO;
                if (local > releaseAt + 0.8) preferred = Vec3.ZERO;
            }
            nextPlan = local + INTERVAL;
        }
        desired[0] = goal.x;
        desired[1] = goal.y;
        desired[2] = goal.z;
        double magnitude = correction[0] * correction[0] + correction[1] * correction[1] + correction[2] * correction[2];
        spring.step(local, delta * (goal.lengthSqr() < magnitude ? 0.52 : 1), desired, correction);
        Vec3 wanted = magnitude < 1e-12 && goal == Vec3.ZERO ? eye : eye.add(correction[0], correction[1], correction[2]);
        if (lastSafe == null) {
            lastSafe = initial(eye, view);
            if (lastSafe == null) return null;
        }
        double baseTravel = previousEye == null ? 0 : eye.distanceTo(previousEye);
        previousEye = eye;
        lastLocal = local;
        double limit = baseTravel + 4.5 * delta;
        double distance = lastSafe.distanceTo(wanted);
        if (distance > limit && distance > 1e-8) wanted = lastSafe.lerp(wanted, limit / distance);
        double clear = local < crossingUntil ? 1 : space.clearFraction(lastSafe, wanted, RADIUS);
        Vec3 safe = clear >= 1 ? wanted : lastSafe.lerp(wanted, clear);
        if (clear < 1 && goal.lengthSqr() > 1e-6) {
            Vec3 slide = safe.add(goal.normalize().scale(Math.min(3.2 * delta, limit * (1 - clear))));
            safe = safe.lerp(slide, space.clearFraction(safe, slide, RADIUS));
        }
        stalled = clear < 1 && safe.distanceToSqr(lastSafe) < 1e-6 ? stalled + delta : 0;
        leafTime = space.foliage(safe) ? leafTime + delta : Math.max(0, leafTime - 3 * delta);
        lastSafe = safe;
        return safe;
    }

    private Vec3 initial(Vec3 eye, Vec3 view) {
        if (space.clearFraction(eye, eye, RADIUS) == 1) return eye;
        Vec3 side = view.cross(UP).normalize();
        for (double distance = 0.3; distance <= 2.5; distance += 0.3) {
            for (Vec3 direction : new Vec3[]{UP, side, side.reverse(), view.reverse(), view}) {
                Vec3 test = eye.add(direction.scale(distance));
                if (space.clearFraction(test, test, RADIUS) == 1) return test;
            }
        }
        return null;
    }

    private Vec3 plan(RailPreview rail, double local, Vec3 eye, Vec3 view,
                      Vec3 targetShift, Vec3 velocity) {
        double duration = rail.shot.duration();
        if (local < crossingUntil) return Vec3.ZERO;
        Vec3 shift = eye.subtract(rail.position(local));
        double horizon = Math.min(2.1, Math.max(0, duration - local));
        double step = horizon / STEPS;
        predicted[0] = eye;
        samples = 0;
        int collision = -1;
        double impact = Double.POSITIVE_INFINITY;
        for (int index = 1; index <= STEPS && step > 0; index++) {
            double ahead = step * index;
            Vec3 point = rail.position(local + ahead).add(shift).add(velocity.scale(Math.min(0.9, ahead)));
            if (!space.loaded(point) || point.distanceToSqr(eye) > 256) break;
            predicted[index] = point;
            samples = index;
            if (collision >= 0) continue;
            double fraction = space.clearFraction(predicted[index - 1], point, RADIUS + 0.09);
            if (fraction < 1) {
                collision = index;
                impact = (index - 1 + fraction) * step;
            }
        }
        if (collision >= 0) {
            Vec3 motion = predicted[collision].subtract(predicted[Math.max(0, collision - 2)]);
            Vec3 side = motion.horizontalDistanceSqr() > 1e-6 ? motion.cross(UP).normalize() : view.cross(UP).normalize();
            double speed = motion.length() / Math.max(0.01, Math.min(2, collision) * step);
            double reach = eye.distanceTo(predicted[collision]);
            double urgency = Mth.clamp((0.7 + 0.23 * speed) / (0.4 + reach) + (1.9 - impact) * 0.6, 0.05, 1);
            Vec3 offset = bypass(side, collision);
            if (offset != null) return offset.scale(urgency);
            if (impact < 0.22 && goal.lengthSqr() < 0.01 && speed > 3) {
                for (int index = collision; index <= samples && index * step - impact <= 0.36; index++) {
                    Vec3 exit = predicted[index];
                    if (eye.distanceTo(exit) - reach > 1.8) break;
                    if (space.clearFraction(exit, exit, RADIUS + 0.09) == 1) {
                        crossingUntil = local + index * step;
                        return Vec3.ZERO;
                    }
                }
            }
            if (goal.lengthSqr() > 0) return goal;
            return motion.normalize().scale(-Math.min(1.5, urgency * speed * 0.36));
        }
        Vec3 side = view.cross(UP).normalize();
        double exposure = step * leafSamples(Vec3.ZERO);
        if (exposure > 0.55) {
            return clearCanopy(side, step, exposure);
        }
        if (rail.cast.isEmpty()) return Vec3.ZERO;
        if (velocity.lengthSqr() > 0 && rail.origin == rail.focus) {
            for (int index = 1; index <= samples; index++) {
                predicted[index] = predicted[index].subtract(velocity.scale(Math.min(0.9, index * step)));
            }
        }
        double cover = obstruction(rail, eye, targetShift, local);
        hiddenTime = cover > 0.29 ? hiddenTime + INTERVAL : Math.max(0, hiddenTime - INTERVAL * 1.6);
        int near = Math.min(samples, 3), far = Math.min(samples, 6);
        double upcoming = (obstruction(rail, predicted[near], targetShift, local + near * step)
                + obstruction(rail, predicted[far], targetShift, local + far * step)) / 2;
        if (hiddenTime < 0.2 && upcoming < 0.48) return Vec3.ZERO;
        double best = cover + upcoming;
        Vec3 offset = Vec3.ZERO;
        for (int direction : new int[]{1, -1}) {
            Vec3 axis = side.scale(direction);
            for (double distance = 0.45; distance < 2.4; distance += 0.45) {
                Vec3 delta = axis.scale(distance);
                if (space.clearFraction(lastSafe == null ? eye : lastSafe, eye.add(delta), RADIUS) < 1) break;
                double score = obstruction(rail, eye.add(delta), targetShift, local)
                        + obstruction(rail, predicted[near].add(delta), targetShift, local + near * step)
                        + 0.11 * distance + (axis.dot(preferred) < -0.3 ? 0.34 : 0);
                if (score + 0.08 < best) { best = score; offset = delta; }
            }
        }
        return offset;
    }

    private int leafSamples(Vec3 offset) {
        int count = 0;
        for (int index = 1; index <= samples; index++) {
            if (space.foliage(predicted[index].add(offset))) count++;
        }
        return count;
    }

    private Vec3 clearCanopy(Vec3 side, double step, double cost) {
        Vec3 best = Vec3.ZERO;
        for (Vec3 axis : new Vec3[]{UP, side, side.reverse(), UP.reverse()}) {
            for (double distance = 0.75; distance <= 3.75; distance += 0.75) {
                Vec3 offset = axis.scale(distance);
                double score = leafSamples(offset) * step + distance * 0.16 + (1 - axis.dot(preferred)) * 0.22;
                if (score + 0.1 >= cost || !clears(axis, distance, Math.max(2, samples / 2), samples)) continue;
                cost = score;
                best = offset;
            }
        }
        return best;
    }

    private Vec3 bypass(Vec3 side, int collision) {
        Vec3 best = null;
        double cost = Double.POSITIVE_INFINITY;
        int last = Math.min(samples, collision + 3);
        for (Vec3 axis : new Vec3[]{side, side.reverse(), UP, side.add(UP).normalize(), UP.subtract(side).normalize(), UP.reverse()}) {
            double penalty = (1 - axis.dot(preferred)) * 0.45 + Math.abs(axis.y) * 0.28 + (axis.y < 0 ? 0.8 : 0);
            double previous = 0;
            for (double amount = 0.45; amount <= 3.2 && amount + penalty < cost + 0.45; amount += 0.45) {
                if (!clears(axis, amount, collision, last)) { previous = amount; continue; }
                double upper = amount;
                for (int refinement = 0; refinement < 3; refinement++) {
                    double middle = (previous + upper) / 2;
                    if (clears(axis, middle, collision, last)) upper = middle;
                    else previous = middle;
                }
                if (upper + penalty < cost) {
                    cost = upper + penalty;
                    best = axis.scale(upper);
                }
                break;
            }
        }
        return best;
    }

    private boolean clears(Vec3 axis, double amount, int collision, int last) {
        Vec3 offset = axis.scale(amount);
        Vec3 previous = lastSafe == null ? predicted[0] : lastSafe;
        for (int index = 1; index <= last; index++) {
            double alpha = Math.min(1, (double) index / Math.max(1, collision - 1));
            Vec3 point = predicted[index].add(goal.lerp(offset, alpha * alpha * (3 - 2 * alpha)));
            if (space.clearFraction(previous, point, index == 1 ? RADIUS : RADIUS + 0.045) < 1) return false;
            previous = point;
        }
        return true;
    }

    private double obstruction(RailPreview rail, Vec3 eye, Vec3 shift, double time) {
        double importance = Visibility.importance(time / rail.shot.duration(), rail.close);
        if (importance < 0.24) return 0;
        double sum = 0, worst = 0;
        int count = Math.min(rail.cast.size(), 8);
        for (int index = 0; index < count; index++) {
            var member = rail.cast.get(index);
            double score = Visibility.occlusion(eye.x - shift.x, eye.z - shift.z, member, rail.close, (east, height, south) -> {
                Vec3 point = shift.add(east, height, south);
                if (eye.distanceToSqr(point) > 48 * 48) return false;
                return space.obstructed(eye, point);
            });
            sum += score;
            worst = Math.max(worst, score);
        }
        return importance * (0.58 * sum / count + 0.42 * worst);
    }
}
