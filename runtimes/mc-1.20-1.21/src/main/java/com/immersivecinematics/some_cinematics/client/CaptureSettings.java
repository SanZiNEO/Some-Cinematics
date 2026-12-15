package com.immersivecinematics.some_cinematics.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.LongSerializationPolicy;
import com.google.gson.JsonParser;
import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
import com.immersivecinematics.some_cinematics.generation.DurationProfile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;

public final class CaptureSettings {

    private static final Gson GSON = new GsonBuilder().setLongSerializationPolicy(LongSerializationPolicy.STRING).setPrettyPrinting().create();

    public boolean auto = true;
    public boolean idle = true;
    public boolean worldIntro = true;
    public boolean dimensionIntro = true;
    public boolean travel = true;
    public boolean movieTravel = false;
    public boolean death = true;
    public boolean respawn = true;
    public boolean dream = false;
    public boolean sleep = false;
    public boolean rival = false;
    public boolean title = true;
    public int radius = 48;
    public boolean reducedMotion = false;
    public boolean letterbox = false;
    public int idleSeconds = 45;
    public int introSeconds = 90;
    public int travelSeconds = 18;
    public int tourSeconds = 45;
    private int timingVersion = 1;
    public int deathSeconds = (int) DurationProfile.DEFAULT.deathSeconds();
    public double respawnSeconds = DurationProfile.DEFAULT.respawnSeconds();
    public int afkSegmentSeconds = 30;
    public int sceneSeconds = 15;
    public CaptureRequest.Preference preference = CaptureRequest.Preference.BALANCED;
    public Long lockedSeed = null;

    public static CaptureSettings load() {
        Path path = settingsPath();
        if (path == null || !Files.isRegularFile(path)) {
            return new CaptureSettings();
        }
        try {
            var json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            CaptureSettings settings = GSON.fromJson(json, CaptureSettings.class);
            if (!json.has("respawn")) settings.respawn = settings.death;
            if (!json.has("timingVersion")) {
                if (settings.deathSeconds == 12) settings.deathSeconds = (int) DurationProfile.DEFAULT.deathSeconds();
                if (settings.respawnSeconds == 6) settings.respawnSeconds = DurationProfile.DEFAULT.respawnSeconds();
            }
            settings.normalize();
            return settings;
        } catch (Exception exception) {
            SomeCinematics.LOGGER.warn("Failed to load Some Cinematics settings from {}", path, exception);
            return new CaptureSettings();
        }
    }

    public void save() {
        Path path = settingsPath();
        if (path == null) {
            return;
        }
        try {
            normalize();
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            SomeCinematics.LOGGER.warn("Failed to save Some Cinematics settings to {}", path, exception);
        }
    }

    private void normalize() {
        radius = Math.max(24, Math.min(96, radius));
        idleSeconds = Math.max(5, Math.min(3600, idleSeconds));
        introSeconds = introSeconds == 0 ? 90 : Math.max(60, Math.min(120, introSeconds));
        travelSeconds = travelSeconds == 0 ? 18 : Math.max(8, Math.min(40, travelSeconds));
        tourSeconds = tourSeconds == 0 ? 45 : Math.max(20, Math.min(90, tourSeconds));
        deathSeconds = deathSeconds == 0 ? (int) DurationProfile.DEFAULT.deathSeconds() : Math.max(1, Math.min(15, deathSeconds));
        respawnSeconds = respawnSeconds == 0 || !Double.isFinite(respawnSeconds) ? DurationProfile.DEFAULT.respawnSeconds()
                : Math.round(Math.max(1, Math.min(8, respawnSeconds)) * 10) / 10.0;
        afkSegmentSeconds = afkSegmentSeconds == 0 ? 30 : Math.max(15, Math.min(60, afkSegmentSeconds));
        sceneSeconds = sceneSeconds == 0 ? 15 : Math.max(8, Math.min(30, sceneSeconds));
        if (preference == null) {
            preference = CaptureRequest.Preference.BALANCED;
        }
    }

    public DurationProfile durationProfile() {
        return new DurationProfile(introSeconds, travelSeconds, tourSeconds, deathSeconds,
                respawnSeconds, afkSegmentSeconds, sceneSeconds);
    }

    private static Path settingsPath() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gameDirectory == null) {
            SomeCinematics.LOGGER.warn("Cannot resolve the Minecraft game directory for Some Cinematics settings");
            return null;
        }
        return minecraft.gameDirectory.toPath().resolve("config/some_cinematics.json");
    }
}
