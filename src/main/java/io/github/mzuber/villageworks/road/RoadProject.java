package io.github.mzuber.villageworks.road;

import io.github.mzuber.villageworks.core.AbstractProject;
import io.github.mzuber.villageworks.core.ProjectStatus;
import java.util.*;

public final class RoadProject extends AbstractProject {
    private RoadStyle style=RoadStyle.COUNTRY_TRAIL;
    private GradingMode grading=GradingMode.MINIMAL;
    private ConstructionPlan constructionPlan;
    private RoadPalette palette=RoadPalette.DEFAULT;
    public RoadPalette palette(){return palette;}
    public void configurePalette(RoadPalette palette){
        requireDesignEditable();
        if(!this.palette.equals(palette)){restorePalette(palette);constructionPlan=null;}
    }
    void restorePalette(RoadPalette palette){this.palette=Objects.requireNonNull(palette);}
    private boolean lighting=true,slabs=true,walls=false,treeClearing=true;
    public boolean treeClearing(){return treeClearing;}
    public void configureTreeClearing(boolean enabled){requireDesignEditable();if(treeClearing!=enabled){treeClearing=enabled;constructionPlan=null;}}
    void restoreTreeClearing(boolean enabled){treeClearing=enabled;}
    public boolean slabs(){return slabs;} public boolean walls(){return walls;}
    public void configureSlabs(boolean enabled){requireDesignEditable();if(slabs!=enabled){slabs=enabled;constructionPlan=null;}}
    public void configureWalls(boolean enabled){requireDesignEditable();if(walls!=enabled){walls=enabled;constructionPlan=null;}}
    public void restoreGradeFeatures(boolean slabs,boolean walls){this.slabs=slabs;this.walls=walls;}
    public boolean lighting(){return lighting;}
    public void configureLighting(boolean enabled){requireDesignEditable();if(lighting!=enabled){lighting=enabled;constructionPlan=null;}}
    public void restoreLighting(boolean enabled){lighting=enabled;}
    private RoadConstruction work;
    private UUID parentRoad;
    public Optional<UUID> parentRoad(){return Optional.ofNullable(parentRoad);}
    public void linkExtension(UUID parent){
        if(status()!=ProjectStatus.PLANNING||markers.size()!=1||parentRoad!=null||id().equals(parent))
            throw new IllegalStateException("Create the extension with its shared waypoint first.");
        restoreParent(Objects.requireNonNull(parent));
    }
    void restoreParent(UUID parent){parentRoad=parent;}
    private ConstructionPlan maintenanceBaseline;
    public boolean maintaining(){return maintenanceBaseline!=null;}
    public Optional<ConstructionPlan> footprint(){
        return maintenanceBaseline==null?constructionPlan():Optional.of(maintenanceBaseline);
    }
    public void stageMaintenance(ConstructionPlan plan){
        if(status()!=ProjectStatus.COMPLETED||constructionPlan==null||!plan.buildable()||plan.cells().isEmpty())
            throw new IllegalStateException("A completed road and outstanding maintenance are required.");
        maintenanceBaseline=constructionPlan;
        constructionPlan=plan;
        work=null;
        restoreLifecycle(ProjectStatus.READY,false);
    }
    public void discardMaintenance(){
        if(!maintaining()||status()!=ProjectStatus.READY||work!=null)throw new IllegalStateException("No unpaid maintenance estimate.");
        closeMaintenance();
    }
    public void closeMaintenance(){
        if(!maintaining())return;
        constructionPlan=work==null?maintenanceBaseline:RoadMaintenance.applyUpgrades(maintenanceBaseline,constructionPlan,work);
        maintenanceBaseline=null;
        work=null;
        restoreLifecycle(ProjectStatus.COMPLETED,false);
    }
    Optional<ConstructionPlan> maintenanceBaseline(){return Optional.ofNullable(maintenanceBaseline);}
    void restoreMaintenance(ConstructionPlan baseline){maintenanceBaseline=baseline;}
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
        requireDesignEditable();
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
        requireDesignEditable();
        Objects.requireNonNull(marker);
        if (markers.contains(marker)) throw new IllegalArgumentException("Duplicate marker");
        if (!markers.isEmpty() && !markers.getFirst().dimension().equals(marker.dimension()))
            throw new IllegalArgumentException("Road markers must be in the same dimension");
        if(parentRoad!=null&&position==1)throw new IllegalStateException("The extension starts at its shared waypoint.");
        markers.add(position - 1, marker);
        invalidateSurvey();
        route = List.of(); constructionPlan=null;
    }

    public void removeMarker(int position) {
        requireDesignEditable();
        if(parentRoad!=null&&position==1)throw new IllegalStateException("The shared waypoint stays on the extension.");
        markers.remove(position - 1);
        invalidateSurvey();
        route = List.of(); constructionPlan=null;
    }

    public void moveMarker(int from, int to) {
        requireDesignEditable();
        if (from < 1 || from > markers.size() || to < 1 || to > markers.size())
            throw new IndexOutOfBoundsException("Marker position");
        if(parentRoad!=null&&(from==1||to==1))throw new IllegalStateException("The shared waypoint stays first.");
        markers.add(to - 1, markers.remove(from - 1));
        invalidateSurvey();
        route = List.of(); constructionPlan=null;
    }

    public void reorderMarkers(List<RoadMarker> expected, List<Integer> order) {
        requireDesignEditable();
        if(!markers.equals(expected) || order.size()!=markers.size() ||
            new HashSet<>(order).size()!=markers.size() ||
            order.stream().anyMatch(i -> i<1 || i>markers.size()))
            throw new IllegalArgumentException("Marker order changed or invalid permutation");
        var reordered=order.stream().map(i->markers.get(i-1)).toList();
        if(parentRoad!=null&&!markers.getFirst().equals(reordered.getFirst()))
            throw new IllegalStateException("The shared waypoint stays first.");
        if(markers.equals(reordered)) return;
        markers.clear(); markers.addAll(reordered);
        invalidateSurvey(); route=List.of(); constructionPlan=null;
    }
    private void requireDesignEditable(){
        requireEditable();
        if(maintaining())throw new IllegalStateException("Discard the maintenance estimate before changing the design.");
    }
    @Override protected boolean canSurvey() { return !maintaining()&&markers.size() >= 2; }
}
