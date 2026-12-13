package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.api.CaptureMode;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

final class SceneEvents {
    private final Minecraft client = Minecraft.getInstance();
    private final CaptureSettings settings;
    private final Executor storage;
    private final Set<UUID> visited = new HashSet<>();
    private CaptureMode pending;
    private int remaining;
    private int stableTicks;
    private int sourceTicks;
    private int sleepTicks;
    private int wakeWindow;
    private long lastDay;
    private long deathStart;
    private long fadeStart;
    private int fadeDuration;
    private int fadeColor;
    private boolean fresh;
    private boolean died;
    private boolean respawnRequested;
    private boolean positionPacket;
    private boolean charging;

    SceneEvents(CaptureSettings settings, Executor storage) {
        this.settings = settings;
        this.storage = storage;
    }

    void newSave(boolean created) { fresh = created; }
    void positioned() { positionPacket = true; }
    void respawnSent() {
        if (client.player == null || !client.player.isDeadOrDying()) return;
        died = true;
        respawnRequested = client.screen instanceof DeathScreen && client.player.shouldShowDeathScreen()
                && !client.player.level().getLevelData().isHardcore();
    }
    void cancel() { pending = null; fadeDuration = 0; }
    boolean waiting() { return pending != null; }

    void change(ClientLevel previous, LocalPlayer oldPlayer, String world) {
        cancel();
        sleepTicks = wakeWindow = 0;
        charging = positionPacket = false;
        deathStart = 0;
        var level = client.level;
        var player = client.player;
        if (player == null || level == null) {
            died = respawnRequested = false;
            sourceTicks = 0;
            return;
        }
        boolean joining = previous == null || oldPlayer == null || player.connection != oldPlayer.connection;
        boolean changedDimension = !joining && !previous.dimension().equals(level.dimension());
        boolean created = joining && fresh && client.getSingleplayerServer() != null;
        fresh = false;
        boolean first = (joining || changedDimension) && markVisit(world, player, level);
        if (settings.auto) {
            if (!joining && (died || oldPlayer.isDeadOrDying())) {
                if (settings.death && respawnRequested) queue(settings.dream ? CaptureMode.DREAM : CaptureMode.RESPAWN);
            } else if (created && settings.worldIntro) {
                queue(CaptureMode.WORLD_INTRO);
            } else if (changedDimension && first && settings.dimensionIntro) {
                queue(CaptureMode.DIMENSION_INTRO);
            } else if (changedDimension && settings.travel) {
                travel();
            }
        }
        died = respawnRequested = false;
        sourceTicks = 0;
        lastDay = level.getDayTime();
    }

    private boolean markVisit(String world, LocalPlayer player, ClientLevel level) {
        String key = world + ":" + player.getUUID() + ":" + level.dimension().location();
        UUID id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        if (!visited.add(id)) return false;
        var marker = client.gameDirectory.toPath().resolve("some_cinematics/visits").resolve(id.toString());
        if (Files.exists(marker)) return false;
        storage.execute(() -> {
            try {
                Files.createDirectories(marker.getParent());
                Files.writeString(marker, "1");
            } catch (IOException error) {
                SomeCinematics.LOGGER.warn("Unable to remember dimension arrival", error);
            }
        });
        return true;
    }

    void observe(ClientLevel level, LocalPlayer player, Vec3 previous) {
        boolean positioned = positionPacket;
        positionPacket = false;
        if (!settings.auto) {
            cancel();
            died = charging = respawnRequested = false;
            deathStart = 0;
            sourceTicks = sleepTicks = wakeWindow = 0;
            return;
        }
        if (!player.isAlive()) {
            cancel();
            died = true;
            if (deathStart == 0 && settings.death && client.screen instanceof DeathScreen && !level.getLevelData().isHardcore()
                    && player.shouldShowDeathScreen()) {
                deathStart = Util.getMillis();
            }
            return;
        }
        if (died) {
            died = respawnRequested = false;
            deathStart = 0;
        }
        if (settings.sleep) {
            if (player.isSleeping()) {
                if (++sleepTicks >= 80) wakeWindow = 25;
            } else {
                sleepTicks = 0;
            }
            long time = level.getDayTime();
            if (wakeWindow > 0 && time - lastDay > 80 && Math.floorMod(time, 24000) < 100) {
                fade(CaptureMode.SLEEP);
                wakeWindow = 0;
            } else if (wakeWindow > 0 && !player.isSleeping()) wakeWindow--;
            lastDay = time;
        }
        charging = false;
        if (!settings.travel) return;
        if (sourceTicks > 0) sourceTicks--;
        var block = level.getBlockState(player.blockPosition());
        boolean gate = block.is(Blocks.NETHER_PORTAL) || block.is(Blocks.END_PORTAL) || block.is(Blocks.END_GATEWAY);
        boolean waystone = player.isUsingItem() && BuiltInRegistries.ITEM.getKey(player.getUseItem().getItem()).getNamespace().equals("waystones");
        boolean menu = client.screen != null && client.screen.getClass().getName().startsWith("net.blay09.mods.waystones.");
        if (gate || waystone || menu || BuiltInRegistries.BLOCK.getKey(block.getBlock()).getNamespace().equals("waystones")) {
            sourceTicks = 40;
            charging = waystone || gate && player.spinningEffectIntensity > 0.05F;
        }
        if (positioned && previous != null && previous.distanceToSqr(player.position()) > 9 && pending == null
                && (sourceTicks > 0 || nearWaystone(level, player.blockPosition()))) {
            sourceTicks = 0;
            travel();
        }
    }

