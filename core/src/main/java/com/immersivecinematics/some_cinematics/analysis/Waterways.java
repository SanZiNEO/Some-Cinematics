package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class Waterways {
    public enum Kind {
        RIVER,
        SHORE,
        LAKE
    }

    public record Route(Kind kind, List<RiverAxis.Point> points) {
        public Route {
            if (kind == null) {
                throw new IllegalArgumentException("kind");
            }
            points = List.copyOf(points);
        }
    }

    private static final int[] AXIS_X = {1, 0, -1, 0, 1, 1, -1, -1};
    private static final int[] AXIS_Z = {0, 1, 0, -1, 1, -1, 1, -1};
    private static final int MAX_ROUTES = 4;
    private static final int MIN_POINTS = 7;
    private static final int MIN_COMPONENT_CELLS = 24;
    private static final int MIN_LAKE_CELLS = 48;
    private static final int SEED_COUNT = 4;
    private static final int WINDOW_CELLS = 18;
    private static final int MAX_WINDOWS_PER_PATH = 8;
    private static final double OVERLAP_LIMIT = 0.65;
    private static final Comparator<Path> PATH_ORDER = (left, right) -> {
        int byScore = Double.compare(right.score(), left.score());
        if (byScore != 0) {
            return byScore;
        }
        int byLength = Integer.compare(right.cells().length, left.cells().length);
        if (byLength != 0) {
            return byLength;
        }
        int byComponent = Integer.compare(left.component(), right.component());
        if (byComponent != 0) {
            return byComponent;
        }
        return Integer.compare(left.cells()[0], right.cells()[0]);
    };

    private Waterways() {
    }

    public static List<Route> find(Terrain terrain) {
        if (terrain == null) {
            return List.of();
        }
        Grid grid = new Grid(terrain);
        List<Path> rivers = new ArrayList<>();
        List<Path> shores = new ArrayList<>();
        List<Path> lakes = new ArrayList<>();
        for (int component = 1; component <= grid.componentCount; component++) {
            int componentSize = grid.componentSizes[component];
            if (componentSize < MIN_COMPONENT_CELLS) {
                continue;
            }
            List<Path> riverCandidates = pathsForComponent(grid, component, Mode.SKELETON);
            List<Path> validRivers = acceptedRivers(grid, riverCandidates);
            rivers.addAll(validRivers);
            List<Path> shoreCandidates = pathsForComponent(grid, component, Mode.SHORE);
            if (!shoreCandidates.isEmpty()) {
                shores.addAll(shoreCandidates);
            }
            if (validRivers.isEmpty() && componentSize >= MIN_LAKE_CELLS) {
                lakes.addAll(pathsForComponent(grid, component, Mode.WATER));
            }
        }
        List<Route> routes = new ArrayList<>();
        addRoutes(routes, grid, Kind.RIVER, choose(grid, rivers));
        addRoutes(routes, grid, Kind.SHORE, choose(grid, shores));
        addRoutes(routes, grid, Kind.LAKE, choose(grid, lakes));
        return List.copyOf(routes);
    }

    private static List<Path> acceptedRivers(Grid grid, List<Path> candidates) {
        List<Path> accepted = new ArrayList<>();
        for (Path candidate : candidates) {
            if (isRiverPath(grid, candidate.cells())) {
                accepted.add(candidate);
            }
        }
        return accepted;
    }

    private static boolean isRiverPath(Grid grid, int[] cells) {
        if (cells.length < MIN_POINTS) {
            return false;
        }
        int samples = Math.min(9, cells.length);
        int valid = 0;
        for (int sample = 0; sample < samples; sample++) {
            int position = samples == 1
                    ? 0
                    : (int) Math.round((double) sample * (cells.length - 1) / (samples - 1));
            if (grid.hasBothBanks(cells, position)) {
                valid++;
            }
        }
        return valid * 2 >= samples;
    }

    private static List<Path> pathsForComponent(Grid grid, int component, Mode mode) {
        int eligible = grid.countEligible(component, mode);
        if (eligible < MIN_POINTS) {
            return List.of();
        }
        int[] seeds = grid.chooseSeeds(component, mode);
        List<Path> candidates = new ArrayList<>();
        for (int seed : seeds) {
            int first = grid.farthest(seed, component, mode);
            int second = grid.farthest(first, component, mode);
            int[] cells = grid.extractPath(second);
            addPathCandidates(candidates, grid, component, cells);
        }
        return candidates;
    }

    private static void addPathCandidates(List<Path> candidates, Grid grid, int component, int[] cells) {
        if (cells.length < MIN_POINTS) {
            return;
        }
        addCandidate(candidates, grid, component, cells);
        if (cells.length <= MIN_POINTS) {
            return;
        }
        int window = Math.min(cells.length, WINDOW_CELLS);
        if (window == cells.length) {
            return;
        }
        int available = cells.length - window;
        int stride = Math.max(1, window / 2);
        int count = Math.min(MAX_WINDOWS_PER_PATH, available / stride + 1);
        for (int index = 0; index < count; index++) {
            int start = count == 1
                    ? 0
                    : (int) Math.round((double) index * available / (count - 1));
            int[] segment = Arrays.copyOfRange(cells, start, start + window);
            addCandidate(candidates, grid, component, segment);
        }
    }

    private static void addCandidate(List<Path> candidates, Grid grid, int component, int[] cells) {
        candidates.add(new Path(component, cells, grid.score(cells)));
    }

    private static List<Path> choose(Grid grid, List<Path> candidates) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<Path> ordered = new ArrayList<>(candidates);
        ordered.sort(PATH_ORDER);
        List<Path> chosen = new ArrayList<>();
        boolean[] picked = new boolean[ordered.size()];
        boolean[] componentPicked = new boolean[grid.componentCount + 1];
        for (int index = 0; index < ordered.size() && chosen.size() < MAX_ROUTES; index++) {
            Path candidate = ordered.get(index);
            if (componentPicked[candidate.component()]) {
                continue;
            }
            chosen.add(candidate);
            picked[index] = true;
            componentPicked[candidate.component()] = true;
        }
        for (int index = 0; index < ordered.size() && chosen.size() < MAX_ROUTES; index++) {
            if (picked[index]) {
                continue;
            }
            Path candidate = ordered.get(index);
            if (overlaps(candidate, chosen, grid.mark)) {
                continue;
            }
            chosen.add(candidate);
        }
        return chosen;
    }

    private static boolean overlaps(Path candidate, List<Path> chosen, int[] mark) {
        int token = 1;
        for (Path selected : chosen) {
            token++;
            for (int cell : selected.cells()) {
                mark[cell] = token;
            }
            int shared = 0;
            for (int cell : candidate.cells()) {
                if (mark[cell] == token) {
                    shared++;
                }
            }
            for (int cell : selected.cells()) mark[cell] = 0;
            if (shared > OVERLAP_LIMIT * Math.min(candidate.cells().length, selected.cells().length)) {
                return true;
            }
        }
        return false;
    }

    private static void addRoutes(List<Route> routes, Grid grid, Kind kind, List<Path> paths) {
        for (Path path : paths) {
            List<RiverAxis.Point> points = grid.materialize(path.cells(), kind);
            if (points.size() >= MIN_POINTS) {
                routes.add(new Route(kind, points));
            }
        }
    }

    private enum Mode {
        SKELETON,
        SHORE,
        WATER
    }

    private record Path(int component, int[] cells, double score) {
    }

    private static final class Grid {
        private final int size;
        private final int count;
        private final int minimumX;
        private final int minimumZ;
        private final int centerX;
        private final int centerZ;
        private final boolean[] known;
        private final boolean[] water;
        private final int[] waterLevel;
        private final int[] component;
        private final int[] componentSizes;
        private final int[] componentStarts;
        private final int[] componentCells;
        private final int[] queue;
        private final int[] bankDistance;
        private final boolean[] skeleton;
        private final int[] distance;
        private final int[] parent;
        private final int[] pathCells;
        private final int[] mark;
        private int componentCount;

        private Grid(Terrain terrain) {
            size = terrain.radius() * 2 + 1;
            count = size * size;
            minimumX = terrain.centerX() - terrain.radius();
            minimumZ = terrain.centerZ() - terrain.radius();
            centerX = terrain.centerX();
            centerZ = terrain.centerZ();
            known = new boolean[count];
            water = new boolean[count];
            waterLevel = new int[count];
            component = new int[count];
            componentSizes = new int[count + 1];
            componentStarts = new int[count + 1];
            componentCells = new int[count];
            queue = new int[count];
            bankDistance = new int[count];
            distance = new int[count];
            parent = new int[count];
            pathCells = new int[count];
            mark = new int[count];
            for (int row = 0; row < size; row++) {
                for (int column = 0; column < size; column++) {
                    Terrain.Column sample = terrain.at(minimumX + column, minimumZ + row);
                    if (sample == null) {
                        continue;
                    }
                    int index = row * size + column;
                    known[index] = true;
                    waterLevel[index] = sample.water();
                    water[index] = sample.water() != Terrain.DRY;
                }
            }
            buildBanks();
            collectComponents();
            skeleton = thinChannels();
        }

        private int step(int index, int direction) {
            int row = index / size + AXIS_Z[direction];
            int column = index % size + AXIS_X[direction];
            if (row < 0 || row >= size || column < 0 || column >= size) {
                return -1;
            }
            return row * size + column;
        }

        private boolean touchesBank(int index) {
            for (int direction = 0; direction < 4; direction++) {
                int next = step(index, direction);
                if (next >= 0 && known[next] && !water[next]) {
                    return true;
                }
            }
            return false;
        }

        private boolean continues(int first, int second) {
            return Math.abs(waterLevel[first] - waterLevel[second]) <= 1;
        }

        private void buildBanks() {
            int head = 0;
            int tail = 0;
            for (int index = 0; index < count; index++) {
                if (water[index] && touchesBank(index)) {
                    bankDistance[index] = 1;
                    queue[tail++] = index;
                }
            }
            while (head < tail) {
                int current = queue[head++];
                for (int direction = 0; direction < 4; direction++) {
                    int next = step(current, direction);
                    if (next < 0 || !water[next] || bankDistance[next] != 0 || !continues(current, next)) {
                        continue;
                    }
                    bankDistance[next] = bankDistance[current] + 1;
                    queue[tail++] = next;
                }
            }
        }

        private void collectComponents() {
            int written = 0;
            for (int index = 0; index < count; index++) {
                if (!water[index] || component[index] != 0) {
                    continue;
                }
                int id = ++componentCount;
                componentStarts[id] = written;
                int componentSize = collect(index, id, written);
                componentSizes[id] = componentSize;
                written += componentSize;
            }
        }

        private int collect(int start, int id, int outputStart) {
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            component[start] = id;
            while (head < tail) {
                int current = queue[head];
                componentCells[outputStart + head] = current;
                head++;
                for (int direction = 0; direction < 4; direction++) {
                    int next = step(current, direction);
                    if (next < 0 || !water[next] || component[next] != 0 || !continues(current, next)) {
                        continue;
                    }
                    component[next] = id;
                    queue[tail++] = next;
                }
            }
            return tail;
        }

        private boolean eligible(int index, int id, Mode mode) {
            if (index < 0 || !water[index] || component[index] != id) {
                return false;
            }
            return switch (mode) {
                case SKELETON -> skeleton[index];
                case SHORE -> bankDistance[index] == 1;
                case WATER -> true;
            };
        }

        private static final int[] RING = {3, 5, 0, 4, 1, 6, 2, 7};

        private boolean[] thinChannels() {
            boolean[] line = new boolean[count];
            for (int cell = 0; cell < count; cell++) {
                line[cell] = water[cell] && bankDistance[cell] > 0 && componentSizes[component[cell]] >= MIN_COMPONENT_CELLS;
            }
            boolean changed;
            do {
                changed = false;
                for (int pass = 0; pass < 2; pass++) {
                    int pending = 0;
                    for (int cell = 0; cell < count; cell++) {
                        if (!line[cell]) continue;
                        int mask = neighbors(line, cell);
                        int degree = Integer.bitCount(mask);
                        if (degree < 2 || degree > 6) continue;
                        int rotated = ((mask << 1) & 255) | (mask >>> 7);
                        if (Integer.bitCount(mask & ~rotated) != 1) continue;
                        int first = pass == 0 ? 0x15 : 0x45, second = pass == 0 ? 0x54 : 0x51;
                        if ((mask & first) != first && (mask & second) != second) queue[pending++] = cell;
                    }
                    for (int index = 0; index < pending; index++) line[queue[index]] = false;
                    changed |= pending > 0;
                }
            } while (changed);
            for (int cell = 0; cell < count; cell++) {
                if (!line[cell] || Integer.bitCount(neighbors(line, cell)) != 1) continue;
                int length = 0, previous = -1, cursor = cell;
                int limit = Math.min(8, Math.max(3, bankDistance[cell] + 1));
                while (length < limit) {
                    int mask = neighbors(line, cursor);
                    if (Integer.bitCount(mask) > 2) {
                        for (int index = 0; index < length; index++) line[queue[index]] = false;
                        break;
                    }
                    int next = -1;
                    for (int bit = 0; bit < 8; bit++) {
                        if ((mask & (1 << bit)) != 0 && step(cursor, RING[bit]) != previous) next = step(cursor, RING[bit]);
                    }
                    if (next < 0) break;
                    queue[length++] = cursor;
                    previous = cursor;
                    cursor = next;
                }
            }
            return line;
        }

        private int neighbors(boolean[] line, int cell) {
            int mask = 0;
            for (int bit = 0; bit < 8; bit++) {
                int next = step(cell, RING[bit]);
                if (next >= 0 && line[next] && component[cell] == component[next] && continues(cell, next)) mask |= 1 << bit;
            }
            return mask;
        }

        private int countEligible(int id, Mode mode) {
            int start = componentStarts[id];
            int end = start + componentSizes[id];
            int eligible = 0;
            for (int position = start; position < end; position++) {
                if (eligible(componentCells[position], id, mode)) {
                    eligible++;
                }
            }
            return eligible;
        }

        private int[] chooseSeeds(int id, Mode mode) {
            int start = componentStarts[id];
            int end = start + componentSizes[id];
            int capacity = Math.min(SEED_COUNT, componentSizes[id]);
            int[] seeds = new int[capacity];
            int countSeeds = 0;
            int best = -1;
            int bestBank = -1;
            for (int position = start; position < end; position++) {
                int cell = componentCells[position];
                if (!eligible(cell, id, mode)) {
                    continue;
                }
                if (bankDistance[cell] > bestBank
                        || bankDistance[cell] == bestBank && cell < best) {
                    best = cell;
                    bestBank = bankDistance[cell];
                }
            }
            if (best < 0) {
                return new int[0];
            }
            seeds[countSeeds++] = best;
            while (countSeeds < capacity) {
                int nextSeed = -1;
                long farthest = -1;
                for (int position = start; position < end; position++) {
                    int cell = componentCells[position];
                    if (!eligible(cell, id, mode) || used(cell, seeds, countSeeds)) {
                        continue;
                    }
                    long nearest = nearestSquared(cell, seeds, countSeeds);
                    if (nearest > farthest
                            || nearest == farthest && cell < nextSeed) {
                        nextSeed = cell;
                        farthest = nearest;
                    }
                }
                if (nextSeed < 0) {
                    break;
                }
                seeds[countSeeds++] = nextSeed;
            }
            return Arrays.copyOf(seeds, countSeeds);
        }

        private boolean used(int cell, int[] seeds, int countSeeds) {
            for (int index = 0; index < countSeeds; index++) {
                if (seeds[index] == cell) {
                    return true;
                }
            }
            return false;
        }

        private long nearestSquared(int cell, int[] seeds, int countSeeds) {
            int row = cell / size;
            int column = cell % size;
            long nearest = Long.MAX_VALUE;
            for (int index = 0; index < countSeeds; index++) {
                int seedRow = seeds[index] / size;
                int seedColumn = seeds[index] % size;
                long rowOffset = row - seedRow;
                long columnOffset = column - seedColumn;
                nearest = Math.min(nearest, rowOffset * rowOffset + columnOffset * columnOffset);
            }
            return nearest;
        }

        private int farthest(int start, int id, Mode mode) {
            reset(id);
            int head = 0;
            int tail = 0;
            int farthest = start;
            queue[tail++] = start;
            distance[start] = 0;
            while (head < tail) {
                int current = queue[head++];
                for (int direction = 0; direction < 8; direction++) {
                    int next = step(current, direction);
                    if (next < 0
                            || distance[next] >= 0
                            || !eligible(next, id, mode)
                            || !continues(current, next)) {
                        continue;
                    }
                    distance[next] = distance[current] + 1;
                    parent[next] = current;
                    queue[tail++] = next;
                    if (distance[next] > distance[farthest]) {
                        farthest = next;
                    }
                }
            }
            return farthest;
        }

        private void reset(int id) {
            int start = componentStarts[id];
            int end = start + componentSizes[id];
            for (int position = start; position < end; position++) {
                int cell = componentCells[position];
                distance[cell] = -1;
                parent[cell] = -1;
            }
        }

        private int[] extractPath(int endpoint) {
            int length = 0;
            for (int current = endpoint; current >= 0; current = parent[current]) {
                pathCells[length++] = current;
            }
            int[] result = new int[length];
            for (int index = 0; index < length; index++) {
                result[index] = pathCells[length - index - 1];
            }
            return result;
        }

        private double score(int[] cells) {
            double length = 0.0;
            double bankSum = 0.0;
            double nearest = Double.MAX_VALUE;
            int turns = 0;
            for (int position = 0; position < cells.length; position++) {
                int cell = cells[position];
                int row = cell / size;
                int column = cell % size;
                double worldX = minimumX + column + 0.5;
                double worldZ = minimumZ + row + 0.5;
                nearest = Math.min(nearest, Math.hypot(worldX - centerX, worldZ - centerZ));
                bankSum += bankDistance[cell];
                if (position == 0) {
                    continue;
                }
                int before = cells[position - 1];
                double stepX = worldX - (minimumX + before % size + 0.5);
                double stepZ = worldZ - (minimumZ + before / size + 0.5);
                length += Math.hypot(stepX, stepZ);
                if (position + 1 >= cells.length) {
                    continue;
                }
                int after = cells[position + 1];
                double nextX = minimumX + after % size + 0.5 - worldX;
                double nextZ = minimumZ + after / size + 0.5 - worldZ;
                double stepLength = Math.hypot(stepX, stepZ);
                double nextLength = Math.hypot(nextX, nextZ);
                if (stepLength > 1e-9 && nextLength > 1e-9) {
                    double cross = Math.abs(stepX * nextZ - stepZ * nextX)
                            / (stepLength * nextLength);
                    if (cross > 0.35) {
                        turns++;
                    }
                }
            }
            double averageBank = bankSum / cells.length;
            double proximity = 24.0 / (1.0 + nearest * 0.08);
            return length / (1.0 + nearest * 0.035)
                    + averageBank * 2.0
                    + Math.min(12, turns) * 0.4
                    + proximity;
        }

        private boolean hasBothBanks(int[] cells, int position) {
            int cell = cells[position];
            int span = Math.min(6, Math.max(2, bankDistance[cell] / 2));
            int before = cells[Math.max(0, position - span)];
            int after = cells[Math.min(cells.length - 1, position + span)];
            double beforeX = minimumX + before % size + 0.5;
            double beforeZ = minimumZ + before / size + 0.5;
            double afterX = minimumX + after % size + 0.5;
            double afterZ = minimumZ + after / size + 0.5;
            double tangentX = afterX - beforeX;
            double tangentZ = afterZ - beforeZ;
            double tangentLength = Math.hypot(tangentX, tangentZ);
            double normalX = tangentLength < 1e-9 ? 1.0 : -tangentZ / tangentLength;
            double normalZ = tangentLength < 1e-9 ? 0.0 : tangentX / tangentLength;
            double worldX = minimumX + cell % size + 0.5;
            double worldZ = minimumZ + cell / size + 0.5;
            double left = ray(worldX, worldZ, -normalX, -normalZ, waterLevel[cell]);
            double right = ray(worldX, worldZ, normalX, normalZ, waterLevel[cell]);
            return left > 0 && right > 0 && left + right >= 3.5 && left + right <= 36;
        }

        private double ray(double centerX, double centerZ, double directionX, double directionZ, int level) {
            double lastWater = 0.0;
            double limit = size * 2.0;
            for (double offset = 0.5; offset <= limit; offset += 0.5) {
                int row = (int) Math.floor(centerZ + directionZ * offset) - minimumZ;
                int column = (int) Math.floor(centerX + directionX * offset) - minimumX;
                if (row < 0 || row >= size || column < 0 || column >= size) {
                    return -1.0;
                }
                int index = row * size + column;
                if (!known[index]) {
                    return -1.0;
                }
                if (!water[index] || Math.abs(waterLevel[index] - level) > 1) {
                    return lastWater + 0.5;
                }
                lastWater = offset;
            }
            return -1.0;
        }

        private double waterReach(double centerX, double centerZ, double directionX, double directionZ, int level) {
            double lastWater = -1.0;
            double limit = size * 2.0;
            for (double offset = 0.5; offset <= limit; offset += 0.5) {
                int row = (int) Math.floor(centerZ + directionZ * offset) - minimumZ;
                int column = (int) Math.floor(centerX + directionX * offset) - minimumX;
                if (row < 0 || row >= size || column < 0 || column >= size) {
                    break;
                }
                int index = row * size + column;
                if (!known[index]
                        || !water[index]
                        || Math.abs(waterLevel[index] - level) > 1) {
                    break;
                }
                lastWater = offset;
            }
            return lastWater < 0.0 ? -1.0 : lastWater + 0.5;
        }

        private List<RiverAxis.Point> materialize(int[] cells, Kind kind) {
            List<RiverAxis.Point> points = new ArrayList<>(cells.length);
            for (int position = 0; position < cells.length; position++) {
                int cell = cells[position];
                int span = Math.min(6, Math.max(2, bankDistance[cell] / 2));
                int before = cells[Math.max(0, position - span)];
                int after = cells[Math.min(cells.length - 1, position + span)];
                double beforeX = minimumX + before % size + 0.5;
                double beforeZ = minimumZ + before / size + 0.5;
                double afterX = minimumX + after % size + 0.5;
                double afterZ = minimumZ + after / size + 0.5;
                double tangentX = afterX - beforeX;
                double tangentZ = afterZ - beforeZ;
                double tangentLength = Math.hypot(tangentX, tangentZ);
                double normalX = tangentLength < 1e-9 ? 1.0 : -tangentZ / tangentLength;
                double normalZ = tangentLength < 1e-9 ? 0.0 : tangentX / tangentLength;
                double worldX = minimumX + cell % size + 0.5;
                double worldZ = minimumZ + cell / size + 0.5;
                int level = waterLevel[cell];
                double left = ray(worldX, worldZ, -normalX, -normalZ, level);
                double right = ray(worldX, worldZ, normalX, normalZ, level);
                double width;
                if (left >= 0.0 && right >= 0.0) {
                    width = left + right;
                } else if (kind == Kind.LAKE) {
                    double lakeLeft = waterReach(worldX, worldZ, -normalX, -normalZ, level);
                    double lakeRight = waterReach(worldX, worldZ, normalX, normalZ, level);
                    width = Math.max(0.0, lakeLeft) + Math.max(0.0, lakeRight);
                } else {
                    width = 2.0 * bankDistance[cell];
                }
                if (!Double.isFinite(width) || width <= 0.0) {
                    width = 1.0;
                }
                if (kind == Kind.RIVER && left > 0 && right > 0 && width <= 36) {
                    double shift = Math.max(-width * 0.18, Math.min(width * 0.18, (right - left) * 0.5));
                    worldX += normalX * shift;
                    worldZ += normalZ * shift;
                }
                points.add(new RiverAxis.Point(worldX, level, worldZ, width));
            }
            return List.copyOf(points);
        }
    }
}
