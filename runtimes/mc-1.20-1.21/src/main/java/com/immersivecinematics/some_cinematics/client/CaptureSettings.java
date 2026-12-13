package com.immersivecinematics.some_cinematics.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.LongSerializationPolicy;
import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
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
    public boolean dream = false;
    public boolean sleep = false;
    public boolean rival = false;
    public boolean loading = true;
    public boolean title = true;
    public int radius = 48;
    public boolean reducedMotion = false;
    public boolean letterbox = false;
    public int idleSeconds = 45;
    public CaptureRequest.Preference preference = CaptureRequest.Preference.BALANCED;
    public Long lockedSeed = null;

    public static CaptureSettings load() {
        Path path = settingsPath();
        if (path == null || !Files.isRegularFile(path)) {
            return new CaptureSettings();
        }
        try {
            CaptureSettings settings = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), CaptureSettings.class);
            if (settings == null) {
                return new CaptureSettings();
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
        if (preference == null) {
            preference = CaptureRequest.Preference.BALANCED;
        }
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
