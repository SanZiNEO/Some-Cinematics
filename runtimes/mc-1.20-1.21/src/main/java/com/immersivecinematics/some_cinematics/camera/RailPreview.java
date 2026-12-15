package com.immersivecinematics.some_cinematics.camera;

import com.immersivecinematics.immersive_cinematics.math.path.PathEvaluator;
import com.immersivecinematics.immersive_cinematics.script.path.PathEntry;
import com.immersivecinematics.some_cinematics.generation.CameraFrame;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
import com.immersivecinematics.some_cinematics.generation.Shot;
import com.immersivecinematics.some_cinematics.generation.Visibility;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class RailPreview {
    private final PathEvaluator evaluator = new PathEvaluator();
    private final PathEntry binding;
    private final Vec3 from, to;
    public final Shot shot;
    public final List<CaptureRequest.Member> cast;
    public final boolean close;
    public final Shot.Source focus;
    public final Shot.Source origin;

    public RailPreview(Shot shot, CaptureRequest request, List<PathEntry> paths) {
        this.shot = shot;
        binding = paths.isEmpty() ? null : paths.get(0);
        CameraFrame first = shot.frames().get(0), last = shot.frames().get(shot.frames().size() - 1);
        from = new Vec3(first.x(), first.y(), first.z());
        to = new Vec3(last.x(), last.y(), last.z());
        String name = shot.family();
        origin = shot.rig().origin();
        focus = shot.rig().focus();
        cast = focus == Shot.Source.ACTIVATION ? List.of() : Visibility.cast(request, focus, name);
        close = name.startsWith("subject_detail") || name.startsWith("portraitLock");
    }

    public Vec3 position(double seconds) {
        if (binding == null) return from;
        double progress = binding.timing().progress(Math.max(0, Math.min(1, (seconds - binding.from()) / (binding.to() - binding.from()))));
        return evaluator.position(binding.geometry(), from, to, progress);
    }

    public Vec3 target(double seconds) {
        var frames = shot.frames();
        int low = 0, high = frames.size() - 1;
        while (low + 1 < high) {
            int middle = (low + high) >>> 1;
            if (frames.get(middle).time() < seconds) low = middle;
            else high = middle;
        }
        CameraFrame left = frames.get(low), right = frames.get(high);
        double amount = Math.max(0, Math.min(1, (seconds - left.time()) / (right.time() - left.time())));
        return new Vec3(left.targetX(), left.targetY(), left.targetZ()).lerp(new Vec3(right.targetX(), right.targetY(), right.targetZ()), amount);
    }
}
