package com.immersivecinematics.some_cinematics.world;

import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;

public record CaveBounds(int bottom, int top) {
    public static CaveBounds of(Level level) {
        int bottom = level.getMinBuildHeight();
        int top = level.getMaxBuildHeight();
        if (!level.dimensionType().hasCeiling()) return new CaveBounds(bottom, top);
        return new CaveBounds(bottom + 1, Math.min(top, bottom + level.dimensionType().logicalHeight()) - 1);
    }

    public boolean contains(double height) {
        return height >= bottom && height < top;
    }

    public static CaveBounds generated(ServerLevel level) {
        CaveBounds bounds = of(level);
        var generator = level.getChunkSource().getGenerator();
        int base = generator.getMinY();
        return new CaveBounds(Math.max(bounds.bottom, base + 1), Math.min(bounds.top, base + generator.getGenDepth() - 1));
    }
}
