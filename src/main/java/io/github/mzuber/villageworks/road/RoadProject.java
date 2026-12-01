package io.github.mzuber.villageworks.road;

import io.github.mzuber.villageworks.core.AbstractProject;
import java.util.*;

public final class RoadProject extends AbstractProject {
    private RoadStyle style=RoadStyle.COUNTRY_TRAIL;
    private GradingMode grading=GradingMode.MINIMAL;
    private ConstructionPlan constructionPlan;
    private boolean lighting=true,slabs=true,walls=false,treeClearing=true;
    public boolean treeClearing(){return treeClearing;}
    public void configureTreeClearing(boolean enabled){requireEditable();if(treeClearing!=enabled){treeClearing=enabled;constructionPlan=null;}}
    void restoreTreeClearing(boolean enabled){treeClearing=enabled;}
    public boolean slabs(){return slabs;} public boolean walls(){return walls;}
    public void configureSlabs(boolean enabled){requireEditable();if(slabs!=enabled){slabs=enabled;constructionPlan=null;}}
    public void configureWalls(boolean enabled){requireEditable();if(walls!=enabled){walls=enabled;constructionPlan=null;}}
    public void restoreGradeFeatures(boolean slabs,boolean walls){this.slabs=slabs;this.walls=walls;}
    public boolean lighting(){return lighting;}
    public void configureLighting(boolean enabled){requireEditable();if(lighting!=enabled){lighting=enabled;constructionPlan=null;}}
    public void restoreLighting(boolean enabled){lighting=enabled;}
    private RoadConstruction work;
    public Optional<RoadConstruction> work(){return Optional.ofNullable(work);}
    public void commissionConstruction(UUID worker,int fee){
        if(constructionPlan==null||!constructionPlan.buildable())throw new IllegalStateException("Buildable survey required");
        startConstruction();work=new RoadConstruction(worker,fee,constructionPlan.cells().size());
    }
    public void restoreWork(RoadConstruction work){this.work=work;}
    public RoadStyle style(){return style;}
    public GradingMode grading(){return grading;}
    public int surveyFeeFor(RoadStyle requested){return surveyFeeFor(requested,grading);}
    public int surveyFeeFor(RoadStyle requested,GradingMode grade){return requested==style&&grade==grading?surveyFee():3;}
    public Optional<ConstructionPlan> constructionPlan(){return Optional.ofNullable(constructionPlan);}
    public void configure(RoadStyle style,GradingMode grading){
        requireEditable();
        if(this.style!=style||this.grading!=grading){
            this.style=Objects.requireNonNull(style);this.grading=Objects.requireNonNull(grading);constructionPlan=null;clearSurveyRetry();
        }
    }
    public void clearConstructionPlan(){constructionPlan=null;}
    public void setConstructionPlan(ConstructionPlan plan){
        if(status()!=io.github.mzuber.villageworks.core.ProjectStatus.READY)throw new IllegalStateException("Survey required");
        this.constructionPlan=Objects.requireNonNull(plan);
    }
    public void restorePlanning(RoadStyle style,GradingMode grading,ConstructionPlan plan){
        this.style=style;this.grading=grading;this.constructionPlan=plan;
    }
    private List<RoadPlanner.Point> route = List.of();
    private final List<RoadMarker> markers = new ArrayList<>();

    public RoadProject(UUID id, UUID owner, String name) { super(id, owner, name); }
    public List<RoadMarker> markers() { return List.copyOf(markers); }

    public List<RoadPlanner.Point> route() { return route; }
    public void publishSurvey(List<RoadPlanner.Point> points) {
        if (points.isEmpty()) throw new IllegalArgumentException("Empty route");
        finishSurvey(true);
        route = List.copyOf(points); constructionPlan=null;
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
        route = List.of(); constructionPlan=null;
    }

    public void removeMarker(int position) {
        requireEditable();
        markers.remove(position - 1);
        invalidateSurvey();
        route = List.of(); constructionPlan=null;
    }

    public void moveMarker(int from, int to) {
        requireEditable();
        if (from < 1 || from > markers.size() || to < 1 || to > markers.size())
            throw new IndexOutOfBoundsException("Marker position");
        markers.add(to - 1, markers.remove(from - 1));
        invalidateSurvey();
        route = List.of(); constructionPlan=null;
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
        invalidateSurvey(); route=List.of(); constructionPlan=null;
    }
    @Override protected boolean canSurvey() { return markers.size() >= 2; }
}
