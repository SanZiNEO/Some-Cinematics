package com.immersivecinematics.some_cinematics.integration.ic;

import com.immersivecinematics.immersive_cinematics.api.ImmersiveCinematicsApi;
import com.immersivecinematics.immersive_cinematics.api.PlaybackApi;
import com.immersivecinematics.immersive_cinematics.api.PlaybackObserver;
import com.immersivecinematics.immersive_cinematics.camera.CameraManager;
import com.immersivecinematics.immersive_cinematics.camera.PlaybackInstance;
import com.immersivecinematics.immersive_cinematics.control.CompletionReason;
import com.immersivecinematics.immersive_cinematics.control.ExitReason;
import com.immersivecinematics.immersive_cinematics.control.FlightModeManager;
import com.immersivecinematics.some_cinematics.generation.Take;
import com.immersivecinematics.some_cinematics.generation.CameraMemory;
import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.generation.IcScriptWriter;
import com.immersivecinematics.immersive_cinematics.script.event.EventClipRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import java.util.UUID;
import java.util.function.DoubleConsumer;

public final class IcPlaybackBridge implements PlaybackObserver {
    private final CameraManager cameras = CameraManager.INSTANCE;
    private final PlaybackApi playback = PlaybackApi.get();
    private final IcCameraModifier modifier = new IcCameraModifier();
    private final DoubleConsumer onFinish;
    private String instanceId;
    private ClientLevel world;
    private Take take;
    private PlaybackInstance instance;
    private boolean started;
    private CompletionReason ended;
    private double progress;
    private String skippedClip;
    private EventClipRuntime menuEvents;

    public boolean bindMenu() {
        if (instance == null) return false;
        var clip = instance.script().findClip(IcScriptWriter.DEATH_MENU_CLIP);
        if (clip == null) return false;
        menuEvents = EventClipRuntime.compile(clip, instance);
        return menuEvents.size() == 1 && IcScriptWriter.DEATH_MENU_EVENT.equals(menuEvents.record(0).eventType());
    }

    public boolean advanceMenu() {
        if (menuEvents == null || instance == null || ended != null) return false;
        var player = instance.player();
        boolean due = menuEvents.advance(player.timelineTime()) > 0;
        if (due && instance.isHoldAtEnd() && player.isFinished()) {
            double end = player.holdElapsed();
            player.beginSuspend();
            instance.seekTo(end);
        }
        return due;
    }

    public IcPlaybackBridge(DoubleConsumer onFinish) {
        this.onFinish = onFinish;
        ImmersiveCinematicsApi.registerCameraModifier(modifier);
        playback.registerObserver(this);
    }

    public boolean occupied() {
        return cameras.isActive() || externalControl();
    }

    private boolean externalControl() {
        return cameras.isEditorPlayback() || cameras.isPreviewDirectControl() || FlightModeManager.INSTANCE.isActive();
    }

    public boolean tryPlay(Take next, String script, ClientLevel level) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread() || level == null || client.level != level || client.player == null
                || client.screen != null || client.getOverlay() != null || take != null || occupied()) return false;
        instanceId = UUID.randomUUID().toString();
        take = next;
        world = level;
        IcLocalPlayback.claim(take.scriptId(), instanceId, take.needsCameraCenter());
        modifier.begin(next, level);
        boolean accepted = false;
        try {
            int result = playback.playJson(script, instanceId);
            if (result == 2) cameras.cancelQueued(next.scriptId());
            accepted = result == 1;
            return accepted;
        } finally {
            if (!accepted) clear();
        }
    }

    @Override
    public void onPlaybackStarted(String scriptId, String id, boolean preview) {
        if (preview || !IcLocalPlayback.owns(scriptId, id)) return;
        for (PlaybackInstance active : cameras.instances()) {
            if (!active.isEditorDriven() && IcLocalPlayback.owns(active.scriptId(), active.instanceId())) {
                instance = active;
                started = true;
                break;
            }
        }
    }

    @Override
    public void onPlaybackFinished(String scriptId, String id, CompletionReason reason, boolean preview) {
        if (preview || !IcLocalPlayback.owns(scriptId, id)) return;
        updateProgress();
        ended = reason;
        onFinish.accept(contentTime());
    }

    private void updateProgress() {
        if (instance != null) progress = Math.max(progress, instance.player().timelineTime());
    }

    public boolean shouldYield() {
        return take != null && ended == null && (world != Minecraft.getInstance().level || externalControl()
                || modifier.failed() || cameras.instances().size() != 1 || cameras.activeInstance() != instance);
    }

    public void stopImmediately() {
        if (take == null || ended != null) return;
        updateProgress();
        PlaybackInstance top = cameras.activeInstance();
        if (top != null && !top.isEditorDriven() && IcLocalPlayback.owns(top.scriptId(), top.instanceId())) {
            cameras.requestExit(ExitReason.FORCE_QUIT);
        } else {
            playback.stop(take.scriptId(), instanceId);
        }
    }

    public record Result(boolean completed, double seconds) {}

    private double contentTime() {
        return finishedNaturally() ? take.duration() : Math.min(progress, take.duration());
    }

    public Result pollEnd() {
        if (take == null) return null;
        if (ended == null && instance != null && cameras.instances().contains(instance)) {
            updateProgress();
            return null;
        }
        Result result = new Result(finishedNaturally(), contentTime());
        clear();
        return result;
    }

    public boolean started() { return started; }
    public boolean playing() { return take != null; }
    public boolean finishedNaturally() { return ended == CompletionReason.FINISHED; }
    public boolean lostCamera() { return modifier.failed() && ended == null; }

    public boolean skipBlocked(CameraMemory memory) {
        var blocked = modifier.blockedShot();
        if (blocked == null || instance == null || ended != null || cameras.activeInstance() != instance
                || externalControl() || cameras.instances().size() != 1 || world != Minecraft.getInstance().level) return false;
        double next = 0;
        for (var shot : take.shots()) {
            next += shot.duration();
            if (shot != blocked) continue;
            modifier.resetClip();
            if (shot.id().equals(skippedClip)) return true;
            skippedClip = shot.id();
            memory.blocked(shot, take.request().segment());
            SomeCinematics.LOGGER.info("SC skipping obstructed AFK clip {} in segment {}", shot.family(), take.request().segment());
            instance.seekTo(next + 0.001);
            progress = next;
            return true;
        }
        return false;
    }

    public boolean away() {
        if (take == null || !IcLocalPlayback.followsCamera()) return false;
        var player = Minecraft.getInstance().player;
        if (player == null || !world.getChunkSource().hasChunk(player.getBlockX() >> 4, player.getBlockZ() >> 4)) return true;
        double elapsed = progress;
        for (var shot : take.shots()) {
            if (elapsed < shot.duration()) return shot.family().startsWith("distant");
            elapsed -= shot.duration();
        }
        return false;
    }

    private void clear() {
        menuEvents = null;
        skippedClip = null;
        IcLocalPlayback.release(take.scriptId(), instanceId);
        modifier.clear();
        instanceId = null;
        take = null;
        world = null;
        instance = null;
        started = false;
        ended = null;
        progress = 0;
    }
}
