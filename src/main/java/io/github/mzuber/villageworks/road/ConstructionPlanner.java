package io.github.mzuber.villageworks.road;

import java.util.*;
import static io.github.mzuber.villageworks.road.ConstructionPlan.*;

/** Pure, deterministic footprint and task planning. Never mutates the world. */
public final class ConstructionPlanner {
    public enum BlockKind { AIR, VEGETATION, NATURAL, PROTECTED, FLUID }
    public record Block(String id,BlockKind kind) {}
    public record Junction(int y,RoadMaterial material) {
        public boolean shareable(){return material!=null;}
    }
    public interface Terrain {
        default boolean hasShareableJunctions(){return false;}
        default Junction junction(int x,int z){return null;}
        /** Empty when the chunk is not loaded. Returns first air above the surface. */
        OptionalInt height(int x,int z);
        Block block(int x,int y,int z);
        default boolean sturdy(int x,int y,int z){var b=block(x,y,z);return b.kind()==BlockKind.NATURAL&&!b.id().equals("minecraft:dirt_path");}
        default boolean naturalLeaf(int x,int y,int z){return false;}
        default boolean uprightLog(int x,int y,int z){return false;}
        default boolean plantSoil(int x,int y,int z){
            return Set.of("minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:rooted_dirt","minecraft:mycelium").contains(block(x,y,z).id());
        }
        default int minY(){return -64;}
        default int maxY(){return 319;}
    }
    private record Column(int x,int z) {}
    private record Target(int y,int lateral,boolean edge,int priority) {}
    private static final String AIR="minecraft:air",DIRT="minecraft:dirt",PATH="minecraft:dirt_path";

    public ConstructionPlan plan(UUID seed,List<RoadPlanner.Point> route,List<RoadMarker> markers,
                                 RoadStyle style,GradingMode mode,Terrain terrain) {
        return plan(seed,route,markers,style,mode,terrain,RoadPalette.DEFAULT);
    }
    public ConstructionPlan plan(UUID seed,List<RoadPlanner.Point> route,List<RoadMarker> markers,
                                 RoadStyle style,GradingMode mode,Terrain terrain,RoadPalette palette) {
        var markerColumns=new HashSet<Column>();
        for(var m:markers)markerColumns.add(new Column(m.x(),m.z()));
        if(route.isEmpty())return new ConstructionPlan(List.of());
        var sampled=new CachedTerrain(terrain);
        var optimized=optimize(seed,route,markerColumns,style,mode,sampled);
        var footprint=new LinkedHashMap<Column,Target>();
        for(int i=0;i<optimized.size();i++){
            var slice=slice(seed,route,optimized.get(i),i,style,sampled);
            if(i>0)connection(seed,route,optimized.get(i-1),optimized.get(i),i,style,sampled).forEach((c,t)->put(footprint,c,t));
            slice.forEach((c,t)->put(footprint,c,t));
        }
        if(footprint.size()>100000)throw new IllegalArgumentException("Road footprint exceeds planning limit");
        var cells=new ArrayList<Cell>();
        int tasks=0;
        for(var entry:footprint.entrySet()) {
            var c=entry.getKey();var t=entry.getValue();
            RoadMaterial material=palette.material(style,t.edge,hash(seed,c.x,c.z));
            var cell=planCell(c,t,material,mode,sampled,markerColumns.contains(c));
            tasks+=cell.tasks().size();
            if(tasks>250000)throw new IllegalArgumentException("Road exceeds the planning operation budget; split it into shorter projects.");
            cells.add(cell);
        }
        return new ConstructionPlan(cells);
    }

