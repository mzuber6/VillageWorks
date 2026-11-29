package io.github.mzuber.villageworks.road;

import java.util.*;

/** Find a physically walkable survey route with enough room for the selected road. */
public final class SurveyRoutePlanner {
    public record Result(List<RoadPlanner.Point> route,ConstructionPlan plan) {}
    public Optional<Result> plan(UUID id,List<RoadMarker> markers,RoadStyle style,GradingMode grading,
                                 RoadPlanner.Terrain walkable,ConstructionPlanner.Terrain terrain){
        var planner=new ConstructionPlanner();
        // Start with the ordinary route only if its exact full-width footprint
        // already fits. This avoids a more expensive directional search on open
        // terrain, while a narrow bottleneck triggers a different route search.
        List<RoadPlanner.Point> prior=null;
        var direct=new RoadPlanner().plan(markers,walkable);
        if(direct.isPresent()){
            prior=direct.get();
            var plan=planner.plan(id,prior,markers,style,grading,terrain);
            if(plan.buildable())return Optional.of(new Result(prior,plan));
        }
        // Strict widest-first; relaxed permits variable-width sections and the local
        // corridor optimizer to resolve tight spots. Neither is accepted until the
        // exact final footprint is buildable.
        for(boolean relaxed:new boolean[]{false,true}){
            var route=new RoadPlanner().plan(markers,walkable,planner.surveyClearance(markers,style,grading,terrain,relaxed));
            if(route.isEmpty()||route.get().equals(prior))continue;
            prior=route.get();
            var plan=planner.plan(id,prior,markers,style,grading,terrain);
            if(plan.buildable())return Optional.of(new Result(prior,plan));
        }
        return Optional.empty();
    }
}
