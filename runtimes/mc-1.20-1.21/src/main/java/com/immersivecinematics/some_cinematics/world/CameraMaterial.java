package com.immersivecinematics.some_cinematics.world;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class CameraMaterial {
    private CameraMaterial() {}

    public static boolean foliage(BlockState state) {
        return state.is(BlockTags.LEAVES) || state.is(Blocks.MANGROVE_ROOTS);
    }

    public static boolean permeable(BlockState state) {
        return state.isAir() || foliage(state) || state.getBlock() instanceof AbstractGlassBlock
                || state.is(Blocks.GLASS_PANE) || state.getBlock() instanceof StainedGlassPaneBlock;
    }

    static boolean barrier(BlockState state) {
        return state.blocksMotion() && !permeable(state);
    }
}
