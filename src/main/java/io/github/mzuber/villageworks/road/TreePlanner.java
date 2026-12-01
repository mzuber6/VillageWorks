package io.github.mzuber.villageworks.road;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;

import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.BlockKind.*;

public final class TreePlanner {
    private static final int LIMIT=8;
    private static final String AIR_ID="minecraft:air";
    private static final Set<String> SPECIES=Set.of("oak","birch","spruce","cherry");
    private record Column(int x,int z){}
    private record Position(int x,int y,int z){}
    private record Tree(Position root,String species,List<Position> logs){}
    private record Obstruction(Position pos,String species){}

    public ConstructionPlan plan(ConstructionPlan base,ConstructionPlanner.Terrain terrain,
                                 BiPredicate<Integer,Integer> reserved,
                                 Function<ConstructionPlanner.Terrain,ConstructionPlan> replan){
        var current=base;
        var removed=new LinkedHashMap<Position,Task>();
        var planting=new ArrayList<Task>();
        var considered=new HashSet<Position>();
        for(int attempt=0;attempt<LIMIT;attempt++){
            var obstacles=obstructions(current,overlay(terrain,removed.keySet()));
            if(obstacles.isEmpty())break;
            var candidates=new LinkedHashMap<Position,Tree>();
            for(var obstacle:obstacles){
                var o=obstacle.pos;
                for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){
                    if(candidates.size()>=32)break;
                    var height=terrain.height(o.x+dx,o.z+dz);
                    if(height.isEmpty()||Math.abs(height.getAsInt()-o.y)>8)continue;
                    var root=new Position(o.x+dx,height.getAsInt(),o.z+dz);
                    if(considered.contains(root)||candidates.containsKey(root))continue;
                    var tree=tree(terrain,root,obstacle.species,reserved);
                    if(tree!=null&&belongs(obstacle.pos,tree,terrain))candidates.put(root,tree);
                }
                if(candidates.size()>=32)break;
            }
            boolean improved=false;
            for(var tree:candidates.values()){
                considered.add(tree.root);
                var proposal=new LinkedHashMap<>(removed);
                for(var log:tree.logs)proposal.put(log,clear(Kind.FELL_LOG,log,terrain));
                // Clear only leaves that intersect the road's required headroom.
                for(var obstacle:obstacles)
                    if(obstacle.species.equals(tree.species)&&terrain.naturalLeaf(obstacle.pos.x,obstacle.pos.y,obstacle.pos.z)&&
                        belongs(obstacle.pos,tree,terrain)&&!reserved.test(obstacle.pos.x,obstacle.pos.z))
                        proposal.put(obstacle.pos,clear(Kind.TRIM_LEAF,obstacle.pos,terrain));
                var next=replan.apply(overlay(terrain,proposal.keySet()));
                if(penalty(next,overlay(terrain,proposal.keySet()))>=penalty(current,overlay(terrain,removed.keySet())))continue;
                var sapling=plantingSite(tree,next,terrain,reserved,planting);
                if(sapling==null||!plantingsFit(next,planting))continue;
                planting.add(sapling);
                removed=proposal;
                current=next;
                improved=true;
                break;
            }
            if(!improved)break;
        }
        if(planting.isEmpty()||!current.buildable())return base;
        var cells=new ArrayList<Cell>();
        var columns=new LinkedHashMap<Column,List<Task>>();
        for(var task:removed.values())columns.computeIfAbsent(new Column(task.x(),task.z()),k->new ArrayList<>()).add(task);
        for(var entry:columns.entrySet()){
            var location=entry.getKey();var tasks=entry.getValue();
            int y=terrain.height(location.x,location.z).orElseThrow();
            cells.add(new Cell(location.x,y,location.z,RoadMaterial.TREE_WORK,Status.READY,"Tree clearing",tasks));
        }
        for(var task:planting)cells.add(new Cell(task.x(),task.y(),task.z(),RoadMaterial.TREE_WORK,Status.READY,"Replacement sapling",List.of(task)));
        cells.addAll(current.cells());
        return new ConstructionPlan(cells);
    }

    private static long penalty(ConstructionPlan plan,ConstructionPlanner.Terrain terrain){
        return 1000*plan.count(Status.BLOCKED)+plan.cells().stream().filter(c->ConstructionPlanner.canopyCut(c,terrain)).count();
    }
    private static List<Obstruction> obstructions(ConstructionPlan plan,ConstructionPlanner.Terrain terrain){
        var result=new ArrayList<Obstruction>();
        for(var c:plan.cells()){
            if(c.status()!=Status.BLOCKED&&!ConstructionPlanner.canopyCut(c,terrain))continue;
            var height=terrain.height(c.x(),c.z());
            if(height.isEmpty())continue;
            for(int y=height.getAsInt();y<height.getAsInt()+2;y++){
                String id=terrain.block(c.x(),y,c.z()).id();
                for(String species:SPECIES)if(id.equals("minecraft:"+species+"_log")||
                    id.equals("minecraft:"+species+"_leaves")&&terrain.naturalLeaf(c.x(),y,c.z()))
                    result.add(new Obstruction(new Position(c.x(),y,c.z()),species));
            }
        }
        return result;
    }
    private static Task clear(Kind kind,Position pos,ConstructionPlanner.Terrain terrain){
        return new Task(kind,pos.x,pos.y,pos.z,terrain.block(pos.x,pos.y,pos.z).id(),AIR_ID,"");
    }
    private static Tree tree(ConstructionPlanner.Terrain terrain,Position root,String species,BiPredicate<Integer,Integer> reserved){
        if(reserved.test(root.x,root.z)||!terrain.plantSoil(root.x,root.y-1,root.z))return null;
        String log="minecraft:"+species+"_log";
        var logs=new ArrayList<Position>();
        for(int y=root.y;y<root.y+9&&terrain.uprightLog(root.x,y,root.z)&&terrain.block(root.x,y,root.z).id().equals(log);y++)
            logs.add(new Position(root.x,y,root.z));
        if(logs.size()<3||logs.size()>8)return null;
        int top=logs.getLast().y;
        // Reject touching logs or building materials around the trunk and require a natural crown.
        for(int y=root.y;y<=top+1;y++)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            if(dx==0&&dz==0&&y<=top)continue;
            int x=root.x+dx,z=root.z+dz;
            if(terrain.height(x,z).isEmpty()||reserved.test(x,z))return null;
            var b=terrain.block(x,y,z);
            if(b.kind()!=AIR&&b.kind()!=VEGETATION&&!(b.id().equals("minecraft:"+species+"_leaves")&&terrain.naturalLeaf(x,y,z)))return null;
        }
        if(!terrain.naturalLeaf(root.x,top+1,root.z)||!terrain.block(root.x,top+1,root.z).id().equals("minecraft:"+species+"_leaves"))return null;
        return new Tree(root,species,logs.reversed());
    }
    private static boolean belongs(Position leaf,Tree tree,ConstructionPlanner.Terrain terrain){
        if(tree.logs.contains(leaf))return true;
        int own=tree.logs.stream().mapToInt(p->distance(p,leaf)).min().orElseThrow();
        if(own>4)return false;
        // If another trunk could be supporting this leaf, leave it alone.
        for(int dx=-own;dx<=own;dx++)for(int dz=-own;dz<=own;dz++)for(int dy=-own;dy<=own;dy++){
            if(Math.abs(dx)+Math.abs(dy)+Math.abs(dz)>own)continue;
            var p=new Position(leaf.x+dx,leaf.y+dy,leaf.z+dz);
            if(tree.logs.contains(p))continue;
            if(terrain.height(p.x,p.z).isEmpty()||terrain.block(p.x,p.y,p.z).id().endsWith("_log"))return false;
        }
        return true;
    }
    private static int distance(Position a,Position b){
        return Math.abs(a.x-b.x)+Math.abs(a.y-b.y)+Math.abs(a.z-b.z);
    }
    private static boolean plantingsFit(ConstructionPlan plan,List<Task> plants){
        for(var plant:plants)for(var c:plan.cells())
            if(Math.max(Math.abs(c.x()-plant.x()),Math.abs(c.z()-plant.z()))<=3)return false;
        return true;
    }
    private static Task plantingSite(Tree tree,ConstructionPlan road,ConstructionPlanner.Terrain terrain,
                                     BiPredicate<Integer,Integer> reserved,List<Task> existing){
        var footprint=new HashSet<Column>();
        for(var c:road.cells()){
            if(Math.max(Math.abs(c.x()-tree.root.x),Math.abs(c.z()-tree.root.z))>15)continue;
            for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)
            footprint.add(new Column(c.x()+dx,c.z()+dz));
        }
        var root=tree.root;
        for(int radius=4;radius<=12;radius++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
            int x=root.x+dx,z=root.z+dz;
            if(footprint.contains(new Column(x,z))||existing.stream().anyMatch(t->Math.max(Math.abs(t.x()-x),Math.abs(t.z()-z))<=6))continue;
            var height=terrain.height(x,z);
            if(height.isEmpty()||!terrain.plantSoil(x,height.getAsInt()-1,z))continue;
            int y=height.getAsInt();
            if(y+8>terrain.maxY())continue;
            boolean clear=true;
            for(int a=-3;a<=3&&clear;a++)for(int b=-3;b<=3&&clear;b++){
                if(reserved.test(x+a,z+b)||terrain.height(x+a,z+b).isEmpty()){clear=false;break;}
                for(int h=y+(a==0&&b==0?0:2);h<=y+8;h++){
                    if(terrain.block(x+a,h,z+b).kind()!=AIR){clear=false;break;}
                }
            }
            if(clear){
                String sapling="minecraft:"+tree.species+"_sapling";
                return new Task(Kind.PLANT_SAPLING,x,y,z,AIR_ID,sapling,sapling);
            }
        }
        return null;
    }
    private static ConstructionPlanner.Terrain overlay(ConstructionPlanner.Terrain terrain,Set<Position> removed){
        return new ConstructionPlanner.Terrain(){
            public OptionalInt height(int x,int z){return terrain.height(x,z);}
            public ConstructionPlanner.Block block(int x,int y,int z){
                return removed.contains(new Position(x,y,z))?new ConstructionPlanner.Block(AIR_ID,AIR):terrain.block(x,y,z);
            }
            public boolean sturdy(int x,int y,int z){return !removed.contains(new Position(x,y,z))&&terrain.sturdy(x,y,z);}
            public boolean naturalLeaf(int x,int y,int z){return !removed.contains(new Position(x,y,z))&&terrain.naturalLeaf(x,y,z);}
            public ConstructionPlanner.Junction junction(int x,int z){return terrain.junction(x,z);}
            public int minY(){return terrain.minY();}
            public int maxY(){return terrain.maxY();}
        };
    }
}
