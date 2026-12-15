package com.immersivecinematics.some_cinematics.generation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.immersivecinematics.some_cinematics.api.CaptureMode;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

public final class IcScriptWriter {
    public static final String DEATH_MENU_EVENT = "some_cinematics:show_death_screen";
    public static final String DEATH_MENU_CLIP = "sc_death_menu";

    private static final Pattern SCRIPT_ID = Pattern.compile("^[a-zA-Z0-9_]{1,32}$");
    private static final Pattern SHOT_ID = Pattern.compile("^[A-Za-z0-9_]{1,64}$");
    private static final double LETTERBOX_ASPECT_RATIO = 2.12;
    private static final double TIME_EPSILON = 1.0e-9;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private IcScriptWriter() {
    }

    public static String write(String scriptId, String name, List<Shot> shots, CaptureRequest request) {
        String title = request.title();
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
        JsonArray paths = new JsonArray();
        Set<String> shotIds = new HashSet<>();
        double startTime = 0.0;
        Shot previousShot = null;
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
            cameraClips.add(cameraClip(shot, startTime, request, paths, previousShot));
            previousShot = shot;
            startTime += duration;
        }
        if (!Double.isFinite(startTime)) {
            throw new IllegalArgumentException("total duration must be finite");
        }

        JsonObject meta = new JsonObject();
        meta.addProperty("id", scriptId);
        meta.addProperty("name", name);
        meta.addProperty("listener", "camera");
        meta.addProperty("play_mode", "interruptible");
        meta.addProperty("interruptible", true);
        meta.addProperty("skippable", false);
        boolean death = request.intent().mode() == CaptureMode.DEATH;
        meta.addProperty("hold_at_end", death);
        meta.addProperty("block_keyboard", false);
        meta.addProperty("block_mouse", false);
        meta.addProperty("block_mob_ai", !death && request.intent().mode() != CaptureMode.RESPAWN && request.intent().mode() != CaptureMode.DREAM);
        meta.addProperty("pause_when_game_paused", true);
        meta.add("screen_layers", screenLayers());

        JsonObject cameraTrack = new JsonObject();
        cameraTrack.addProperty("type", "CAMERA");
        cameraTrack.add("clips", cameraClips);

        JsonArray tracks = new JsonArray();
        tracks.add(cameraTrack);
        if (death) tracks.add(deathMenu(startTime));
        if (request.letterbox()) {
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
        if (!paths.isEmpty()) root.add("paths", paths);
        return GSON.toJson(root);
    }

