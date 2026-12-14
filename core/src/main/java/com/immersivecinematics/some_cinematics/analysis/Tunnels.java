package com.immersivecinematics.some_cinematics.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

public final class Tunnels {
    public record Point(double x, double y, double z) {}

    public record Route(List<Point> points, double score, boolean opening) {
        public Route {
            if (points == null) throw new IllegalArgumentException("points");
            points = List.copyOf(points);
            score = Math.max(0.0, Math.min(1.0, score));
        }
    }

    private static final int MAX_ROUTES = 3;
    private static final int MIN_ROUTE_CELLS = 9;
    private static final int MIN_TARGET_GAP = 7;
    private static final int[][] STEPS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private Tunnels() {}

    public static List<Route> find(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ,
            BitSet air, double originX, double originY, double originZ) {
        return find(minX, minY, minZ, sizeX, sizeY, sizeZ, air, new BitSet(), new BitSet(), new BitSet(), originX, originY, originZ);
    }

    public static List<Route> find(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ,
            BitSet air, BitSet sky, BitSet water, BitSet lava, double originX, double originY, double originZ) {
        if (air == null || sizeX < 1 || sizeY < 1 || sizeZ < 1) return List.of();
        long total = (long) sizeX * sizeY * sizeZ;
        if (total > 512_000 || total <= 0 || air.isEmpty()) return List.of();
        return new World(minX, minY, minZ, sizeX, sizeY, sizeZ, air, sky, water, lava,
                originX, originY, originZ).routes();
    }

    private static final class World {
        private final int minX, minY, minZ, sizeX, sizeY, sizeZ, count, start, maxExtent;
        private final double diagonal;
        private final int[] clearance, queue, distance, parent, routeMark, pathLengths;
        private final BitSet sky, water, lava;
        private final int[] interior, liquidCost;
        private int componentSize;
        private int acceptedCount;

        private World(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ,
                BitSet air, BitSet sky, BitSet water, BitSet lava, double originX, double originY, double originZ) {
            this.sky = sky;
            this.water = water;
            this.lava = lava;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            count = sizeX * sizeY * sizeZ;
            maxExtent = Math.max(sizeX, Math.max(sizeY, sizeZ));
            diagonal = Math.sqrt((double) sizeX * sizeX + (double) sizeY * sizeY
                    + (double) sizeZ * sizeZ);
            clearance = new int[count];
            interior = new int[count];
            liquidCost = new int[count];
            queue = new int[count];
            distance = new int[count];
            parent = new int[count];
            routeMark = new int[count];
            pathLengths = new int[MAX_ROUTES];
            Arrays.fill(distance, -1);
            Arrays.fill(parent, -1);
            int nearest = -1;
            double nearestSquared = Double.POSITIVE_INFINITY;
            for (int localY = 0; localY < sizeY; localY++) {
                for (int localZ = 0; localZ < sizeZ; localZ++) {
                    for (int localX = 0; localX < sizeX; localX++) {
                        int index = index(localX, localY, localZ);
                        if (!air.get(index)) continue;
                        double offsetX = originX - (minX + localX + 0.5);
                        double offsetY = originY - (minY + localY + 0.5);
                        double offsetZ = originZ - (minZ + localZ + 0.5);
                        double squared = offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ;
                        if (squared < nearestSquared) {
                            nearest = index;
                            nearestSquared = squared;
                        }
                    }
                }
            }
            start = nearestSquared <= 4 ? nearest : -1;
            if (start < 0) return;
            int head = 0;
            int tail = 1;
            distance[start] = 0;
            queue[0] = start;
            while (head < tail) {
                int current = queue[head++];
                for (int direction = 0; direction < STEPS.length; direction++) {
                    int next = neighbor(current, direction);
                    if (next >= 0 && distance[next] < 0 && air.get(next)) {
                        distance[next] = distance[current] + 1;
                        queue[tail++] = next;
                    }
                }
            }
            componentSize = tail;
            int[] ordered = Arrays.copyOf(queue, componentSize);
            head = 0;
            tail = 0;
            for (int index = 0; index < count; index++) {
                if (distance[index] < 0) continue;
                for (int direction = 0; direction < STEPS.length; direction++) {
                    if (sizeX == 1 && direction < 2 || sizeZ == 1 && direction >= 4) continue;
                    int next = neighbor(index, direction);
                    if (next < 0 || distance[next] < 0) {
                        clearance[index] = 1;
                        queue[tail++] = index;
                        break;
                    }
                }
            }
            while (head < tail) {
                int current = queue[head++];
                for (int direction = 0; direction < STEPS.length; direction++) {
                    int next = neighbor(current, direction);
                    if (next >= 0 && distance[next] >= 0 && clearance[next] == 0) {
                        clearance[next] = clearance[current] + 1;
                        queue[tail++] = next;
                    }
                }
            }
            int[] cost = new int[count];
            interior[start] = sky.get(start) ? 0 : 1;
            for (int index : ordered) {
                if (index == start) continue;
                int bestParent = -1;
                int bestCost = Integer.MAX_VALUE;
                for (int direction = 0; direction < STEPS.length; direction++) {
                    int previous = neighbor(index, direction);
                    if (previous < 0 || distance[previous] != distance[index] - 1) continue;
                    int turn = parent[previous] >= 0 && previous - parent[previous] != index - previous ? 2 : 0;
                    int transition = (water.get(previous) != water.get(index) || lava.get(previous) != lava.get(index)) ? 8 : 0;
                    int penalty = cost[previous] + turn + transition;
                    if (penalty < bestCost) {
                        bestParent = previous;
                        bestCost = penalty;
                    }
                }
                parent[index] = bestParent;
                int fluid = lava.get(index) ? 45 : water.get(index) ? 8 : 0;
                liquidCost[index] = liquidCost[bestParent] + fluid;
                interior[index] = interior[bestParent] + (sky.get(index) ? 0 : 1);
                cost[index] = bestCost + 24 / Math.min(6, clearance[index]) + fluid + (sky.get(index) ? 4 : 0);
            }
        }

