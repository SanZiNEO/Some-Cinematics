package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class Relief {
    public enum Kind { PEAK, RIDGE, VALLEY }
    public record Feature(Kind kind, double centerX, double centerZ, double baseY, double topY,
                          double length, double width, double yaw, double score) { }

    private static final int MAX_FEATURES = 8;
    private static final int MAX_SEEDS = 24;
    private static final double MIN_PROMINENCE = 7.0;
    private static final double MIN_CONTRAST = 1.35;
    private static final double EPSILON = 1.0e-9;
    private static final double GROW_RADIUS = 48.0;
    private static final int[] SEED_ROWS = {-2, -2, -2, 0, 0, 2, 2, 2};
    private static final int[] SEED_COLUMNS = {-2, 0, 2, -2, 2, -2, 0, 2};
    private static final int[] STEP_X = {1, -1, 0, 0};
    private static final int[] STEP_Z = {0, 0, 1, -1};
    private static final Comparator<Profile> PROFILE_ORDER = (left, right) -> {
        int byScore = Double.compare(right.feature().score(), left.feature().score());
        if (byScore != 0) return byScore;
        int byProminence = Double.compare(right.prominence(), left.prominence());
        if (byProminence != 0) return byProminence;
        int byExtent = Double.compare(right.feature().length(), left.feature().length());
        if (byExtent != 0) return byExtent;
        int byX = Double.compare(left.feature().centerX(), right.feature().centerX());
        return byX != 0 ? byX : Double.compare(left.feature().centerZ(), right.feature().centerZ());
    };

    private Relief() { }

    public static List<Feature> find(Terrain terrain) {
        if (terrain == null || terrain.radius() < 3) return List.of();
        Grid grid = new Grid(terrain);
        int fineRadius = Math.min(3, Math.max(1, grid.radius / 2));
        int middleRadius = Math.min(9, Math.max(2, grid.radius / 2));
        int coarseRadius = Math.min(22, Math.max(6, grid.radius / 2));
        double[] contrast = new double[grid.count];
        Arrays.fill(contrast, Double.NaN);
        for (int row = 0; row < grid.width; row++) {
            for (int column = 0; column < grid.width; column++) {
                int index = row * grid.width + column;
                if (!Double.isFinite(grid.heights[index])) continue;
                double fine = grid.mean(row, column, fineRadius);
                double middle = grid.mean(row, column, middleRadius);
                double coarse = grid.mean(row, column, coarseRadius);
                if (Double.isFinite(fine) && Double.isFinite(middle) && Double.isFinite(coarse)) {
                    contrast[index] = (fine - middle) * 0.62 + (middle - coarse) * 0.38;
                }
            }
        }
        SeedPool peaks = new SeedPool();
        SeedPool valleys = new SeedPool();
        for (int row = 0; row < grid.width; row++) {
            for (int column = 0; column < grid.width; column++) {
                int index = row * grid.width + column;
                double value = contrast[index];
                if (!Double.isFinite(value)) continue;
                if (value >= MIN_CONTRAST && isSeed(grid, contrast, index, value, true)) {
                    peaks.offer(index, value);
                } else if (value <= -MIN_CONTRAST && isSeed(grid, contrast, index, value, false)) {
                    valleys.offer(index, -value);
                }
            }
        }
        List<Profile> profiles = new ArrayList<>();
        for (int sign = 0; sign < 2; sign++) {
            boolean peak = sign == 0;
            for (int seedIndex : (peak ? peaks : valleys).sorted()) {
                Profile profile = profile(grid, seedIndex, peak);
                if (profile != null) profiles.add(profile);
            }
        }
        profiles.sort(PROFILE_ORDER);
        List<Profile> selected = new ArrayList<>();
        for (int position = 0; position < profiles.size() && selected.size() < MAX_FEATURES; position++) {
            Profile candidate = profiles.get(position);
            if (!duplicate(candidate, selected)) selected.add(candidate);
        }
        List<Feature> features = new ArrayList<>(selected.size());
        for (Profile profile : selected) features.add(profile.feature());
        return List.copyOf(features);
    }

    private static boolean isSeed(Grid grid, double[] contrast, int index, double strength, boolean peak) {
        int row = index / grid.width;
        int column = index % grid.width;
        for (int direction = 0; direction < SEED_ROWS.length; direction++) {
            int neighborRow = row + SEED_ROWS[direction];
            int neighborColumn = column + SEED_COLUMNS[direction];
            if (neighborRow < 0 || neighborRow >= grid.width || neighborColumn < 0 || neighborColumn >= grid.width) continue;
            int neighbor = neighborRow * grid.width + neighborColumn;
            double other = contrast[neighbor];
            if (!Double.isFinite(other)) continue;
            if (peak ? other > strength + EPSILON : other < strength - EPSILON) return false;
            if (Math.abs(other - strength) <= EPSILON) {
                int centerDistance = Math.abs(row - grid.radius) + Math.abs(column - grid.radius);
                int otherDistance = Math.abs(neighborRow - grid.radius) + Math.abs(neighborColumn - grid.radius);
                if (otherDistance < centerDistance || otherDistance == centerDistance && neighbor < index) return false;
            }
        }
        return true;
    }

    private static Profile profile(Grid grid, int seedIndex, boolean peak) {
        double outerHeight = grid.outer(seedIndex, peak);
        double seedHeight = grid.heights[seedIndex];
        if (!Double.isFinite(outerHeight)) return null;
        double initialProminence = peak ? seedHeight - outerHeight : outerHeight - seedHeight;
        if (initialProminence < MIN_PROMINENCE) return null;
        double threshold = peak ? outerHeight + initialProminence * 0.12
                : outerHeight - initialProminence * 0.12;
        int stamp = grid.nextStamp();
        int apexRow = seedIndex / grid.width;
        int apexColumn = seedIndex % grid.width;
        double apexX = grid.minimumX + apexColumn + 0.5;
        double apexZ = grid.minimumZ + apexRow + 0.5;
        int head = 0;
        int tail = 0;
        grid.queue[tail++] = seedIndex;
        grid.marks[seedIndex] = stamp;
        double sumX = 0.0, sumZ = 0.0, sumXX = 0.0, sumZZ = 0.0, sumXZ = 0.0;
        double minimumHeight = Double.POSITIVE_INFINITY;
        double maximumHeight = Double.NEGATIVE_INFINITY;
        while (head < tail) {
            int current = grid.queue[head++];
            int row = current / grid.width;
            int column = current % grid.width;
            double worldX = grid.minimumX + column + 0.5;
            double worldZ = grid.minimumZ + row + 0.5;
            double height = grid.heights[current];
            minimumHeight = Math.min(minimumHeight, height);
            maximumHeight = Math.max(maximumHeight, height);
            sumX += worldX;
            sumZ += worldZ;
            sumXX += column * column;
            sumZZ += row * row;
            sumXZ += column * row;
            for (int direction = 0; direction < STEP_X.length; direction++) {
                int nextRow = row + STEP_Z[direction];
                int nextColumn = column + STEP_X[direction];
                if (nextRow < 0 || nextRow >= grid.width || nextColumn < 0 || nextColumn >= grid.width) continue;
                int next = nextRow * grid.width + nextColumn;
                double nextHeight = grid.heights[next];
                if (!Double.isFinite(nextHeight) || grid.marks[next] == stamp) continue;
                if (peak ? nextHeight < threshold : nextHeight > threshold) continue;
                double offsetX = grid.minimumX + nextColumn + 0.5 - apexX;
                double offsetZ = grid.minimumZ + nextRow + 0.5 - apexZ;
                if (offsetX * offsetX + offsetZ * offsetZ > GROW_RADIUS * GROW_RADIUS) continue;
                grid.marks[next] = stamp;
                grid.queue[tail++] = next;
            }
        }
        int area = tail;
        if (area < 24) return null;
        double prominence = peak ? maximumHeight - outerHeight : outerHeight - minimumHeight;
        if (prominence < MIN_PROMINENCE) return null;
        double meanX = sumX / area;
        double meanZ = sumZ / area;
        double localX = meanX - grid.minimumX - 0.5, localZ = meanZ - grid.minimumZ - 0.5;
        double varianceX = Math.max(0.0, sumXX / area - localX * localX);
        double varianceZ = Math.max(0.0, sumZZ / area - localZ * localZ);
        double covariance = sumXZ / area - localX * localZ;
        double axisAngle = Math.atan2(2.0 * covariance, varianceX - varianceZ) * 0.5;
        double longX = Math.cos(axisAngle);
        double longZ = Math.sin(axisAngle);
        double shortX = -longZ;
        double shortZ = longX;
        double minLong = Double.POSITIVE_INFINITY, maxLong = Double.NEGATIVE_INFINITY;
        double minShort = Double.POSITIVE_INFINITY, maxShort = Double.NEGATIVE_INFINITY;
        for (int position = 0; position < area; position++) {
            int cell = grid.queue[position];
            double worldX = grid.minimumX + cell % grid.width + 0.5;
            double worldZ = grid.minimumZ + cell / grid.width + 0.5;
            double longProjection = worldX * longX + worldZ * longZ;
            double shortProjection = worldX * shortX + worldZ * shortZ;
            minLong = Math.min(minLong, longProjection);
            maxLong = Math.max(maxLong, longProjection);
            minShort = Math.min(minShort, shortProjection);
            maxShort = Math.max(maxShort, shortProjection);
        }
        double length = maxLong - minLong + 1.0;
        double width = maxShort - minShort + 1.0;
        if (width > length) {
            length = maxShort - minShort + 1.0;
            width = maxLong - minLong + 1.0;
            double swap = longX;
            longX = shortX;
            shortX = swap;
            swap = longZ;
            longZ = shortZ;
            shortZ = swap;
        }
        double fill = area / (length * width);
        if (length < 8.0 || width < 6.0 || fill < 0.22) return null;
        double central = grid.mean((int) Math.round(localZ), (int) Math.round(localX), 2);
        if (!Double.isFinite(central)) return null;
        for (int side : new int[]{-1, 1}) {
            double flank = 0;
            for (int distance = 3; distance <= width * 0.85 + 3; distance++) {
                int column = (int) Math.floor(meanX + side * distance * shortX) - grid.minimumX;
                int row = (int) Math.floor(meanZ + side * distance * shortZ) - grid.minimumZ;
                if (column < 0 || column >= grid.width || row < 0 || row >= grid.width) break;
                double elevation = grid.heights[row * grid.width + column];
                if (!Double.isFinite(elevation)) continue;
                flank = Math.max(flank, peak ? central - elevation : elevation - central);
            }
            if (flank < prominence * 0.4) return null;
        }
        double yaw = Math.atan2(-longX, longZ);
        if (yaw <= -Math.PI) yaw += Math.PI * 2.0;
        if (yaw >= Math.PI) yaw -= Math.PI * 2.0;
        Kind kind = !peak ? Kind.VALLEY : length > width * 1.55 ? Kind.RIDGE : Kind.PEAK;
        double heightScore = clamp((prominence - MIN_PROMINENCE) / 20.0);
        double sizeScore = clamp((length + width) / 76.0);
        double score = clamp(0.55 * heightScore + 0.25 * sizeScore + 0.20 * clamp(fill / 0.785));
        Feature feature = new Feature(kind, meanX, meanZ, peak ? outerHeight : minimumHeight,
                peak ? maximumHeight : outerHeight, length, width, yaw, score);
        return new Profile(feature, peak, prominence);
    }

    private static boolean duplicate(Profile candidate, List<Profile> selected) {
        for (Profile existing : selected) {
            if (candidate.peakKind() != existing.peakKind()) continue;
            double distance = Math.hypot(candidate.feature().centerX() - existing.feature().centerX(),
                    candidate.feature().centerZ() - existing.feature().centerZ());
            if (distance <= Math.min(candidate.feature().width(), existing.feature().width()) * 0.55) return true;
            var first = existing.feature();
            var next = candidate.feature();
            double across = Math.abs(Math.cos(first.yaw()) * (next.centerX() - first.centerX())
                    + Math.sin(first.yaw()) * (next.centerZ() - first.centerZ()));
            if (Math.abs(Math.cos(first.yaw() - next.yaw())) > 0.94 && across < first.width() * 0.4
                    && distance < Math.max(first.length(), next.length()) * 0.5) return true;
        }
        return false;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private record Profile(Feature feature, boolean peakKind, double prominence) { }

    private static final class SeedPool {
        private final int[] indices = new int[MAX_SEEDS];
        private final double[] strengths = new double[MAX_SEEDS];
        private int size;

        private void offer(int index, double strength) {
            int position = 0;
            while (position < size && (strengths[position] > strength + EPSILON
                    || Math.abs(strengths[position] - strength) <= EPSILON && indices[position] < index)) position++;
            if (position >= MAX_SEEDS) return;
            int last = Math.min(size, MAX_SEEDS - 1);
            for (int cursor = last; cursor > position; cursor--) {
                indices[cursor] = indices[cursor - 1];
                strengths[cursor] = strengths[cursor - 1];
            }
            if (size < MAX_SEEDS) size++;
            indices[position] = index;
            strengths[position] = strength;
        }

        private int[] sorted() {
            return Arrays.copyOf(indices, size);
        }
    }

    private static final class Grid {
        private final int radius, width, count, minimumX, minimumZ;
        private final double[] heights, sums;
        private final int[] validSums, marks, queue;
        private int stamp;

        private Grid(Terrain terrain) {
            radius = terrain.radius();
            width = radius * 2 + 1;
            count = width * width;
            minimumX = terrain.centerX() - radius;
            minimumZ = terrain.centerZ() - radius;
            heights = new double[count];
            Arrays.fill(heights, Double.NaN);
            for (int row = 0; row < width; row++) {
                for (int column = 0; column < width; column++) {
                    Terrain.Column sample = terrain.at(minimumX + column, minimumZ + row);
                    if (sample != null && sample.surface() != Terrain.DRY && sample.water() == Terrain.DRY
                            && sample.built() <= 0) heights[row * width + column] = sample.surface();
                }
            }
            int stride = width + 1;
            sums = new double[stride * stride];
            validSums = new int[stride * stride];
            for (int row = 0; row < width; row++) {
                double rowSum = 0.0;
                int rowValid = 0;
                int target = (row + 1) * stride + 1;
                int above = row * stride + 1;
                for (int column = 0; column < width; column++) {
                    double height = heights[row * width + column];
                    if (Double.isFinite(height)) {
                        rowSum += height;
                        rowValid++;
                    }
                    sums[target + column] = sums[above + column] + rowSum;
                    validSums[target + column] = validSums[above + column] + rowValid;
                }
            }
            marks = new int[count];
            queue = new int[count];
        }

        private double mean(int row, int column, int reach) {
            int rowStart = Math.max(0, row - reach);
            int rowEnd = Math.min(width, row + reach + 1);
            int columnStart = Math.max(0, column - reach);
            int columnEnd = Math.min(width, column + reach + 1);
            int area = (rowEnd - rowStart) * (columnEnd - columnStart);
            int valid = validSum(rowStart, columnStart, rowEnd, columnEnd);
            if (valid < 9 || valid * 4 < area * 3) return Double.NaN;
            return heightSum(rowStart, columnStart, rowEnd, columnEnd) / valid;
        }

        private double heightSum(int rowStart, int columnStart, int rowEnd, int columnEnd) {
            int stride = width + 1, topLeft = rowStart * stride + columnStart;
            int topRight = rowStart * stride + columnEnd, bottomLeft = rowEnd * stride + columnStart;
            int bottomRight = rowEnd * stride + columnEnd;
            return sums[bottomRight] - sums[topRight] - sums[bottomLeft] + sums[topLeft];
        }

        private int validSum(int rowStart, int columnStart, int rowEnd, int columnEnd) {
            int stride = width + 1, topLeft = rowStart * stride + columnStart;
            int topRight = rowStart * stride + columnEnd, bottomLeft = rowEnd * stride + columnStart;
            int bottomRight = rowEnd * stride + columnEnd;
            return validSums[bottomRight] - validSums[topRight] - validSums[bottomLeft] + validSums[topLeft];
        }

        private double outer(int start, boolean peak) {
            int startRow = start / width, startColumn = start % width;
            int reach = Math.min(30, Math.max(8, radius));
            double best = peak ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
            int area = 0, valid = 0;
            for (int row = Math.max(0, startRow - reach); row <= Math.min(width - 1, startRow + reach); row++) {
                for (int column = Math.max(0, startColumn - reach);
                     column <= Math.min(width - 1, startColumn + reach); column++) {
                    area++;
                    double height = heights[row * width + column];
                    if (!Double.isFinite(height)) continue;
                    valid++;
                    best = peak ? Math.min(best, height) : Math.max(best, height);
                }
            }
            return valid * 4 >= area ? best : Double.NaN;
        }

        private int nextStamp() {
            return ++stamp;
        }
    }
}
