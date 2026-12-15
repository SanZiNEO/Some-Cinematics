package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.generation.Take;
import com.immersivecinematics.some_cinematics.integration.ic.IcPlaybackBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;

import java.util.function.Supplier;

final class DeathSequence {
    private final Minecraft client = Minecraft.getInstance();
    private final IcPlaybackBridge playback;
    private LocalPlayer owner;
    private DeathScreen menu;
    private boolean playing, revealed;
    private int ticks, timeout;

    DeathSequence(IcPlaybackBridge playback) {
        this.playback = playback;
    }

    boolean defer(Screen screen) {
        var player = client.player;
        if (player == null || client.level == null || client.screen != null || !player.shouldShowDeathScreen()
                || client.level.getLevelData().isHardcore() || client.getOverlay() != null) return false;
        if (screen == null ? !player.isDeadOrDying() : screen.getClass() != DeathScreen.class) return false;
        if (owner == player && revealed) return false;
        if (owner != null && owner != player) return false;
        owner = player;
        if (screen instanceof DeathScreen death) menu = death;
        else if (menu == null) menu = new DeathScreen(null, false);
        return true;
    }

    boolean pending() { return owner != null && owner == client.player && !revealed; }

    int delay(DeathScreen screen) { return screen == menu && revealed ? Math.min(20, ticks) : 0; }

    void clear() {
        if (playing) {
            playback.stopImmediately();
            playback.pollEnd();
        }
        owner = null;
        menu = null;
        playing = revealed = false;
        ticks = timeout = 0;
    }

    private void reveal() {
        if (!pending() || !owner.isDeadOrDying() || client.screen != null) return;
        revealed = true;
        client.setScreen(menu);
    }

    boolean skip() {
        if (!pending() || !owner.isDeadOrDying() || client.screen != null) return false;
        SomeCinematics.LOGGER.debug("Death menu requested early after {} ticks", ticks);
        reveal();
        clear();
        return true;
    }

    boolean update(Supplier<Take> generate) {
        if (owner == null) return false;
        if (owner != client.player || client.level != owner.level() || client.screen != (revealed ? menu : null)) {
            clear();
            return false;
        }
        ticks++;
        if (!owner.isDeadOrDying()) {
            if (playing || ticks > 10) clear();
            return false;
        }
        try {
            if (!playing) {
                playback.pollEnd();
                if (!owner.shouldShowDeathScreen() || client.getOverlay() != null || playback.occupied() || playback.playing()) {
                    skip();
                    return true;
                }
                Take take = generate.get();
                timeout = ticks + (int) Math.ceil(20 * take.duration()) + 20;
                playing = playback.tryPlay(take, take.json(), client.level);
                if (!playing || !playback.bindMenu()) skip();
            } else if (!playback.playing() || playback.shouldYield() || playback.finishedNaturally() || !revealed && ticks > timeout) {
                if (!revealed) SomeCinematics.LOGGER.info("Death camera released early: ticks={}, blocked={}", ticks, playback.lostCamera());
                reveal();
                clear();
            } else if (playback.advanceMenu() && !revealed) {
                reveal();
            }
        } catch (RuntimeException error) {
            SomeCinematics.LOGGER.warn("Falling back to the original death menu", error);
            reveal();
            clear();
        }
        return true;
    }
}
