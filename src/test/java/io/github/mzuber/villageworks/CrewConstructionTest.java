package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.road.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;

public final class CrewConstructionTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    private static void reject(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalStateException expected){}}
    private static ConstructionPlan plan(int length){
        var cells=new ArrayList<ConstructionPlan.Cell>();
        for(int i=0;i<length;i++){
            String material=i<16?"minecraft:dirt":"minecraft:coarse_dirt";
            var t=new ConstructionPlan.Task(ConstructionPlan.Kind.REPLACE,i,63,0,"minecraft:grass_block",material,material);
            cells.add(new ConstructionPlan.Cell(i,64,0,RoadMaterial.COARSE_DIRT,ConstructionPlan.Status.READY,"",List.of(t)));
        }
        return new ConstructionPlan(cells);
    }
    private static List<RoadPlanner.Point> route(int length){
        var points=new ArrayList<RoadPlanner.Point>();for(int i=0;i<length;i++)points.add(new RoadPlanner.Point(i,64,0));return points;
    }
    public static void main(String[] args)throws Exception{
        var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();
        var plan=plan(40);var route=route(40);var sections=new WorkSections(route,plan);
        var road=new RoadProject(UUID.randomUUID(),UUID.randomUUID(),"Two builders");
        road.insertMarker(1,new RoadMarker("minecraft:overworld",0,64,0));
        road.insertMarker(2,new RoadMarker("minecraft:overworld",39,64,0));
        road.beginSurvey();road.publishSurvey(route);road.setConstructionPlan(plan);road.commissionConstruction(a,11);
        var job=road.work().orElseThrow();var one=job.member(a);var two=job.add(b);
        reject(()->job.add(a));
        one.supplies().put("minecraft:dirt",16);two.supplies().put("minecraft:coarse_dirt",24);
        int first=sections.pick(plan,job,one,t->one.available(t.supply())>0);job.claim(one,first);
        int second=sections.pick(plan,job,two,t->two.available(t.supply())>0);job.claim(two,second);
        check(first==0&&second==16&&sections.sectionOf(first)!=sections.sectionOf(second));
        reject(()->job.claim(two,first));
        check(one.available("minecraft:coarse_dirt")==0&&two.available("minecraft:dirt")==0);
        one.consume("minecraft:dirt");job.advance(first);job.release(one);
        one.relocationChecked(0);one.depot(false);one.recovered().put("minecraft:dirt",1);
        two.note("Traveling to second section");two.relocationChecked(1);two.depot(false);
        check(job.completed()==1&&job.carried()==40&&job.fee()==11);
        // Short roads still have distinct claims even within a single section.
        var shortPlan=plan(3);var shortSections=new WorkSections(route(3),shortPlan);var small=new RoadConstruction(a,0,3);var sa=small.member(a);var sb=small.add(b);
        int x=shortSections.pick(shortPlan,small,sa,t->true);small.claim(sa,x);
        int y=shortSections.pick(shortPlan,small,sb,t->true);small.claim(sb,y);
        check(x!=y&&shortSections.sectionOf(x)==shortSections.sectionOf(y));reject(()->small.claim(sb,x));
        // Simulate concurrent build rounds with each worker's own material and
        // shared progress. Every planned operation completes precisely once.
        var rounds=new RoadConstruction(a,11,40);var ra=rounds.member(a);var rb=rounds.add(b);
        ra.supplies().put("minecraft:dirt",16);rb.supplies().put("minecraft:coarse_dirt",24);
        var completed=new HashSet<Integer>();int turns=0;
        while(rounds.completed()<40&&turns++<60){
            for(var m:rounds.members()){
                int pick=sections.pick(plan,rounds,m,t->m.available(t.supply())>0);
                if(pick<0)continue;
                rounds.claim(m,pick);check(completed.add(pick));m.consume(plan.cells().get(pick).tasks().getFirst().supply());rounds.advance(pick);rounds.release(m);
            }
        }
        check(rounds.completed()==40&&completed.size()==40&&rounds.carried()==0);
        var registry=new ProjectRegistry();registry.register(road);
        var dir=Files.createTempDirectory("vw-crew");var file=dir.resolve("roads.dat");
        try{
            var store=new RoadStore(file);store.save(registry);
            var loaded=(RoadProject)store.load().find(road.id()).orElseThrow();var saved=loaded.work().orElseThrow();
            check(saved.size()==2&&saved.completed()==1&&saved.fee()==11);
            check(saved.member(a).available("minecraft:dirt")==16&&saved.member(b).available("minecraft:coarse_dirt")==24);
            check(saved.member(b).claim()==second&&saved.member(b).note().equals("Traveling to second section"));
            loaded.pause();saved.replace(b,c);check(saved.member(c).claim()==-1&&saved.member(c).carried()==24&&!saved.hasWorker(b));
            saved.remove(a);check(saved.size()==1&&saved.member(c).carried()==40&&saved.completed()==1&&saved.fee()==11);
            reject(()->saved.remove(c));loaded.continueConstruction();var updated=new ProjectRegistry();updated.register(loaded);store.save(updated);check(((RoadProject)store.load().find(road.id()).orElseThrow()).work().orElseThrow().member(c).carried()==40);
            // Actual v4 fixture migration, including in-flight single-worker cargo.
            try(var out=new DataOutputStream(Files.newOutputStream(file))){
                out.writeInt(4);out.writeInt(1);out.writeUTF(road.id().toString());out.writeUTF(road.owner().toString());out.writeUTF("Legacy");out.writeUTF("IN_PROGRESS");out.writeBoolean(false);
                out.writeInt(2);for(var m:road.markers()){out.writeUTF(m.dimension());out.writeInt(m.x());out.writeInt(m.y());out.writeInt(m.z());}
                out.writeInt(1);out.writeInt(0);out.writeInt(64);out.writeInt(0);
                out.writeUTF("COUNTRY_TRAIL");out.writeUTF("MINIMAL");out.writeBoolean(true);out.writeInt(1);
                out.writeInt(0);out.writeInt(64);out.writeInt(0);out.writeUTF("COARSE_DIRT");out.writeUTF("READY");out.writeUTF("");out.writeInt(1);
                out.writeUTF("REPLACE");out.writeInt(63);out.writeUTF("minecraft:grass_block");out.writeUTF("minecraft:coarse_dirt");out.writeUTF("minecraft:coarse_dirt");
                out.writeBoolean(true);out.writeUTF(a.toString());out.writeInt(3);out.writeInt(1);out.writeInt(0);
                out.writeInt(1);out.writeUTF("minecraft:coarse_dirt");out.writeInt(7);
                out.writeInt(1);out.writeUTF("minecraft:dirt");out.writeInt(2);out.writeBoolean(false);out.writeInt(0);out.writeUTF("Legacy travel");
            }
            var legacyRegistry=store.load();var legacyRoad=(RoadProject)legacyRegistry.find(road.id()).orElseThrow();check(!legacyRoad.lighting()&&!legacyRoad.slabs()&&!legacyRoad.walls());var old=legacyRoad.work().orElseThrow();
            check(old.size()==1&&old.fee()==3&&old.member(a).carried()==9&&old.member(a).claim()==-1&&!old.member(a).depot());
            store.save(legacyRegistry);check(((RoadProject)store.load().find(road.id()).orElseThrow()).work().orElseThrow().member(a).carried()==9);
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("Village Works crew construction checks passed");
    }
}