        private List<Route> routes() {
            if (start < 0 || componentSize < MIN_ROUTE_CELLS) return List.of();
            List<Route> result = new ArrayList<>();
            int[] targets = new int[MAX_ROUTES];
            int targetCount = 0;
            for (int route = 0; route < MAX_ROUTES; route++) {
                int target = chooseTarget(targets, targetCount);
                if (target < 0) break;
                targets[targetCount++] = target;
                int[] path = reconstruct(target);
                if (path.length < MIN_ROUTE_CELLS || !distinct(path)) continue;
                List<Point> points = materialize(path);
                if (length(points) < 8.0) continue;
                result.add(new Route(points, score(path, points, target), sky.get(target) && !sky.get(start)));
                for (int cell : path) routeMark[cell] = 1;
                pathLengths[acceptedCount++] = path.length;
            }
            result.sort((first, second) -> Double.compare(second.score(), first.score()));
            return List.copyOf(result);
        }

        private int chooseTarget(int[] targets, int targetCount) {
            int best = -1;
            double bestRank = Double.NEGATIVE_INFINITY;
            int startX = localX(start);
            int startY = localY(start);
            int startZ = localZ(start);
            for (int index = 0; index < count; index++) {
                if (distance[index] < MIN_ROUTE_CELLS - 1 || interior[index] < 5) continue;
                int exposed = distance[index] + 1 - interior[index];
                if (exposed > Math.max(8, interior[index])) continue;
                int sampleX = localX(index);
                int sampleY = localY(index);
                int sampleZ = localZ(index);
                int separation = Integer.MAX_VALUE;
                for (int selected = 0; selected < targetCount; selected++) {
                    int target = targets[selected];
                    int offsetX = sampleX - localX(target);
                    int offsetY = sampleY - localY(target);
                    int offsetZ = sampleZ - localZ(target);
                    separation = Math.min(separation,
                            offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
                }
                if (separation < MIN_TARGET_GAP * MIN_TARGET_GAP) continue;
                int offsetX = sampleX - startX;
                int offsetY = sampleY - startY;
                int offsetZ = sampleZ - startZ;
                double reach = Math.hypot(offsetX, offsetZ);
                if (reach < 6 && Math.abs(offsetY) < 8) continue;
                double rank = reach + Math.min(distance[index] - Math.abs(offsetY), reach * 1.5) * 0.4
                        - Math.abs(offsetY) * 0.32 + Math.min(5, clearance[index]) * 2.2
                        - liquidCost[index] / (double) distance[index] - 0.5 * exposed;
                if (sky.get(index) != sky.get(start)) rank += 5;
                if (targetCount > 0) rank += Math.min(24, Math.sqrt(separation)) * 0.55;
                if (clearance[index] == 1) rank -= 4;
                if (rank > bestRank) {
                    best = index;
                    bestRank = rank;
                }
            }
            return best;
        }

        private int[] reconstruct(int target) {
            int length = 0;
            for (int current = target; current >= 0 && length < count; current = parent[current]) {
                queue[length++] = current;
                if (current == start) break;
            }
            if (length == 0 || queue[length - 1] != start) return new int[0];
            int[] path = new int[length];
            for (int index = 0; index < length; index++) path[index] = queue[length - 1 - index];
            return path;
        }

        private boolean distinct(int[] path) {
            int shared = 0;
            for (int cell : path) if (routeMark[cell] != 0) shared++;
            int shortest = path.length;
            for (int route = 0; route < acceptedCount; route++) {
                shortest = Math.min(shortest, pathLengths[route]);
            }
            return shared * 5 <= shortest * 4;
        }

        private List<Point> materialize(int[] path) {
            List<Point> points = new ArrayList<>();
            int anchor = 0;
            while (anchor < path.length - 1) {
                points.add(point(path[anchor]));
                int next = Math.min(path.length - 1, anchor + 12);
                while (next > anchor + 1 && sky.get(path[anchor]) != sky.get(path[next - 1])) next--;
                while (next > anchor + 1 && !lineClear(path[anchor], path[next])) next--;
                anchor = next;
            }
            points.add(point(path[path.length - 1]));
            return points;
        }

        private boolean lineClear(int first, int last) {
            int firstX = localX(first);
            int firstY = localY(first);
            int firstZ = localZ(first);
            int offsetX = localX(last) - firstX;
            int offsetY = localY(last) - firstY;
            int offsetZ = localZ(last) - firstZ;
            int samples = Math.max(Math.abs(offsetX),
                    Math.max(Math.abs(offsetY), Math.abs(offsetZ))) * 4;
            int margin = Math.min(2, Math.min(clearance[first], clearance[last]));
            for (int sample = 1; sample < samples; sample++) {
                double fraction = (double) sample / samples;
                for (int corner = 0; corner < 8; corner++) {
                    int sampleX = (int) Math.floor(firstX + ((corner & 1) == 0 ? 0.20 : 0.80) + offsetX * fraction);
                    int sampleY = (int) Math.floor(firstY + ((corner & 2) == 0 ? 0.20 : 0.80) + offsetY * fraction);
                    int sampleZ = (int) Math.floor(firstZ + ((corner & 4) == 0 ? 0.20 : 0.80) + offsetZ * fraction);
                    int cell = index(sampleX, sampleY, sampleZ);
                    if (distance[cell] < 0 || clearance[cell] < margin) return false;
                    if (lava.get(cell) && !lava.get(first) && !lava.get(last)) return false;
                    if (water.get(cell) && !water.get(first) && !water.get(last)) return false;
                    if (sky.get(cell) && !sky.get(first) && !sky.get(last)) return false;
                }
            }
            return true;
        }

        private Point point(int index) {
            return new Point(minX + localX(index) + 0.5, minY + localY(index) + 0.5,
                    minZ + localZ(index) + 0.5);
        }

        private double score(int[] path, List<Point> points, int target) {
            double reach = Math.min(1.0, length(points) / Math.max(12.0, diagonal * 0.55));
            int clearanceTotal = 0;
            for (int cell : path) clearanceTotal += Math.min(5, clearance[cell]);
            double width = (double) clearanceTotal / (path.length * 5.0);
            int boundary = Math.min(Math.min(localX(target), sizeX - 1 - localX(target)),
                    Math.min(localY(target), sizeY - 1 - localY(target)));
            boundary = Math.min(boundary, Math.min(localZ(target), sizeZ - 1 - localZ(target)));
            return Math.max(0.0, Math.min(1.0, 0.15 + reach * 0.50 + width * 0.25
                    + (1.0 - (double) boundary / maxExtent) * 0.10));
        }

        private int neighbor(int index, int direction) {
            int nextX = localX(index) + STEPS[direction][0];
            int nextY = localY(index) + STEPS[direction][1];
            int nextZ = localZ(index) + STEPS[direction][2];
            if (nextX < 0 || nextX >= sizeX || nextY < 0 || nextY >= sizeY
                    || nextZ < 0 || nextZ >= sizeZ) return -1;
            return index(nextX, nextY, nextZ);
        }

        private int localX(int index) { return index % sizeX; }

        private int localY(int index) { return index / (sizeX * sizeZ); }

        private int localZ(int index) { return (index / sizeX) % sizeZ; }

        private int index(int localX, int localY, int localZ) {
            return (localY * sizeZ + localZ) * sizeX + localX;
        }

        private static double length(List<Point> points) {
            double total = 0.0;
            for (int index = 1; index < points.size(); index++) {
                Point first = points.get(index - 1);
                Point second = points.get(index);
                double offsetX = second.x() - first.x();
                double offsetY = second.y() - first.y();
                double offsetZ = second.z() - first.z();
                total += Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            }
            return total;
        }
    }
}
