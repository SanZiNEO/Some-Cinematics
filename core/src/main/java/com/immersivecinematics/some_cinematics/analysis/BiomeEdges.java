package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BiomeEdges {
    public record Point(double x, double y, double z) {}
    public record Route(String biome, String neighbor, List<Point> points, double score) {
        public Route { points = List.copyOf(points); }
    }

    private static final int MAX_ROUTES = 10;
    private static final int MIN_LENGTH = 8;
    private static final int SMOOTH_RADIUS = 2;
    private static final double MAX_STEP = 3.0;
    private static final int[] COLUMN_STEP = {1, 0, -1, 0, 1, 1, -1, -1};
    private static final int[] ROW_STEP = {0, 1, 0, -1, 1, -1, 1, -1};
    private static final Comparator<Route> ROUTE_ORDER = BiomeEdges::compareRoutes;

    private BiomeEdges() {
    }

    public static List<Route> find(Terrain terrain) {
        if (terrain == null) {
            return List.of();
        }
        Scan scan = new Scan(terrain);
        List<Route> borders = scan.borders();
        List<Route> interiors = scan.interiors();
        List<Route> chosen = new ArrayList<>();
        Set<String> covered = new HashSet<>();
        borders.sort(ROUTE_ORDER);
        interiors.sort(ROUTE_ORDER);
        for (Route route : borders) {
            if (chosen.size() < MAX_ROUTES && (!covered.contains(route.biome())
                    || route.neighbor() != null && !covered.contains(route.neighbor()))) {
                chosen.add(route);
                cover(route, covered);
            }
        }
        for (Route route : borders) {
            if (chosen.size() < MAX_ROUTES && !chosen.contains(route)) {
                chosen.add(route);
                cover(route, covered);
            }
        }
        for (Route route : interiors) {
            if (chosen.size() < MAX_ROUTES && (!covered.contains(route.biome()) || length(route.points()) >= terrain.radius() * 0.72)) {
                chosen.add(route);
                covered.add(route.biome());
            }
        }
        chosen.sort(ROUTE_ORDER);
        return List.copyOf(chosen);
    }

    private static void cover(Route route, Set<String> covered) {
        covered.add(route.biome());
        if (route.neighbor() != null) {
            covered.add(route.neighbor());
        }
    }

    private static int compareRoutes(Route left, Route right) {
        int result = Double.compare(right.score(), left.score());
        if (result == 0) {
            result = Double.compare(length(right.points()), length(left.points()));
        }
        if (result == 0) {
            result = left.biome().compareTo(right.biome());
        }
        if (result == 0) {
            result = neighbor(left).compareTo(neighbor(right));
        }
        if (result == 0) {
            result = Double.compare(left.points().get(0).x(), right.points().get(0).x());
        }
        return result == 0
                ? Double.compare(left.points().get(0).z(), right.points().get(0).z()) : result;
    }

    private static String neighbor(Route route) {
        return route.neighbor() == null ? "" : route.neighbor();
    }

    private static double contrast(String first, String second) {
        Set<String> firstWords = words(first);
        Set<String> secondWords = words(second);
        if (firstWords.isEmpty() || secondWords.isEmpty()) {
            return first.equals(second) ? 0.0 : 1.0;
        }
        int shared = 0;
        for (String word : firstWords) {
            if (secondWords.contains(word)) {
                shared++;
            }
        }
        int combined = firstWords.size() + secondWords.size() - shared;
        return combined == 0 ? 1.0 : 1.0 - (double) shared / combined;
    }

    private static Set<String> words(String biome) {
        int colon = biome.indexOf(':');
        String path = colon < 0 ? biome : biome.substring(colon + 1);
        Set<String> result = new LinkedHashSet<>();
        for (String part : path.split("[^A-Za-z0-9]+")) {
            if (!part.isEmpty()) {
                result.add(part);
            }
        }
        return result;
    }

    private static double score(double routeLength, double contrast, boolean border, int radius) {
        double reach = Math.min(1.0, routeLength / Math.max(16.0, radius * 2.0));
        double value = border ? 0.15 + 0.50 * reach + 0.30 * contrast : 0.10 + 0.52 * reach;
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static double length(List<Point> points) {
        double total = 0.0;
        for (int index = 1; index < points.size(); index++) {
            Point before = points.get(index - 1);
            Point after = points.get(index);
            total += Math.hypot(after.x() - before.x(), after.z() - before.z());
        }
        return total;
    }

    private static List<Point> longer(List<Point> first, List<Point> second) {
        return length(second) > length(first) ? second : first;
    }

    private record Edge(String first, String second) {
        private Edge {
            if (first.compareTo(second) > 0) {
                String swap = first;
                first = second;
                second = swap;
            }
        }
    }

    private static final class Scan {
        private final Terrain terrain;
        private final String[] resolved;
        private final String[] componentBiome;
        private final int[] component;
        private final int[] componentSize;
        private final int[] queue;
        private final int[] distance;
        private final int[] parent;
        private final Set<String> substantial = new HashSet<>();
        private final int radius;
        private final int size;
        private final int count;
        private final int minimumX;
        private final int minimumZ;
        private final int minimumArea;
        private int componentCount;

        private Scan(Terrain terrain) {
            this.terrain = terrain;
            radius = terrain.radius();
            size = radius * 2 + 1;
            count = size * size;
            minimumX = terrain.centerX() - radius;
            minimumZ = terrain.centerZ() - radius;
            String[] actual = new String[count];
            int visible = 0;
            for (int row = 0; row < size; row++) {
                for (int column = 0; column < size; column++) {
                    Terrain.Column sample = terrain.at(minimumX + column, minimumZ + row);
                    if (sample == null || sample.biome() == null || sample.biome().isBlank()) {
                        continue;
                    }
                    actual[row * size + column] = sample.biome();
                    visible++;
                }
            }
            resolved = new String[count];
            Map<String, Integer> votes = new HashMap<>();
            for (int row = 0; row < size; row++) {
                for (int column = 0; column < size; column++) {
                    int index = row * size + column;
                    String center = actual[index];
                    if (center == null) {
                        continue;
                    }
                    votes.clear();
                    int neighbors = 0;
                    for (int rowOffset = -1; rowOffset <= 1; rowOffset++) {
                        for (int columnOffset = -1; columnOffset <= 1; columnOffset++) {
                            int sampleRow = row + rowOffset;
                            int sampleColumn = column + columnOffset;
                            if (sampleRow < 0 || sampleRow >= size
                                    || sampleColumn < 0 || sampleColumn >= size) {
                                continue;
                            }
                            String biome = actual[sampleRow * size + sampleColumn];
                            if (biome != null) {
                                votes.merge(biome, 1, Integer::sum);
                                neighbors++;
                            }
                        }
                    }
                    String best = center;
                    int bestCount = -1;
                    for (Map.Entry<String, Integer> vote : votes.entrySet()) {
                        int amount = vote.getValue();
                        if (amount > bestCount
                                || amount == bestCount && vote.getKey().compareTo(best) < 0) {
                            best = vote.getKey();
                            bestCount = amount;
                        }
                    }
                    resolved[index] = neighbors >= 5 ? best : center;
                }
            }
            component = new int[count];
            componentSize = new int[count + 1];
            componentBiome = new String[count + 1];
            queue = new int[count];
            distance = new int[count];
            parent = new int[count];
            collectComponents();
            minimumArea = Math.max(9, Math.min(128, visible / 120));
            for (int identifier = 1; identifier <= componentCount; identifier++) {
                if (componentSize[identifier] >= minimumArea) {
                    substantial.add(componentBiome[identifier]);
                }
            }
        }

        private void collectComponents() {
            for (int start = 0; start < count; start++) {
                if (resolved[start] == null || component[start] != 0) {
                    continue;
                }
                int identifier = ++componentCount;
                int head = 0;
                int tail = 0;
                queue[tail++] = start;
                component[start] = identifier;
                componentBiome[identifier] = resolved[start];
                while (head < tail) {
                    int current = queue[head++];
                    for (int direction = 0; direction < 4; direction++) {
                        int next = step(current, direction);
                        if (next >= 0 && resolved[next] != null && component[next] == 0
                                && resolved[next].equals(resolved[current])) {
                            component[next] = identifier;
                            queue[tail++] = next;
                        }
                    }
                }
                componentSize[identifier] = tail;
            }
        }

        private List<Route> borders() {
            Map<Edge, Set<Integer>> boundaries = new HashMap<>();
            for (int index = 0; index < count; index++) {
                String biome = resolved[index];
                if (biome == null) {
                    continue;
                }
                for (int direction = 0; direction < 4; direction++) {
                    int next = step(index, direction);
                    if (next < 0 || resolved[next] == null || resolved[next].equals(biome)) {
                        continue;
                    }
                    Edge edge = new Edge(biome, resolved[next]);
                    boundaries.computeIfAbsent(edge, unused -> new LinkedHashSet<>())
                            .add(biome.compareTo(resolved[next]) < 0 ? index : next);
                }
            }
            List<Route> routes = new ArrayList<>();
            for (Map.Entry<Edge, Set<Integer>> entry : boundaries.entrySet()) {
                Edge edge = entry.getKey();
                if (!substantial.contains(edge.first()) || !substantial.contains(edge.second())) {
                    continue;
                }
                var cells = entry.getValue();
                List<Point> points = List.of();
                while (cells.size() >= MIN_LENGTH) {
                    int first = search(cells.iterator().next(), cells);
                    int last = search(first, cells);
                    points = longer(points, materialize(cellPath(last)));
                    for (int index = 0; index < visitedCount; index++) cells.remove(queue[index]);
                }
                double routeLength = length(points);
                if (routeLength >= MIN_LENGTH) {
                    double value = score(routeLength, contrast(edge.first(), edge.second()), true, radius);
                    routes.add(new Route(edge.first(), edge.second(), points, value));
                }
            }
            return routes;
        }

        private List<Route> interiors() {
            Map<String, Integer> largest = new HashMap<>();
            for (int identifier = 1; identifier <= componentCount; identifier++) {
                if (componentSize[identifier] < minimumArea) {
                    continue;
                }
                Integer current = largest.get(componentBiome[identifier]);
                if (current == null || componentSize[identifier] > componentSize[current]) {
                    largest.put(componentBiome[identifier], identifier);
                }
            }
            List<String> names = new ArrayList<>(largest.keySet());
            Collections.sort(names);
            List<Route> routes = new ArrayList<>();
            for (String biome : names) {
                List<Point> points = materialize(interiorPath(largest.get(biome)));
                double routeLength = length(points);
                if (routeLength >= MIN_LENGTH) {
                    routes.add(new Route(biome, null, points, score(routeLength, 0.25, false, radius)));
                }
            }
            return routes;
        }

        private List<Point> interiorPath(int identifier) {
            int minimumColumn = Integer.MAX_VALUE;
            int maximumColumn = Integer.MIN_VALUE;
            int minimumRow = Integer.MAX_VALUE;
            int maximumRow = Integer.MIN_VALUE;
            for (int index = 0; index < count; index++) {
                if (component[index] == identifier) {
                    minimumColumn = Math.min(minimumColumn, index % size);
                    maximumColumn = Math.max(maximumColumn, index % size);
                    minimumRow = Math.min(minimumRow, index / size);
                    maximumRow = Math.max(maximumRow, index / size);
                }
            }
            boolean horizontal = maximumColumn - minimumColumn >= maximumRow - minimumRow;
            int lineCount = horizontal ? maximumRow - minimumRow + 1 : maximumColumn - minimumColumn + 1;
            int span = horizontal ? maximumColumn - minimumColumn + 1 : maximumRow - minimumRow + 1;
            int bestStart = -1;
            int bestStep = 0;
            int bestCount = 0;
            for (int lineIndex = 0; lineIndex < lineCount; lineIndex++) {
                int fixed = horizontal ? minimumRow + lineIndex : minimumColumn + lineIndex;
                int runStart = -1;
                for (int position = 0; position <= span; position++) {
                    boolean inside = position < span && (horizontal
                            ? component[fixed * size + minimumColumn + position]
                            : component[(minimumRow + position) * size + fixed]) == identifier;
                    if (inside && runStart < 0) {
                        runStart = position;
                    }
                    if (!inside && runStart >= 0) {
                        if (position - runStart > bestCount) {
                            bestCount = position - runStart;
                            bestStart = horizontal ? fixed * size + minimumColumn + runStart
                                    : (minimumRow + runStart) * size + fixed;
                            bestStep = horizontal ? 1 : size;
                        }
                        runStart = -1;
                    }
                }
            }
            if (bestStart < 0) {
                return List.of();
            }
            List<Point> points = new ArrayList<>(bestCount);
            for (int offset = 0; offset < bestCount; offset++) {
                int cell = bestStart + offset * bestStep;
                points.add(new Point(minimumX + cell % size + 0.5, 0.0,
                        minimumZ + cell / size + 0.5));
            }
            return points;
        }

        private int visitedCount;

        private int search(int start, Set<Integer> members) {
            for (int index = 0; index < visitedCount; index++) distance[queue[index]] = 0;
            parent[start] = -1;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            distance[start] = 1;
            int farthest = start;
            while (head < tail) {
                int current = queue[head++];
                for (int direction = 0; direction < 8; direction++) {
                    int next = step(current, direction);
                    if (next < 0 || distance[next] != 0 || !members.contains(next)) {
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
            visitedCount = tail;
            return farthest;
        }

        private int step(int index, int direction) {
            int row = index / size + ROW_STEP[direction];
            int column = index % size + COLUMN_STEP[direction];
            return row < 0 || row >= size || column < 0 || column >= size
                    ? -1 : row * size + column;
        }

        private List<Point> cellPath(int end) {
            List<Point> points = new ArrayList<>();
            for (int current = end; current >= 0; current = parent[current]) {
                points.add(new Point(minimumX + current % size + 0.5, 0.0,
                        minimumZ + current / size + 0.5));
            }
            Collections.reverse(points);
            return points;
        }

        private List<Point> materialize(List<Point> raw) {
            List<Point> best = new ArrayList<>();
            List<Point> current = new ArrayList<>();
            Point previous = null;
            for (int index = 0; index < raw.size(); index++) {
                int from = Math.max(0, index - SMOOTH_RADIUS);
                int to = Math.min(raw.size(), index + SMOOTH_RADIUS + 1);
                double sumX = 0.0;
                double sumZ = 0.0;
                for (int sample = from; sample < to; sample++) {
                    sumX += raw.get(sample).x();
                    sumZ += raw.get(sample).z();
                }
                double worldX = Math.floor(sumX / (to - from)) + 0.5;
                double worldZ = Math.floor(sumZ / (to - from)) + 0.5;
                double worldY = heightAt(worldX, worldZ);
                if (!Double.isFinite(worldY) || previous != null
                        && Math.hypot(worldX - previous.x(), worldZ - previous.z()) > MAX_STEP) {
                    best = longer(best, current);
                    current = new ArrayList<>();
                    previous = null;
                }
                if (!Double.isFinite(worldY)) {
                    continue;
                }
                Point point = new Point(worldX, worldY, worldZ);
                if (previous == null || Math.hypot(worldX - previous.x(),
                        worldZ - previous.z()) >= 1e-9) {
                    current.add(point);
                    previous = point;
                }
            }
            return List.copyOf(longer(best, current));
        }

        private double heightAt(double worldX, double worldZ) {
            int blockX = (int) Math.floor(worldX);
            int blockZ = (int) Math.floor(worldZ);
            if (terrain.at(blockX, blockZ) == null) {
                return Double.NaN;
            }
            int maximumY = Integer.MIN_VALUE;
            for (int offsetZ = -2; offsetZ <= 2; offsetZ++) {
                for (int offsetX = -2; offsetX <= 2; offsetX++) {
                    Terrain.Column sample = terrain.at(blockX + offsetX, blockZ + offsetZ);
                    if (sample == null) {
                        continue;
                    }
                    maximumY = Math.max(maximumY, Math.max(sample.surface(), sample.canopy()));
                    if (sample.water() != Terrain.DRY) {
                        maximumY = Math.max(maximumY, sample.water());
                    }
                }
            }
            return maximumY + 3.0;
        }
    }
}
