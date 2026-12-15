package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.history.TakeStore.Entry;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class HistoryRow {
    static final int HEIGHT = 40;
    static final int HEADER_HEIGHT = 18;
    static final int INK = FrostedScreen.INK;
    static final int MUTED = FrostedScreen.MUTED;
    static final int GOLD = FrostedScreen.WARM;
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private HistoryRow() {
    }

    static void render(Font font, GuiGraphics graphics, Entry entry, int left, int top, int width, int textWidth,
                       boolean active) {
        if (active) graphics.fill(left, top, left + width, top + HEIGHT, 0x24ffd39b);
        graphics.fill(left + 6, top + HEIGHT - 1, left + width - 6, top + HEIGHT, FrostedScreen.LINE);
        int textX = left + 6;
        if (entry.favorite()) {
            graphics.drawString(font, "★", textX, top + 8, GOLD);
            textX += font.width("★ ");
        }
        String title = title(entry);
        String summary = DATE.format(Instant.ofEpochMilli(entry.created())) + "  ·  "
                + String.format(Locale.ROOT, "%.1f s", entry.take().duration()) + "  ·  " + world(entry);
        graphics.drawString(font, clip(font, title, textWidth - (textX - left - 6)), textX, top + 8, INK, false);
        graphics.drawString(font, clip(font, summary, textWidth), left + 6, top + 22, MUTED, false);
    }

    static String title(Entry entry) {
        String first = entry.take().shots().get(0).caption();
        if (first == null || first.isBlank()) first = technique(entry);
        return first + "  ·  " + mode(entry) + "  #" + entry.take().request().segment();
    }

    private static String technique(Entry entry) {
        String family = entry.take().shots().get(0).family().split("_", 2)[0].replaceFirst("(Near|Medium|Wide)$", "");
        if (family.equals("distantCaveStructure")) family = "distantStructure";
        if (family.equals("distantCave")) family = "cave";
        String key = family.startsWith("river") ? "river" : family.startsWith("shore") ? "shore"
                : family.startsWith("lake") ? "lake" : family.startsWith("portrait") ? "portrait" : family;
        String label = "some_cinematics.shot." + key;
        return net.minecraft.client.resources.language.I18n.exists(label) ? Component.translatable(label).getString() : family;
    }

    static void renderHeader(Font font, GuiGraphics graphics, List<Entry> group, int left, int top, int width) {
        graphics.fill(left, top, left + width, top + HEADER_HEIGHT, 0x42000000);
        graphics.drawString(font, clip(font, header(group), width - 28), left + 22, top + 5, GOLD, false);
    }

    static String header(List<Entry> group) {
        double total = group.stream().mapToDouble(entry -> entry.take().duration()).sum();
        Component segments = Component.translatable("some_cinematics.history.segments", group.size());
        return world(group.get(0)) + "  ·  " + DATE.format(Instant.ofEpochMilli(group.get(group.size() - 1).created())) + "  ·  " + segments.getString()
                + "  ·  " + String.format(Locale.ROOT, "%.1f s", total);
    }

    static String details(Entry entry) {
        return world(entry) + " / " + entry.take().request().segment() + "  ·  "
                + Component.translatable("some_cinematics.history.details", gameTime(entry.gameTime()),
                outcome(entry), mode(entry), progress(entry), entry.take().shots().size()).getString();
    }

    static String world(Entry entry) {
        String name = entry.worldName();
        return name != null && !name.isBlank() ? name : shortWorld(entry.take().request().world());
    }

    static String shortWorld(String world) {
        if (world == null || world.isBlank()) {
            return Component.translatable("some_cinematics.history.unknown").getString();
        }
        int slash = Math.max(world.lastIndexOf('/'), world.lastIndexOf(':'));
        String tail = slash >= 0 ? world.substring(slash + 1) : world;
        if (tail.matches("[a-f0-9-]{36}")) return tail.substring(0, 8);
        return tail.isBlank() ? world : tail;
    }

    static String seed(Entry entry) {
        return Long.toString(entry.take().request().intent().seed());
    }

    private static String mode(Entry entry) {
        CaptureMode mode = entry.take().request().intent().mode();
        return mode == null ? unknown() : Component.translatable(
                "some_cinematics.mode." + mode.name().toLowerCase(Locale.ROOT)).getString();
    }

    static String location(Entry entry) {
        var request = entry.take().request();
        return String.format(Locale.ROOT, "%s  ·  %.0f, %.0f, %.0f  ·  %s", seed(entry), request.x(), request.y(), request.z(),
                request.dimension().replace("minecraft:", ""));
    }

    private static String progress(Entry entry) {
        return String.format(Locale.ROOT, "%.1f / %.1f s", entry.progress(), entry.take().duration());
    }

    private static String gameTime(Long ticks) {
        if (ticks == null) {
            return unknown();
        }
        long day = ticks / 24000L + 1L;
        long time = Math.floorMod(ticks, 24000L);
        int hour = (int) ((time / 1000L + 6L) % 24L);
        int minute = (int) ((time % 1000L) * 60L / 1000L);
        return Component.translatable("some_cinematics.history.day_time", day,
                String.format(Locale.ROOT, "%02d:%02d", hour, minute)).getString();
    }

    private static String outcome(Entry entry) {
        String outcome = entry.outcome();
        if (outcome == null || outcome.isBlank()) {
            return unknown();
        }
        if (!outcome.equals("complete") && !outcome.equals("interrupted") && !outcome.equals("playing")) {
            return outcome;
        }
        return Component.translatable("some_cinematics.history.outcome." + outcome).getString();
    }

    private static String unknown() {
        return Component.translatable("some_cinematics.history.unknown").getString();
    }

    static String clip(Font font, String text, int width) {
        return font.plainSubstrByWidth(text, Math.max(0, width));
    }
}
