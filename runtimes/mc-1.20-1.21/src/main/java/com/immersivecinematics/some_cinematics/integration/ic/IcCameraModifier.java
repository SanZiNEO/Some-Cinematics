package com.immersivecinematics.some_cinematics.integration.ic;

import com.immersivecinematics.immersive_cinematics.api.CameraState;
import com.immersivecinematics.immersive_cinematics.camera.CameraManager;
import com.immersivecinematics.immersive_cinematics.camera.PlaybackInstance;
import com.immersivecinematics.immersive_cinematics.camera.cover.CameraChannels;
import com.immersivecinematics.immersive_cinematics.camera.cover.CameraModifier;
import com.immersivecinematics.immersive_cinematics.camera.cover.CameraStateBuffer;
import com.immersivecinematics.immersive_cinematics.camera.cover.ComposeMode;
import com.immersivecinematics.immersive_cinematics.script.CameraLane;
import com.immersivecinematics.immersive_cinematics.util.TimeInterpolation;
import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.camera.LiveCamera;
import com.immersivecinematics.some_cinematics.camera.CameraSweep;
import com.immersivecinematics.some_cinematics.camera.RailPreview;
import com.immersivecinematics.some_cinematics.generation.Shot;
import com.immersivecinematics.some_cinematics.generation.Take;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class IcCameraModifier implements CameraModifier {
    private static final double SEEK_SECONDS = 0.5;

    private LiveCamera solver;
    private Take take;
    private ClientLevel world;
    private String clipId;
    private CameraState original;
    private CameraState output;
    private double lastTime;
    private boolean failed;
    private RailPreview preview;
    private Entity subject;
    private Vec3 activationShift;

    void begin(Take next, ClientLevel level) {
        clear();
        take = next;
        world = level;
        var request = next.request();
        activationShift = Minecraft.getInstance().player.position().subtract(request.x(), request.y(), request.z());
        solver = new LiveCamera(new CameraSweep(level));
    }

    void clear() {
        solver = null;
        take = null;
        world = null;
        clipId = null;
        preview = null;
        subject = null;
        original = output = null;
        lastTime = -1;
        failed = false;
    }

    boolean failed() { return failed; }

    Shot blockedShot() { return failed && preview != null ? preview.shot : null; }

    void resetClip() {
        failed = false;
        clipId = null;
        preview = null;
        original = output = null;
        solver.reset();
    }

    @Override public int modifierPriority() { return 1000; }
    @Override public int channelMask() { return CameraChannels.POSITION | CameraChannels.YAW | CameraChannels.PITCH; }
    @Override public ComposeMode composeMode() { return ComposeMode.ADD; }
    @Override public void writeValue(CameraStateBuffer buffer) { buffer.set(output); }

    @Override
    public boolean isActiveThisFrame() {
        if (take == null || failed || world != Minecraft.getInstance().level) return false;
        CameraManager cameras = CameraManager.INSTANCE;
        PlaybackInstance active = cameras.activeInstance();
        if (active == null || active.isStopping() || active.isEditorDriven() || cameras.isDirectControlWinner() || cameras.isEditorPlayback()
                || !IcLocalPlayback.owns(active.scriptId(), active.instanceId())) return false;
        try {
            List<CameraLane> lanes = active.player().activeCameraLanes();
            if (lanes.size() != 1) return false;
            CameraLane lane = lanes.get(0);
            double time = active.player().timelineTime();
            if (lane.state() == original && time == lastTime) return output != null;
            String id = lane.clip().scriptClipId();
            if (id == null) return false;
            if (!id.equals(clipId) || time < lastTime || time - lastTime > SEEK_SECONDS) {
                solver.reset();
                preview = null;
            }
            clipId = id;
            original = lane.state();
            lastTime = time;
            output = adjust(lane, active);
            return output != null;
        } catch (RuntimeException problem) {
            failed = true;
            SomeCinematics.LOGGER.warn("Unable to correct camera", problem);
            return false;
        }
    }

    private Entity entity(Shot.Source source) {
        if (source == Shot.Source.PLAYER) return Minecraft.getInstance().player;
        var selected = take.request().subject();
        if (source != Shot.Source.ENTITY || selected == null || selected.identity() == null) return null;
        if (subject == null || !subject.isAlive()) {
            subject = null;
            for (Entity candidate : world.entitiesForRendering()) {
                if (candidate.getUUID().equals(selected.identity())) { subject = candidate; break; }
            }
        }
        return subject;
    }

    private Vec3 shift(Shot.Source source) {
        if (source == Shot.Source.ACTIVATION) return activationShift;
        Entity actor = entity(source);
        if (actor == null) return Vec3.ZERO;
        var request = take.request();
        var selected = request.subject();
        Vec3 live = TimeInterpolation.entityPosition(actor);
        return source == Shot.Source.PLAYER ? live.subtract(request.x(), request.y(), request.z())
                : live.subtract(selected.originX(), selected.originY(), selected.originZ());
    }

    private CameraState adjust(CameraLane lane, PlaybackInstance active) {
        double local = lane.sample().executionLocalTime;
        if (preview == null) {
            for (Shot candidate : take.shots()) {
                if (candidate.id().equals(clipId)) {
                    preview = new RailPreview(candidate, take.request(), active.script().getPathCollection().entriesFor(lane.clip()));
                    break;
                }
            }
        }
        if (preview == null) return null;
        if (IcLocalPlayback.followsCamera() && !world.getChunkSource().hasChunk(Mth.floor(original.position().x) >> 4,
                Mth.floor(original.position().z) >> 4)) {
            solver.reset();
            return null;
        }
        Vec3 forward = Vec3.directionFromRotation(original.pitch(), original.yaw());
        Vec3 targetShift = shift(preview.focus);
        Entity anchor = entity(preview.origin);
        Vec3 velocity = anchor == null ? Vec3.ZERO : anchor.position().subtract(anchor.xo, anchor.yo, anchor.zo).scale(20);
        if (velocity.lengthSqr() > 24 * 24) velocity = Vec3.ZERO;
        Vec3 eye = solver.correct(preview, local, original.position(), forward, targetShift, velocity);
        if (eye == null || solver.stalled()) failed = true;
        if (eye == null || eye.distanceToSqr(original.position()) < 1e-10) return null;
        Vec3 offset = eye.subtract(original.position());
        float yaw = 0, pitch = 0;
        if (preview.focus == Shot.Source.PLAYER || preview.focus == Shot.Source.ENTITY
                || preview.focus == Shot.Source.WORLD || preview.focus == Shot.Source.ACTIVATION) {
            double depth = original.position().distanceTo(preview.target(local).add(targetShift));
            Vec3 delta = forward.scale(depth).subtract(offset);
            if (delta.lengthSqr() > 0.25) {
                yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)) - original.yaw());
                pitch = (float) Math.toDegrees(Math.atan2(-delta.y, delta.horizontalDistance())) - original.pitch();
            }
        }
        return new CameraState(offset, yaw, pitch, 0, 0, 0);
    }
}
