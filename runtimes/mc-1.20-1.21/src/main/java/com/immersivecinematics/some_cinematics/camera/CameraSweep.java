package com.immersivecinematics.some_cinematics.camera;

import com.immersivecinematics.some_cinematics.world.CaveBounds;
import com.immersivecinematics.some_cinematics.world.CameraMaterial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Intersectiond;
import org.joml.Vector2d;

public final class CameraSweep implements Shapes.DoubleLineConsumer, LiveCamera.Space {
    private final ClientLevel level;
    private final CaveBounds bounds;
    private final BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
    private final Vector2d hit = new Vector2d();
    private Vec3 start, end;
    private double margin, fraction;

    public CameraSweep(ClientLevel level) {
        this.level = level;
        bounds = CaveBounds.of(level);
    }

    @Override public boolean loaded(Vec3 eye) {
        return level.getChunkSource().hasChunk(Mth.floor(eye.x) >> 4, Mth.floor(eye.z) >> 4);
    }

    @Override public boolean foliage(Vec3 point) {
        return loaded(point) && CameraMaterial.foliage(level.getBlockState(cell.set(point.x, point.y, point.z)));
    }

    @Override public boolean obstructed(Vec3 eye, Vec3 target) {
        var player = Minecraft.getInstance().player;
        return player != null && level.clip(new ClipContext(eye, target, ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, player) {
            private int leaves;

            @Override public VoxelShape getBlockShape(BlockState state, BlockGetter world, BlockPos position) {
                if (CameraMaterial.foliage(state)) return ++leaves >= 3 ? Shapes.block() : Shapes.empty();
                return CameraMaterial.permeable(state) ? Shapes.empty() : super.getBlockShape(state, world, position);
            }
        }).getType() != HitResult.Type.MISS;
    }

    @Override public double clearFraction(Vec3 from, Vec3 to, double radius) {
        if (Math.min(from.y, to.y) - radius < bounds.bottom() || Math.max(from.y, to.y) + radius >= bounds.top()
                || !level.getWorldBorder().isWithinBounds(to.x - radius, to.z - radius)
                || !level.getWorldBorder().isWithinBounds(to.x + radius, to.z + radius)) return 0;
        start = from;
        end = to;
        margin = radius;
        fraction = 1;
        int minX = Mth.floor(Math.min(from.x, to.x) - radius), maxX = Mth.floor(Math.max(from.x, to.x) + radius);
        int minY = Mth.floor(Math.min(from.y, to.y) - radius), maxY = Mth.floor(Math.max(from.y, to.y) + radius);
        int minZ = Mth.floor(Math.min(from.z, to.z) - radius), maxZ = Mth.floor(Math.max(from.z, to.z) + radius);
        if ((long) (maxX - minX + 1) * (maxY - minY + 2) * (maxZ - minZ + 1) > 512) return 0;
        for (int east = minX; east <= maxX; east++) {
            for (int south = minZ; south <= maxZ; south++) {
                if (!level.getChunkSource().hasChunk(east >> 4, south >> 4)) return 0;
                for (int height = Math.max(bounds.bottom(), minY - 1); height <= maxY; height++) {
                    var state = level.getBlockState(cell.set(east, height, south));
                    if (CameraMaterial.permeable(state)) continue;
                    state.getCollisionShape(level, cell).forAllBoxes(this);
                    if (fraction <= 0) return 0;
                }
            }
        }
        return fraction;
    }

    @Override public void consume(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        minX += cell.getX() - margin;
        minY += cell.getY() - margin;
        minZ += cell.getZ() - margin;
        maxX += cell.getX() + margin;
        maxY += cell.getY() + margin;
        maxZ += cell.getZ() + margin;
        if (start.x >= minX && start.x <= maxX && start.y >= minY && start.y <= maxY && start.z >= minZ && start.z <= maxZ) {
            fraction = 0;
        } else if (Intersectiond.intersectLineSegmentAab(start.x, start.y, start.z, end.x, end.y, end.z,
                minX, minY, minZ, maxX, maxY, maxZ, hit) != Intersectiond.OUTSIDE && Double.isFinite(hit.x)) {
            fraction = Math.min(fraction, Math.max(0, hit.x - 0.004 / Math.max(0.004, start.distanceTo(end))));
        }
    }
}
