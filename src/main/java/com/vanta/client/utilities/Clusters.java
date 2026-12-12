package com.vanta.client.utilities;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Groups points that lie within a horizontal link distance of each other. */
public final class Clusters {
    private Clusters() { }

    public record Point(int x, int y, int z) { }

    public static List<List<Point>> group(List<Point> points, int link, int minSize) {
        List<Point> open = new ArrayList<>(points);
        List<List<Point>> out = new ArrayList<>();
        long limit = (long) link * link;
        while (!open.isEmpty()) {
            List<Point> cluster = new ArrayList<>();
            ArrayDeque<Point> queue = new ArrayDeque<>();
            queue.add(open.remove(open.size() - 1));
            while (!queue.isEmpty()) {
                Point p = queue.poll();
                cluster.add(p);
                for (int i = open.size() - 1; i >= 0; i--) {
                    Point q = open.get(i);
                    long dx = p.x() - q.x(), dz = p.z() - q.z();
                    if (dx * dx + dz * dz <= limit) {
                        queue.add(q);
                        open.remove(i);
                    }
                }
            }
            if (cluster.size() >= minSize) out.add(cluster);
        }
        return out;
    }

    public static Point center(List<Point> cluster) {
        long x = 0, y = 0, z = 0;
        for (Point p : cluster) {
            x += p.x();
            y += p.y();
            z += p.z();
        }
        int n = cluster.size();
        return new Point((int) (x / n), (int) (y / n), (int) (z / n));
    }
}
