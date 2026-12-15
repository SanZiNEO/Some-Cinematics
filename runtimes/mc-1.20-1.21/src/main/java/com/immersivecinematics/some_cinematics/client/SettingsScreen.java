package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

public final class SettingsScreen extends FrostedScreen {
    private enum Page { CAPTURE, PREFERENCES, AUTO, CAMERA, TIMING }
    private final CaptureSettings settings;
    private final Consumer<CaptureMode> capture;
    private final Runnable history;
    private Page page = Page.CAPTURE;
    private int left, top, span, rowHeight, cursor, footer;
    private EditBox idleEdit, radiusEdit, seedEdit;
    private EditBox introEdit, travelEdit, tourEdit, deathEdit, respawnEdit, afkEdit, sceneEdit;
    private Component error;

    public SettingsScreen(CaptureSettings settings, Consumer<CaptureMode> capture, Runnable history) {
        super(SettingsLabels.text("title"));
        this.settings = settings;
        this.capture = capture;
        this.history = history;
    }

    @Override protected void init() {
        span = Math.min(370, width - 32);
        left = (width - span) / 2;
        int panelHeight = Math.min(270, height - 12);
        top = (height - panelHeight) / 2;
        footer = top + panelHeight - 24;
        cursor = top + 50;
        int rows = switch (page) {
            case AUTO -> 6;
            case TIMING -> 7;
            case CAMERA -> 4;
            default -> 5;
        };
        rowHeight = Math.min(36, (footer - cursor - 17) / rows);
        int tab = span / 4;
        action(left, top + 22, tab, 21, SettingsLabels.text("page.capture"), Style.TAB, () -> page == Page.CAPTURE, () -> show(Page.CAPTURE));
        action(left + tab, top + 22, tab, 21, SettingsLabels.text("library"), Style.TAB, () -> false, () -> {
            if (apply()) history.run();
        });
        action(left + 2 * tab, top + 22, tab, 21, SettingsLabels.text("page.auto"), Style.TAB, () -> page == Page.AUTO, () -> show(Page.AUTO));
        action(left + 3 * tab, top + 22, span - 3 * tab, 21, SettingsLabels.text("preferences"), Style.TAB,
                () -> page == Page.PREFERENCES || page == Page.CAMERA || page == Page.TIMING, () -> show(Page.PREFERENCES));
        switch (page) {
            case CAPTURE -> home();
            case PREFERENCES -> {
                link("advanced", Page.CAMERA);
                link("timing", Page.TIMING);
                toggle("reduced", () -> settings.reducedMotion, value -> settings.reducedMotion = value);
                toggle("letterbox", () -> settings.letterbox, value -> settings.letterbox = value);
                toggle("auto.title", () -> settings.title, value -> settings.title = value);
            }
            case AUTO -> automatic();
            case CAMERA -> camera();
            case TIMING -> timing();
        }
        action(left + span - 68, footer, 68, 19, SettingsLabels.text("done"), Style.TEXT, () -> false, this::closeMenu);
        if (page == Page.CAMERA || page == Page.TIMING) {
            action(left, footer, 64, 19, Component.translatable("gui.back"), Style.TEXT, () -> false, this::onClose);
        }
    }

    private void home() {
        pair(CaptureMode.MANUAL, CaptureMode.ENTITY);
        pair(CaptureMode.TOUR, CaptureMode.LIGHT);
        pair(CaptureMode.GROUP, CaptureMode.DUEL);
        pair(CaptureMode.RIDE, CaptureMode.CAVE);
        pair(CaptureMode.WORLD_INTRO, CaptureMode.DIMENSION_INTRO);
    }

    private void pair(CaptureMode first, CaptureMode second) {
        int half = (span - 6) / 2;
        shot(first, left, half);
        shot(second, left + half + 6, half);
        cursor += rowHeight;
    }

    private void shot(CaptureMode mode, int start, int size) {
        var label = SettingsLabels.mode(mode).copy();
        boolean primary = mode == CaptureMode.MANUAL || mode == CaptureMode.ENTITY;
        var key = mode == CaptureMode.MANUAL ? SomeCinematicsClient.CAPTURE : SomeCinematicsClient.SUBJECT;
        if (primary && !key.isUnbound()) label.append("  ").append(key.getTranslatedKeyMessage());
        var button = action(start, cursor, size, rowHeight - 3, label, primary ? Style.MAIN : Style.TILE, () -> false, () -> {
            if (!apply()) return;
            minecraft.setScreen(null);
            capture.accept(mode);
        });
        if (minecraft.player == null) { button.active = false; return; }
        String reason = null;
        if (mode == CaptureMode.RIDE && !Subjects.passenger(minecraft.player)) reason = "passenger";
        else if (mode != CaptureMode.RIDE && minecraft.player.isPassenger()) reason = "settings.dismount";
        else if (mode == CaptureMode.ENTITY && Subjects.resolve(minecraft.player, mode, settings.radius, null) == null) reason = "no_target";
        else if (mode == CaptureMode.GROUP && Subjects.resolve(minecraft.player, mode, settings.radius, null).members().size() < 2) reason = "settings.alone";
        if (reason != null) {
            button.active = false;
            button.setTooltip(Tooltip.create(Component.translatable("some_cinematics." + reason)));
        } else if (font.width(label) > size - (primary ? 45 : 28)) button.setTooltip(Tooltip.create(label));
    }

