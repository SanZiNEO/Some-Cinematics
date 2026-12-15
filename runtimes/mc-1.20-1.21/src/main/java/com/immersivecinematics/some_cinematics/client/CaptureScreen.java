package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.DurationProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.BiConsumer;

final class CaptureScreen extends FrostedScreen {
    private record Group(String name, List<CaptureMode> modes) {}
    private static final List<Group> GROUPS = List.of(
            new Group("people", List.of(CaptureMode.MANUAL, CaptureMode.ENTITY, CaptureMode.PORTRAIT,
                    CaptureMode.GROUP, CaptureMode.DUEL, CaptureMode.RIDE)),
            new Group("land", List.of(CaptureMode.TOUR, CaptureMode.BIOME, CaptureMode.EDGE,
                    CaptureMode.MOUNTAIN, CaptureMode.VALLEY, CaptureMode.CAVE)),
            new Group("places", List.of(CaptureMode.STRUCTURE, CaptureMode.BUILDING, CaptureMode.WATER,
                    CaptureMode.RIVER, CaptureMode.SHORE, CaptureMode.LAKE)),
            new Group("other", List.of(CaptureMode.LIGHT, CaptureMode.STILL, CaptureMode.WORLD_INTRO,
                    CaptureMode.DIMENSION_INTRO, CaptureMode.TRAVEL, CaptureMode.AFK)));

    private final CaptureSettings settings;
    private final BiConsumer<CaptureMode, Integer> capture;
    private final Runnable back;
    private int left, top, span, footer, group, durationY;
    private CaptureMode selected = CaptureMode.MANUAL;
    private EditBox duration;
    private String seconds;
    private boolean customLength;
    private Button start;

    CaptureScreen(CaptureSettings settings, BiConsumer<CaptureMode, Integer> capture, Runnable back) {
        super(Component.translatable("some_cinematics.history.capture"));
        this.settings = settings;
        this.capture = capture;
        this.back = back;
        seconds = Integer.toString(settings.sceneSeconds);
    }

    @Override protected void init() {
        span = Math.min(370, width - 32);
        left = (width - span) / 2;
        top = Math.max(4, (height - 228) / 2);
        footer = height - top - 27;
        durationY = footer - 41;
        int tab = span / GROUPS.size();
        for (int index = 0; index < GROUPS.size(); index++) {
            int target = index;
            action(left + index * tab, top + 22, tab, 21, SettingsLabels.text("capture." + GROUPS.get(index).name()),
                    Style.TAB, () -> group == target, () -> switchGroup(target));
        }
        int half = (span - 6) / 2, row = (durationY - top - 54) / 3;
        List<CaptureMode> modes = GROUPS.get(group).modes();
        if (reason(selected) != null) selected = modes.stream().filter(mode -> reason(mode) == null).findFirst().orElse(selected);
        for (int index = 0; index < modes.size(); index++) {
            CaptureMode mode = modes.get(index);
            Component label = SettingsLabels.mode(mode);
            Button button = action(left + index % 2 * (half + 6), top + 48 + index / 2 * row, half, row - 3,
                    label, Style.TILE, () -> selected == mode, () -> select(mode));
            String reason = reason(mode);
            button.active = reason == null;
            if (reason != null) button.setTooltip(Tooltip.create(Component.translatable("some_cinematics." + reason)));
            else if (font.width(label) > half - 30) button.setTooltip(Tooltip.create(label));
        }
        int fieldX = left + span - 181;
        duration = new EditBox(font, fieldX, durationY, 44, 18, SettingsLabels.text("capture.duration"));
        duration.setMaxLength(3);
        duration.setFilter(value -> value.matches("[0-9]*"));
        if (!customLength) seconds = defaultLength();
        duration.setValue(seconds);
        addRenderableWidget(duration);
        int offset = fieldX + 49;
        for (int preset : List.of(10, 15, 30, 60)) {
            action(offset, durationY, 31, 18, Component.literal(preset + "s"), Style.TAB,
                    () -> value() == preset, () -> duration.setValue(Integer.toString(preset)));
            offset += 33;
        }
        action(left, footer, 66, 20, Component.translatable("gui.back"), Style.TEXT, () -> false, this::onClose);
        start = action(left + span - 108, footer, 108, 20, SettingsLabels.text("capture.start"), Style.MAIN,
                () -> false, this::start);
        duration.setResponder(value -> {
            seconds = value;
            customLength = true;
            refresh();
        });
        refresh();
    }

    private String defaultLength() {
        return Integer.toString(switch (selected) {
            case WORLD_INTRO, DIMENSION_INTRO -> settings.introSeconds;
            case TRAVEL -> settings.travelSeconds;
            case AFK -> settings.afkSegmentSeconds;
            case TOUR -> settings.tourSeconds;
            default -> settings.sceneSeconds;
        });
    }

    private void select(CaptureMode mode) {
        selected = mode;
        if (!customLength) {
            duration.setValue(defaultLength());
            customLength = false;
        }
        refresh();
    }

    private void switchGroup(int target) {
        if (group == target) return;
        group = target;
        selected = GROUPS.get(group).modes().get(0);
        rebuildWidgets();
    }

    private String reason(CaptureMode mode) {
        if (minecraft.player == null) return "busy";
        if (mode == CaptureMode.RIDE) return Subjects.passenger(minecraft.player) ? null : "passenger";
        if (minecraft.player.isPassenger()) return "settings.dismount";
        if (mode == CaptureMode.ENTITY && Subjects.resolve(minecraft.player, mode, settings.radius, null) == null) return "no_target";
        if (mode == CaptureMode.GROUP && Subjects.resolve(minecraft.player, mode, settings.radius, null).members().size() < 2) return "settings.alone";
        return null;
    }

    private int value() { return seconds.isBlank() ? 0 : Integer.parseInt(seconds); }

    private boolean valid() { return value() >= DurationProfile.MIN_TAKE && value() <= DurationProfile.MAX_TAKE; }

    private void refresh() {
        start.active = valid() && reason(selected) == null;
    }

    private void start() {
        if (!start.active) return;
        minecraft.setScreen(null);
        capture.accept(selected, value());
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta == 0 || mouseX < left || mouseX >= left + span || mouseY < top + 22 || mouseY >= durationY) return false;
        switchGroup(Math.max(0, Math.min(GROUPS.size() - 1, group + (delta < 0 ? 1 : -1))));
        return true;
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (duration.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            start();
            return true;
        }
        if (!duration.isFocused() && SomeCinematicsClient.SETTINGS.matches(keyCode, scanCode)) {
            minecraft.setScreen(null);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public void onClose() { back.run(); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        backdrop(graphics, partialTick);
        graphics.fill(left - 12, top, left + span + 12, footer + 27, GLASS);
        graphics.fill(left - 12, top, left + span + 12, top + 1, WARM);
        graphics.drawString(font, title, left + 5, top + 9, INK, false);
        graphics.drawString(font, SettingsLabels.text("capture.duration"), left + 5, durationY + 5, INK, false);
        if (!valid()) graphics.drawString(font, Component.translatable("some_cinematics.settings.capture.range",
                DurationProfile.MIN_TAKE, DurationProfile.MAX_TAKE), duration.getX(), durationY + 22, 0xffffb2a3, false);
        graphics.fill(left, footer - 5, left + span, footer - 4, LINE);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