    /**
     * Width-aware survey edge scoring. Use the widest section of a style, including
     * turning slices and diagonal connector cells. This is a conservative search;
     * the complete seeded footprint is still validated before commissioning.
     */
    public RoadPlanner.Clearance surveyClearance(List<RoadMarker> markers,RoadStyle style,GradingMode mode,Terrain terrain,boolean relaxed){
        var reserved=new HashSet<Column>();
        for(var marker:markers)reserved.add(new Column(marker.x(),marker.z()));
        var sampled=new CachedTerrain(terrain);
        var cache=new HashMap<Evaluation,Long>();
        record Cross(RoadPlanner.Point point,Axis normal,int width){}
        var crosses=new HashMap<Cross,Long>();
        return (previous,from,to)->{
            if(cache.size()>200000)cache.clear();
            if(crosses.size()>100000)crosses.clear();
            var fromShared=shared(sampled,from);
            var toShared=shared(sampled,to);
            if(existingConnection(sampled,from,to))return 0;
            int aw=fromShared?1:style.maxWidth,bw=toShared?1:style.maxWidth;
            var incoming=new Axis(-(to.z()-from.z()),to.x()-from.x());
            var turn=previous==null?incoming:new Axis(-Integer.signum(to.z()-previous.z()),Integer.signum(to.x()-previous.x()));
            if(turn.x==0&&turn.z==0)turn=incoming;
            var a=turn;var b=incoming;
            long first=crosses.computeIfAbsent(new Cross(from,a,aw),key->surveySlice(from,a,aw,mode,sampled,reserved,cache));
            long second=crosses.computeIfAbsent(new Cross(to,b,bw),key->surveySlice(to,b,bw,mode,sampled,reserved,cache));
            long total=first+second;
            // Intermediate cells between lanes must also fit. For grading modes,
            // consider the same nearby grade alternatives used in the slices.
            for(int offset=low(bw);offset<=high(bw);offset++){
                var f=lane(from,a,Math.clamp(offset,low(aw),high(aw)));var t=lane(to,b,offset);
                int x=f.x,z=f.z;
                while(x!=t.x||z!=t.z){
                    if(x!=t.x)x+=Integer.signum(t.x-x);
                    if(x!=t.x||z!=t.z)total+=surveyColumn(new Column(x,z),to.y(),mode,sampled,reserved,cache);
                    if(z!=t.z)z+=Integer.signum(t.z-z);
                    if(x!=t.x||z!=t.z)total+=surveyColumn(new Column(x,z),to.y(),mode,sampled,reserved,cache);
                }
            }
            if(total>=BLOCKED_COST&&!relaxed)return -1;
            return total>=BLOCKED_COST?(total/BLOCKED_COST)*5000+(total%BLOCKED_COST):total;
        };
    }
    private long surveySlice(RoadPlanner.Point p,Axis normal,int width,GradingMode mode,Terrain terrain,Set<Column> markers,Map<Evaluation,Long> cache){
        long best=Long.MAX_VALUE;
        int range=mode==GradingMode.MINIMAL||markers.contains(new Column(p.x(),p.z()))?0:2;
        for(int dy=-range;dy<=range;dy++){
            var columns=new LinkedHashMap<Column,Target>();
            for(int k=low(width);k<=high(width);k++)put(columns,lane(p,normal,k),target(p.y()+dy,k,width,0));
            best=Math.min(best,score(columns,mode,terrain,markers,cache)+Math.abs(dy)*3L);
        }
        return best;
    }
    private long surveyColumn(Column c,int y,GradingMode mode,Terrain terrain,Set<Column> markers,Map<Evaluation,Long> cache){
        long best=Long.MAX_VALUE;int range=mode==GradingMode.MINIMAL?0:2;
        for(int dy=-range;dy<=range;dy++)
            best=Math.min(best,score(Map.of(c,new Target(y+dy,0,false,0)),mode,terrain,markers,cache)+Math.abs(dy)*3L);
        return best;
    }

