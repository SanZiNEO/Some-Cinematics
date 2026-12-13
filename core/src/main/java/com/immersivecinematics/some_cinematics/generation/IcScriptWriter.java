package com.immersivecinematics.some_cinematics.generation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

public final class IcScriptWriter {

    private static final Pattern SCRIPT_ID = Pattern.compile("^[a-zA-Z0-9_]{1,32}$");
    private static final Pattern SHOT_ID = Pattern.compile("^[A-Za-z0-9_]{1,64}$");
    private static final double LETTERBOX_ASPECT_RATIO = 2.12;
    private static final double TIME_EPSILON = 1.0e-9;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private IcScriptWriter() {
    }

    public static String write(String scriptId, String name, List<Shot> shots, boolean letterbox) {
        return write(scriptId, name, shots, letterbox, null, null);
    }

    public static String write(String scriptId, String name, List<Shot> shots, CaptureRequest request) {
        var subject = switch (request.intent().mode()) {
            case ENTITY, RIDE, MANUAL, AFK -> request.subject();
            default -> null;
        };
        return write(scriptId, name, shots, request.letterbox(), subject, request.title());
    }

    private static String write(String scriptId, String name, List<Shot> shots, boolean letterbox,
                                CaptureRequest.Subject anchor, String title) {
        requireText(scriptId, "scriptId");
        if (!SCRIPT_ID.matcher(scriptId).matches()) {
            throw new IllegalArgumentException("scriptId must match " + SCRIPT_ID.pattern() + ": " + scriptId);
        }
        requireText(name, "name");
        if (name.length() > 50) {
            throw new IllegalArgumentException("name must not exceed 50 characters: " + name.length());
        }
        Objects.requireNonNull(shots, "shots");
        if (shots.isEmpty()) {
            throw new IllegalArgumentException("shots must not be empty");
        }

        JsonArray cameraClips = new JsonArray();
        Set<String> shotIds = new HashSet<>();
        double startTime = 0.0;
        for (Shot shot : shots) {
            Objects.requireNonNull(shot, "shot");
            String shotId = shot.id();
            requireText(shotId, "shot.id");
            if (!SHOT_ID.matcher(shotId).matches()) {
                throw new IllegalArgumentException("shot.id must match " + SHOT_ID.pattern() + ": " + shotId);
            }
            if (!shotIds.add(shotId)) {
                throw new IllegalArgumentException("duplicate shot.id: " + shotId);
            }
            double duration = requireFinite(shot.duration(), "shot.duration");
            if (duration <= 0.0) {
                throw new IllegalArgumentException("shot.duration must be positive: " + shotId);
            }
            boolean follow = shot.family().startsWith("life_") || shot.family().startsWith("subject_");
            cameraClips.add(cameraClip(shot, startTime, follow ? anchor : null));
            startTime += duration;
        }
        if (!Double.isFinite(startTime)) {
            throw new IllegalArgumentException("total duration must be finite");
        }

        JsonObject meta = new JsonObject();
        meta.addProperty("id", scriptId);
        meta.addProperty("name", name);
        meta.addProperty("listener", "player");
        meta.addProperty("play_mode", "interruptible");
        meta.addProperty("interruptible", true);
        meta.addProperty("skippable", false);
        meta.addProperty("hold_at_end", false);
        meta.addProperty("block_keyboard", false);
        meta.addProperty("block_mouse", false);
        meta.addProperty("block_mob_ai", true);
        meta.addProperty("pause_when_game_paused", true);
        meta.add("screen_layers", screenLayers());

        JsonObject cameraTrack = new JsonObject();
        cameraTrack.addProperty("type", "CAMERA");
        cameraTrack.add("clips", cameraClips);

        JsonArray tracks = new JsonArray();
        tracks.add(cameraTrack);
        if (letterbox) {
            tracks.add(letterboxTrack(startTime));
        }
        if (title != null) {
            JsonArray captions = new JsonArray();
            double elapsed = 0;
            String previous = "";
            for (Shot shot : shots) {
                String label = shot.caption();
                boolean primary = elapsed == 0 && !title.isBlank();
                if (primary) label = title;
                label = label == null ? "" : label.strip().replaceFirst("[。．.]+$", "");
                if (!label.isBlank() && !label.equals(previous)) {
                    captions.add(titleClip(label, elapsed, Math.min(primary ? 5 : 4, shot.duration()), primary));
                }
                previous = label;
                elapsed += shot.duration();
            }
            if (captions.size() > 0) {
                JsonObject track = new JsonObject();
                track.addProperty("type", "OVERLAY");
                track.add("clips", captions);
                tracks.add(track);
            }
        }

        JsonObject timeline = new JsonObject();
        timeline.add("tracks", tracks);

        JsonObject root = new JsonObject();
        root.add("meta", meta);
        root.add("timeline", timeline);
        return GSON.toJson(root);
    }

    private static JsonObject titleClip(String title, double startTime, double duration, boolean primary) {
        JsonObject objects = new JsonObject();
        objects.add("layer_type", constant("subtitle"));
        objects.add("text", constant(title));
        int units = title.codePoints().map(code -> code > 255 ? 2 : 1).sum();
        double maximum = primary ? 16.7 : 5.0;
        objects.add("font_scale", constant(Math.min(maximum, 168.0 / Math.max(1, units))));
        objects.add("x", constant(0.5));
        objects.add("y", constant(0.72));
        objects.add("anchor_x", constant(0.5));
        objects.add("anchor_y", constant(0.5));
        JsonArray keys = new JsonArray();
        for (double fraction : new double[]{0, 0.22, 0.72, 1}) {
            JsonObject key = new JsonObject();
            key.addProperty("time", fraction * duration);
            key.addProperty("value", fraction == 0 || fraction == 1 ? 0 : 1);
            keys.add(key);
        }
        JsonObject opacity = new JsonObject();
        opacity.add("keyframes", keys);
        objects.add("opacity", opacity);
        JsonObject clip = new JsonObject();
        clip.addProperty("start_time", startTime);
        clip.addProperty("duration", duration);
        clip.add("objects", objects);
        return clip;
    }

