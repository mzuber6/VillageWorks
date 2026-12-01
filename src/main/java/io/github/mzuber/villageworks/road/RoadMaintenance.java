package io.github.mzuber.villageworks.road;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.IntPredicate;

import static io.github.mzuber.villageworks.road.ConstructionPlan.*;

/** Maintenance only touches recorded, permanent road blocks. */
public final class RoadMaintenance {
    private static final String AIR="minecraft:air";
    public record Quote(ConstructionPlan plan,int conflicts,int unloaded){}

    public Quote quote(ConstructionPlan footprint,ConstructionPlanner.Terrain terrain,
                       BiPredicate<Integer,Integer> reserved,IntPredicate selected,RoadMaterial upgrade){
        var result=new ArrayList<Cell>();
        int conflicts=0,unloaded=0;
        for(int index=0;index<footprint.cells().size();index++){
            var cell=footprint.cells().get(index);
            if(!selected.test(index)||cell.status()!=Status.READY||cell.material()==RoadMaterial.TREE_WORK)continue;
            boolean paving=RoadPalette.MATERIALS.contains(cell.material());
            if(upgrade!=null&&!paving)continue;
            if(terrain.height(cell.x(),cell.z()).isEmpty()){unloaded++;continue;}

            var tasks=new ArrayList<Task>();
            for(var block:permanentBlocks(cell).values()){
                boolean surface=paving&&block.y()==cell.y()-1;
                if(upgrade!=null&&!surface)continue;
                String desired=upgrade==null?block.result():upgrade.id;
                var actual=terrain.block(cell.x(),block.y(),cell.z());
                if(actual.id().equals(desired)&&actual.kind()!=ConstructionPlanner.BlockKind.FLUID)continue;
                boolean clear=actual.kind()==ConstructionPlanner.BlockKind.AIR;
                boolean oldSurface=surface&&(actual.id().equals(block.result())||
                    block.result().equals("minecraft:dirt_path")&&Set.of("minecraft:dirt","minecraft:grass_block").contains(actual.id()));
                int below=block.y()-1;
                boolean plannedSupport=tasks.stream().anyMatch(t->t.y()==below);
                boolean missingSupport=terrain.block(cell.x(),below,cell.z()).kind()==ConstructionPlanner.BlockKind.AIR&&!plannedSupport;
                if(reserved.test(cell.x(),cell.z())||!clear&&!oldSurface||actual.kind()==ConstructionPlanner.BlockKind.FLUID||missingSupport){
                    conflicts++;continue;
                }
                tasks.add(new Task(Kind.MAINTAIN,cell.x(),block.y(),cell.z(),actual.id(),desired,supply(desired)));
            }
            if(!tasks.isEmpty())result.add(new Cell(cell.x(),cell.y(),cell.z(),upgrade==null?cell.material():upgrade,Status.READY,"Road maintenance",tasks));
        }
        return new Quote(new ConstructionPlan(result),conflicts,unloaded);
    }

    private static String supply(String desired){return desired.equals("minecraft:dirt_path")?"minecraft:dirt":desired;}

    private static NavigableMap<Integer,Task> permanentBlocks(Cell cell){
        var blocks=new TreeMap<Integer,Task>();
        for(var task:cell.tasks()){
            if(task.result().equals(AIR))blocks.remove(task.y());
            else blocks.put(task.y(),task);
        }
        if(RoadPalette.MATERIALS.contains(cell.material()))blocks.putIfAbsent(cell.y()-1,
            new Task(Kind.MAINTAIN,cell.x(),cell.y()-1,cell.z(),AIR,cell.material().id,""));
        return blocks;
    }

    static ConstructionPlan applyUpgrades(ConstructionPlan original,ConstructionPlan job,RoadConstruction progress){
        record Column(int x,int z){}
        var changes=new HashMap<Column,Cell>();
        for(int i=0;i<job.cells().size();i++){
            var cell=job.cells().get(i);
            if(progress.done(i)>0)changes.put(new Column(cell.x(),cell.z()),cell);
        }
        var cells=new ArrayList<Cell>();
        for(var old:original.cells()){
            var change=changes.get(new Column(old.x(),old.z()));
            if(change==null||old.status()!=Status.READY||old.material()==RoadMaterial.TREE_WORK||
               old.material()==change.material()||!RoadPalette.MATERIALS.contains(old.material())){
                cells.add(old);continue;
            }
            var tasks=new ArrayList<>(old.tasks());
            tasks.removeIf(t->t.y()==old.y()-1);
            cells.add(new Cell(old.x(),old.y(),old.z(),change.material(),old.status(),old.reason(),tasks));
        }
        return new ConstructionPlan(cells);
    }
}