    private record State(RoadPlanner.Point point,long cost,State previous){}
    private record Axis(int x,int z){}
    private record Evaluation(Column column,int y){}
    private static final long BLOCKED_COST=1_000_000L;
    private static final int CUT_COST=12;
    private static Axis normal(List<RoadPlanner.Point> route,int i){
        var before=route.get(Math.max(0,i-1));var after=route.get(Math.min(route.size()-1,i+1));
        int dx=Integer.signum(after.x()-before.x()),dz=Integer.signum(after.z()-before.z());
        if(dx==0&&dz==0)dx=1;
        return new Axis(-dz,dx);
    }
    private static int width(UUID seed,RoadStyle style,int i){return style.minWidth+(hash(seed,i/5,0)&1);}
    private static int low(int width){return -(width-1)/2;}
    private static int high(int width){return width/2;}
    private static Column lane(RoadPlanner.Point p,Axis n,int offset){
        return new Column(p.x()+n.x*offset,p.z()+n.z*offset);
    }
    private static Target target(int y,int offset,int w,int connector){
        return new Target(y,offset,offset!=0&&(offset==low(w)||offset==high(w)),Math.abs(offset)*2+connector);
    }
    private static boolean shared(Terrain terrain,RoadPlanner.Point point){
        var junction=terrain.junction(point.x(),point.z());
        return junction!=null&&junction.shareable()&&junction.y()==point.y();
    }
    private static boolean existingConnection(Terrain terrain,RoadPlanner.Point a,RoadPlanner.Point b){
        if(!shared(terrain,a)||!shared(terrain,b))return false;
        int dx=Math.abs(a.x()-b.x()),dz=Math.abs(a.z()-b.z());
        if(dx+dz<=1)return true;
        return dx==1&&dz==1&&(shared(terrain,new RoadPlanner.Point(a.x(),a.y(),b.z()))||
            shared(terrain,new RoadPlanner.Point(b.x(),b.y(),a.z())));
    }
    private static Map<Column,Target> slice(UUID seed,List<RoadPlanner.Point> route,RoadPlanner.Point point,int i,RoadStyle style,Terrain terrain){
        var result=new LinkedHashMap<Column,Target>();var n=normal(route,i);int w=shared(terrain,point)?1:width(seed,style,i);
        for(int k=low(w);k<=high(w);k++)put(result,lane(point,n,k),target(point.y(),k,w,0));
        return result;
    }
    /** Connect corresponding lanes across shifted, diagonal and turning slices. */
    private static Map<Column,Target> connection(UUID seed,List<RoadPlanner.Point> route,RoadPlanner.Point a,RoadPlanner.Point b,int i,RoadStyle style,Terrain terrain){
        var result=new LinkedHashMap<Column,Target>();
        if(existingConnection(terrain,a,b))return result;
        var prev=normal(route,i-1);var next=normal(route,i);
        int aw=shared(terrain,a)?1:width(seed,style,i-1),bw=shared(terrain,b)?1:width(seed,style,i);
        for(int k=low(bw);k<=high(bw);k++){
            var from=lane(a,prev,Math.max(low(aw),Math.min(high(aw),k)));var to=lane(b,next,k);
            int x=from.x,z=from.z;
            // Alternate axes when both remain, avoiding long right-angle connectors.
            while(x!=to.x||z!=to.z){
                if(x!=to.x)x+=Integer.signum(to.x-x);
                if(x!=to.x||z!=to.z)put(result,new Column(x,z),target(b.y(),k,bw,1));
                if(z!=to.z)z+=Integer.signum(to.z-z);
                if(x!=to.x||z!=to.z)put(result,new Column(x,z),target(b.y(),k,bw,1));
            }
        }
        return result;
    }

