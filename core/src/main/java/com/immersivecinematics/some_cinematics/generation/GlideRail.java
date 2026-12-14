package com.immersivecinematics.some_cinematics.generation;

import com.immersivecinematics.some_cinematics.analysis.RiverAxis;
import com.immersivecinematics.some_cinematics.generation.Director.Point;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class GlideRail {
    private final List<Point> points = new ArrayList<>();
    private final double[] distance;
    private final double[] widths;

    GlideRail(List<Point> route) {
        widths = null;
        points.addAll(route);
        distance = new double[points.size()];
        for (int index = 1; index < points.size(); index++) {
            distance[index] = distance[index - 1] + points.get(index - 1).distance(points.get(index));
        }
    }

    GlideRail(List<RiverAxis.Point> route, boolean reverse) {
        distance = new double[route.size()];
        widths = new double[route.size()];
        for (int index = 0; index < route.size(); index++) {
            int center = reverse ? route.size() - 1 - index : index;
            double total = 0, east = 0, elevation = 0, south = 0, breadth = 0;
            int span = Math.min(9, Math.max(2, (int) Math.round(route.get(center).width() * 0.45)));
            for (int offset = -span; offset <= span; offset++) {
                int sample = Math.max(0, Math.min(route.size() - 1, center + offset));
                RiverAxis.Point point = route.get(sample);
                double weight = span + 1 - Math.abs(offset);
                total += weight;
                east += point.x() * weight;
                elevation += point.y() * weight;
                south += point.z() * weight;
                breadth += point.width() * weight;
            }
            widths[index] = breadth / total;
            Point point = new Point(east / total, elevation / total, south / total);
            points.add(point);
            if (index > 0) distance[index] = distance[index - 1] + point.distance(points.get(index - 1));
        }
    }

    double length() { return distance[distance.length - 1]; }

    double width(double position) {
        if (widths == null) return 0;
        int next = Arrays.binarySearch(distance, position);
        if (next >= 0) return widths[next];
        next = -next - 1;
        if (next == 0 || next == widths.length) return widths[next == 0 ? 0 : next - 1];
        double weight = (position - distance[next - 1]) / (distance[next] - distance[next - 1]);
        return widths[next - 1] + (widths[next] - widths[next - 1]) * weight;
    }

    Point at(double position) {
        if (position <= 0) return points.get(0);
        if (position >= length()) return points.get(points.size() - 1);
        int next = Arrays.binarySearch(distance, position);
        if (next >= 0) return points.get(next);
        next = -next - 1;
        double interval = distance[next] - distance[next - 1];
        return points.get(next - 1).mix(points.get(next), (position - distance[next - 1]) / interval);
    }

    double heading(double position) {
        return at(position - 2).angle(at(position + 5));
    }
}
