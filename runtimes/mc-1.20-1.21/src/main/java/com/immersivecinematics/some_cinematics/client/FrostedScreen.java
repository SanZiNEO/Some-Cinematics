package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

abstract class FrostedScreen extends Screen {
    static final int INK = 0xfffaf8f2;
    static final int MUTED = 0xffbdc1c3;
    static final int WARM = 0xffffd39b;
    static final int LINE = 0x30ffffff;
    static final int GLASS = 0xb5181b20;
    private PostChain frost;
    private int bufferWidth, bufferHeight;
    private boolean unavailable;

    FrostedScreen(Component title) { super(title); }

    void backdrop(GuiGraphics graphics, float partialTick) {
        if (!unavailable && minecraft.level != null) {
            var target = minecraft.getMainRenderTarget();
            graphics.flush();
            try {
                if (frost == null) {
                    frost = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), target,
                            ResourceLocation.tryBuild(SomeCinematics.MOD_ID, "shaders/post/frost.json"));
                    bufferWidth = 0;
                }
                if (bufferWidth != target.width || bufferHeight != target.height) {
                    bufferWidth = target.width;
                    bufferHeight = target.height;
                    frost.resize(bufferWidth, bufferHeight);
                }
                RenderSystem.disableBlend();
                RenderSystem.depthMask(false);
                frost.process(partialTick);
            } catch (IOException | RuntimeException failure) {
                unavailable = true;
                SomeCinematics.LOGGER.warn("Using translucent menu without blur", failure);
            } finally {
                target.bindWrite(true);
                RenderSystem.depthMask(true);
                RenderSystem.clear(256, Minecraft.ON_OSX);
                RenderSystem.depthFunc(515);
                RenderSystem.enableDepthTest();
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(1, 1, 1, 1);
            }
        }
        graphics.fillGradient(0, 0, width, height, unavailable ? 0x92202328 : 0x43202328, 0x9411151a);
    }

    @Override public void removed() {
        if (frost != null) frost.close();
        frost = null;
        super.removed();
    }

    enum Style { TEXT, TAB, ROW, MAIN, TILE, TOGGLE, DELETE }

    Button action(int left, int top, int width, int height, Component label, Style style, BooleanSupplier state, Runnable task) {
        return addRenderableWidget(new MenuButton(left, top, width, height, label, style, state, task));
    }

    private static final class MenuButton extends Button {
        private final Style style;
        private final BooleanSupplier state;

        MenuButton(int left, int top, int width, int height, Component label, Style style, BooleanSupplier state, Runnable task) {
            super(left, top, width, height, label, button -> task.run(), DEFAULT_NARRATION);
            this.style = style;
            this.state = state;
        }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
            int left = getX(), right = left + width, middle = getY() + height / 2;
            boolean hover = active && isHoveredOrFocused(), selected = state.getAsBoolean();
            boolean primary = style == Style.MAIN;
            boolean tile = style == Style.TILE;
            boolean row = style == Style.ROW || style == Style.TOGGLE || primary || tile;
            if (primary || tile || hover) graphics.fill(left, getY(), right, getY() + height,
                    primary && active ? (hover ? 0xffffe6c8 : WARM) : hover ? 0x28ffffff : active ? 0x13ffffff : 0x0affffff);
            if (isFocused()) graphics.renderOutline(left, getY(), width, height, WARM);
            int tone = !active ? 0xff8c9095 : primary ? 0xff27231f : style == Style.DELETE ? 0xffffaea5
                    : hover || selected ? WARM : style == Style.TAB ? MUTED : INK;
            if (style == Style.TAB && selected) graphics.fill(left + 5, getY() + height - 2, right - 5, getY() + height, WARM);
            if (row) {
                if (!primary && !tile) graphics.fill(left + 6, getY() + height - 1, right - 6, getY() + height, LINE);
                var font = Minecraft.getInstance().font;
                int offset = primary ? 30 : 9;
                if (primary) {
                    graphics.renderOutline(left + 9, middle - 4, 13, 9, tone);
                    graphics.fill(left + 11, middle - 6, left + 16, middle - 4, tone);
                    graphics.renderOutline(left + 13, middle - 2, 5, 5, tone);
                }
                graphics.drawString(font, font.plainSubstrByWidth(getMessage().getString(), Math.max(0, width - offset - (style == Style.TOGGLE ? 28 : 18))),
                        left + offset, middle - 4, tone, false);
                if (style == Style.TOGGLE) {
                    graphics.fill(right - 24, middle - 4, right - 8, middle + 4, selected ? WARM : 0x55ffffff);
                    int thumb = selected ? right - 15 : right - 23;
                    graphics.fill(thumb, middle - 3, thumb + 6, middle + 3, selected ? 0xff312820 : INK);
                } else {
                    for (int step = 0; step <= 3; step++) {
                        graphics.fill(right - 13 + step, middle - 3 + step, right - 11 + step, middle - 2 + step, tone);
                        graphics.fill(right - 13 + step, middle + 3 - step, right - 11 + step, middle + 4 - step, tone);
                    }
                }
            } else renderString(graphics, Minecraft.getInstance().font, tone);
        }
    }
}