    /**
     * Layered dynamic program: choose a full-width local alignment and a smooth grade
     * at every surveyed station. Endpoints and registered waypoints are fixed.
     */
    private List<RoadPlanner.Point> optimize(UUID seed,List<RoadPlanner.Point> route,Set<Column> markers,RoadStyle style,GradingMode mode,Terrain terrain){
        int size=route.size();
        boolean[] anchors=new boolean[size];
        for(int i=0;i<size;i++){
            var p=route.get(i);anchors[i]=i==0||i==size-1||markers.contains(new Column(p.x(),p.z()))||shared(terrain,p);
        }
        int[] reference=new int[size],linearGrade=new int[size];
        int start=0,end=0;
        for(int i=0;i<size;i++){
            if(i>end){start=end;end=i;while(end<size-1&&!anchors[end])end++;}
            var heights=new ArrayList<Integer>();
            for(int j=Math.max(start,i-3);j<=Math.min(end,i+3);j++)heights.add(route.get(j).y());
            heights.sort(Integer::compare);
            reference[i]=heights.get(heights.size()/2);
            linearGrade[i]=end==start?route.get(i).y():(int)Math.round(route.get(start).y()+
                (route.get(end).y()-route.get(start).y())*(i-start)/(double)(end-start));
        }
        // Common case: a clear route with a flat natural grade needs no search.
        var baseline=new ArrayList<RoadPlanner.Point>();
        boolean direct=true;
        for(int i=0;i<size;i++){
            var p=route.get(i);
            int y=anchors[i]?p.y():mode==GradingMode.MINIMAL?terrain.height(p.x(),p.z()).orElse(p.y()):reference[i];
            var q=new RoadPlanner.Point(p.x(),y,p.z());
            if(i>0&&(Math.abs(q.y()-baseline.getLast().y())>1||
                (mode!=GradingMode.MINIMAL&&q.y()!=baseline.getLast().y())))direct=false;
            baseline.add(q);
        }
        if(direct){
            for(int i=0;i<size&&direct;i++){
                var cache=new HashMap<Evaluation,Long>();
                if(mode!=GradingMode.MINIMAL&&baseline.get(i).y()!=route.get(i).y()){direct=false;break;}
                if(score(slice(seed,route,baseline.get(i),i,style,terrain),mode,terrain,markers,cache)>=(mode==GradingMode.MINIMAL?BLOCKED_COST:CUT_COST))direct=false;
                if(i>0&&score(connection(seed,route,baseline.get(i-1),baseline.get(i),i,style,terrain),mode,terrain,markers,cache)>=(mode==GradingMode.MINIMAL?BLOCKED_COST:CUT_COST))direct=false;
            }
            if(direct)return baseline;
        }
        List<State> previous=List.of();
        for(int i=0;i<size;i++){
            var original=route.get(i);var n=normal(route,i);
            var candidates=new LinkedHashSet<RoadPlanner.Point>();
            int reach=anchors[i]?0:2;
            for(int shift=-reach;shift<=reach;shift++){
                int x=original.x()+n.x*shift,z=original.z()+n.z*shift;
                var ground=terrain.height(x,z);
                if(anchors[i]){candidates.add(original);continue;}
                if(mode==GradingMode.MINIMAL){
                    candidates.add(new RoadPlanner.Point(x,ground.orElse(original.y()),z));
                    continue;
                }
                // Include original survey grade, median-smoothed grade, local ground,
                // and grades just above/below these. No cut/fill depth cap in extensive.
                var heights=new TreeSet<Integer>();
                for(int base:new int[]{original.y(),reference[i],ground.orElse(original.y())})
                    for(int delta=-2;delta<=2;delta++)heights.add(base+delta);
                if(mode==GradingMode.EXTENSIVE){
                    // A straight grade between fixed endpoints is a viable alternative
                    // even when the survey crosses a long mound or depression.
                    for(int delta=-1;delta<=1;delta++)heights.add(linearGrade[i]+delta);
                }
                for(int y:heights)if(y>terrain.minY()&&y<terrain.maxY())
                    candidates.add(new RoadPlanner.Point(x,y,z));
            }
            var cache=new HashMap<Evaluation,Long>();
            var current=new ArrayList<State>();
            for(var point:candidates){
                long local=score(slice(seed,route,point,i,style,terrain),mode,terrain,markers,cache);
                local+=3L*(Math.abs(point.x()-original.x())+Math.abs(point.z()-original.z()));
                if(mode!=GradingMode.MINIMAL)local+=2L*Math.abs(point.y()-reference[i]);
                if(i==0){current.add(new State(point,local,null));continue;}
                long best=Long.MAX_VALUE;State parent=null;
                for(var old:previous){
                    var a=old.point;
                    int dx=Math.abs(a.x()-point.x()),dz=Math.abs(a.z()-point.z()),dy=Math.abs(a.y()-point.y());
                    if(dx>2||dz>2||dy>1)continue;
                    long cost=old.cost+local+((dx>1||dz>1)?18:0)
                        +(mode==GradingMode.MINIMAL?0:16L*dy);
                    if(cost>=best)continue;
                    cost+=score(connection(seed,route,a,point,i,style,terrain),mode,terrain,markers,cache);
                    // Penalize deviations in heading, including sudden side shifts.
                    var prior=route.get(i-1);
                    cost+=5L*(Math.abs((point.x()-original.x())-(a.x()-prior.x()))+
                        Math.abs((point.z()-original.z())-(a.z()-prior.z())));
                    if(cost<best){best=cost;parent=old;}
                }
                if(parent!=null)current.add(new State(point,best,parent));
            }
            // Terrain changed beyond the local search corridor. Preserve the survey
            // and surface real obstructions rather than silently moving waypoints.
            if(current.isEmpty())return route;
            previous=current;
        }
        var best=previous.stream().min(Comparator.comparingLong(State::cost)).orElseThrow();
        var result=new ArrayList<RoadPlanner.Point>();
        for(var state=best;state!=null;state=state.previous)result.add(state.point);
        Collections.reverse(result);return result;
    }
    static boolean canopyCut(Cell cell,Terrain terrain){
        if(cell.tasks().stream().noneMatch(t->t.kind()==Kind.CUT))return false;
        var height=terrain.height(cell.x(),cell.z());
        if(height.isEmpty())return false;
        int natural=height.getAsInt();
        for(int y=natural;y<natural+2;y++){
            var block=terrain.block(cell.x(),y,cell.z());
            if(block.kind()==BlockKind.PROTECTED&&block.id().endsWith("_leaves"))return true;
        }
        return false;
    }

