package io.github.mzuber.villageworks;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.levelgen.Heightmap;

/** Bounded surface navigation fallback, only when a route actually crosses water.
 * Movement uses ordinary land physics and worker-owned vanilla boats, never teleportation. */
final class WaterTravel {
    record Cell(BlockPos pos,boolean water){}
    private record Node(Cell cell,int cost,Node prev,boolean wet){}
    private record Leg(BlockPos goal,List<Cell> route,int index,int ttl){}
    private static final Map<Villager,Leg> active=new HashMap<>();
    private static Cell cell(ServerLevel level,int x,int z){
        if(!level.hasChunk(x>>4,z>>4))return null;
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        var top=new BlockPos(x,y,z);
        if(!level.isInWorldBounds(top)||!level.getWorldBorder().isWithinBounds(top))return null;
        var below=top.below();var fluid=level.getFluidState(below);
        boolean water=fluid.is(FluidTags.WATER)&&level.getBlockState(below).getCollisionShape(level,below).isEmpty();
        if(!water&&(!fluid.isEmpty()||!level.getBlockState(below).isFaceSturdy(level,below,net.minecraft.core.Direction.UP)))return null;
        if(!level.getBlockState(top).getCollisionShape(level,top).isEmpty()||!level.getBlockState(top.above()).getCollisionShape(level,top.above()).isEmpty())return null;
        return new Cell(water?below:top,water);
    }
    private static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    private static int distance(BlockPos a,BlockPos b){return Math.abs(a.getX()-b.getX())+Math.abs(a.getZ()-b.getZ());}
    static boolean continueLeg(Villager v,BlockPos goal){
        var leg=active.get(v);
        if(leg==null||!leg.goal.equals(goal))return false;
        active.put(v,new Leg(goal,leg.route,leg.index,40));return true;
    }
    static boolean start(Villager v,BlockPos goal){
        if(!(v.level() instanceof ServerLevel level))return false;
        var here=v.blockPosition();
        var cells=route(here,goal,(x,z)->cell(level,x,z));
        if(cells.isEmpty())return false;
        // Walk ordinary land approaches with vanilla navigation where possible;
        // fallback velocity covers the shore entry, water, and bank exit.
        active.put(v,new Leg(goal,List.copyOf(cells),0,40));
        return true;
    }
    static List<Cell> route(BlockPos here,BlockPos goal,java.util.function.BiFunction<Integer,Integer,Cell> sampler){
        var first=sampler.apply(here.getX(),here.getZ());if(first==null)return List.of();
        double dist=Math.hypot(goal.getX()-here.getX(),goal.getZ()-here.getZ());
        if(!first.water&&dist<2)return List.of();
        var queue=new PriorityQueue<Node>(Comparator.comparingInt(Node::cost));
        var best=new HashMap<Long,Integer>();var cache=new HashMap<Long,Optional<Cell>>();
        var start=new Node(first,0,null,first.water);
        queue.add(start);best.put(key(here.getX(),here.getZ()),0);
        Node found=null;int nearest=distance(here,goal);
        // A reachable partial leg can be used for long crossings, but must
        // make meaningful progress and actually include water.
        int visits=0;
        while(!queue.isEmpty()&&visits++<2400){
            var n=queue.remove();var pos=n.cell.pos;
            if(n.cost!=best.getOrDefault(key(pos.getX(),pos.getZ()),Integer.MAX_VALUE))continue;
            int remaining=distance(pos,goal);
            if(n.wet&&!n.cell.water&&remaining<=1&&Math.abs(pos.getY()-goal.getY())<=2){
                // Campfires and rods occupy their own cell: an adjacent dry
                // shoreline is an acceptable landing, even if the goal cell
                // itself cannot be entered.
                found=n;nearest=remaining;break;
            }
            if(n.wet&&remaining<nearest){nearest=remaining;found=n;if(remaining==0)break;}
            for(var dir:new net.minecraft.core.Direction[]{net.minecraft.core.Direction.NORTH,net.minecraft.core.Direction.SOUTH,net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.WEST}){
                int x=pos.getX()+dir.getStepX(),z=pos.getZ()+dir.getStepZ();
                if(Math.abs(x-here.getX())>20||Math.abs(z-here.getZ())>20)continue;
                long k=key(x,z);var next=cache.computeIfAbsent(k,q->Optional.ofNullable(sampler.apply(x,z))).orElse(null);
                if(next==null)continue;
                int diff=next.pos.getY()-pos.getY();
                // Water cell is the uppermost water block; allow a normal
                // bank one block above that surface, not a vertical cliff.
                if(diff>(n.cell.water&&!next.water?2:1)||diff< -2)continue;
                int cost=n.cost+(next.water?3:1);
                if(cost>=best.getOrDefault(k,Integer.MAX_VALUE))continue;
                best.put(k,cost);queue.add(new Node(next,cost,n,n.wet||next.water));
            }
        }
        if(found==null||(found.cell.water&&nearest>=distance(here,goal)))return List.of();
        var cells=new ArrayList<Cell>();for(var n=found;n.prev!=null;n=n.prev)cells.add(n.cell);
        Collections.reverse(cells);return List.copyOf(cells);
    }
    static void stop(Villager v){active.remove(v);}
    static void clear(){active.clear();WorkerBoats.clear();}
    static void tick(){
        WorkerBoats.tick();
        for(var entry:List.copyOf(active.entrySet())){
            var v=entry.getKey();var leg=entry.getValue();
            if(!v.isAlive()||v.isRemoved()||!WorkerProfession.isWorker(v)||v.isOnFire()||v.getLastHurtByMob()!=null||leg.ttl<=0||!(v.level() instanceof ServerLevel level)){active.remove(v);continue;}
            int index=leg.index;
            var target=leg.route.get(index);
            var boat=WorkerBoats.ridden(v);
            double dx=target.pos.getX()+.5-(boat==null?v.getX():boat.getX()),dz=target.pos.getZ()+.5-(boat==null?v.getZ():boat.getZ());
            if(Math.hypot(dx,dz)<(boat!=null?.72:.38)&&(target.water||boat==null&&Math.abs(target.pos.getY()-v.getY())<1.1)){
                // Keep the boat for the next bounded leg if it ends mid-water.
                if(++index>=leg.route.size()){active.remove(v);if(boat!=null)WorkerBoats.brake(boat);continue;}
                target=leg.route.get(index);dx=target.pos.getX()+.5-(boat==null?v.getX():boat.getX());dz=target.pos.getZ()+.5-(boat==null?v.getZ():boat.getZ());
            }
            var now=cell(level,target.pos.getX(),target.pos.getZ());
            if(now==null||!now.equals(target)){if(boat!=null)WorkerBoats.brake(boat);active.remove(v);continue;}
            v.getNavigation().stop();v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            if(target.water){
                if(boat==null){
                    // At a shoreline the hull may be too wide for the first
                    // water cell. Try the next water cell within reach.
                    for(int n=index;n<leg.route.size()&&n<=index+2;n++){
                        var candidate=leg.route.get(n);if(!candidate.water)break;
                        boat=WorkerBoats.launch(v,candidate.pos,level);
                        if(boat!=null){index=n;target=candidate;break;}
                    }
                    if(boat==null){
                        // Stay at the bank instead of walking on water.
                        active.remove(v);continue;
                    }
                }
                WorkerBoats.drive(boat,target.pos);
            }else{
                if(boat!=null){
                    // Pull alongside the bank; vanilla dismount finds a
                    // safe adjacent position before recovering the boat.
                    if(Math.hypot(dx,dz)>1.55){WorkerBoats.drive(boat,target.pos);active.put(v,new Leg(leg.goal,leg.route,index,leg.ttl-1));continue;}
                    WorkerBoats.recover(v);
                    dx=target.pos.getX()+.5-v.getX();dz=target.pos.getZ()+.5-v.getZ();
                }
                double length=Math.hypot(dx,dz),vy=v.getDeltaMovement().y;
                // Only assist the immediate step out of the water onto the
                // bank. Never use this for an open-water crossing.
                if(v.isInWater()){
                    vy=Math.max(.08,Math.min(.32,(target.pos.getY()-v.getY())*.2+.045));
                }else if(target.pos.getY()>v.getY()+.35&&v.onGround())vy=.42;
                if(length>.02){v.setDeltaMovement(dx/length*.095,vy,dz/length*.095);v.setYRot((float)(Math.atan2(dz,dx)*180/Math.PI-90));}
            }
            active.put(v,new Leg(leg.goal,leg.route,index,leg.ttl-1));
        }
    }
}
