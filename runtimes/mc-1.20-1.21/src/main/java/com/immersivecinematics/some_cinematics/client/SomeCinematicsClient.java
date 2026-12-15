package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.analysis.Location;
import com.immersivecinematics.some_cinematics.generation.CameraMemory;
import com.immersivecinematics.some_cinematics.generation.CaptureIntent;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
import com.immersivecinematics.some_cinematics.generation.Director;
import com.immersivecinematics.some_cinematics.generation.DurationProfile;
import com.immersivecinematics.some_cinematics.generation.Take;
import com.immersivecinematics.some_cinematics.history.TakeStore;
import com.immersivecinematics.some_cinematics.integration.ic.GameInput;
import com.immersivecinematics.some_cinematics.integration.ic.IcCurves;
import com.immersivecinematics.some_cinematics.integration.ic.IcPlaybackBridge;
import com.immersivecinematics.some_cinematics.world.SceneSampler;
import com.immersivecinematics.some_cinematics.world.CaveBounds;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

public final class SomeCinematicsClient {
    public static final KeyMapping CAPTURE = key("capture", GLFW.GLFW_KEY_V);
    public static final KeyMapping SETTINGS = key("settings", GLFW.GLFW_KEY_K);
    public static final KeyMapping SUBJECT = key("subject", GLFW.GLFW_KEY_J);
    public static final KeyMapping LIBRARY = key("library", GLFW.GLFW_KEY_UNKNOWN);
    private static SomeCinematicsClient instance;
    private final Minecraft client = Minecraft.getInstance();
    private final IcPlaybackBridge playback = new IcPlaybackBridge(this::saveProgress);
    private final DeathSequence death = new DeathSequence(playback);
    private final CaptureSettings settings = CaptureSettings.load();
    private final TakeStore store = new TakeStore(client.gameDirectory.toPath().resolve("some_cinematics"));
    private final ExecutorService storage = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "SC history");
        thread.setDaemon(true);
        return thread;
    });
    private final SceneEvents events = new SceneEvents(settings, storage);
    private ClientLevel level;
    private LocalPlayer player;
    private String world;
    private Vec3 lastPosition;
    private int idleTicks;
    private boolean captureHeld;
    private Session session;
    private TakeStore.Entry recording;
    private Take lastTake;
    private record Command(String action, Long seed) {}
    private Command command;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.some_cinematics." + name, code, "key.categories.some_cinematics");
    }

    private record Prepared(Take take, String script) {
        Prepared(Take take) { this(take, take.json()); }
    }

    private static final class Session {
        final String id = UUID.randomUUID().toString();
        final boolean continuous;
        final boolean manual;
        final DurationProfile profile;
        final CameraMemory memory = new CameraMemory();
        CameraMemory.Atmosphere atmosphere;
        List<Location> distant = List.of();
        int surveySegment;
        CaptureRequest request;
        SceneSampler sampler;
        SurveyClient survey;
        CompletableFuture<Prepared> upcoming;
        int preparing;

        Session(CaptureRequest request, boolean manual, DurationProfile profile) {
            this.request = request;
            this.manual = manual;
            this.continuous = !manual && request.intent().mode() == CaptureMode.AFK;
            this.profile = profile;
        }

        void prepare(ClientLevel level, CaptureRequest request) {
            this.request = request;
            atmosphere = new CameraMemory.Atmosphere(level.getDayTime(), level.isRaining(), level.isThundering(),
                    level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling());
            int radius = request.radius();
            Vec3 center = new Vec3(request.x(), request.y(), request.z());
            switch (request.intent().mode()) {
                case DREAM -> radius = 0;
                case ENTITY, DUEL, GROUP, RIDE -> {
                    var subject = request.subject();
                    center = new Vec3(subject.centerX(), subject.centerY(), subject.centerZ());
                    double span = Math.max(subject.height(), Math.hypot(subject.width(), subject.depth()));
                    radius = Math.min(radius, Math.max(12, (int) Math.ceil(3 * span)));
                }
            }
            boolean landmarks = switch (request.intent().mode()) {
                case ENTITY, DUEL, GROUP, RIDE, DREAM -> false;
                default -> true;
            };
            CaptureMode mode = request.intent().mode();
            boolean wide = switch (mode) {
                case AFK, MANUAL, DIMENSION_INTRO, WORLD_INTRO, TRAVEL, TOUR, BIOME, STILL -> true;
                default -> false;
            };
            this.sampler = new SceneSampler(level, center, radius, landmarks, mode == CaptureMode.CAVE, wide,
                    request.intent().seed() ^ request.segment());
            boolean refresh = mode == CaptureMode.AFK && (surveySegment == 0 || request.segment() - surveySegment >= 10);
            if (refresh) surveySegment = request.segment();
            this.survey = new SurveyClient(level, mode, refresh);
            this.upcoming = null;
            preparing = 0;
        }

        void advance() {
            preparing++;
            if (sampler == null || !sampler.advance(1400, 2_000_000L)) return;
            if (survey.waiting() && preparing < (manual ? 80 : 48)) return;
            survey.cancel();
            var terrain = sampler.result();
            var labels = new java.util.HashMap<>(sampler.labels());
            distant = survey.resolve(labels, distant);
            List<Location> sites = distant.stream().filter(site -> !terrain.enclosed() || !site.route().isEmpty()).toList();
            CaptureRequest input = request;
            var conditions = atmosphere;
            upcoming = CompletableFuture.supplyAsync(() -> new Prepared(Director.generate(input, terrain, labels, sites,
                    profile, IcCurves::bind, memory, conditions)));
            sampler = null;
        }
    }

    private SomeCinematicsClient() {}

    public static void init() {
        if (instance == null) instance = new SomeCinematicsClient();
        SomeCinematics.LOGGER.info("Some Cinematics client ready with IC 0.4.0 playback adapter");
    }

    public static <Source> void registerCommands(CommandDispatcher<Source> dispatcher) {
        var root = LiteralArgumentBuilder.<Source>literal("sc").executes(context -> issue("settings"));
        root.then(LiteralArgumentBuilder.<Source>literal("shot").executes(context -> issue("entity"))
                .then(LiteralArgumentBuilder.<Source>literal("@s").executes(context -> issue("manual"))));
        for (String action : List.of("again", "stop", "library", "group", "duel", "ride", "tour", "world_intro", "dimension_intro")) {
            root.then(LiteralArgumentBuilder.<Source>literal(action).executes(context -> issue(action)));
        }
        var preview = LiteralArgumentBuilder.<Source>literal("preview").executes(context -> issue("dimension_intro"));
        for (String name : List.of("dimension", "dimension_intro", "world_intro", "tour", "biome", "edge", "structure",
                "building", "mountain", "valley", "water", "river", "shore", "lake", "portrait", "travel", "afk", "still", "cave", "light")) {
            String action = name.equals("dimension") ? "dimension_intro" : name;
            preview.then(LiteralArgumentBuilder.<Source>literal(name).executes(context -> issue(action))
                    .then(RequiredArgumentBuilder.<Source, Long>argument("seed", LongArgumentType.longArg())
                            .executes(context -> issue(action, LongArgumentType.getLong(context, "seed")))));
        }
        root.then(preview);
        dispatcher.register(root);
    }

    private static int issue(String action) { return issue(action, null); }

    private static int issue(String action, Long seed) {
        if (instance == null) return 0;
        instance.interrupt();
        instance.command = new Command(action, seed);
        return 1;
    }

    public static void tick() {
        if (instance == null) return;
        try {
            instance.update();
        } catch (RuntimeException error) {
            SomeCinematics.LOGGER.error("Failed to prepare local take", error);
            instance.interrupt();
            instance.message("failed");
        }
    }

    public static void onActivity() {
        if (instance == null || instance.death.pending()) return;
        instance.events.cancel();
        instance.command = null;
        instance.interrupt("input");
    }

    public static void newSave(boolean created) {
        if (instance != null) instance.events.newSave(created);
    }

    public static void positioned() {
        if (instance != null) instance.events.positioned();
    }

    public static void respawnSent() {
        if (instance != null) instance.events.respawnSent();
    }

    public static boolean requestRivalReveal(UUID subject) {
        if (subject == null || instance == null || !instance.client.isSameThread() || !instance.settings.auto
                || !instance.settings.rival || instance.events.waiting() || instance.session != null
                || instance.client.screen != null || instance.client.getOverlay() != null || instance.client.isPaused()
                || instance.player == null || instance.lastPosition == null || GameInput.held(instance.client)) return false;
        instance.start(CaptureMode.DUEL, false, subject, "");
        return instance.session != null;
    }

    public static void endRivalReveal() {
        if (instance != null && instance.client.isSameThread() && instance.session != null && !instance.session.manual
                && instance.session.request.intent().mode() == CaptureMode.DUEL) instance.interrupt();
    }

    public static boolean deferDeathMenu(Screen screen) {
        return instance != null && instance.client.isSameThread() && instance.settings.auto && instance.settings.death
                && instance.death.defer(screen);
    }

    public static int deathDelay(DeathScreen screen) {
        return instance == null ? 0 : instance.death.delay(screen);
    }

    public static boolean skipDeath(long window) {
        return instance != null && window == instance.client.getWindow().getWindow() && instance.death.skip();
    }

    public static void loading(GuiGraphics graphics) {
        if (instance != null) instance.events.loading(graphics);
    }

    public static void hud(GuiGraphics graphics) {
        if (instance != null && !instance.playback.occupied()) instance.events.hud(graphics);
    }

    public static void afterFrame() {
        if (instance == null || instance.session == null) return;
        try {
            if (instance.playback.lostCamera()) {
                if (instance.session.continuous && instance.playback.skipBlocked(instance.session.memory)) return;
                instance.interrupt("lost_camera");
                return;
            }
            if (!instance.session.continuous || !instance.playback.finishedNaturally()) return;
            instance.finishRecording();
            if (instance.session == null) return;
            if (instance.level != instance.client.level || instance.player != instance.client.player
                    || instance.client.screen != null || instance.client.isPaused() || instance.unsafe(CaptureMode.AFK)) {
                instance.interrupt();
                return;
            }
            instance.playReady();
        } catch (RuntimeException problem) {
            SomeCinematics.LOGGER.warn("Unable to continue idle photography", problem);
            instance.interrupt();
        }
    }

    private void interrupt() {
        interrupt("unspecified");
    }

    private void interrupt(String reason) {
        if (session != null) {
            SomeCinematics.LOGGER.info("SC interrupt reason={} mode={} segment={} playing={}",
                    reason, session.request.intent().mode(), session.request.segment(), playback.playing());
        }
        idleTicks = 0;
        if (session == null) return;
        if (session.survey != null) session.survey.cancel();
        if (session.upcoming != null) session.upcoming.cancel(false);
        session = null;
        playback.stopImmediately();
    }

    private void update() {
        boolean shoot = CAPTURE.consumeClick();
        boolean point = SUBJECT.consumeClick();
        boolean pressed = (shoot || point) && !captureHeld;
        captureHeld = CAPTURE.isDown() || SUBJECT.isDown();
        boolean configure = SETTINGS.consumeClick();
        boolean library = LIBRARY.consumeClick();
        String action = command == null ? null : command.action();
        Long seed = command == null ? null : command.seed();
        command = null;
        if (client.level != level || client.player != player) {
            interrupt("world_or_player_changed");
            death.clear();
            world = client.level == null ? null : worldKey();
            events.change(level, player, world);
            player = client.player;
            level = client.level;
            lastPosition = null;
            lastTake = null;
            action = null;
        }
        if (player == null || level == null) return;
        if (death.pending() && session != null) interrupt("death");
        if (death.update(() -> transition(CaptureMode.DEATH))) return;
        finishRecording();
        boolean remote = playback.away();
        CaptureMode arrival = null;
        if (remote) {
            lastPosition = null;
        } else {
            events.observe(level, player, lastPosition);
            boolean moved = lastPosition != null && lastPosition.distanceToSqr(player.position()) > 0.0001;
            lastPosition = player.position();
            arrival = events.ready(player, moved);
        }
        if (client.screen != null || client.getOverlay() != null || !player.isAlive()) {
            interrupt(player.isAlive() ? "screen" : "death");
            return;
        }
        if (GameInput.focused(client) && (configure || library || pressed || action != null)) {
            events.cancel();
            boolean stop = session != null || playback.playing();
            interrupt();
            if (configure || "settings".equals(action)) openSettings();
            else if (library || "library".equals(action)) openHistory();
            else if (pressed && !stop) manual(point ? CaptureMode.ENTITY : CaptureMode.MANUAL);
            else if ("again".equals(action)) again();
            else if (action != null && !action.equals("stop")) start(CaptureMode.valueOf(action.toUpperCase(Locale.ROOT)), true, null, "", seed);
            return;
        }
        if (arrival != null || events.waiting()) {
            idleTicks = 0;
            if (client.isPaused() || playback.occupied() || danger() || GameInput.held(client)) events.cancel();
            else if (arrival == CaptureMode.RESPAWN || arrival == CaptureMode.DREAM) {
                if (!unsafe(arrival)) {
                    try {
                        Take take = transition(arrival);
                        session = new Session(take.request(), false, settings.durationProfile());
                        session.upcoming = CompletableFuture.completedFuture(new Prepared(take));
                        playReady();
                    } catch (Director.NoSubject unavailable) {
                        interrupt("no_respawn_path");
                    }
                }
            }
            else if (arrival != null) start(arrival, false, null, "");
            return;
        }
        if (session == null && (!settings.auto || !settings.idle)) return;
        CaptureMode mode = session == null ? CaptureMode.AFK : session.request.intent().mode();
        boolean paused = client.isPaused();
        boolean yield = playback.shouldYield();
        boolean occupied = !playback.playing() && playback.occupied();
        boolean active = remote ? GameInput.held(client) || player.hurtTime > 0 : activePlayer(mode);
        boolean danger = !remote && (session != null || idleTicks % 10 == 0) && danger();
        boolean invalid = !remote && recording != null && !validSubject(recording.take());
        if (paused || yield || occupied || active || danger || invalid) {
            interrupt("input=" + GameInput.held(client) + " paused=" + paused + " yield=" + yield
                    + " occupied=" + occupied + " active=" + active + " danger=" + danger + " invalid=" + invalid);
            return;
        }
        if (session == null) {
            if (!playback.playing() && ++idleTicks >= settings.idleSeconds * 20) start(CaptureMode.AFK, false, null, "");
            return;
        }
        if (!remote) session.advance();
        int deadline = mode == CaptureMode.DIMENSION_INTRO || mode == CaptureMode.WORLD_INTRO ? 65 : 25;
        if (!session.manual && !session.continuous && !playback.playing() && session.preparing > deadline) interrupt();
        else playReady();
    }

    private void finishRecording() {
        IcPlaybackBridge.Result finished = playback.pollEnd();
        if (finished == null) return;
        saveProgress(finished.seconds());
        if (!finished.completed() || session == null || !session.continuous
                || session.upcoming == null && session.sampler == null) interrupt(finished.completed() ? "complete" : "playback_ended");
    }

    private void saveProgress(double seconds) {
        if (recording == null) return;
        save(recording.finish(seconds, playback.finishedNaturally() || seconds >= recording.take().duration()));
        recording = null;
    }

    private void playReady() {
        if (playback.playing() || session.upcoming == null || !session.upcoming.isDone()) return;
        Prepared ready;
        try {
            ready = session.upcoming.join();
        } catch (CompletionException failure) {
            if (!(failure.getCause() instanceof Director.NoSubject)) throw failure;
            var mode = session.request.intent().mode();
            if (!session.manual) {
                interrupt();
                return;
            }
            if (mode == CaptureMode.STRUCTURE && !session.survey.supported()) message("remote_structure");
            else if (session.survey.supported()) message("no_survey_scene");
            else player.displayClientMessage(Component.translatable("some_cinematics.no_scene",
                    Component.translatable("some_cinematics.mode." + mode.name().toLowerCase(Locale.ROOT)), session.request.radius()), true);
            interrupt();
            return;
        }
        session.upcoming = null;
        Take take = ready.take();
        if (!validSubject(take) || !playback.tryPlay(take, ready.script(), level) || !playback.started()) {
            if (session.manual) message("failed");
            interrupt();
            return;
        }
        lastTake = take;
        recording = new TakeStore.Entry(session.id, System.currentTimeMillis(), 0, false, take, worldName(), level.getDayTime(), "playing");
        save(recording);
        if (session.continuous) {
            var nearby = Subjects.resolve(player, CaptureMode.AFK, take.request().radius(), null);
            session.prepare(level, take.request().next(take.recentShots(), take.exitMotion(), nearby));
        }
    }

    private boolean validSubject(Take take) {
        var request = take.request();
        var subject = request.subject();
        if (subject == null || subject.identity() == null) return true;
        if ((request.intent().mode() == CaptureMode.AFK || request.intent().mode() == CaptureMode.MANUAL)
                && take.shots().stream().noneMatch(shot -> shot.family().startsWith("life_"))) return true;
        if (request.intent().mode() == CaptureMode.RIDE) return Subjects.passenger(player) && player.getVehicle().getUUID().equals(subject.identity());
        var entity = Subjects.find(player, subject.identity(), request.radius());
        return entity != null;
    }

    private boolean unsafe(CaptureMode mode) {
        return activePlayer(mode) || danger() || client.isPaused() && client.screen != null;
    }

    private boolean activePlayer(CaptureMode mode) {
        if (mode == CaptureMode.RIDE ? !Subjects.passenger(player) : player.isPassenger()) return true;
        if (!player.isAlive() || player.isSleeping() || player.isUsingItem() || player.isFallFlying()
                || player.isOnFire() || player.isInLava() || player.hurtTime > 0) return true;
        if (!isIntro(mode) && (player.fallDistance > 1 || player.getAirSupply() < player.getMaxAirSupply())) return true;
        return GameInput.held(client);
    }

    private boolean danger() {
        if (player.isCreative() || player.isSpectator()) return false;
        return !level.getEntities(player, player.getBoundingBox().inflate(9), entity ->
                entity instanceof Mob mob && mob.isAlive() && mob.getTarget() == player).isEmpty();
    }

    private static boolean isIntro(CaptureMode mode) {
        return mode == CaptureMode.WORLD_INTRO || mode == CaptureMode.DIMENSION_INTRO || mode == CaptureMode.TRAVEL;
    }

    private String worldKey() {
        var server = client.getSingleplayerServer();
        String key = server != null ? server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString()
                : client.getCurrentServer() != null ? client.getCurrentServer().ip : "local";
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private String worldName() {
        var server = client.getSingleplayerServer();
        if (server != null) return server.getWorldData().getLevelName();
        var remote = client.getCurrentServer();
        return remote != null && !remote.name.equals(remote.ip) ? remote.name : HistoryRow.shortWorld(world);
    }

    private void manual(CaptureMode mode) { start(mode, true, null, ""); }

    private Take transition(CaptureMode mode) {
        var bed = mode == CaptureMode.DREAM ? Subjects.resolve(player, mode, settings.radius, null) : null;
        if (mode == CaptureMode.DREAM && bed == null) mode = CaptureMode.RESPAWN;
        boolean departure = mode == CaptureMode.DEATH;
        double aspect = Math.max(1, client.getWindow().getWidth()) / (double) Math.max(1, client.getWindow().getHeight());
        var request = new CaptureRequest(new CaptureIntent(mode, ThreadLocalRandom.current().nextLong()), world,
                level.dimension().location().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot(),
                player.getXRot(), player.getEyeHeight(), aspect, settings.preference, settings.reducedMotion, false,
                1, "", settings.radius, bed, null, null, client.options.fov().get());
        return Director.generate(request, SceneSampler.transition(level, player.blockPosition(), !departure),
                java.util.Map.of(), List.of(), settings.durationProfile(), IcCurves::bind);
    }

    private void again() {
        if (lastTake == null) {
            manual(CaptureMode.MANUAL);
            return;
        }
        var subject = lastTake.request().subject();
        start(lastTake.request().intent().mode(), true, subject == null ? null : subject.identity(), lastTake.recentShots());
    }

    private void start(CaptureMode mode, boolean manual, UUID identity, String previous) {
        start(mode, manual, identity, previous, null);
    }

    private void start(CaptureMode mode, boolean manual, UUID identity, String previous, Long previewSeed) {
        idleTicks = 0;
        if (mode == CaptureMode.RIDE && player != null && !Subjects.passenger(player)) {
            message("passenger");
            return;
        }
        if (client.player != player || client.level != level || player == null || playback.occupied() || playback.playing() || unsafe(mode)) {
            if (manual) message("busy");
            return;
        }
        if (level.dimensionType().hasCeiling() && !CaveBounds.of(level).contains(player.getEyeY())) {
            if (manual) message("outside_cave");
            return;
        }
        var subject = Subjects.resolve(player, mode, settings.radius, identity);
        if (subject == null && (mode == CaptureMode.ENTITY || mode == CaptureMode.DUEL || mode == CaptureMode.RIDE)) {
            if (manual) message("no_target");
            return;
        }
        Long requested = previewSeed == null ? settings.lockedSeed : previewSeed;
        long seed = requested == null ? ThreadLocalRandom.current().nextLong() : requested;
        double aspect = Math.max(1, client.getWindow().getWidth()) / (double) Math.max(1, client.getWindow().getHeight());
        String title = !settings.title ? null : switch (mode) {
            case WORLD_INTRO -> worldName();
            case DIMENSION_INTRO -> dimensionName();
            case BIOME, EDGE, STRUCTURE, BUILDING, MOUNTAIN, VALLEY, TOUR, CAVE, STILL -> "";
            default -> null;
        };
        int radius = !manual && mode == CaptureMode.TRAVEL ? Math.min(36, settings.radius) : settings.radius;
        CaptureRequest request = new CaptureRequest(new CaptureIntent(mode, seed), world, level.dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(), Math.IEEEremainder(player.getYRot(), 360), player.getXRot(), player.getEyeHeight(),
                aspect, settings.preference, settings.reducedMotion, settings.letterbox, 1, previous, radius, subject, title, null);
        session = new Session(request, manual, settings.durationProfile());
        session.prepare(level, request);
        if (manual) message("preparing");
    }

    private String dimensionName() {
        var dimension = level.dimension().location();
        String key = "dimension." + dimension.getNamespace() + "." + dimension.getPath();
        if (net.minecraft.client.resources.language.I18n.exists(key)) return Component.translatable(key).getString();
        return dimension.getPath().replace('_', ' ');
    }

    private void revisit(Take take, HistoryScreen.Action action) {
        CaptureRequest request = take.request();
        if (player == null || client.player != player || client.level != level || !world.equals(request.world())
                || !level.dimension().location().toString().equals(request.dimension())
                || player.distanceToSqr(request.x(), request.y(), request.z()) > 16) {
            message("return");
            return;
        }
        if (playback.occupied() || playback.playing() || unsafe(request.intent().mode()) || !validSubject(take)) {
            message("busy");
            return;
        }
        session = new Session(request, true, settings.durationProfile());
        if (action == HistoryScreen.Action.REPLAY) session.upcoming = CompletableFuture.supplyAsync(() -> new Prepared(take));
        else session.prepare(level, action == HistoryScreen.Action.RETAKE ? request : request.withSeed(ThreadLocalRandom.current().nextLong()));
    }

    private void openSettings() {
        client.setScreen(new SettingsScreen(settings, this::manual, this::openHistory));
    }

    private void openHistory() {
        client.setScreen(new HistoryScreen(store, storage, settings, this::revisit, this::openSettings, world));
    }

    private void save(TakeStore.Entry entry) {
        storage.execute(() -> {
            try {
                store.put(entry);
            } catch (Exception error) {
                SomeCinematics.LOGGER.error("Unable to save take", error);
            }
        });
    }

    private void message(String key) {
        if (player != null) player.displayClientMessage(Component.translatable("some_cinematics." + key), true);
    }
}
