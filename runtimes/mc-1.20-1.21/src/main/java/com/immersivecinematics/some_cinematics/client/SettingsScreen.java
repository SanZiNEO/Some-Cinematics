package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

public final class SettingsScreen extends FrostedScreen {
    private enum Page { CAPTURE, MORE, PREFERENCES, AUTO, CAMERA, TIMING }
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
        span = Math.min(338, width - 40);
        left = (width - span) / 2;
        int panelHeight = Math.min(312, height - 16);
        top = (height - panelHeight) / 2;
        footer = top + panelHeight - 24;
        cursor = top + 51;
        rowHeight = Math.min(31, (footer - cursor - 3) / 6);
        int tab = span / 3;
        boolean shooting = page == Page.CAPTURE || page == Page.MORE;
        action(left, top + 22, tab, 21, SettingsLabels.text("page.capture"), Style.TAB, () -> shooting, () -> show(Page.CAPTURE));
        action(left + tab, top + 22, tab, 21, SettingsLabels.text("library"), Style.TAB, () -> false, () -> {
            if (apply()) history.run();
        });
        action(left + 2 * tab, top + 22, tab, 21, SettingsLabels.text("preferences"), Style.TAB, () -> !shooting, () -> show(Page.PREFERENCES));
        switch (page) {
            case CAPTURE -> home();
            case MORE -> {
                for (var mode : new CaptureMode[]{CaptureMode.GROUP, CaptureMode.DUEL, CaptureMode.RIDE,
                        CaptureMode.WORLD_INTRO, CaptureMode.DIMENSION_INTRO}) shot(mode, null, Style.ROW);
            }
            case PREFERENCES -> {
                toggle("auto.master", () -> settings.auto, value -> settings.auto = value);
                link("page.auto", Page.AUTO);
                link("advanced", Page.CAMERA);
                toggle("reduced", () -> settings.reducedMotion, value -> settings.reducedMotion = value);
                toggle("letterbox", () -> settings.letterbox, value -> settings.letterbox = value);
                toggle("auto.title", () -> settings.title, value -> settings.title = value);
            }
            case AUTO -> automatic();
            case CAMERA -> camera();
            case TIMING -> timing();
        }
        action(left + span - 68, footer, 68, 19, SettingsLabels.text("done"), Style.TEXT, () -> false, this::closeMenu);
        if (page != Page.CAPTURE && page != Page.PREFERENCES) {
            action(left, footer, 64, 19, Component.translatable("gui.back"), Style.TEXT, () -> false, this::onClose);
        }
    }

    private void home() {
        shot(CaptureMode.MANUAL, SomeCinematicsClient.CAPTURE.getTranslatedKeyMessage(), Style.MAIN);
        shot(CaptureMode.ENTITY, SomeCinematicsClient.SUBJECT.getTranslatedKeyMessage(), Style.ROW);
        shot(CaptureMode.TOUR, null, Style.ROW);
        if (minecraft.player != null && Subjects.passenger(minecraft.player)) shot(CaptureMode.RIDE, null, Style.ROW);
        else if (minecraft.level != null && minecraft.level.players().size() > 1) shot(CaptureMode.GROUP, null, Style.ROW);
        link("more", Page.MORE);
    }

    private void shot(CaptureMode mode, Component shortcut, Style style) {
        var label = SettingsLabels.mode(mode).copy();
        if (shortcut != null) label.append("    ").append(shortcut);
        action(left, cursor, span, rowHeight, label, style, () -> false, () -> {
            if (!apply()) return;
            minecraft.setScreen(null);
            capture.accept(mode);
        }).active = mode != CaptureMode.RIDE || minecraft.player != null && Subjects.passenger(minecraft.player);
        cursor += rowHeight;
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
        action(start, cursor, size, rowHeight, SettingsLabels.toggle(key, state.getAsBoolean()), Style.TOGGLE, state, () -> {
            change.accept(!state.getAsBoolean());
            settings.save();
            rebuildWidgets();
        });
    }

    private void automatic() {
        int half = (span - 8) / 2;
        int right = left + half + 8;
        toggleAt(left, half, "auto.idle", () -> settings.idle, value -> settings.idle = value);
        toggleAt(right, half, "auto.loading", () -> settings.loading, value -> settings.loading = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.world_intro", () -> settings.worldIntro, value -> settings.worldIntro = value);
        toggleAt(right, half, "auto.dimension_intro", () -> settings.dimensionIntro, value -> settings.dimensionIntro = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.travel", () -> settings.travel, value -> settings.travel = value);
        if (settings.travel) toggleAt(right, half, "auto.movie_travel", () -> settings.movieTravel, value -> settings.movieTravel = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.death", () -> settings.death, value -> settings.death = value);
        if (settings.death) toggleAt(right, half, "auto.dream", () -> settings.dream, value -> settings.dream = value);
        cursor += rowHeight;
        toggleAt(left, half, "auto.sleep", () -> settings.sleep, value -> settings.sleep = value);
        toggleAt(right, half, "auto.rival", () -> settings.rival, value -> settings.rival = value);
        link("timing", Page.TIMING);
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
        respawnEdit = field("respawn", Integer.toString(settings.respawnSeconds), 3);
        afkEdit = field("afk_segment", Integer.toString(settings.afkSegmentSeconds), 3);
        sceneEdit = field("scene", Integer.toString(settings.sceneSeconds), 3);
    }

    private EditBox field(String key, String value, int maxLength) {
        var field = new EditBox(font, left + span / 2 - 6, cursor + 2, span / 2, 17, SettingsLabels.text(key));
        field.setMaxLength(maxLength);
        field.setFilter(text -> text.matches(maxLength == 20 ? "[+-]?\\d{0,19}" : "\\d*"));
        field.setValue(value);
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
            if (death < 5 || death > 15) throw new NumberFormatException();
            key = "respawn";
            int respawn = Integer.parseInt(respawnEdit.getValue());
            if (respawn < 3 || respawn > 8) throw new NumberFormatException();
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
        if (page == Page.MORE) show(Page.CAPTURE);
        else if (page == Page.AUTO || page == Page.CAMERA || page == Page.TIMING) {
            if (error == null && !apply()) return;
            error = null;
            page = Page.PREFERENCES;
            rebuildWidgets();
        } else closeMenu();
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        backdrop(graphics, partialTick);
        graphics.fill(left - 12, top, left + span + 12, footer + 24, GLASS);
        graphics.drawString(font, title, left + 3, top + 9, INK, false);
        String status = settings.auto && settings.idle ? Component.translatable("some_cinematics.settings.standby", settings.idleSeconds).getString()
                : SettingsLabels.text(settings.auto ? "auto.on" : "auto.off").getString();
        graphics.drawString(font, status, left + span - font.width(status) - 3, top + 9, MUTED, false);
        graphics.fill(left, top + 42, left + span, top + 43, LINE);
        if (page == Page.CAMERA) {
            graphics.drawString(font, SettingsLabels.text("idle"), left + 9, idleEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("radius"), left + 9, radiusEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("seed"), left + 9, seedEdit.getY() + 4, INK, false);
            if (error != null) graphics.drawString(font, error, left + 9, cursor + 3, 0xffffb2a3, false);
        } else if (page == Page.TIMING) {
            graphics.drawString(font, SettingsLabels.text("intro"), left + 9, introEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("travel"), left + 9, travelEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("tour"), left + 9, tourEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("death"), left + 9, deathEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("respawn"), left + 9, respawnEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("afk_segment"), left + 9, afkEdit.getY() + 4, INK, false);
            graphics.drawString(font, SettingsLabels.text("scene"), left + 9, sceneEdit.getY() + 4, INK, false);
            if (error != null) graphics.drawString(font, error, left + 9, cursor + 3, 0xffffb2a3, false);
        } else if (page == Page.CAPTURE || page == Page.AUTO && !settings.auto) {
            var hint = SettingsLabels.text(page == Page.CAPTURE ? "hint" : "manual_only");
            graphics.drawString(font, font.plainSubstrByWidth(hint.getString(), span - 18), left + 9, footer - 14, MUTED, false);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
