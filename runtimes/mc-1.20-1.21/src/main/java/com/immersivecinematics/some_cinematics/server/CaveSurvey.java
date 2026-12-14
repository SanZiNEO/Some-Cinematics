package com.immersivecinematics.some_cinematics.server;

import com.immersivecinematics.some_cinematics.analysis.Location;
import com.immersivecinematics.some_cinematics.analysis.Tunnels;
import com.immersivecinematics.some_cinematics.world.CaveBounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

import java.util.BitSet;
import java.util.List;

final class CaveSurvey {
    private static final int SPAN = 17;
    private static final int HEIGHT = 33;
    private final Location site;
    private final CaveBounds bounds;
    private final boolean eastward;
    private final int startX, startZ;
    private final BitSet air = new BitSet(SPAN * HEIGHT);
    private final BitSet water = new BitSet(), lava = new BitSet();
    private int startY, next;

    CaveSurvey(Location site, CaveBounds bounds, int side) {
        this.site = site;
        this.bounds = bounds;
        eastward = side % 2 == 0;
        double distance = (side < 2 ? 1 : -1) * (site.structure()
                ? (eastward ? site.length() : site.width()) / 2 + 0.85 * Math.max(site.height(), Math.max(site.width(), site.length())) : 0);
        startX = (int) Math.floor(site.centerX() + (eastward ? (site.structure() ? -SPAN / 2 : 0) : distance));
        startZ = (int) Math.floor(site.centerZ() + (eastward ? distance : (site.structure() ? -SPAN / 2 : 0)));
    }

    String key() { return site.key(); }

    boolean advance(ServerLevel level) {
        int east = startX + (eastward ? next : 0);
        int south = startZ + (eastward ? 0 : next);
        if (!level.getWorldBorder().isWithinBounds(east, south, -1)) return true;
        var source = level.getChunkSource();
        var column = source.getGenerator().getBaseColumn(east, south, level, source.randomState());
        if (next == 0) {
            int best = Integer.MIN_VALUE;
            int open = 0;
            double rank = Double.NEGATIVE_INFINITY;
            int bottom = Math.max(bounds.bottom(), (int) site.centerY() - 48);
            int top = Math.min(bounds.top(), (int) site.centerY() + 49);
            for (int height = bottom; height < top; height++) {
                var state = column.getBlock(height);
                open = !state.blocksMotion() ? open + 1 : 0;
                if (open < 6) continue;
                int middle = height - open / 2;
                double score = Math.min(28, open) - Math.abs(middle - site.centerY()) * 0.65
                        - (column.getBlock(middle).getFluidState().isEmpty() ? 0 : 24);
                if (score > rank) {
                    best = middle;
                    rank = score;
                }
            }
            if (best == Integer.MIN_VALUE) return true;
            startY = best - HEIGHT / 2;
        }
        for (int layer = 0; layer < HEIGHT; layer++) {
            int height = startY + layer;
            if (!bounds.contains(height)) continue;
            var state = column.getBlock(height);
            if (state.blocksMotion()) continue;
            int cell = layer * SPAN + next;
            air.set(cell);
            if (state.getFluidState().is(FluidTags.WATER)) water.set(cell);
            if (state.getFluidState().is(FluidTags.LAVA)) lava.set(cell);
        }
        return ++next == SPAN;
    }

    Location result() {
        if (next != SPAN) return null;
        List<Tunnels.Route> routes = Tunnels.find(startX, startY, startZ, eastward ? SPAN : 1, HEIGHT, eastward ? 1 : SPAN,
                air, new BitSet(), water, lava, startX + 0.5, startY + HEIGHT / 2 + 0.5, startZ + 0.5);
        for (var route : routes) {
            if (route.points().size() > Location.MAX_POINTS) continue;
            return new Location(site.id(), site.structure(), site.centerX(), site.centerY(), site.centerZ(),
                    site.length(), site.width(), site.height(), site.angle(), site.score() * 0.6 + route.score() * 0.4, route.points());
        }
        return null;
    }
}
