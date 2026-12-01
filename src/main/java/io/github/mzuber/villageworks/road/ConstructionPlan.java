package io.github.mzuber.villageworks.road;

import java.util.*;

public record ConstructionPlan(List<Cell> cells) {
    public ConstructionPlan {cells=List.copyOf(cells);}
    public enum Kind {
        CLEAR(1), CONVERT(1), REPLACE(1), CUT(2), FILL(2), LIGHT_POST(2), LIGHT_TORCH(1), SLAB(4), RETAIN_CUT(4), RETAIN_FILL(4), FELL_LOG(4), TRIM_LEAF(1), PLANT_SAPLING(2), MAINTAIN(2);
        public boolean clearingTree(){return this==FELL_LOG||this==TRIM_LEAF;}
        public final int units; Kind(int units){this.units=units;}
    }
    public enum Status { READY, MARKER, BLOCKED, UNLOADED, SHARED }
    /** Expected input and output block identifiers are retained for future execution validation. */
    public record Task(Kind kind,int x,int y,int z,String expected,String result,String supply) {}
    public record Cell(int x,int y,int z,RoadMaterial material,Status status,String reason,List<Task> tasks) {
        public Cell {tasks=List.copyOf(tasks);}
    }
    public int labor(){return labor(k->k.units);}
    public int labor(java.util.function.ToIntFunction<Kind> weights){return cells.stream().flatMap(c->c.tasks.stream()).mapToInt(t->weights.applyAsInt(t.kind)).sum();}
    public int fee(int base,int unitsPerEmerald){return base+(labor()+unitsPerEmerald-1)/unitsPerEmerald;}
    public long count(Status status){return cells.stream().filter(c->c.status==status).count();}
    public boolean buildable(){return count(Status.BLOCKED)==0&&count(Status.UNLOADED)==0;}
    public Map<String,Integer> materials(){
        var result=new TreeMap<String,Integer>();
        for(var c:cells)for(var t:c.tasks)if(!t.supply.isEmpty())result.merge(t.supply,1,Integer::sum);
        return Collections.unmodifiableMap(result);
    }
    public long operations(Kind kind){return cells.stream().flatMap(c->c.tasks.stream()).filter(t->t.kind==kind).count();}
    public String difficulty(){return difficulty(labor());}
    public String difficulty(int labor){
        double ratio=(double)labor/Math.max(1,cells.size());
        return ratio<1.5?"Easy":ratio<3?"Moderate":"Difficult";
    }
}
