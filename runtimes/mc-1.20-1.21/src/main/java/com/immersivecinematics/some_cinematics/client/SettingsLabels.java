package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.api.CaptureMode;
import net.minecraft.network.chat.Component;

final class SettingsLabels {

    private SettingsLabels() {
    }

    static Component text(String key) {
        return Component.translatable("some_cinematics.settings." + key);
    }

    static Component toggle(String key, boolean value) {
        return Component.translatable("some_cinematics.settings." + key, onOff(value));
    }

    static Component onOff(boolean value) {
        return text(value ? "on" : "off");
    }

    static Component mode(CaptureMode mode) {
        String name = mode.name().toLowerCase(java.util.Locale.ROOT);
        if (net.minecraft.client.resources.language.I18n.exists("some_cinematics.settings.mode." + name)) return text("mode." + name);
        return Component.translatable("some_cinematics.mode." + name);
    }
}
