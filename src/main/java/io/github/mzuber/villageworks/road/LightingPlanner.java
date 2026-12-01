package io.github.mzuber.villageworks.road;

import java.util.*;
import java.util.function.BiPredicate;
import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.BlockKind.*;

/** Optional roadside furnishings: keep the road footprint unchanged. */
public final class LightingPlanner {
    private record Column(int x,int z){}
    private record Candidate(int x,int z,int y,int score){}
    private static final String AIR_ID="minecraft:air",FENCE="minecraft:birch_fence",TORCH="minecraft:torch";
    public static List<Integer> stations(List<RoadPlanner.Point> route){
        var result=new ArrayList<Integer>();double length=0,next=8;
        for(int i=1;i<route.size();i++){
            var a=route.get(i-1);var b=route.get(i);
            length+=Math.hypot(b.x()-a.x(),b.z()-a.z());
            if(length>=next){result.add(i);next+=16;}
        }
        if(result.isEmpty()&&length>=4)result.add(route.size()/2);
        return List.copyOf(result);
    }
    public ConstructionPlan add(ConstructionPlan base,List<RoadPlanner.Point> route,List<RoadMarker> markers,ConstructionPlanner.Terrain terrain,BiPredicate<Integer,Integer> excluded){
        var cells=new ArrayList<>(base.cells());if(route.size()<2)return base;
        var footprint=new HashMap<Column,Cell>();for(var c:base.cells())footprint.put(new Column(c.x(),c.z()),c);
        var lights=new ArrayList<Column>();int side=1;
        for(int station:stations(route)){
            if(cells.size()>=100000)break;
            var p=route.get(station);var a=route.get(Math.max(0,station-1));var b=route.get(Math.min(route.size()-1,station+1));
            int tx=Integer.signum(b.x()-a.x()),tz=Integer.signum(b.z()-a.z());
            if(tx==0&&tz==0){side=-side;continue;}
            int nx=-tz*side,nz=tx*side;
            var candidates=new ArrayList<Candidate>();
            for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
                int across=dx*nx+dz*nz,along=Math.abs(dx*tx+dz*tz);
                if(across<=0||along>4)continue;
                int x=p.x()+dx,z=p.z()+dz;var col=new Column(x,z);
                if(footprint.containsKey(col)||excluded.test(x,z))continue;
                // Never crowd a waypoint, other road/camp, or earlier lamp.
                if(markers.stream().anyMatch(m->Math.max(Math.abs(m.x()-x),Math.abs(m.z()-z))<=2)||
                    lights.stream().anyMatch(l->Math.hypot(l.x-x,l.z-z)<10))continue;
                boolean reserved=false;
                for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(excluded.test(x+i,z+j))reserved=true;
                if(reserved)continue;
                var height=terrain.height(x,z);if(height.isEmpty())continue;
                int y=height.getAsInt();if(y<=terrain.minY()||y+1>=terrain.maxY())continue;
                boolean edge=false;
                for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                    var c=footprint.get(new Column(x+d[0],z+d[1]));
                    if(c!=null&&c.status()==Status.READY&&c.material()!=RoadMaterial.RETAINING_WALL&&Math.abs(c.y()-y)<=1)edge=true;
                }
                if(!edge||!terrain.sturdy(x,y-1,z))continue;
                var lower=terrain.block(x,y,z);var upper=terrain.block(x,y+1,z);
                if((lower.kind()!=AIR&&lower.kind()!=VEGETATION)||(upper.kind()!=AIR&&upper.kind()!=VEGETATION))continue;
                // Avoid existing adjacent fences/structures connecting to
                // the new light post; natural hills remain undisturbed.
                boolean obstructed=false;
                for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                    var h=terrain.height(x+d[0],z+d[1]);
                    if(h.isEmpty()||terrain.block(x+d[0],y,z+d[1]).kind()==PROTECTED)obstructed=true;
                }
                if(obstructed)continue;
                candidates.add(new Candidate(x,z,y,along*20+across));
            }
            var best=candidates.stream().min(Comparator.comparingInt(Candidate::score).thenComparingInt(Candidate::x).thenComparingInt(Candidate::z)).orElse(null);
            if(best!=null){
                int x=best.x,y=best.y,z=best.z;var tasks=new ArrayList<Task>();
                for(int h=y;h<=y+1;h++){var v=terrain.block(x,h,z);if(v.kind()==VEGETATION)tasks.add(new Task(Kind.CLEAR,x,h,z,v.id(),AIR_ID,""));}
                tasks.add(new Task(Kind.LIGHT_POST,x,y,z,AIR_ID,FENCE,FENCE));
                tasks.add(new Task(Kind.LIGHT_TORCH,x,y+1,z,AIR_ID,TORCH,TORCH));
                cells.add(new Cell(x,y,z,RoadMaterial.ROAD_LIGHT,Status.READY,"Roadside light",tasks));lights.add(new Column(x,z));
            }
            side=-side;
        }
        return new ConstructionPlan(cells);
    }
}
