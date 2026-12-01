package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.road.*;
import java.util.*;
import java.nio.file.*;

public final class ConstructionTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        var owner=UUID.randomUUID();var road=new RoadProject(UUID.randomUUID(),owner,"Construction test");
        road.insertMarker(1,new RoadMarker("minecraft:overworld",0,64,0));
        road.insertMarker(2,new RoadMarker("minecraft:overworld",39,64,0));
        var route=new ArrayList<RoadPlanner.Point>();var cells=new ArrayList<ConstructionPlan.Cell>();
        for(int i=0;i<40;i++){
            route.add(new RoadPlanner.Point(i,64,0));
            for(int z=-1;z<=1;z++){
                var t1=new ConstructionPlan.Task(ConstructionPlan.Kind.CLEAR,i,64,z,"minecraft:short_grass","minecraft:air","");
                var t2=new ConstructionPlan.Task(ConstructionPlan.Kind.REPLACE,i,63,z,"minecraft:grass_block","minecraft:coarse_dirt","minecraft:coarse_dirt");
                cells.add(new ConstructionPlan.Cell(i,64,z,RoadMaterial.COARSE_DIRT,ConstructionPlan.Status.READY,"",List.of(t1,t2)));
            }
        }
        var plan=new ConstructionPlan(cells);road.beginSurvey();road.publishSurvey(route);road.setConstructionPlan(plan);
        UUID worker=UUID.randomUUID();road.commissionConstruction(worker,9);
        var work=road.work().orElseThrow();var sections=new WorkSections(route,plan);
        check(sections.sections().size()==3&&sections.sections().getFirst().size()==48&&sections.sections().getLast().size()==24);
        check(sections.sections().stream().flatMap(Collection::stream).distinct().count()==cells.size());
        check(WorkSections.total(plan)==240&&sections.current(plan,work)==0);
        check(WorkSections.independent(plan,work,sections.sections().getFirst()));
        for(int c:sections.sections().getFirst())work.advance(c);
        check(!WorkSections.independent(plan,work,sections.sections().getFirst()));
        check(sections.firstActionable(plan,work,t->t.supply().isEmpty()||work.available(t.supply())>0)==1);
        check(WorkSections.needs(plan,work,sections.allCells()).get("minecraft:coarse_dirt")==120);
        check(WorkSections.needs(plan,work,sections.sections().getFirst()).get("minecraft:coarse_dirt")==48);
        work.recovered().put("minecraft:coarse_dirt",2);work.supplies().put("minecraft:coarse_dirt",5);
        work.consume("minecraft:coarse_dirt");check(work.recovered().get("minecraft:coarse_dirt")==1&&work.supplies().get("minecraft:coarse_dirt")==5);
        check(WorkSections.independent(plan,work,sections.sections().getFirst()));
        check(sections.firstActionable(plan,work,t->t.supply().isEmpty()||work.available(t.supply())>0)==0);
        road.waitForMaterials();road.pause();road.continueConstruction();road.blockConstruction();
        work.depot(false);work.relocationChecked(0);work.note("Blocked by test");
        // Reproduce a partially supplied road: first section requires dirt,
        // later section requires coarse dirt. The latter must still run.
        var mixedCells=new ArrayList<ConstructionPlan.Cell>();
        for(int i=0;i<40;i++){
            String material=i<16?"minecraft:dirt":"minecraft:coarse_dirt";
            var t=new ConstructionPlan.Task(ConstructionPlan.Kind.REPLACE,i,63,0,"minecraft:grass_block",material,material);
            mixedCells.add(new ConstructionPlan.Cell(i,64,0,RoadMaterial.COARSE_DIRT,ConstructionPlan.Status.READY,"",List.of(t)));
        }
        var mixed=new ConstructionPlan(mixedCells);var mixedWork=new RoadConstruction(worker,0,40);
        var mixedSections=new WorkSections(route,mixed);mixedWork.supplies().put("minecraft:coarse_dirt",24);
        check(mixedSections.firstActionable(mixed,mixedWork,t->mixedWork.available(t.supply())>0)==1);
        for(int i=16;i<40;i++){mixedWork.consume("minecraft:coarse_dirt");mixedWork.advance(i);}
        check(mixedSections.firstActionable(mixed,mixedWork,t->mixedWork.available(t.supply())>0)==mixedSections.sections().size());
        mixedWork.supplies().put("minecraft:dirt",16);
        check(mixedSections.firstActionable(mixed,mixedWork,t->mixedWork.available(t.supply())>0)==0);
        var registry=new ProjectRegistry();registry.register(road);
        var dir=Files.createTempDirectory("vw-construction");var file=dir.resolve("roads.dat");
        try{
            var store=new RoadStore(file);store.save(registry);
            var loaded=(RoadProject)store.load().find(road.id()).orElseThrow();var saved=loaded.work().orElseThrow();
            check(loaded.status()==ProjectStatus.BLOCKED&&saved.worker().equals(worker)&&saved.fee()==9);
            check(saved.completed()==48&&saved.done(0)==1&&saved.carried()==6&&!saved.depot()&&saved.relocationChecked()==0&&saved.note().equals("Blocked by test"));
            loaded.continueConstruction();for(int c:sections.sections().getFirst())saved.advance(c);
            check(sections.current(plan,saved)==1);
            loaded.pause();saved.worker(UUID.randomUUID());loaded.continueConstruction();check(saved.fee()==9&&saved.completed()==96);
            loaded.cancel();check(loaded.status()==ProjectStatus.CANCELLED&&saved.completed()==96);
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("Village Works construction execution checks passed");
    }
}