    private static JsonObject deathMenu(double duration) {
        var value = new JsonObject();
        value.addProperty("event_type", DEATH_MENU_EVENT);
        var key = new JsonObject();
        key.addProperty("time", duration - Math.min(0.2, duration * 0.07));
        key.add("value", value);
        var keys = new JsonArray();
        keys.add(key);
        var events = new JsonObject();
        events.add("keyframes", keys);
        var objects = new JsonObject();
        objects.add("mod_event", events);
        var clip = new JsonObject();
        clip.addProperty("id", DEATH_MENU_CLIP);
        clip.addProperty("start_time", 0);
        clip.addProperty("duration", duration);
        clip.add("objects", objects);
        var clips = new JsonArray();
        clips.add(clip);
        var track = new JsonObject();
        track.addProperty("type", "MOD_EVENT");
        track.add("clips", clips);
        return track;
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

    private static JsonObject cameraClip(Shot shot, double startTime, CaptureRequest request, JsonArray paths, Shot previous) {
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
        var rig = shot.rig();
        var subject = request.subject();
        Shot.Source origin = rig.origin();
        boolean relative = origin != Shot.Source.WORLD;
        objects.add("position_mode", constant(relative ? "relative" : "absolute"));
        if (relative) {
            if (origin != Shot.Source.ACTIVATION) objects.add("position_origin", constant(selector(origin, request)));
            objects.add("position_space", constant("world"));
        }
        double baseX = !relative ? 0 : origin == Shot.Source.ENTITY ? subject.originX() : request.x();
        double baseY = !relative ? 0 : origin == Shot.Source.ENTITY ? subject.originY() : request.y();
        double baseZ = !relative ? 0 : origin == Shot.Source.ENTITY ? subject.originZ() : request.z();
        List<CameraFrame> positions = List.of(frames.get(0), lastTimeFrame(frames));
        if (rig.geometry() != null) {
            JsonObject binding = new JsonObject();
            binding.addProperty("id", "rail_" + paths.size());
            binding.addProperty("clip", shot.id());
            binding.addProperty("from", 0);
            binding.addProperty("to", duration);
            binding.add("geometry", rig.geometry());
            if (rig.timing() != null) binding.add("timing", rig.timing());
            paths.add(binding);
        }
        objects.add("position.x", animated(positions, frame -> frame.x() - baseX));
        objects.add("position.y", animated(positions, frame -> frame.y() - baseY));
        objects.add("position.z", animated(positions, frame -> frame.z() - baseZ));
        if (rig.focus() == Shot.Source.MANUAL) {
            objects.add("yaw", channel(frames, CameraFrame::yaw));
            objects.add("pitch", channel(frames, CameraFrame::pitch));
        } else if (rig.focus() == Shot.Source.TANGENT || rig.focus() == Shot.Source.REVERSE) {
            objects.add("orient", constant("tangent"));
            if (rig.focus() == Shot.Source.REVERSE) objects.add("yaw_offset", constant(180));
            objects.add("pitch_offset", channel(frames, CameraFrame::pitch));
        } else if (rig.focus() == Shot.Source.ACTIVATION) {
            objects.add("look_at", constant("player"));
            objects.add("look_at_offset.space", constant("world"));
            objects.add("look_at_offset.x", channel(frames, frame -> frame.targetX() - request.x()));
            objects.add("look_at_offset.y", channel(frames, frame -> frame.targetY() - request.y()));
            objects.add("look_at_offset.z", channel(frames, frame -> frame.targetZ() - request.z()));
        } else if (rig.focus() == Shot.Source.WORLD) {
            objects.add("look_at", constant("coordinate"));
            objects.add("look_at_target_x", channel(frames, CameraFrame::targetX));
            objects.add("look_at_target_y", channel(frames, CameraFrame::targetY));
            objects.add("look_at_target_z", channel(frames, CameraFrame::targetZ));
        } else {
            boolean player = rig.focus() == Shot.Source.PLAYER;
            double height = player ? request.eyeHeight() / 0.9 : subject.height();
            double part = player ? 72 : 50;
            double foot = player ? request.y() : subject.originY();
            double centerX = player ? request.x() : subject.originX();
            double centerZ = player ? request.z() : subject.originZ();
            objects.add("look_at", constant("entity"));
            objects.add("look_at_selector", constant(selector(rig.focus(), request)));
            objects.add("look_at_part.y", constant(part));
            objects.add("look_at_offset.x", channel(frames, frame -> frame.targetX() - centerX));
            objects.add("look_at_offset.y", channel(frames, frame -> frame.targetY() - foot - height * part / 100));
            objects.add("look_at_offset.z", channel(frames, frame -> frame.targetZ() - centerZ));
            if (origin != rig.focus() && (previous == null || previous.rig().origin() != origin || previous.rig().focus() != rig.focus())) {
                JsonObject inertia = new JsonObject();
                inertia.addProperty("type", "inertia");
                inertia.addProperty("stiffness", origin == Shot.Source.PLAYER ? 95 : 125);
                inertia.addProperty("damping", 1.0);
                JsonObject motion = new JsonObject();
                motion.add("value", inertia);
                objects.add("motion_yaw", motion);
                objects.add("motion_pitch", motion);
            }
        }
        objects.add("roll", channel(frames, CameraFrame::roll));
        objects.add("fov", channel(frames, CameraFrame::fov));

        JsonObject clip = new JsonObject();
        clip.addProperty("id", shot.id());
        clip.addProperty("start_time", startTime);
        clip.addProperty("duration", duration);
        clip.add("objects", objects);
        return clip;
    }

    private static String selector(Shot.Source source, CaptureRequest request) {
        return source == Shot.Source.PLAYER ? "@s" : "uuid:" + Objects.requireNonNull(request.subject().identity());
    }

    private static CameraFrame lastTimeFrame(List<CameraFrame> frames) {
        return frames.get(frames.size() - 1);
    }

    private static JsonObject channel(List<CameraFrame> frames, ToDoubleFunction<CameraFrame> selector) {
        double first = selector.applyAsDouble(frames.get(0));
        double last = selector.applyAsDouble(lastTimeFrame(frames));
        double duration = lastTimeFrame(frames).time();
        for (CameraFrame frame : frames) {
            double interpolated = first + (last - first) * frame.time() / duration;
            if (Math.abs(selector.applyAsDouble(frame) - interpolated) > 0.0001) return animated(frames, selector);
        }
        return Math.abs(first - last) < 0.0001 ? constant(first) : animated(List.of(frames.get(0), lastTimeFrame(frames)), selector);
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
