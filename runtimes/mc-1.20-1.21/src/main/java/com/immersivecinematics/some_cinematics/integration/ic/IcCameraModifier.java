package com.immersivecinematics.some_cinematics.integration.ic;

import com.immersivecinematics.immersive_cinematics.api.CameraState;
import com.immersivecinematics.immersive_cinematics.camera.CameraManager;
import com.immersivecinematics.immersive_cinematics.camera.PlaybackInstance;
import com.immersivecinematics.immersive_cinematics.camera.cover.CameraChannels;
import com.immersivecinematics.immersive_cinematics.camera.cover.CameraModifier;
import com.immersivecinematics.immersive_cinematics.camera.cover.CameraStateBuffer;
import com.immersivecinematics.immersive_cinematics.camera.cover.ComposeMode;
import com.immersivecinematics.immersive_cinematics.script.CameraLane;
import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.camera.LiveCamera;
import com.immersivecinematics.some_cinematics.generation.CameraFrame;
import com.immersivecinematics.some_cinematics.generation.Shot;
import com.immersivecinematics.some_cinematics.generation.Take;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class IcCameraModifier implements CameraModifier {
    private static final double SEEK_SECONDS = 0.5;

    private final LiveCamera solver = new LiveCamera();
    private Take take;
    private ClientLevel world;
    private String clipId;
    private CameraState original;
    private CameraState output;
    private double lastTime;
    private boolean failed;
    private long lastCorrectionWarn;

    void begin(Take next, ClientLevel level) {
        clear();
        take = next;
        world = level;
    }

    void clear() {
        solver.reset();
        take = null;
        world = null;
        clipId = null;
        original = output = null;
        lastTime = -1;
        failed = false;
    }

    boolean failed() { return failed; }

    @Override public int modifierPriority() { return 1000; }
    @Override public int channelMask() { return CameraChannels.POSITION | CameraChannels.YAW | CameraChannels.PITCH; }
    @Override public ComposeMode composeMode() { return ComposeMode.REPLACE; }
    @Override public void writeValue(CameraStateBuffer buffer) { buffer.set(output); }

    @Override
    public boolean isActiveThisFrame() {
        if (take == null || failed || world != Minecraft.getInstance().level) return false;
        CameraManager cameras = CameraManager.INSTANCE;
        PlaybackInstance active = cameras.activeInstance();
        if (active == null || active.isEditorDriven() || cameras.isDirectControlWinner() || cameras.isEditorPlayback()
                || !IcLocalPlayback.owns(active.scriptId(), active.instanceId())) return false;
        try {
            List<CameraLane> lanes = active.player().activeCameraLanes();
            if (lanes.size() != 1) return false;
            CameraLane lane = lanes.get(0);
            double time = active.player().timelineTime();
            if (lane.state() == original && time == lastTime) return output != null;
            String id = lane.clip().scriptClipId();
            if (id == null) return false;
            if (!id.equals(clipId) || time < lastTime || time - lastTime > SEEK_SECONDS) solver.reset();
            clipId = id;
            original = lane.state();
            lastTime = time;
            output = adjust(lane, time);
            return output != null;
        } catch (RuntimeException problem) {
            failed = true;
            SomeCinematics.LOGGER.warn("Unable to correct camera", problem);
            return false;
        }
    }

    private CameraState adjust(CameraLane lane, double time) {
        double local = lane.sample().executionLocalTime;
        Shot shot = null;
        for (Shot candidate : take.shots()) {
            if (candidate.id().equals(clipId)) {
                shot = candidate;
                break;
            }
        }
        if (shot == null) return null;
        if (IcLocalPlayback.followsCamera() && !world.hasChunkAt(net.minecraft.core.BlockPos.containing(original.position()))) {
            solver.reset();
            return null;
        }
        List<CameraFrame> frames = shot.frames();
        int next = 1;
        while (next < frames.size() - 1 && frames.get(next).time() < local) next++;
        CameraFrame before = frames.get(next - 1), after = frames.get(next);
        double weight = Math.max(0, Math.min(1, (local - before.time()) / (after.time() - before.time())));
        Vec3 target = new Vec3(before.targetX(), before.targetY(), before.targetZ()).lerp(
                new Vec3(after.targetX(), after.targetY(), after.targetZ()), weight);
        Vec3 scripted = new Vec3(before.x(), before.y(), before.z()).lerp(
                new Vec3(after.x(), after.y(), after.z()), weight);
        Vec3 forward = Vec3.directionFromRotation(original.pitch(), original.yaw());
        Vec3 right = Vec3.directionFromRotation(0, original.yaw() + 90);
        var mode = take.request().intent().mode();
        boolean anchored = shot.family().startsWith("life_") || mode == CaptureMode.ENTITY || mode == CaptureMode.RIDE;
        Vec3 anchorShift = anchored ? original.position().subtract(scripted) : Vec3.ZERO;
        if (anchored) target = target.add(anchorShift);
        boolean portrait = shot.family().startsWith("portrait") || shot.family().startsWith("subject_")
                || shot.family().startsWith("life_") || shot.family().startsWith("shoulder_")
                || shot.family().startsWith("reverse_");
        boolean reveal = shot.family().startsWith("reveal_") && local < Math.min(1.1, shot.duration() * 0.28);
        Vec3 eye = solver.correct(world, shot, local, anchorShift, anchored, original.position(),
                forward, right, target, portrait, reveal, time);
        if (eye == null || eye.distanceToSqr(target) < (portrait ? 0.64 : 0.16)) {
            long now = System.currentTimeMillis();
            if (now - lastCorrectionWarn > 5000) {
                lastCorrectionWarn = now;
                SomeCinematics.LOGGER.debug("Live camera skipped an unready shot {}", clipId);
            }
            return null;
        }
        if (eye.equals(original.position())) return null;
        Vec3 delta = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-delta.y, delta.horizontalDistance()));
        return new CameraState(eye, yaw, pitch, original.roll(), original.fov(), original.zoom());
    }
}
