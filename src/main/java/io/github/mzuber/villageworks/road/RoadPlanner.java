package io.github.mzuber.villageworks.road;

import java.util.*;

/** Bounded deterministic A* over a sampled surface. Null columns are impassable. */
public final class RoadPlanner {
    public record Point(int x, int y, int z) {}
    public record Surface(int y, int cost) {
        public Surface { if (cost < 1) throw new IllegalArgumentException("cost"); }
    }
    @FunctionalInterface public interface Terrain { Surface sample(int x, int z); }
    private record Cell(int x, int z) {}
    private record Node(Cell cell, long g, long f, long deviation) {}

    public Optional<List<Point>> plan(List<RoadMarker> markers, Terrain terrain) {
        if (markers.size() < 2) return Optional.empty();
        List<Point> result = new ArrayList<>();
        int[] budget = {32000};
        Terrain bounded = (x,z) -> budget[0]-- > 0 ? terrain.sample(x,z) : null;
        for (int i = 1; i < markers.size(); i++) {
            var a = markers.get(i-1); var b = markers.get(i);
            var segment = segment(new Cell(a.x(), a.z()), new Cell(b.x(), b.z()), bounded);
            if (segment.isEmpty()) return Optional.empty();
            var points = segment.get();
            result.addAll(points.subList(result.isEmpty() ? 0 : 1, points.size()));
            if (result.size() > 8192) return Optional.empty();
        }
        return Optional.of(List.copyOf(result));
    }

    private Optional<List<Point>> segment(Cell start, Cell goal, Terrain terrain) {
        if (distance(start, goal) > 512) return Optional.empty();
        Map<Cell, Optional<Surface>> samples = new HashMap<>();
        java.util.function.Function<Cell, Surface> sample = c -> samples.computeIfAbsent(c,
            k -> Optional.ofNullable(terrain.sample(k.x, k.z))).orElse(null);
        if (sample.apply(start) == null || sample.apply(goal) == null) return Optional.empty();
        var queue = new PriorityQueue<Node>(Comparator.comparingLong(Node::f)
                .thenComparingLong(Node::deviation).thenComparingLong(Node::g).thenComparingInt(n -> n.cell.x).thenComparingInt(n -> n.cell.z));
        Map<Cell, Long> best = new HashMap<>();
        Map<Cell, Long> deviations = new HashMap<>();
        Map<Cell, Cell> parent = new HashMap<>();
        best.put(start, 0L); deviations.put(start,0L); queue.add(new Node(start, 0, octile(start, goal), 0));
        int[][] directions = {{1,0},{0,1},{-1,0},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}};
        int visits = 0;
        while (!queue.isEmpty() && visits++ < 16000) {
            var node = queue.remove(); var c = node.cell;
            if (node.g != best.get(c) || node.deviation != deviations.get(c)) continue;
            if (c.equals(goal)) {
                var path = new ArrayList<Point>();
                for (Cell p = c; p != null; p = parent.get(p))
                    path.add(new Point(p.x, sample.apply(p).y, p.z));
                Collections.reverse(path); return Optional.of(path);
            }
            for (var d : directions) {
                var next = new Cell(c.x+d[0], c.z+d[1]);
                if (distance(start,next)+distance(next,goal) > distance(start,goal)+96) continue;
                var s = sample.apply(next);
                if (s == null) continue;
                int grade = Math.abs(s.y - sample.apply(c).y);
                if (grade > 1) continue;
                boolean diagonal = d[0] != 0 && d[1] != 0;
                if (diagonal) {
                    var sideA = sample.apply(new Cell(c.x+d[0], c.z));
                    var sideB = sample.apply(new Cell(c.x, c.z+d[1]));
                    var origin = sample.apply(c);
                    if (!compatible(sideA, origin, s) || !compatible(sideB, origin, s)) continue;
                }
                long g = node.g + s.cost * (diagonal ? 141L : 100L) + grade*50L;
                // Among equal-cost routes, prefer a balanced staircase along the direct line.
                long deviation = node.deviation + Math.abs(((long)next.x-start.x)*((long)goal.z-start.z)
                    - ((long)next.z-start.z)*((long)goal.x-start.x));
                long previous = best.getOrDefault(next, Long.MAX_VALUE);
                if (g > previous || (g == previous && deviation >= deviations.getOrDefault(next, Long.MAX_VALUE))) continue;
                best.put(next,g); deviations.put(next,deviation); parent.put(next,c);
                queue.add(new Node(next,g,g+octile(next,goal),deviation));
            }
        }
        return Optional.empty();
    }
    public static double length(List<Point> route) {
        double length=0;
        for(int i=1;i<route.size();i++) {
            var a=route.get(i-1); var b=route.get(i);
            length+=Math.hypot((double)a.x-b.x,(double)a.z-b.z);
        }
        return length;
    }
    private static boolean compatible(Surface side, Surface from, Surface to) {
        return side != null && Math.abs(side.y-from.y)<=1 && Math.abs(side.y-to.y)<=1;
    }
    private static long octile(Cell a, Cell b) {
        long dx=Math.abs((long)a.x-b.x), dz=Math.abs((long)a.z-b.z);
        return 100*Math.max(dx,dz)+41*Math.min(dx,dz);
    }
    private static long distance(Cell a, Cell b) {
        return Math.abs((long)a.x-b.x)+Math.abs((long)a.z-b.z);
    }
}