    private static JsonObject cameraClip(Shot shot, double startTime, CaptureRequest.Subject anchor) {
        List<CameraFrame> frames = shot.frames();
        if (frames.isEmpty()) {
            throw new IllegalArgumentException("shot.frames must not be empty: " + shot.id());
        }
        double duration = shot.duration();
        double previousTime = Double.NEGATIVE_INFINITY;
        for (CameraFrame frame : frames) {
            Objects.requireNonNull(frame, "frame");
            double time = requireFinite(frame.time(), "frame.time");
            if (time < 0.0 || time > duration) {
                throw new IllegalArgumentException("frame.time must be within [0, duration]: " + shot.id());
            }
            if (time <= previousTime) {
                throw new IllegalArgumentException("frame.time must be strictly increasing: " + shot.id());
            }
            requireFinite(frame.x(), "frame.x");
            requireFinite(frame.y(), "frame.y");
            requireFinite(frame.z(), "frame.z");
            requireFinite(frame.yaw(), "frame.yaw");
            requireFinite(frame.pitch(), "frame.pitch");
            requireFinite(frame.roll(), "frame.roll");
            requireFinite(frame.fov(), "frame.fov");
            requireFinite(frame.targetX(), "frame.targetX");
            requireFinite(frame.targetY(), "frame.targetY");
            requireFinite(frame.targetZ(), "frame.targetZ");
            previousTime = time;
        }
        if (frames.get(0).time() != 0.0) {
            throw new IllegalArgumentException("first frame.time must be 0: " + shot.id());
        }
        double lastTime = frames.get(frames.size() - 1).time();
        if (Math.abs(lastTime - duration) > TIME_EPSILON) {
            throw new IllegalArgumentException("last frame.time must equal duration: " + shot.id());
        }

        JsonObject objects = new JsonObject();
        objects.add("position_mode", constant(anchor == null ? "absolute" : "relative"));
        if (anchor != null) {
            objects.add("position_origin", constant("uuid:" + Objects.requireNonNull(anchor.identity())));
            objects.add("position_space", constant("world"));
        }
        objects.add("position.x", animated(frames, frame -> frame.x() - (anchor == null ? 0 : anchor.originX())));
        objects.add("position.y", animated(frames, frame -> frame.y() - (anchor == null ? 0 : anchor.originY())));
        objects.add("position.z", animated(frames, frame -> frame.z() - (anchor == null ? 0 : anchor.originZ())));
        objects.add("yaw", animated(frames, CameraFrame::yaw));
        objects.add("pitch", animated(frames, CameraFrame::pitch));
        objects.add("roll", animated(frames, CameraFrame::roll));
        objects.add("fov", animated(frames, CameraFrame::fov));

        JsonObject clip = new JsonObject();
        clip.addProperty("id", shot.id());
        clip.addProperty("start_time", startTime);
        clip.addProperty("duration", duration);
        clip.add("objects", objects);
        return clip;
    }

    private static JsonObject animated(List<CameraFrame> frames, ToDoubleFunction<CameraFrame> selector) {
        JsonArray keyframes = new JsonArray();
        for (CameraFrame frame : frames) {
            JsonObject keyframe = new JsonObject();
            keyframe.addProperty("time", frame.time());
            keyframe.addProperty("value", selector.applyAsDouble(frame));
            keyframes.add(keyframe);
        }
        JsonObject object = new JsonObject();
        object.add("keyframes", keyframes);
        return object;
    }

    private static JsonObject constant(String value) {
        JsonObject object = new JsonObject();
        object.addProperty("value", value);
        return object;
    }

    private static JsonObject constant(double value) {
        JsonObject object = new JsonObject();
        object.addProperty("value", value);
        return object;
    }

    private static JsonObject letterboxTrack(double duration) {
        JsonObject objects = new JsonObject();
        objects.add("aspect_ratio", constant(LETTERBOX_ASPECT_RATIO));
        objects.add("opacity", constant(1.0));

        JsonObject clip = new JsonObject();
        clip.addProperty("start_time", 0.0);
        clip.addProperty("duration", duration);
        clip.add("objects", objects);

        JsonArray clips = new JsonArray();
        clips.add(clip);

        JsonObject track = new JsonObject();
        track.addProperty("type", "LETTERBOX");
        track.add("clips", clips);
        return track;
    }

    private static JsonObject screenLayers() {
        JsonObject layers = new JsonObject();
        layers.addProperty("hud.hotbar", false);
        layers.addProperty("hud.crosshair", false);
        layers.addProperty("hud.health", false);
        layers.addProperty("hud.experience", false);
        layers.addProperty("hud.bossbar", false);
        layers.addProperty("hud.chat", false);
        layers.addProperty("hud.scoreboard", false);
        layers.addProperty("hud.action_bar", false);
        layers.addProperty("hud.title", false);
        layers.addProperty("hud.subtitle", false);
        layers.addProperty("hud.skip_prompt", false);
        layers.addProperty("viewmodel", false);
        layers.addProperty("view_bobbing", false);
        layers.addProperty("screen_effects", false);
        layers.addProperty("player_model", true);
        return layers;
    }

    private static void requireText(String value, String label) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(label + " must not be empty");
        }
    }

    private static double requireFinite(double value, String label) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(label + " must be finite");
        }
        return value;
    }
}