    private long score(Map<Column,Target> footprint,GradingMode mode,Terrain terrain,Set<Column> markers,Map<Evaluation,Long> cache){
        long result=0;
        for(var e:footprint.entrySet()){
            var c=e.getKey();var t=e.getValue();
            result+=cache.computeIfAbsent(new Evaluation(c,t.y),key->{
                var cell=planCell(c,t,RoadMaterial.DIRT_PATH,mode,terrain,markers.contains(c));
                if(cell.status()==Status.MARKER||cell.status()==Status.SHARED)return 0L;
                if(cell.status()!=Status.READY)return BLOCKED_COST;
                // Unnecessary cuts leave a trench. Filling isolated dips is cheaper,
                // while repeated fill still loses to following a natural terrace.
                long work=cell.tasks().stream().mapToLong(task->switch(task.kind()){
                    case CUT -> CUT_COST;
                    case FILL -> 5;
                    default -> 1;
                }).sum();
                return work+(canopyCut(cell,terrain)?120:0);
            });
        }
        return result;
    }
    private static final class CachedTerrain implements Terrain{
        private record Position(int x,int y,int z){}
        private final Terrain source;
        private final Map<Column,OptionalInt> heights=new HashMap<>();
        private final Map<Position,Block> blocks=new HashMap<>();
        CachedTerrain(Terrain source){this.source=source;}
        public OptionalInt height(int x,int z){return heights.computeIfAbsent(new Column(x,z),c->source.height(c.x,c.z));}
        public Block block(int x,int y,int z){
            if(blocks.size()>200000)blocks.clear();
            return blocks.computeIfAbsent(new Position(x,y,z),p->source.block(p.x,p.y,p.z));
        }
        public boolean hasShareableJunctions(){return source.hasShareableJunctions();}
        public Junction junction(int x,int z){return source.junction(x,z);}
        public int minY(){return source.minY();}public int maxY(){return source.maxY();}
    }
    private static void put(Map<Column,Target> map,Column c,Target t){
        var old=map.get(c);if(old==null||t.priority<old.priority)map.put(c,t);
    }
    private static int hash(UUID seed,int x,int z){
        long h=seed.getMostSignificantBits()^seed.getLeastSignificantBits()^((long)x*0x9E3779B97F4A7C15L)^((long)z*0xC2B2AE3D27D4EB4FL);
        h^=h>>>33;h*=0xff51afd7ed558ccdL;h^=h>>>33;return (int)h;
    }
    private Cell planCell(Column c,Target t,RoadMaterial material,GradingMode mode,Terrain terrain,boolean marker) {
        var height=terrain.height(c.x,c.z);
        if(height.isEmpty())return cell(c,t.y,material,Status.UNLOADED,"Chunk not loaded",List.of());
        int current=height.getAsInt();
        if(marker)return cell(c,current,material,Status.MARKER,"Registered marker reserved",List.of());
        int desired=mode==GradingMode.MINIMAL?current:t.y;
        var junction=terrain.junction(c.x,c.z);
        if(junction!=null){
            if(junction.shareable()&&desired==junction.y())
                return cell(c,desired,junction.material(),Status.SHARED,"Existing road surface",List.of());
            return cell(c,desired,material,Status.BLOCKED,"Existing road or fixture cannot be shared at this grade",List.of());
        }
        if(desired<=terrain.minY()||desired>=terrain.maxY())
            return cell(c,t.y,material,Status.BLOCKED,"Road grade outside world bounds",List.of());
        if(mode!=GradingMode.EXTENSIVE && Math.abs(current-t.y)>(mode==GradingMode.MINIMAL?1:mode.limit))
            return cell(c,t.y,material,Status.BLOCKED,"Slope exceeds grading allowance",List.of());
        var tasks=new ArrayList<Task>();
        var ground=terrain.block(c.x,current-1,c.z);
        if(ground.kind!=BlockKind.NATURAL)return cell(c,current,material,Status.BLOCKED,"Protected or unsuitable ground",List.of());
        // Never grade away the support directly beneath a trunk or structure.
        // Leaves can hang above a lowered road without being removed.
        var aboveGround=terrain.block(c.x,current,c.z);
        if(desired<current&&aboveGround.kind==BlockKind.PROTECTED&&!aboveGround.id.endsWith("_leaves"))
            return cell(c,current,material,Status.BLOCKED,"Protected object supported by ground",List.of());
        // Clear two-block headroom, but only explicitly classified vegetation.
        for(int y=current;y<=Math.max(current,desired)+1;y++){
            var b=terrain.block(c.x,y,c.z);
            if(b.kind==BlockKind.VEGETATION)tasks.add(task(Kind.CLEAR,c,y,b.id,AIR,""));
            else if(y<=desired+1 && b.kind!=BlockKind.AIR)return cell(c,current,material,Status.BLOCKED,"Obstruction above road",List.of());
        }
        for(int y=current-1;y>=desired;y--){
            var b=terrain.block(c.x,y,c.z);
            if(b.kind!=BlockKind.NATURAL)return cell(c,current,material,Status.BLOCKED,"Excavation would remove protected block",List.of());
            tasks.add(task(Kind.CUT,c,y,b.id,AIR,""));
        }
        for(int y=current;y<desired;y++) {
            // Vegetation was cleared above; all other cells were verified air.
            tasks.add(task(Kind.FILL,c,y,AIR,DIRT,DIRT));
        }
        String surface=desired>current?DIRT:terrain.block(c.x,desired-1,c.z).id;
        if(desired<=current&&terrain.block(c.x,desired-1,c.z).kind!=BlockKind.NATURAL)
            return cell(c,current,material,Status.BLOCKED,"Protected road foundation",List.of());
        if(!surface.equals(material.id)){
            if(material==RoadMaterial.DIRT_PATH) {
                if(!Set.of(DIRT,"minecraft:grass_block","minecraft:coarse_dirt","minecraft:podzol","minecraft:rooted_dirt","minecraft:mycelium").contains(surface)){
                    tasks.add(task(Kind.REPLACE,c,desired-1,surface,DIRT,DIRT));surface=DIRT;
                }
                tasks.add(task(Kind.CONVERT,c,desired-1,surface,PATH,""));
            } else tasks.add(task(Kind.REPLACE,c,desired-1,surface,material.id,material.id));
        }
        return cell(c,desired,material,Status.READY,"",tasks);
    }
    private static Cell cell(Column c,int y,RoadMaterial m,Status status,String reason,List<Task> tasks){
        return new Cell(c.x,y,c.z,m,status,reason,tasks);
    }
    private static Task task(Kind kind,Column c,int y,String expected,String result,String supply){
        return new Task(kind,c.x,y,c.z,expected,result,supply);
    }
}