    private static boolean nearWaystone(ClientLevel level, BlockPos center) {
        for (BlockPos block : BlockPos.betweenClosed(center.offset(-3, -1, -3), center.offset(3, 2, 3))) {
            if (level.hasChunkAt(block) && BuiltInRegistries.BLOCK.getKey(level.getBlockState(block).getBlock()).getNamespace().equals("waystones")) return true;
        }
        return false;
    }

    private void queue(CaptureMode mode) {
        pending = mode;
        remaining = 50;
        stableTicks = 0;
    }

    private void travel() {
        if (settings.movieTravel) queue(CaptureMode.TRAVEL);
        else fade(CaptureMode.TRAVEL);
    }

    CaptureMode ready(LocalPlayer player, boolean moved) {
        if (pending == null) return null;
        if (client.screen instanceof ReceivingLevelScreen || client.screen instanceof LevelLoadingScreen) return null;
        if (client.screen != null || client.getOverlay() != null || --remaining <= 0) {
            cancel();
            return null;
        }
        if (moved || !player.level().hasChunkAt(player.blockPosition()) || !player.onGround() && !player.getAbilities().flying) {
            stableTicks = 0;
            return null;
        }
        if (++stableTicks < 2) return null;
        CaptureMode result = pending;
        pending = null;
        return result;
    }

    void fade(CaptureMode mode) {
        fadeStart = Util.getMillis();
        fadeDuration = mode == CaptureMode.TRAVEL ? 350 : 700;
        fadeColor = mode == CaptureMode.SLEEP ? 0xffdca4 : mode == CaptureMode.TRAVEL ? 0x614b95 : 0x0b1016;
    }

    float deathProgress() {
        if (!settings.auto || !settings.death || deathStart == 0 || !died || !(client.screen instanceof DeathScreen)) return -1;
        float progress = Math.min(1, (Util.getMillis() - deathStart) / (settings.dream ? 1350f : 950f));
        return (1 - (1 - progress) * (1 - progress)) * (settings.reducedMotion ? 0.22f : 1);
    }

    void hud(GuiGraphics graphics) {
        if (!settings.auto || client.player == null || client.options.hideGui || !client.player.isAlive()
                || client.player.hurtTime > 0 || client.player.isOnFire() || client.player.isInLava()) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        long elapsed = Util.getMillis() - fadeStart;
        if (elapsed < fadeDuration && fadeDuration > 0) {
            double weight = 1 - (double) elapsed / fadeDuration;
            int alpha = (int) ((settings.reducedMotion ? 50 : 144) * weight * weight);
            graphics.fill(0, 0, width, height, alpha << 24 | fadeColor);
        }
        if (charging && settings.travel && client.screen == null) {
            int depth = Math.round(height * 0.065f * (client.player.isUsingItem() ? 0.6f : client.player.spinningEffectIntensity));
            graphics.fill(0, 0, width, depth, 0x99201832);
            graphics.fill(0, height - depth, width, height, 0x99201832);
        }
    }

    void loading(GuiGraphics graphics) {
        if (!settings.auto || !settings.loading) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        int margin = height / 9;
        graphics.fillGradient(0, 0, width, margin, 0xe5081019, 0x00081019);
        graphics.fillGradient(0, height - margin, width, height, 0x00081019, 0xe5081019);
        int length = width / 5;
        double phase = settings.reducedMotion ? 0 : Math.sin(Util.getMillis() / 850.0);
        int left = (int) ((width - length) * (0.5 + 0.5 * phase));
        graphics.fill(left, height - 2, left + length, height, 0xdd69dec4);
        if (settings.title && client.getSingleplayerServer() != null) {
            String name = client.getSingleplayerServer().getWorldData().getLevelName();
            graphics.drawCenteredString(client.font, Component.literal(client.font.plainSubstrByWidth(name, width - 32)), width / 2, height - 17, 0xffe8f2f0);
        }
    }
}
