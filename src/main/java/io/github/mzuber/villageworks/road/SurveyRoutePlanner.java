package io.github.mzuber.villageworks.road;

import java.util.*;

/** Find a physically walkable survey route with enough room for the selected road. */
public final class SurveyRoutePlanner {
    public record Result(List<RoadPlanner.Point> route,ConstructionPlan plan) {}
    public Optional<Result> plan(UUID id,List<RoadMarker> markers,RoadStyle style,GradingMode grading,
                                 RoadPlanner.Terrain walkable,ConstructionPlanner.Terrain terrain){
        return plan(id,markers,style,grading,walkable,terrain,RoadPalette.DEFAULT);
    }
    public Optional<Result> plan(UUID id,List<RoadMarker> markers,RoadStyle style,GradingMode grading,
                                 RoadPlanner.Terrain walkable,ConstructionPlanner.Terrain terrain,RoadPalette palette){
        var planner=new ConstructionPlanner();
        // Start with the ordinary route only if its exact full-width footprint
        // already fits. This avoids a more expensive directional search on open
        // terrain, while a narrow bottleneck triggers a different route search.
        List<RoadPlanner.Point> prior=null;
        Result best=null;
        double bestCost=Double.POSITIVE_INFINITY;
        var search=new RoadPlanner();
        var direct=search.plan(markers,walkable);
        boolean reuse=terrain.hasShareableJunctions();
        if(direct.isPresent()){
            prior=direct.get();
            var plan=planner.plan(id,prior,markers,style,grading,terrain,palette);
            if(plan.buildable()){
                var candidate=new Result(prior,plan);
                long cuts=canopyCuts(plan,terrain);
                if(cuts==0&&!reuse)return Optional.of(candidate);
                best=candidate;
                bestCost=routeCost(candidate,cuts,style,reuse);
            }
        }
        if(reuse){
            RoadPlanner.Terrain reuseFirst=(x,z)->{
                var surface=walkable.sample(x,z);
                if(surface==null)return null;
                var junction=terrain.junction(x,z);
                return new RoadPlanner.Surface(surface.y(),junction!=null&&junction.shareable()?1:surface.cost()*3);
            };
            for(boolean widthAware:new boolean[]{false,true}){
                var combined=widthAware
                    ?search.plan(markers,reuseFirst,planner.surveyClearance(markers,style,grading,terrain,false))
                    :search.plan(markers,reuseFirst);
                if(combined.isEmpty()||combined.get().equals(prior))continue;
                var plan=planner.plan(id,combined.get(),markers,style,grading,terrain,palette);
                if(!plan.buildable())continue;
                var candidate=new Result(combined.get(),plan);
                double cost=routeCost(candidate,canopyCuts(plan,terrain),style,true);
                if(cost<bestCost){best=candidate;bestCost=cost;}
                break;
            }
            if(best!=null&&canopyCuts(best.plan(),terrain)==0)return Optional.of(best);
        }
        // Strict widest-first; relaxed permits variable-width sections and the local
        // corridor optimizer to resolve tight spots. Neither is accepted until the
        // exact final footprint is buildable.
        for(boolean relaxed:new boolean[]{false,true}){
            var route=new RoadPlanner().plan(markers,walkable,planner.surveyClearance(markers,style,grading,terrain,relaxed));
            if(route.isEmpty()||route.get().equals(prior))continue;
            prior=route.get();
            var plan=planner.plan(id,prior,markers,style,grading,terrain,palette);
            if(!plan.buildable())continue;
            var candidate=new Result(prior,plan);
            long cuts=canopyCuts(plan,terrain);
            if(best==null&&cuts==0&&!reuse)return Optional.of(candidate);
            double cost=routeCost(candidate,cuts,style,reuse);
            if(cost<bestCost){
                best=candidate;
                bestCost=cost;
            }
        }
        return Optional.ofNullable(best);
    }

    private static long canopyCuts(ConstructionPlan plan,ConstructionPlanner.Terrain terrain){
        return plan.cells().stream().filter(cell->ConstructionPlanner.canopyCut(cell,terrain)).count();
    }

    private static double routeCost(Result result,long canopyCuts,RoadStyle style,boolean reuse){
        // Accept a modest detour when it avoids excavating under a tree.
        double newPaving=reuse?3.0*result.plan().count(ConstructionPlan.Status.READY)/style.minWidth:0;
        return RoadPlanner.length(result.route())+newPaving+2.0*canopyCuts;
    }
}
