package io.github.mzuber.villageworks.road;

import java.util.*;

/** Assign each footprint column to its closest centerline point; 16-point sections. */
public final class WorkSections {
    public static final int LENGTH=16;
    private record Column(int x,int z){}
    private record Nearest(int index,int distance){}
    private final List<List<Integer>> sections;
    public WorkSections(List<RoadPlanner.Point> route,ConstructionPlan plan){
        var cells=plan.cells();var footprint=new HashSet<Column>();
        for(var c:cells)footprint.add(new Column(c.x(),c.z()));
        var nearest=new HashMap<Column,Nearest>();
        for(int i=0;i<route.size();i++){
            var p=route.get(i);
            for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
                var key=new Column(p.x()+dx,p.z()+dz);if(!footprint.contains(key))continue;
                int d=dx*dx+dz*dz;var old=nearest.get(key);
                if(old==null||d<old.distance)nearest.put(key,new Nearest(i,d));
            }
        }
        var groups=new TreeMap<Integer,List<Integer>>();int previous=0;
        for(int i=0;i<cells.size();i++){
            var c=cells.get(i);var n=nearest.get(new Column(c.x(),c.z()));
            if(n!=null)previous=n.index/LENGTH;
            groups.computeIfAbsent(previous,k->new ArrayList<>()).add(i);
        }
        sections=groups.values().stream().map(List::copyOf).toList();
    }
    public List<List<Integer>> sections(){return sections;}
    public int current(ConstructionPlan plan,RoadConstruction work){
        for(int i=0;i<sections.size();i++)for(int c:sections.get(i))if(work.done(c)<plan.cells().get(c).tasks().size())return i;
        return sections.size();
    }
    public int firstActionable(ConstructionPlan plan,RoadConstruction work,java.util.function.Predicate<ConstructionPlan.Task> ready){
        for(int i=0;i<sections.size();i++)for(int c:sections.get(i)){
            var tasks=plan.cells().get(c).tasks();int cursor=work.done(c);
            if(cursor<tasks.size()&&ready.test(tasks.get(cursor)))return i;
        }
        return sections.size();
    }
    public List<Integer> allCells(){return sections.stream().flatMap(Collection::stream).toList();}
    public static int total(ConstructionPlan plan){return plan.cells().stream().mapToInt(c->c.tasks().size()).sum();}
    public static Map<String,Integer> needs(ConstructionPlan plan,RoadConstruction work,List<Integer> cells){
        var needs=new TreeMap<String,Integer>();
        for(int i:cells){var tasks=plan.cells().get(i).tasks();for(int n=work.done(i);n<tasks.size();n++){var id=tasks.get(n).supply();if(!id.isEmpty())needs.merge(id,1,Integer::sum);}}
        return needs;
    }
    public static boolean independent(ConstructionPlan plan,RoadConstruction work,List<Integer> cells){
        for(int i:cells){var tasks=plan.cells().get(i).tasks();if(work.done(i)<tasks.size()){var t=tasks.get(work.done(i));if(t.supply().isEmpty()||work.available(t.supply())>0)return true;}}
        return false;
    }
}
