package io.github.mzuber.villageworks.road;

import java.util.*;

/** Durable single-worker paid job; per-column task prefixes cannot be reordered. */
public final class RoadConstruction {
    private UUID worker;
    private final int fee;
    private final int[] done;
    private final Map<String,Integer> supplies=new TreeMap<>(),recovered=new TreeMap<>();
    private boolean depot=true;
    private int relocationChecked=-1;
    private String note="Collecting supplies";
    public RoadConstruction(UUID worker,int fee,int cells){this.worker=Objects.requireNonNull(worker);this.fee=fee;this.done=new int[cells];}
    public UUID worker(){return worker;} public void worker(UUID id){worker=Objects.requireNonNull(id);}
    public int fee(){return fee;} public int cells(){return done.length;}
    public int done(int cell){return done[cell];}
    public void advance(int cell){done[cell]++;}
    public void restoreDone(int cell,int n){done[cell]=n;}
    public int completed(){return Arrays.stream(done).sum();}
    public Map<String,Integer> supplies(){return supplies;} public Map<String,Integer> recovered(){return recovered;}
    public int available(String id){return supplies.getOrDefault(id,0)+recovered.getOrDefault(id,0);}
    public int carried(){return supplies.values().stream().mapToInt(Integer::intValue).sum()+recovered.values().stream().mapToInt(Integer::intValue).sum();}
    public void consume(String id){
        if(id.isEmpty())return;
        var map=recovered.getOrDefault(id,0)>0?recovered:supplies;
        int n=map.getOrDefault(id,0);if(n<=0)throw new IllegalStateException("Missing carried material");
        if(n==1)map.remove(id);else map.put(id,n-1);
    }
    public boolean depot(){return depot;} public void depot(boolean value){depot=value;}
    public int relocationChecked(){return relocationChecked;} public void relocationChecked(int value){relocationChecked=value;}
    public String note(){return note;} public void note(String value){note=Objects.requireNonNull(value);}
}
