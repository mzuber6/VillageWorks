package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.road.*;
import io.github.mzuber.villageworks.core.*;
import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.*;
import java.util.*;
import java.nio.file.*;

public final class GradeFeaturesTest {
    private static final Block AIR=new Block("minecraft:air",BlockKind.AIR),DIRT=new Block("minecraft:dirt",BlockKind.NATURAL);
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    private static Terrain terrain(java.util.function.IntBinaryOperator heights){
        return new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(heights.applyAsInt(x,z));}
            public Block block(int x,int y,int z){return y<heights.applyAsInt(x,z)?DIRT:AIR;}
        };
    }
    private static List<RoadPlanner.Point> route(java.util.function.IntUnaryOperator height){
        return java.util.stream.IntStream.rangeClosed(0,12).mapToObj(i->new RoadPlanner.Point(i,height.applyAsInt(i),0)).toList();
    }
    private static ConstructionPlan road(List<RoadPlanner.Point> route){
        var cells=new ArrayList<Cell>();
        for(var p:route)for(int z=-1;z<=1;z++){
            var tasks=List.of(new Task(Kind.CONVERT,p.x(),p.y()-1,z,"minecraft:dirt","minecraft:dirt_path",""));
            cells.add(new Cell(p.x(),p.y(),z,RoadMaterial.DIRT_PATH,Status.READY,"",tasks));
        }
        return new ConstructionPlan(cells);
    }
    public static void main(String[] args)throws Exception{
        var planner=new GradeFeatures();
        var route=route(x->x<6?64:65);var base=road(route);
        var flatStep=terrain((x,z)->x<6?64:65);
        var markers=List.of(new RoadMarker("minecraft:overworld",0,64,0),new RoadMarker("minecraft:overworld",12,65,0));
        check(planner.add(base,route,markers,RoadStyle.FOOTPATH,false,false,flatStep,(x,z)->false).equals(base));
        var stepped=planner.add(base,route,markers,RoadStyle.FOOTPATH,true,false,flatStep,(x,z)->false);
        check(stepped.cells().size()==base.cells().size()&&stepped.operations(Kind.SLAB)==3);
        check(stepped.materials().get("minecraft:jungle_slab")==3&&stepped.labor()==base.labor()+12);
        for(var c:stepped.cells())if(c.tasks().stream().anyMatch(t->t.kind()==Kind.SLAB)){
            check(c.x()==5&&c.y()==64&&c.tasks().getLast().y()==64&&c.tasks().getLast().expected().equals("minecraft:air"));
            check(c.tasks().getFirst().kind()==Kind.CONVERT);
        }
        var generated=new ConstructionPlanner().plan(new UUID(42,73),route,markers,RoadStyle.COUNTRY_TRAIL,GradingMode.MINIMAL,flatStep);
        var actual=planner.add(generated,route,markers,RoadStyle.COUNTRY_TRAIL,true,false,flatStep,(x,z)->false);
        check(generated.buildable()&&actual.operations(Kind.SLAB)>0);
        var reverse=route(x->x<6?65:64);var down=planner.add(road(reverse),reverse,List.of(),RoadStyle.TOWN_ROAD,true,false,terrain((x,z)->x<6?65:64),(x,z)->false);
        check(down.operations(Kind.SLAB)==3&&down.materials().get("minecraft:mud_brick_slab")==3);
        check(down.cells().stream().filter(c->c.tasks().stream().anyMatch(t->t.kind()==Kind.SLAB)).allMatch(c->c.x()==6));
        var continuous=route(x->64+x);check(planner.add(road(continuous),continuous,List.of(),RoadStyle.FOOTPATH,true,false,terrain((x,z)->64+x),(x,z)->false).operations(Kind.SLAB)==0);
        var lowRoof=new Terrain(){
            public OptionalInt height(int x,int z){return flatStep.height(x,z);}
            public Block block(int x,int y,int z){return x==5&&y==66?new Block("minecraft:oak_leaves",BlockKind.PROTECTED):flatStep.block(x,y,z);}
        };
        check(planner.add(base,route,markers,RoadStyle.FOOTPATH,true,false,lowRoof,(x,z)->false).operations(Kind.SLAB)==0);
        check(planner.add(base,route,markers,RoadStyle.FOOTPATH,true,false,flatStep,(x,z)->x==5).operations(Kind.SLAB)==0);
        // A two-block cut gets a stone-brick veneer on the existing exposed face.
        var cutTasks=List.of(new Task(Kind.CUT,5,65,0,"minecraft:dirt","minecraft:air",""),new Task(Kind.CUT,5,64,0,"minecraft:dirt","minecraft:air",""),new Task(Kind.CONVERT,5,63,0,"minecraft:dirt","minecraft:dirt_path",""));
        var cut=new ConstructionPlan(List.of(new Cell(5,64,0,RoadMaterial.DIRT_PATH,Status.READY,"",cutTasks)));
        var cutTerrain=terrain((x,z)->66);
        var retained=planner.add(cut,route,List.of(),RoadStyle.COUNTRY_ROAD,false,true,cutTerrain,(x,z)->z<0||x!=5);
        check(retained.operations(Kind.RETAIN_CUT)==2&&retained.cells().size()==2&&retained.cells().getFirst().equals(cut.cells().getFirst()));
        var face=retained.cells().getLast();check(face.x()==5&&face.z()==1&&face.material()==RoadMaterial.RETAINING_WALL);
        check(face.tasks().stream().allMatch(t->t.result().equals("minecraft:stone_bricks")&&t.supply().equals("minecraft:stone_bricks")));
        var noCut=new ConstructionPlan(List.of(new Cell(5,64,0,RoadMaterial.DIRT_PATH,Status.READY,"",List.of())));
        check(planner.add(noCut,route,List.of(),RoadStyle.FOOTPATH,false,true,cutTerrain,(x,z)->false).equals(noCut));
        var fill=new ConstructionPlan(List.of(new Cell(5,66,0,RoadMaterial.DIRT_PATH,Status.READY,"",List.of(
            new Task(Kind.FILL,5,64,0,"minecraft:air","minecraft:dirt","minecraft:dirt"),
            new Task(Kind.FILL,5,65,0,"minecraft:air","minecraft:dirt","minecraft:dirt"),
            new Task(Kind.CONVERT,5,65,0,"minecraft:dirt","minecraft:dirt_path","")))));
        var raised=planner.add(fill,route,List.of(),RoadStyle.COUNTRY_ROAD,false,true,terrain((x,z)->64),(x,z)->false);
        check(raised.operations(Kind.RETAIN_FILL)==1&&raised.operations(Kind.FILL)==1&&raised.cells().size()==1);
        check(raised.cells().getFirst().tasks().getLast().equals(fill.cells().getFirst().tasks().getLast()));
        check(planner.add(fill,route,List.of(),RoadStyle.COUNTRY_ROAD,false,true,terrain((x,z)->60),(x,z)->false).equals(fill));
        var ledge=terrain((x,z)->z>=2&&x==5?62:64);
        var clad=planner.add(base,route,List.of(),RoadStyle.FOOTPATH,false,true,ledge,(x,z)->false);
        check(clad.operations(Kind.RETAIN_CUT)==1&&clad.cells().size()==base.cells().size());
        var exposed=clad.cells().stream().filter(c->c.x()==5&&c.z()==1).findFirst().orElseThrow();
        check(exposed.tasks().getLast().y()==62&&exposed.tasks().getFirst().kind()==Kind.CONVERT);
        check(planner.add(base,route,List.of(),RoadStyle.FOOTPATH,false,true,ledge,(x,z)->x==5&&z==2).equals(base));
        // Persistence and paid plan locking.
        var project=new RoadProject(UUID.randomUUID(),UUID.randomUUID(),"Slab road");
        check(project.slabs()&&!project.walls());project.insertMarker(1,markers.getFirst());project.insertMarker(2,markers.getLast());
        project.beginSurvey();project.publishSurvey(route);project.setConstructionPlan(stepped);
        project.configureWalls(true);check(project.constructionPlan().isEmpty());project.setConstructionPlan(stepped);
        project.commissionConstruction(UUID.randomUUID(),stepped.fee(3,40));
        try{project.configureSlabs(false);throw new AssertionError("Paid plan editable");}catch(IllegalStateException expected){}
        var registry=new ProjectRegistry();registry.register(project);var dir=Files.createTempDirectory("vw-grade");var file=dir.resolve("roads.dat");
        try{
            var store=new RoadStore(file);store.save(registry);var restored=(RoadProject)store.load().find(project.id()).orElseThrow();
            check(restored.slabs()&&restored.walls()&&restored.constructionPlan().orElseThrow().equals(stepped));
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("Village Works grade feature checks passed");
    }
}
