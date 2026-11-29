package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.road.*;
import java.util.UUID;

public final class CoreTest {
    public static void main(String[] args) throws Exception {
        var owner = UUID.randomUUID();
        var road = new RoadProject(UUID.randomUUID(), owner, "Harbor road");
        var registry = new ProjectRegistry();
        registry.register(road);
        check(registry.find(road.id()).orElseThrow() == road);
        check(registry.ownedBy(owner).size() == 1);
        var a = new RoadMarker("overworld", 0, 64, 0);
        var b = new RoadMarker("overworld", 20, 64, 0);
        var c = new RoadMarker("overworld", 10, 64, 0);
        road.insertMarker(1, a);
        rejects(road::beginSurvey);
        road.insertMarker(2, b);
        check(road.surveyFee() == 3);
        road.beginSurvey();
        road.finishSurvey(true);
        check(road.status() == ProjectStatus.READY && road.surveyFee()==3);
        road.insertMarker(2, c);
        check(road.markers().get(1).equals(c));
        check(road.status() == ProjectStatus.PLANNING && road.surveyFee() == 3);
        road.moveMarker(2, 3);
        check(road.markers().get(2).equals(c));
        var original = road.markers();
        road.reorderMarkers(original,java.util.List.of(3,1,2));
        check(road.markers().equals(java.util.List.of(c,a,b)));
        try {
            road.reorderMarkers(original,java.util.List.of(1,2,3));
            throw new AssertionError("Stale reorder accepted");
        } catch(IllegalArgumentException expected) {}
        try {
            road.reorderMarkers(road.markers(),java.util.List.of(1,1,3));
            throw new AssertionError("Duplicate accepted");
        } catch(IllegalArgumentException expected) {}
        road.beginSurvey();
        road.finishSurvey(true);
        road.startConstruction();
        rejects(() -> road.removeMarker(1));
        road.pause();
        road.resume();
        road.complete();
        rejects(() -> road.insertMarker(1, c));
        check(registry.all().size() == 1);
        var planner = new RoadPlanner();
        var inputs = java.util.List.of(a,b);
        RoadPlanner.Terrain terrain = (x,z) -> x==10 && z==0 ? null : new RoadPlanner.Surface(64,1);
        var route = planner.plan(inputs,terrain).orElseThrow();
        check(route.size() <= 23 && route.stream().noneMatch(p -> p.x()==10 && p.z()==0));
        var flat = (RoadPlanner.Terrain)(x,z)->new RoadPlanner.Surface(64,2);
        var diagonal = planner.plan(java.util.List.of(a,new RoadMarker("overworld",15,64,30)),flat).orElseThrow();
        check(diagonal.size()==31);
        check(diagonal.stream().allMatch(p -> Math.abs(2*p.x()-p.z())<=2));
        var corner = planner.plan(java.util.List.of(a,new RoadMarker("overworld",1,64,1)),
            (x,z)-> x==1 && z==0 ? null : new RoadPlanner.Surface(64,1)).orElseThrow();
        check(corner.size()==3);
        var sloped = planner.plan(java.util.List.of(a,new RoadMarker("overworld",15,66,30)),
            (x,z)->new RoadPlanner.Surface(64+Math.min(2,Math.max(0,z/10)),2)).orElseThrow();
        check(sloped.size()==31);
        check(route.equals(planner.plan(inputs,terrain).orElseThrow()));
        check(planner.plan(inputs,(x,z)->x==10?null:new RoadPlanner.Surface(64,1)).isEmpty());
        var surveyed = new RoadProject(UUID.randomUUID(),owner,"Surveyed");
        surveyed.insertMarker(1,a); surveyed.insertMarker(2,b);
        surveyed.beginSurvey(); surveyed.publishSurvey(route); registry.register(surveyed);
        var dir=java.nio.file.Files.createTempDirectory("vw-core");
        var file=dir.resolve("roads.dat");
        try {
            var store = new RoadStore(file); store.save(registry);
            var loaded = (RoadProject)store.load().find(surveyed.id()).orElseThrow();
            check(loaded.route().equals(route) && loaded.markers().equals(inputs));
            check(loaded.surveyFee()==3 && loaded.status()==ProjectStatus.READY);
            loaded.beginSurvey(); var interrupted=new ProjectRegistry(); interrupted.register(loaded);
            store.save(interrupted);
            var recovered=(RoadProject)store.load().find(loaded.id()).orElseThrow();
            check(recovered.status()==ProjectStatus.PLANNING && recovered.hasSurveyRetry() && recovered.route().isEmpty() && recovered.surveyFee()==0);
            check(recovered.surveyFeeFor(RoadStyle.TOWN_ROAD)==3);
            recovered.beginSurvey();recovered.finishSurvey(false);
            check(recovered.surveyFee()==0);
            recovered.configure(RoadStyle.TOWN_ROAD,GradingMode.MODERATE);
            check(recovered.surveyFee()==3);
            recovered.beginSurvey();recovered.finishSurvey(false);
            recovered.insertMarker(2,c);
            check(recovered.surveyFee()==3);
        } finally { java.nio.file.Files.deleteIfExists(file); java.nio.file.Files.deleteIfExists(dir); }
        System.out.println("Village Works core checks passed");
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static void rejects(Runnable action) {
        try { action.run(); } catch (IllegalStateException expected) { return; }
        throw new AssertionError("Expected invalid state rejection");
    }
}
