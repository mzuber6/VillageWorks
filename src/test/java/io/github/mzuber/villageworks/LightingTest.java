package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.road.*;
import io.github.mzuber.villageworks.core.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.*;
import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import java.util.*;
import java.nio.file.*;

public final class LightingTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    private static final Block DIRT=new Block("minecraft:dirt",BlockKind.NATURAL),AIR=new Block("minecraft:air",BlockKind.AIR);
    private static final Terrain FLAT=new Terrain(){
        public OptionalInt height(int x,int z){return OptionalInt.of(64);}
        public Block block(int x,int y,int z){return y<64?DIRT:AIR;}
    };
    public static void main(String[] args)throws Exception{
        var id=UUID.randomUUID();var owner=UUID.randomUUID();
        var route=java.util.stream.IntStream.rangeClosed(0,64).mapToObj(i->new RoadPlanner.Point(i,64,0)).toList();
        var markers=List.of(new RoadMarker("minecraft:overworld",0,64,0),new RoadMarker("minecraft:overworld",64,64,0));
        var base=new ConstructionPlanner().plan(id,route,markers,RoadStyle.COUNTRY_ROAD,GradingMode.MINIMAL,FLAT);
        var planner=new LightingPlanner();var lit=planner.add(base,route,markers,FLAT,(x,z)->false);
        check(lit.buildable()&&lit.cells().subList(0,base.cells().size()).equals(base.cells()));
        check(LightingPlanner.stations(route).equals(List.of(8,24,40,56)));
        var lamps=lit.cells().stream().filter(c->c.material()==RoadMaterial.ROAD_LIGHT).toList();
        check(lamps.size()==4&&lit.labor()==base.labor()+12);
        check(lit.materials().get("minecraft:birch_fence")==4&&lit.materials().get("minecraft:torch")==4);
        var occupied=new HashSet<String>();for(var c:base.cells())occupied.add(c.x()+":"+c.z());
        for(int i=0;i<lamps.size();i++){
            var lamp=lamps.get(i);check(Integer.signum(lamp.z())==(i%2==0?1:-1));
            check(Math.abs(lamp.x()-LightingPlanner.stations(route).get(i))<=4&&!occupied.contains(lamp.x()+":"+lamp.z()));
            check(lamp.tasks().size()==2&&lamp.tasks().getFirst().kind()==Kind.LIGHT_POST&&lamp.tasks().getLast().kind()==Kind.LIGHT_TORCH);
            check(lamp.tasks().getLast().y()==lamp.y()+1);
        }
        check(lit.equals(planner.add(base,route,markers,FLAT,(x,z)->false)));
        var reserved=planner.add(base,route,markers,FLAT,(x,z)->z>0);
        check(reserved.operations(Kind.LIGHT_POST)==2&&reserved.buildable());
        var protectedSide=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){if(z>0&&y>=64)return new Block("minecraft:oak_log",BlockKind.PROTECTED);return FLAT.block(x,y,z);}
        };
        var blocked=planner.add(base,route,markers,protectedSide,(x,z)->false);
        check(blocked.operations(Kind.LIGHT_POST)==2&&blocked.buildable());
        var water=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){return y==63?new Block("minecraft:water",BlockKind.FLUID):FLAT.block(x,y,z);}
        };
        check(planner.add(base,route,markers,water,(x,z)->false).equals(base));
        var grass=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){return y==64?new Block("minecraft:short_grass",BlockKind.VEGETATION):FLAT.block(x,y,z);}
        };
        check(planner.add(base,route,markers,grass,(x,z)->false).cells().stream().filter(c->c.material()==RoadMaterial.ROAD_LIGHT).allMatch(c->c.tasks().getFirst().kind()==Kind.CLEAR));
        var road=new RoadProject(id,owner,"Lighting test");check(road.lighting());
        road.insertMarker(1,markers.getFirst());road.insertMarker(2,markers.getLast());road.beginSurvey();road.publishSurvey(route);
        road.setConstructionPlan(lit);road.configureLighting(false);check(!road.lighting()&&road.constructionPlan().isEmpty()&&road.status()==ProjectStatus.READY);
        road.configureLighting(true);road.setConstructionPlan(lit);road.commissionConstruction(UUID.randomUUID(),lit.fee(3,40));
        try{road.configureLighting(false);throw new AssertionError("Paid plan was editable");}catch(IllegalStateException expected){}
        var registry=new ProjectRegistry();registry.register(road);var dir=Files.createTempDirectory("vw-lighting");var file=dir.resolve("roads.dat");
        try{
            var store=new RoadStore(file);store.save(registry);
            var saved=(RoadProject)store.load().find(id).orElseThrow();check(saved.lighting()&&saved.constructionPlan().orElseThrow().equals(lit));
            var work=saved.work().orElseThrow();var member=work.members().iterator().next();int c=base.cells().size();
            member.supplies().put("minecraft:birch_fence",1);member.supplies().put("minecraft:torch",1);work.claim(member,c);
            member.consume("minecraft:birch_fence");work.advance(c);check(work.done(c)==1&&member.available("minecraft:torch")==1);
            var updated=new ProjectRegistry();updated.register(saved);store.save(updated);
            var persisted=((RoadProject)store.load().find(id).orElseThrow()).work().orElseThrow();
            check(persisted.done(c)==1&&persisted.members().iterator().next().available("minecraft:torch")==1);
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("Village Works roadside lighting checks passed");
    }
}
