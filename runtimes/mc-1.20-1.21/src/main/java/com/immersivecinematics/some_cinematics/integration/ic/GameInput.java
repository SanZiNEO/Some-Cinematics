package com.immersivecinematics.some_cinematics.integration.ic;

import com.immersivecinematics.immersive_cinematics.control.InputRouter;
import com.immersivecinematics.immersive_cinematics.control.InputTarget;
import com.immersivecinematics.some_cinematics.client.SomeCinematicsClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class GameInput {
    private static final InputRouter ROUTER = InputRouter.createDefault();

    private GameInput() {}

    public static boolean focused(Minecraft client) {
        return client.isWindowActive() && client.screen == null && client.getOverlay() == null
                && client.player != null && client.level != null;
    }

    private static boolean acceptsMouse(Minecraft client) {
        return focused(client) && client.mouseHandler.isMouseGrabbed();
    }

    private static boolean shortcut(Minecraft client, KeyMapping mapping) {
        return mapping == SomeCinematicsClient.CAPTURE || mapping == SomeCinematicsClient.SUBJECT
                || mapping == SomeCinematicsClient.SETTINGS || mapping == SomeCinematicsClient.LIBRARY
                || mapping == client.options.keyScreenshot;
    }

    public static boolean held(Minecraft client) {
        if (!focused(client)) return false;
        var keys = client.options;
        var movement = client.player.input;
        if (movement != null && (Math.abs(movement.forwardImpulse) > 0.01 || Math.abs(movement.leftImpulse) > 0.01
                || movement.jumping || movement.shiftKeyDown)) return true;
        return keys.keyUp.isDown() || keys.keyDown.isDown() || keys.keyLeft.isDown() || keys.keyRight.isDown()
                || keys.keyJump.isDown() || keys.keyShift.isDown() || keys.keySprint.isDown()
                || keys.keyAttack.isDown() || keys.keyUse.isDown() || keys.keyPickItem.isDown();
    }

    public static void key(long window, int key, int scan, int action, int modifiers) {
        Minecraft client = Minecraft.getInstance();
        if (action != GLFW.GLFW_PRESS || key == GLFW.GLFW_KEY_PRINT_SCREEN || !focused(client) || window != client.getWindow().getWindow()
                || key == GLFW.GLFW_KEY_LEFT_ALT || key == GLFW.GLFW_KEY_RIGHT_ALT
                || key == GLFW.GLFW_KEY_LEFT_SUPER || key == GLFW.GLFW_KEY_RIGHT_SUPER
                || key == GLFW.GLFW_KEY_TAB && (modifiers & GLFW.GLFW_MOD_ALT) != 0) return;
        for (KeyMapping mapping : client.options.keyMappings) {
            if (shortcut(client, mapping) && mapping.matches(key, scan)) return;
        }
        if (ROUTER.routeKeyboard(key, scan, action, modifiers) == InputTarget.GAME) SomeCinematicsClient.onActivity();
    }

    public static void button(long window, int button, int action, int modifiers) {
        Minecraft client = Minecraft.getInstance();
        if (action != GLFW.GLFW_PRESS || !acceptsMouse(client) || window != client.getWindow().getWindow()) return;
        for (KeyMapping mapping : client.options.keyMappings) {
            if (shortcut(client, mapping) && mapping.matchesMouse(button)) return;
        }
        if (ROUTER.routeMouseButton(button, action, modifiers) == InputTarget.GAME) SomeCinematicsClient.onActivity();
    }

    public static void scroll(long window, double vertical) {
        Minecraft client = Minecraft.getInstance();
        if (vertical != 0 && acceptsMouse(client) && window == client.getWindow().getWindow()
                && ROUTER.routeMouseScroll(vertical) == InputTarget.GAME) SomeCinematicsClient.onActivity();
    }

    public static void turn(double horizontal, double vertical) {
        if ((horizontal != 0 || vertical != 0) && acceptsMouse(Minecraft.getInstance())
                && ROUTER.routeTurnPlayer() == InputTarget.GAME) SomeCinematicsClient.onActivity();
    }
}
