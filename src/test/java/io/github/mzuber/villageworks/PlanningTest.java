package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.road.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.*;
import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;

public final class PlanningTest {
    private static final UUID SEED=new UUID(42,73);
    private static final List<RoadPlanner.Point> ROUTE=java.util.stream.IntStream.range(0,30).mapToObj(i->new RoadPlanner.Point(i,64,0)).toList();
    private static final Block AIR=new Block("minecraft:air",BlockKind.AIR);
    private static final Block DIRT=new Block("minecraft:dirt",BlockKind.NATURAL);
    private static Terrain terrain(java.util.function.IntUnaryOperator height) {
        return new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(height.applyAsInt(z));}
            public Block block(int x,int y,int z){return y<height.applyAsInt(z)?DIRT:AIR;}
        };
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception {
        var planner=new ConstructionPlanner();
        var flat=terrain(z->64);
        var foot=planner.plan(SEED,ROUTE,List.of(),RoadStyle.FOOTPATH,GradingMode.MINIMAL,flat);
        var town=planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,flat);
        check(foot.equals(planner.plan(SEED,ROUTE,List.of(),RoadStyle.FOOTPATH,GradingMode.MINIMAL,flat)));
        check(foot.cells().size()>=30&&foot.cells().size()<=60);
        check(town.cells().size()>=120&&town.cells().size()<=150);
        check(town.cells().stream().map(c->c.x()+":"+c.z()).distinct().count()==town.cells().size());
        check(town.materials().values().stream().mapToInt(Integer::intValue).sum()==town.cells().size());
        check(town.labor()==town.cells().size()&&town.fee(3,40)==3+(town.labor()+39)/40);
        check(foot.operations(Kind.CONVERT)>0);
        var diagonal=java.util.stream.IntStream.range(0,20).mapToObj(i->new RoadPlanner.Point(i,64,i)).toList();
        var diagonalPlan=planner.plan(SEED,diagonal,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.MINIMAL,flat);
        var coordinates=new HashSet<String>();
        for(var c:diagonalPlan.cells())coordinates.add(c.x()+":"+c.z());
        var queue=new ArrayDeque<RoadPlanner.Point>();queue.add(diagonal.getFirst());coordinates.remove("0:0");
        while(!queue.isEmpty()){
            var p=queue.remove();
            for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                int x=p.x()+d[0],z=p.z()+d[1];
                if(coordinates.remove(x+":"+z))queue.add(new RoadPlanner.Point(x,64,z));
            }
        }
        check(coordinates.isEmpty());
        var slope=terrain(z->64+Integer.signum(z));
        var moderate=planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.MODERATE,slope);
        check(moderate.buildable()&&moderate.operations(Kind.CUT)>0&&moderate.operations(Kind.FILL)>0);
        var cliff=terrain(z->64+3*Integer.signum(z));
        check(!planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.MODERATE,cliff).buildable());
        check(planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.EXTENSIVE,cliff).buildable());
        var canopy=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(y<64)return DIRT;
                if(y==66)return new Block("minecraft:oak_leaves",BlockKind.PROTECTED);
                if(y==64)return new Block("minecraft:leaf_litter",BlockKind.VEGETATION);
                if(y==65&&x==10)return new Block("minecraft:oak_leaves",BlockKind.PROTECTED);
                return AIR;
            }
        };
        var forest=planner.plan(SEED,ROUTE,List.of(),RoadStyle.FOOTPATH,GradingMode.MINIMAL,canopy);
        check(forest.cells().stream().filter(c->c.x()!=10).allMatch(c->c.status()==Status.READY));
        check(forest.cells().stream().filter(c->c.x()==10).allMatch(c->c.status()==Status.BLOCKED));
        check(forest.operations(Kind.CLEAR)>0);
        // Cutting a block needs headroom only at the intended final grade.
        var cutCanopy=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(65);}
            public Block block(int x,int y,int z){return y<65?DIRT:y==66?new Block("minecraft:oak_leaves",BlockKind.PROTECTED):AIR;}
        };
        check(planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.MODERATE,cutCanopy).buildable());
        var blocked=new Terrain(){
            public OptionalInt height(int x,int z){return x==4?OptionalInt.empty():OptionalInt.of(64);}
            public Block block(int x,int y,int z){return x==10&&y==64?new Block("minecraft:oak_log",BlockKind.PROTECTED):y<64?DIRT:AIR;}
        };
        var problem=planner.plan(SEED,ROUTE,List.of(),RoadStyle.COUNTRY_ROAD,GradingMode.MODERATE,blocked);
        check(!problem.buildable()&&problem.count(Status.BLOCKED)>0&&problem.count(Status.UNLOADED)>0);
        check(problem.cells().stream().filter(c->c.status()!=Status.READY).allMatch(c->c.tasks().isEmpty()));
        // A tree beside the surveyed centerline must be dodged without moving anchors.
        var sideTree=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(y<64)return DIRT;
                if(x>=13&&x<=16&&z==2&&y<=68)return new Block("minecraft:oak_log",BlockKind.PROTECTED);
                return AIR;
            }
        };
        var shifted=planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,sideTree);
        check(shifted.buildable());
        check(shifted.cells().stream().noneMatch(c->c.x()>=13&&c.x()<=16&&c.z()==2));
        check(shifted.cells().stream().anyMatch(c->c.x()==0&&c.z()==0)&&shifted.cells().stream().anyMatch(c->c.x()==29&&c.z()==0));
        check(shifted.equals(planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,sideTree)));
        // Survey followed a one-block dip and mound; grading should flatten the profile.
        var uneven=java.util.stream.IntStream.range(0,30).mapToObj(i->new RoadPlanner.Point(i,i==10?63:i==18?65:64,0)).toList();
        var bumps=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(x==10?63:x==18?65:64);}
            public Block block(int x,int y,int z){
                int h=x==10?63:x==18?65:64;
                if(y<h)return DIRT;
                if(x==18&&y==66)return new Block("minecraft:oak_leaves",BlockKind.PROTECTED);
                return AIR;
            }
        };
        var smooth=planner.plan(SEED,uneven,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.MODERATE,bumps);
        check(smooth.buildable()&&smooth.operations(Kind.CUT)>0&&smooth.operations(Kind.FILL)>0);
        check(smooth.cells().stream().allMatch(c->c.y()==64));
        // A natural terrace should remain at grade across its full width.
        var terrace=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(x>=9&&x<=17?65:64);}
            public Block block(int x,int y,int z){return y<height(x,z).orElseThrow()?DIRT:AIR;}
        };
        var terraceRoute=ROUTE.stream().map(point->new RoadPlanner.Point(point.x(),
            terrace.height(point.x(),point.z()).orElseThrow(),point.z())).toList();
        var atGrade=planner.plan(SEED,terraceRoute,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.EXTENSIVE,terrace);
        check(atGrade.buildable()&&atGrade.operations(Kind.CUT)==0&&atGrade.operations(Kind.FILL)==0);
        // Extensive has no artificial three-block depth ceiling.
        var deep=terrain(z->64+6*Integer.signum(z));
        check(planner.plan(SEED,ROUTE,List.of(),RoadStyle.TOWN_ROAD,GradingMode.EXTENSIVE,deep).buildable());
        // A real water barrier is still blocked; extensive must not invent a bridge.
        var water=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){return y==63&&x==15?new Block("minecraft:water",BlockKind.FLUID):y<64?DIRT:AIR;}
        };
        check(!planner.plan(SEED,ROUTE,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.EXTENSIVE,water).buildable());
        var trunks=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){return y<64?DIRT:x==15&&y<69?new Block("minecraft:oak_log",BlockKind.PROTECTED):AIR;}
        };
        check(!planner.plan(SEED,ROUTE,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.EXTENSIVE,trunks).buildable());
        var bottleneck=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(y<64)return DIRT;
                if(x>=10&&x<=20&&(z==-2||z==2)&&y<68)return new Block("minecraft:oak_log",BlockKind.PROTECTED);
                return AIR;
            }
        };
        var ends=List.of(new RoadMarker("overworld",0,64,0),new RoadMarker("overworld",30,64,0));
        RoadPlanner.Terrain walkable=(x,z)->bottleneck.block(x,64,z).kind()==BlockKind.PROTECTED?null:new RoadPlanner.Surface(64,1);
        var survey=new SurveyRoutePlanner();
        var narrow=survey.plan(SEED,ends,RoadStyle.FOOTPATH,GradingMode.MINIMAL,walkable,bottleneck).orElseThrow();
        var wide=survey.plan(SEED,ends,RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,walkable,bottleneck).orElseThrow();
        check(narrow.plan().buildable()&&wide.plan().buildable());
        check(!narrow.route().equals(wide.route()));
        check(wide.route().stream().anyMatch(p->Math.abs(p.z())>=4));
        check(wide.route().getFirst().x()==0&&wide.route().getLast().x()==30);
        check(wide.equals(survey.plan(SEED,ends,RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,walkable,bottleneck).orElseThrow()));
        // The center is walkable but the full footprint would trench under side canopies.
        var sideCanopy=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(y<64)return DIRT;
                if(y==65&&x>=10&&x<=20&&z!=0&&Math.abs(z)<=4)
                    return new Block("minecraft:oak_leaves",BlockKind.PROTECTED);
                return AIR;
            }
        };
        RoadPlanner.Terrain canopyWalk=(x,z)->sideCanopy.block(x,65,z).kind()==BlockKind.PROTECTED
            ?null:new RoadPlanner.Surface(64,1);
        var directCanopy=planner.plan(SEED,new RoadPlanner().plan(ends,canopyWalk).orElseThrow(),
            ends,RoadStyle.COUNTRY_TRAIL,GradingMode.MODERATE,sideCanopy);
        check(directCanopy.buildable()&&directCanopy.operations(Kind.CUT)>0);
        var detour=survey.plan(SEED,ends,RoadStyle.COUNTRY_TRAIL,GradingMode.MODERATE,canopyWalk,sideCanopy).orElseThrow();
        check(detour.plan().operations(Kind.CUT)==0);
        check(detour.route().stream().anyMatch(point->Math.abs(point.z())>4));
        check(RoadPlanner.length(detour.route())<42);
        checkTreeClearing();
        checkMaintenance();
        checkJunctions();
        var narrowOnly=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){return y<64?DIRT:Math.abs(z)>=2&&y<68?new Block("minecraft:oak_log",BlockKind.PROTECTED):AIR;}
        };
        RoadPlanner.Terrain narrowWalk=(x,z)->Math.abs(z)>=2?null:new RoadPlanner.Surface(64,1);
        check(survey.plan(SEED,ends,RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,narrowWalk,narrowOnly).isEmpty());
        var marker=new RoadMarker("overworld",0,64,0);
        var marker2=new RoadMarker("overworld",29,64,0);
        var road=new RoadProject(SEED,UUID.randomUUID(),"Test");
        road.insertMarker(1,marker);road.insertMarker(2,marker2);
        road.configure(RoadStyle.TOWN_ROAD,GradingMode.MODERATE);
        road.beginSurvey();road.publishSurvey(ROUTE);
        var plan=planner.plan(SEED,ROUTE,road.markers(),road.style(),road.grading(),flat);
        check(plan.count(Status.MARKER)==2);
        check(plan.equals(planner.plan(SEED,ROUTE,road.markers(),road.style(),road.grading(),flat,RoadPalette.DEFAULT)));
        var palette=RoadPalette.DEFAULT.withWeight(false,RoadMaterial.COBBLESTONE,25)
            .withWeight(false,RoadMaterial.STONE_BRICKS,75).withWeight(true,RoadMaterial.BRICKS,100);
        road.setConstructionPlan(plan);
        road.configurePalette(palette);
        check(road.constructionPlan().isEmpty()&&road.route().equals(ROUTE));
        var custom=planner.plan(SEED,ROUTE,road.markers(),road.style(),road.grading(),flat,palette);
        check(custom.equals(planner.plan(SEED,ROUTE,road.markers(),road.style(),road.grading(),flat,palette)));
        check(custom.buildable()&&custom.materials().keySet().equals(Set.of("minecraft:cobblestone","minecraft:stone_bricks","minecraft:bricks")));
        check(custom.materials().get("minecraft:stone_bricks")>custom.materials().get("minecraft:cobblestone"));
        check(custom.cells().stream().filter(c->c.z()==0).noneMatch(c->c.material()==RoadMaterial.BRICKS));
        check(palette.reset(true).edge().isEmpty()&&palette.reset(true).surface().equals(palette.surface()));
        try{palette.withWeight(true,RoadMaterial.ROAD_LIGHT,25);throw new AssertionError("Light accepted as paving");}
        catch(IllegalArgumentException expected){}
        road.setConstructionPlan(custom);
        var registry=new ProjectRegistry();registry.register(road);
        var dir=Files.createTempDirectory("vw-phase2");
        var file=dir.resolve("roads.dat");var store=new RoadStore(file);
        try{
            store.save(registry);
            var loaded=(RoadProject)store.load().find(SEED).orElseThrow();
            check(loaded.style()==RoadStyle.TOWN_ROAD&&loaded.grading()==GradingMode.MODERATE&&loaded.constructionPlan().orElseThrow().equals(custom)&&loaded.palette().equals(palette));
            loaded.configure(RoadStyle.FOOTPATH,GradingMode.MINIMAL);
            check(loaded.constructionPlan().isEmpty()&&loaded.status()==ProjectStatus.READY&&loaded.surveyFee()==3);
            road.commissionConstruction(UUID.randomUUID(),1);
            try{road.configurePalette(RoadPalette.DEFAULT);throw new AssertionError("Paid palette is editable");}
            catch(IllegalStateException expected){}
            // Original Phase 1 file layout, including paid survey and route.
            try(var out=new DataOutputStream(Files.newOutputStream(file))){
                out.writeInt(1);out.writeInt(1);out.writeUTF(SEED.toString());out.writeUTF(road.owner().toString());
                out.writeUTF("Legacy");out.writeUTF("READY");out.writeBoolean(true);out.writeInt(2);
                for(var m:road.markers()){out.writeUTF(m.dimension());out.writeInt(m.x());out.writeInt(m.y());out.writeInt(m.z());}
                out.writeInt(ROUTE.size());for(var p:ROUTE){out.writeInt(p.x());out.writeInt(p.y());out.writeInt(p.z());}
            }
            var legacy=(RoadProject)store.load().find(SEED).orElseThrow();
            check(legacy.style()==RoadStyle.COUNTRY_TRAIL&&legacy.grading()==GradingMode.MINIMAL&&legacy.surveyFee()==3&&legacy.route().equals(ROUTE)&&legacy.palette().equals(RoadPalette.DEFAULT));
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("Village Works construction planning checks passed");
    }

    private static void checkJunctions()throws Exception{
        var terrain=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(x==15&&y==63)return new Block("minecraft:bricks",BlockKind.PROTECTED);
                return y<64?DIRT:AIR;
            }
        };
        var crossing=new ConstructionPlan(java.util.stream.IntStream.rangeClosed(-5,5)
            .mapToObj(z->new Cell(15,64,z,RoadMaterial.BRICKS,Status.READY,"",List.of())).toList());
        var junctions=new RoadJunctions(terrain);
        junctions.include(crossing,true);
        var planner=new ConstructionPlanner();
        var plan=planner.plan(SEED,ROUTE,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.MINIMAL,junctions);
        check(plan.buildable()&&plan.count(Status.SHARED)>0);
        check(plan.cells().stream().filter(c->c.x()==15).allMatch(c->c.status()==Status.SHARED&&c.tasks().isEmpty()));
        check(!plan.materials().containsKey("minecraft:bricks"));
        var reserved=new RoadJunctions(terrain);
        reserved.include(crossing,false);
        check(!planner.plan(SEED,ROUTE,List.of(),RoadStyle.COUNTRY_TRAIL,GradingMode.MINIMAL,reserved).buildable());
        var damaged=new RoadJunctions(terrain);
        damaged.include(new ConstructionPlan(List.of(new Cell(15,64,0,RoadMaterial.STONE,Status.READY,"",List.of()))),true);
        check(!damaged.junction(15,0).shareable());
        var later=new RoadJunctions(terrain);
        later.include(plan,true);
        later.include(crossing,true);
        check(later.junction(15,0).shareable());

        var beach=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(z==0&&y==63)return new Block("minecraft:bricks",BlockKind.PROTECTED);
                return y<64?DIRT:AIR;
            }
        };
        var beachRoad=new RoadJunctions(beach);
        beachRoad.include(new ConstructionPlan(java.util.stream.IntStream.rangeClosed(0,30)
            .mapToObj(x->new Cell(x,64,0,RoadMaterial.BRICKS,Status.READY,"",List.of())).toList()),true);
        var ends=List.of(new RoadMarker("overworld",0,64,-8),new RoadMarker("overworld",30,64,8));
        RoadPlanner.Terrain walkable=(x,z)->new RoadPlanner.Surface(64,2);
        var direct=new RoadPlanner().plan(ends,walkable).orElseThrow();
        var directPlan=planner.plan(SEED,direct,ends,RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,beachRoad);
        var reused=new SurveyRoutePlanner().plan(SEED,ends,RoadStyle.TOWN_ROAD,GradingMode.MINIMAL,walkable,beachRoad).orElseThrow();
        check(reused.plan().count(Status.SHARED)>15);
        check(reused.plan().count(Status.READY)<directPlan.count(Status.READY));
        check(reused.plan().cells().stream().filter(c->c.x()>=12&&c.x()<=18).allMatch(c->c.status()==Status.SHARED));
        check(reused.route().getFirst().equals(direct.getFirst())&&reused.route().getLast().equals(direct.getLast()));

        var parent=new RoadProject(UUID.randomUUID(),UUID.randomUUID(),"Parent");
        var anchor=new RoadMarker("overworld",0,64,0);
        parent.insertMarker(1,anchor);
        var extension=new RoadProject(UUID.randomUUID(),parent.owner(),"Extension");
        extension.insertMarker(1,anchor);
        extension.linkExtension(parent.id());
        extension.insertMarker(2,new RoadMarker("overworld",29,64,0));
        try{extension.removeMarker(1);throw new AssertionError("Removed shared waypoint");}
        catch(IllegalStateException expected){}
        extension.beginSurvey();extension.publishSurvey(ROUTE);extension.setConstructionPlan(plan);
        var registry=new ProjectRegistry();registry.register(parent);registry.register(extension);
        var dir=Files.createTempDirectory("vw-extension");var file=dir.resolve("roads.dat");
        try{
            var store=new RoadStore(file);store.save(registry);
            var loaded=(RoadProject)store.load().find(extension.id()).orElseThrow();
            check(loaded.parentRoad().orElseThrow().equals(parent.id())&&loaded.markers().getFirst().equals(anchor));
            check(loaded.constructionPlan().orElseThrow().equals(plan));
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
    }

    private static void checkMaintenance()throws Exception{
        var road=new RoadProject(UUID.randomUUID(),UUID.randomUUID(),"Maintenance road");
        road.insertMarker(1,new RoadMarker("overworld",0,64,0));
        road.insertMarker(2,new RoadMarker("overworld",29,64,0));
        road.beginSurvey();road.publishSurvey(ROUTE);
        var footprint=new ConstructionPlan(List.of(
            new Cell(1,64,0,RoadMaterial.STONE,Status.READY,"",List.of()),
            new Cell(2,64,0,RoadMaterial.STONE,Status.READY,"",List.of()),
            new Cell(3,64,0,RoadMaterial.STONE,Status.READY,"",List.of()),
            new Cell(4,64,0,RoadMaterial.STONE,Status.READY,"",List.of()),
            new Cell(5,64,0,RoadMaterial.ROAD_LIGHT,Status.READY,"",List.of(
                new Task(Kind.LIGHT_POST,5,64,0,"minecraft:air","minecraft:birch_fence","minecraft:birch_fence"),
                new Task(Kind.LIGHT_TORCH,5,65,0,"minecraft:air","minecraft:torch","minecraft:torch")))));
        road.setConstructionPlan(footprint);
        road.commissionConstruction(UUID.randomUUID(),1);
        road.complete();

        var terrain=new Terrain(){
            public OptionalInt height(int x,int z){return x==4?OptionalInt.empty():OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(y<63||x==5&&y==63)return DIRT;
                if(y==63&&x==1)return new Block("minecraft:stone",BlockKind.NATURAL);
                if(y==63&&x==3)return new Block("minecraft:chest",BlockKind.PROTECTED);
                return AIR;
            }
        };
        var maintenance=new RoadMaintenance();
        var repair=maintenance.quote(footprint,terrain,(x,z)->false,i->true,null);
        check(repair.conflicts()==1&&repair.unloaded()==1&&repair.plan().cells().size()==2);
        check(repair.plan().materials().equals(Map.of("minecraft:stone",1,"minecraft:birch_fence",1,"minecraft:torch",1)));
        check(repair.plan().cells().getLast().tasks().getFirst().result().equals("minecraft:birch_fence"));
        var upgrade=maintenance.quote(footprint,terrain,(x,z)->false,i->i<2,RoadMaterial.BRICKS).plan();
        check(upgrade.cells().size()==2&&upgrade.materials().equals(Map.of("minecraft:bricks",2)));
        road.stageMaintenance(repair.plan());
        road.discardMaintenance();
        check(road.status()==ProjectStatus.COMPLETED&&road.footprint().orElseThrow().equals(footprint));
        road.stageMaintenance(upgrade);
        road.commissionConstruction(UUID.randomUUID(),1);
        road.work().orElseThrow().advance(0);

        var registry=new ProjectRegistry();
        registry.register(road);
        var dir=Files.createTempDirectory("vw-maintenance");
        var file=dir.resolve("roads.dat");
        try{
            var store=new RoadStore(file);
            store.save(registry);
            var loaded=(RoadProject)store.load().find(road.id()).orElseThrow();
            check(loaded.maintaining()&&loaded.footprint().orElseThrow().equals(footprint));
            check(loaded.work().orElseThrow().done(0)==1&&loaded.work().orElseThrow().done(1)==0);
            loaded.cancel();
            loaded.closeMaintenance();
            check(loaded.status()==ProjectStatus.COMPLETED&&!loaded.maintaining());
            var cells=loaded.footprint().orElseThrow().cells();
            check(cells.getFirst().material()==RoadMaterial.BRICKS&&cells.subList(1,cells.size()).equals(footprint.cells().subList(1,cells.size())));
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
    }

    private static void checkTreeClearing(){
        var treePlanner=new TreePlanner();
        var terrain=new Terrain(){
            public OptionalInt height(int x,int z){return OptionalInt.of(64);}
            public Block block(int x,int y,int z){
                if(y<64)return DIRT;
                if(x==0&&z==2&&y<=66)return new Block("minecraft:oak_log",BlockKind.PROTECTED);
                if(x==0&&(z==2&&y==67||z==0&&y==65))return new Block("minecraft:oak_leaves",BlockKind.PROTECTED);
                return AIR;
            }
            public boolean naturalLeaf(int x,int y,int z){return block(x,y,z).id().equals("minecraft:oak_leaves");}
            public boolean uprightLog(int x,int y,int z){return block(x,y,z).id().equals("minecraft:oak_log");}
        };
        var cut=new ConstructionPlan(List.of(new Cell(0,63,0,RoadMaterial.DIRT_PATH,Status.READY,"",
            List.of(new Task(Kind.CUT,0,63,0,"minecraft:dirt","minecraft:air","")))));
        var flat=new ConstructionPlan(List.of(new Cell(0,64,0,RoadMaterial.DIRT_PATH,Status.READY,"",List.of())));
        var cleared=treePlanner.plan(cut,terrain,(x,z)->false,after->after.block(0,65,0).kind()==BlockKind.AIR?flat:cut);
        check(cleared.operations(Kind.FELL_LOG)==3&&cleared.operations(Kind.TRIM_LEAF)==1);
        check(cleared.operations(Kind.CUT)==0&&cleared.operations(Kind.PLANT_SAPLING)==1);
        check(cleared.materials().get("minecraft:oak_sapling")==1);
        var plant=cleared.cells().stream().filter(c->c.reason().equals("Replacement sapling")).findFirst().orElseThrow();
        check(Math.max(Math.abs(plant.x()),Math.abs(plant.z()))>3);
        check(treePlanner.plan(cut,terrain,(x,z)->z==2,after->flat).equals(cut));
        check(treePlanner.plan(cut,terrain,(x,z)->Math.max(Math.abs(x),Math.abs(z-2))>=3,after->flat).equals(cut));
        var work=new RoadConstruction(UUID.randomUUID(),0,cleared.cells().size());
        check(WorkSections.hasTreeClearing(cleared,work));
        for(int c=0;c<cleared.cells().size();c++){
            var tasks=cleared.cells().get(c).tasks();
            if(!tasks.isEmpty()&&tasks.getFirst().kind().clearingTree())work.restoreDone(c,tasks.size());
        }
        check(!WorkSections.hasTreeClearing(cleared,work));
    }
}