    private void link(String key, Page target) {
        action(left, cursor, span, rowHeight, SettingsLabels.text(key), Style.ROW, () -> false, () -> show(target));
        cursor += rowHeight;
    }

    private void toggle(String key, BooleanSupplier state, Consumer<Boolean> change) {
        toggleAt(left, span, key, state, change);
        cursor += rowHeight;
    }

    private void toggleAt(int start, int size, String key, BooleanSupplier state, Consumer<Boolean> change) {
        Component label = SettingsLabels.toggle(key, state.getAsBoolean());
        var button = action(start, cursor, size, rowHeight, label, Style.TOGGLE, state, () -> {
            change.accept(!state.getAsBoolean());
            settings.save();
            rebuildWidgets();
        });
        button.active = page != Page.AUTO || key.equals("auto.master") || settings.auto
                && (!key.equals("auto.movie_travel") || settings.travel) && (!key.equals("auto.dream") || settings.death);
        if (font.width(label) > size - 37) button.setTooltip(Tooltip.create(label));
    }

    private void automatic() {
        toggle("auto.master", () -> settings.auto, value -> settings.auto = value);
        int half = (span - 8) / 2;
        int right = left + half + 8;
        toggleAt(left, half, "auto.idle", () -> settings.idle, value -> settings.idle = value);
        toggleAt(right, half, "auto.loading", () -> settings.loading, value -> settings.loading = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.world_intro", () -> settings.worldIntro, value -> settings.worldIntro = value);
        toggleAt(right, half, "auto.dimension_intro", () -> settings.dimensionIntro, value -> settings.dimensionIntro = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.travel", () -> settings.travel, value -> settings.travel = value);
        toggleAt(right, half, "auto.movie_travel", () -> settings.movieTravel, value -> settings.movieTravel = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.death", () -> settings.death, value -> settings.death = value);
        toggleAt(right, half, "auto.dream", () -> settings.dream, value -> settings.dream = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.sleep", () -> settings.sleep, value -> settings.sleep = value);
        toggleAt(right, half, "auto.rival", () -> settings.rival, value -> settings.rival = value);
    }

    private void camera() {
        var label = Component.translatable("some_cinematics.settings.preference", SettingsLabels.text("preference."
                + settings.preference.name().toLowerCase(Locale.ROOT)));
        var pref = action(left, cursor, span, rowHeight, label, Style.ROW, () -> false, () -> {
            if (!apply()) return;
            var options = CaptureRequest.Preference.values();
            settings.preference = options[(settings.preference.ordinal() + 1) % options.length];
            settings.save();
            rebuildWidgets();
        });
        cursor += pref.getHeight() + 3;
        idleEdit = field("idle", Integer.toString(settings.idleSeconds), 4);
        radiusEdit = field("radius", Integer.toString(settings.radius), 2);
        seedEdit = field("seed", settings.lockedSeed == null ? "" : settings.lockedSeed.toString(), 20);
        seedEdit.setHint(SettingsLabels.text("seed.hint"));
    }

    private void timing() {
        introEdit = field("intro", Integer.toString(settings.introSeconds), 3);
        travelEdit = field("travel", Integer.toString(settings.travelSeconds), 3);
        tourEdit = field("tour", Integer.toString(settings.tourSeconds), 3);
        deathEdit = field("death", Integer.toString(settings.deathSeconds), 3);
        respawnEdit = field("respawn", Double.toString(settings.respawnSeconds), 3);
        afkEdit = field("afk_segment", Integer.toString(settings.afkSegmentSeconds), 3);
        sceneEdit = field("scene", Integer.toString(settings.sceneSeconds), 3);
    }

    private EditBox field(String key, String value, int maxLength) {
        int fieldHeight = Math.min(18, Math.max(12, rowHeight - 2));
        var field = new EditBox(font, left + span / 2, cursor + (rowHeight - fieldHeight) / 2, span / 2 - 6, fieldHeight, SettingsLabels.text(key));
        field.setMaxLength(maxLength);
        field.setFilter(text -> text.matches(key.equals("respawn") ? "\\d?(\\.\\d?)?" : maxLength == 20 ? "[+-]?\\d{0,19}" : "\\d*"));
        field.setValue(value);
        field.setResponder(ignored -> error = null);
        cursor += rowHeight;
        return addRenderableWidget(field);
    }

    private boolean apply() {
        if (page == Page.CAMERA) return applyCamera();
        if (page == Page.TIMING) return applyTiming();
        return true;
    }

    private boolean applyCamera() {
        String key = "idle";
        try {
            int seconds = Integer.parseInt(idleEdit.getValue());
            if (seconds < 5 || seconds > 3600) throw new NumberFormatException();
            key = "radius";
            int radius = Integer.parseInt(radiusEdit.getValue());
            if (radius < 24 || radius > 96) throw new NumberFormatException();
            key = "seed";
            Long seed = seedEdit.getValue().isBlank() ? null : Long.valueOf(seedEdit.getValue());
            settings.idleSeconds = seconds;
            settings.radius = radius;
            settings.lockedSeed = seed;
            settings.save();
            error = null;
            return true;
        } catch (NumberFormatException invalid) {
            error = SettingsLabels.text("error." + key);
            return false;
        }
    }

    private boolean applyTiming() {
        String key = "intro";
        try {
            int intro = Integer.parseInt(introEdit.getValue());
            if (intro < 60 || intro > 120) throw new NumberFormatException();
            key = "travel";
            int travel = Integer.parseInt(travelEdit.getValue());
            if (travel < 8 || travel > 40) throw new NumberFormatException();
            key = "tour";
            int tour = Integer.parseInt(tourEdit.getValue());
            if (tour < 20 || tour > 90) throw new NumberFormatException();
            key = "death";
            int death = Integer.parseInt(deathEdit.getValue());
            if (death < 1 || death > 15) throw new NumberFormatException();
            key = "respawn";
            double respawn = Double.parseDouble(respawnEdit.getValue());
            if (respawn < 1 || respawn > 8) throw new NumberFormatException();
            key = "afk_segment";
            int afk = Integer.parseInt(afkEdit.getValue());
            if (afk < 15 || afk > 60) throw new NumberFormatException();
            key = "scene";
            int scene = Integer.parseInt(sceneEdit.getValue());
            if (scene < 8 || scene > 30) throw new NumberFormatException();
            settings.introSeconds = intro;
            settings.travelSeconds = travel;
            settings.tourSeconds = tour;
            settings.deathSeconds = death;
            settings.respawnSeconds = respawn;
            settings.afkSegmentSeconds = afk;
            settings.sceneSeconds = scene;
            settings.save();
            error = null;
            return true;
        } catch (NumberFormatException invalid) {
            error = SettingsLabels.text("error." + key);
            return false;
        }
    }

    private void show(Page next) {
        if (apply()) {
            page = next;
            rebuildWidgets();
        }
    }

    private void closeMenu() {
        if (apply()) minecraft.setScreen(null);
    }

    @Override public void onClose() {
        if (page == Page.CAMERA || page == Page.TIMING) {
            if (error == null && !apply()) return;
            error = null;
            page = Page.PREFERENCES;
            rebuildWidgets();
        } else closeMenu();
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!(getFocused() instanceof EditBox) && SomeCinematicsClient.SETTINGS.matches(keyCode, scanCode)) {
            closeMenu();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        backdrop(graphics, partialTick);
        graphics.fill(left - 12, top, left + span + 12, footer + 24, GLASS);
        graphics.fill(left - 12, top, left + span + 12, top + 1, WARM);
        for (int index = 0; index < 3; index++) {
            int start = left + 2 + 5 * index;
            graphics.fill(start, top + 9, start + 3, top + 12, WARM);
            graphics.fill(start, top + 15, start + 3, top + 18, WARM);
        }
        graphics.drawString(font, title, left + 21, top + 10, INK, false);
        String status = settings.auto && settings.idle ? Component.translatable("some_cinematics.settings.standby", settings.idleSeconds).getString()
                : SettingsLabels.text(settings.auto ? "auto.on" : "auto.off").getString();
        status = font.plainSubstrByWidth(status, Math.max(0, span - font.width(title) - 32));
        graphics.drawString(font, status, left + span - font.width(status) - 3, top + 10, MUTED, false);
        graphics.fill(left, top + 42, left + span, top + 43, LINE);
        graphics.fill(left, footer - 3, left + span, footer - 2, LINE);
        if (page == Page.CAMERA) {
            graphics.drawString(font, SettingsLabels.text("idle"), left + 9, idleEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("radius"), left + 9, radiusEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("seed"), left + 9, seedEdit.getY() + 4, INK, false);
        } else if (page == Page.TIMING) {
            graphics.drawString(font, SettingsLabels.text("intro"), left + 9, introEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("travel"), left + 9, travelEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("tour"), left + 9, tourEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("death"), left + 9, deathEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("respawn"), left + 9, respawnEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("afk_segment"), left + 9, afkEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("scene"), left + 9, sceneEdit.getY() + 4, INK, false);
        } else if (page == Page.CAPTURE || page == Page.AUTO && !settings.auto) {
            var hint = SettingsLabels.text(page == Page.CAPTURE ? "hint" : "manual_only");
            graphics.drawString(font, font.plainSubstrByWidth(hint.getString(), span - 18), left + 9, footer - 14, MUTED, false);
        }
        if (error != null) graphics.drawString(font, font.plainSubstrByWidth(error.getString(), span - 12), left + 6, footer - 14, 0xffffb2a3, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
