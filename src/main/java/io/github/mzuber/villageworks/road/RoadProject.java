package io.github.mzuber.villageworks.road;

import io.github.mzuber.villageworks.core.AbstractProject;
import java.util.*;

public final class RoadProject extends AbstractProject {
    private List<RoadPlanner.Point> route = List.of();
    private final List<RoadMarker> markers = new ArrayList<>();

    public RoadProject(UUID id, UUID owner, String name) { super(id, owner, name); }
    public List<RoadMarker> markers() { return List.copyOf(markers); }

    public List<RoadPlanner.Point> route() { return route; }
    public void publishSurvey(List<RoadPlanner.Point> points) {
        if (points.isEmpty()) throw new IllegalArgumentException("Empty route");
        finishSurvey(true);
        route = List.copyOf(points);
    }
    public static RoadProject restore(UUID id, UUID owner, String name, List<RoadMarker> markers,
            io.github.mzuber.villageworks.core.ProjectStatus status, boolean paid, List<RoadPlanner.Point> route) {
        var road = new RoadProject(id, owner, name);
        for (var marker : markers) road.insertMarker(road.markers.size()+1, marker);
        road.restoreLifecycle(status, paid);
        road.route = List.copyOf(route);
        return road;
    }
    public void insertMarker(int position, RoadMarker marker) {
        requireEditable();
        Objects.requireNonNull(marker);
        if (markers.contains(marker)) throw new IllegalArgumentException("Duplicate marker");
        if (!markers.isEmpty() && !markers.getFirst().dimension().equals(marker.dimension()))
            throw new IllegalArgumentException("Road markers must be in the same dimension");
        markers.add(position - 1, marker);
        invalidateSurvey();
        route = List.of();
    }

    public void removeMarker(int position) {
        requireEditable();
        markers.remove(position - 1);
        invalidateSurvey();
        route = List.of();
    }

    public void moveMarker(int from, int to) {
        requireEditable();
        if (from < 1 || from > markers.size() || to < 1 || to > markers.size())
            throw new IndexOutOfBoundsException("Marker position");
        markers.add(to - 1, markers.remove(from - 1));
        invalidateSurvey();
        route = List.of();
    }

    public void reorderMarkers(List<RoadMarker> expected, List<Integer> order) {
        requireEditable();
        if(!markers.equals(expected) || order.size()!=markers.size() ||
            new HashSet<>(order).size()!=markers.size() ||
            order.stream().anyMatch(i -> i<1 || i>markers.size()))
            throw new IllegalArgumentException("Marker order changed or invalid permutation");
        var reordered=order.stream().map(i->markers.get(i-1)).toList();
        if(markers.equals(reordered)) return;
        markers.clear(); markers.addAll(reordered);
        invalidateSurvey(); route=List.of();
    }
    @Override protected boolean canSurvey() { return markers.size() >= 2; }
}
