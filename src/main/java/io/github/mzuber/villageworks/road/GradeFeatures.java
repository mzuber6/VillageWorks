package io.github.mzuber.villageworks.road;

import java.util.*;
import java.util.function.BiPredicate;
import static io.github.mzuber.villageworks.road.ConstructionPlan.*;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.BlockKind.*;

/** Optional half-steps and exposed retaining faces. No change to the surveyed grade. */
public final class GradeFeatures {
    private record Column(int x,int z){}
    private record Nearest(int index,int distance){}
    private static final int[][] DIR={{1,0},{-1,0},{0,1},{0,-1}};
    private static final String AIR_ID="minecraft:air",BRICKS="minecraft:stone_bricks";
    public static String slab(RoadStyle style){return style==RoadStyle.FOOTPATH||style==RoadStyle.COUNTRY_TRAIL?"minecraft:jungle_slab":"minecraft:mud_brick_slab";}
    private static boolean nearReserved(int x,int z,List<RoadMarker> markers,BiPredicate<Integer,Integer> excluded){
        if(excluded.test(x,z))return true;
        return markers.stream().anyMatch(m->Math.max(Math.abs(m.x()-x),Math.abs(m.z()-z))<=1);
    }
    private static String finalBlock(Cell c,int y,ConstructionPlanner.Terrain terrain){
        String actual=terrain.block(c.x(),y,c.z()).id();
        for(var t:c.tasks())if(t.y()==y)actual=t.result();
        return actual;
    }
    public ConstructionPlan add(ConstructionPlan base,List<RoadPlanner.Point> route,List<RoadMarker> markers,RoadStyle style,boolean slabs,boolean walls,ConstructionPlanner.Terrain terrain,BiPredicate<Integer,Integer> excluded){
        if(!slabs&&!walls)return base;
        var footprint=new LinkedHashMap<Column,Cell>();for(var c:base.cells())footprint.put(new Column(c.x(),c.z()),c);
        var nearest=new HashMap<Column,Nearest>();
        if(slabs)for(int i=0;i<route.size();i++){
            var p=route.get(i);
            for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
                var c=new Column(p.x()+dx,p.z()+dz);if(!footprint.containsKey(c))continue;
                int d=dx*dx+dz*dz;var old=nearest.get(c);if(old==null||d<old.distance)nearest.put(c,new Nearest(i,d));
            }
        }
        var result=new ArrayList<Cell>();var faces=new LinkedHashMap<Column,Cell>();
        for(var c:base.cells()){
            var tasks=new ArrayList<Task>(c.tasks());int x=c.x(),z=c.z(),y=c.y();
            if(c.status()!=Status.READY||nearReserved(x,z,markers,excluded)){result.add(c);continue;}
            if(walls){
                int low=Integer.MAX_VALUE;
                for(int[] d:DIR){
                    int nx=x+d[0],nz=z+d[1];var key=new Column(nx,nz);
                    if(footprint.containsKey(key)||nearReserved(nx,nz,markers,excluded))continue;
                    var h=terrain.height(nx,nz);if(h.isEmpty())continue;
                    int height=h.getAsInt(),difference=height-y;
                    if(difference<=-2&&difference>=-4&&terrain.sturdy(nx,height-1,nz))low=Math.min(low,height);
                    // On a cut road, clad only the exposed natural face next
                    // to that cut. Full blocks replace full blocks in place.
                    if(difference>=2&&difference<=4&&c.tasks().stream().anyMatch(t->t.kind()==Kind.CUT)&&!faces.containsKey(key)&&
                        base.cells().size()+faces.size()<100000){
                        var panel=new ArrayList<Task>();boolean safe=terrain.sturdy(nx,y-1,nz);
                        var above=terrain.block(nx,height,nz);
                        if(above.kind()!=AIR&&above.kind()!=VEGETATION)safe=false;
                        for(int yy=y;yy<height;yy++){
                            var b=terrain.block(nx,yy,nz);
                            if(b.kind()!=NATURAL||!terrain.sturdy(nx,yy,nz)){safe=false;break;}
                            panel.add(new Task(Kind.RETAIN_CUT,nx,yy,nz,b.id(),BRICKS,BRICKS));
                        }
                        if(safe&&!panel.isEmpty())faces.put(key,new Cell(nx,y,nz,RoadMaterial.RETAINING_WALL,Status.READY,"Retaining face",panel));
                    }
                }
                if(low!=Integer.MAX_VALUE){
                    for(int i=0;i<tasks.size();i++){
                        var t=tasks.get(i);
                        // Surface fill stays dirt so subsequent paving has
                        // exactly its original expected foundation.
                        if(t.kind()==Kind.FILL&&t.y()>=low&&t.y()<y-1)
                            tasks.set(i,new Task(Kind.RETAIN_FILL,x,t.y(),z,t.expected(),BRICKS,BRICKS));
                    }
                    // Clad the exposed face of an existing natural foundation as well.
                    // Preserve the paved cap and leave neighboring terrain untouched.
                    var existing=new ArrayList<Task>();
                    boolean supported=terrain.sturdy(x,low-1,z);
                    for(int yy=low;yy<y-1&&supported;yy++){
                        int depth=yy;
                        if(tasks.stream().anyMatch(t->t.y()==depth))continue;
                        var b=terrain.block(x,yy,z);
                        if(b.kind()!=NATURAL||!terrain.sturdy(x,yy,z)){supported=false;break;}
                        if(!b.id().equals(BRICKS))existing.add(new Task(Kind.RETAIN_CUT,x,yy,z,b.id(),BRICKS,BRICKS));
                    }
                    if(supported)tasks.addAll(existing);
                }
            }
            if(slabs&&slabSite(c,route,nearest,footprint,terrain,markers,excluded)){
                String material=slab(style);tasks.add(new Task(Kind.SLAB,x,y,z,AIR_ID,material,material));
            }
            result.add(new Cell(x,y,z,c.material(),c.status(),c.reason(),tasks));
        }
        result.addAll(faces.values());return new ConstructionPlan(result);
    }
    private static boolean slabSite(Cell c,List<RoadPlanner.Point> route,Map<Column,Nearest> nearest,Map<Column,Cell> footprint,ConstructionPlanner.Terrain terrain,List<RoadMarker> markers,BiPredicate<Integer,Integer> excluded){
        int x=c.x(),y=c.y(),z=c.z();var n=nearest.get(new Column(x,z));if(n==null||route.size()<2||y+2>=terrain.maxY())return false;
        var a=route.get(Math.max(0,n.index-1));var b=route.get(Math.min(route.size()-1,n.index+1));
        int tx=Integer.signum(b.x()-a.x()),tz=Integer.signum(b.z()-a.z());
        // Need a level approach on one side and a one-block rise on the
        // other; don't add slabs to a continuous one-block-per-cell slope.
        boolean transition=false;
        for(int[] d:DIR){
            if(d[0]*tx+d[1]*tz==0)continue;
            var high=footprint.get(new Column(x+d[0],z+d[1]));
            var approach=footprint.get(new Column(x-d[0],z-d[1]));
            if(high!=null&&high.status()==Status.READY&&high.y()<y)return false;
            if(high!=null&&approach!=null&&high.status()==Status.READY&&approach.status()==Status.READY&&high.y()==y+1&&approach.y()==y&&
               !nearReserved(high.x(),high.z(),markers,excluded)&&!nearReserved(approach.x(),approach.z(),markers,excluded))transition=true;
        }
        if(!transition)return false;
        // A half-step needs another half block of headroom, so require the
        // third block clear rather than removing overhead canopy.
        for(int yy=y;yy<=y+2;yy++)if(!finalBlock(c,yy,terrain).equals(AIR_ID))return false;
        return true;
    }
}
