package io.github.mzuber.villageworks.road;

import java.util.*;

import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.*;

/** A snapshot of occupied columns. Intact, level paving can be used without taking ownership. */
public final class RoadJunctions implements Terrain {
    private static final Junction RESERVED=new Junction(0,null);
    private record Column(int x,int z){}
    private final Terrain world;
    private final Map<Column,Junction> junctions=new HashMap<>();

    public RoadJunctions(Terrain world){this.world=world;}

    public void reserve(int x,int z){junctions.put(new Column(x,z),RESERVED);}

    public void include(ConstructionPlan footprint,boolean completed){
        for(var cell:footprint.cells()){
            if(cell.status()!=Status.READY&&cell.status()!=Status.MARKER)continue;
            var column=new Column(cell.x(),cell.z());
            Junction crossing=RESERVED;
            if(completed&&cell.status()==Status.READY&&RoadPalette.MATERIALS.contains(cell.material())&&intact(cell))
                crossing=new Junction(cell.y(),cell.material());
            junctions.merge(column,crossing,(existing,added)->RESERVED);
        }
    }

    private boolean intact(Cell cell){
        int x=cell.x(),y=cell.y(),z=cell.z();
        if(cell.tasks().stream().anyMatch(t->t.kind()==Kind.SLAB))return false;
        return world.height(x,z).isPresent()&&
            world.block(x,y-1,z).id().equals(cell.material().id)&&
            world.block(x,y-1,z).kind()!=BlockKind.FLUID&&
            world.block(x,y,z).kind()==BlockKind.AIR&&world.block(x,y+1,z).kind()==BlockKind.AIR;
    }

    @Override public boolean hasShareableJunctions(){return junctions.values().stream().anyMatch(Junction::shareable);}
    @Override public Junction junction(int x,int z){return junctions.get(new Column(x,z));}
    @Override public OptionalInt height(int x,int z){
        var crossing=junction(x,z);
        return crossing!=null&&crossing.shareable()?OptionalInt.of(crossing.y()):world.height(x,z);
    }
    @Override public Block block(int x,int y,int z){return world.block(x,y,z);}
    @Override public boolean sturdy(int x,int y,int z){return world.sturdy(x,y,z);}
    @Override public boolean naturalLeaf(int x,int y,int z){return world.naturalLeaf(x,y,z);}
    @Override public boolean uprightLog(int x,int y,int z){return world.uprightLog(x,y,z);}
    @Override public boolean plantSoil(int x,int y,int z){return world.plantSoil(x,y,z);}
    @Override public int minY(){return world.minY();}
    @Override public int maxY(){return world.maxY();}
}
