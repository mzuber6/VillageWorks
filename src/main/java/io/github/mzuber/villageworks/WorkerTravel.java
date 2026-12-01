package io.github.mzuber.villageworks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;

/** Walk in bounded navigation legs rather than asking vanilla A* for one distant path. */
final class WorkerTravel {
    private static net.minecraft.server.level.TicketType ticket;
    private static int maxCenters=16;
    static void maxCenters(int n){maxCenters=n;}
    private static final java.util.Set<String> held=new java.util.HashSet<>();
    static void register(){
        ticket=net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.TICKET_TYPE,
            net.minecraft.resources.Identifier.parse("village_works:worker_travel"),new net.minecraft.server.level.TicketType(80,14));
    }
    static void beginTick(){held.clear();}
    static void hold(ServerLevel level,BlockPos pos){
        if(ticket==null||!level.getWorldBorder().isWithinBounds(pos))return;
        var chunk=new net.minecraft.world.level.ChunkPos(pos.getX()>>4,pos.getZ()>>4);
        String key=level.dimension().identifier()+":"+chunk;
        if(held.size()>=maxCenters||!held.add(key))return;
        // Expiring tickets follow workers; they never force-load the whole route.
        level.getChunkSource().addTicketWithRadius(ticket,chunk,2);
    }
    static void tickSwimmers(){WaterTravel.tick();}
    static void stop(Villager v){WaterTravel.stop(v);}
    static void clear(){WaterTravel.clear();held.clear();}
    static void walk(Villager v,BlockPos goal,float speed,int radius){
        if(!(v.level() instanceof ServerLevel level)||v.isOnFire()||v.getLastHurtByMob()!=null)return;
        hold(level,v.blockPosition());
        if(v.isSleeping())v.stopSleeping();
        if(WaterTravel.continueLeg(v,goal))return;
        WaterTravel.stop(v);
        double dx=goal.getX()+.5-v.getX(),dz=goal.getZ()+.5-v.getZ();
        double distance=Math.hypot(dx,dz);
        if(distance<=24&&level.hasChunkAt(goal)){
            if(WorkerBoats.ridden(v)==null&&!v.isInWater()&&attempt(v,goal,speed,radius))return;
        }
        double angle=Math.atan2(dz,dx);
        // For distant goals try the straightforward dry land leg before
        // scanning a water surface. Actual water crossings use the fallback.
        if(distance>24&&WorkerBoats.ridden(v)==null&&!v.isInWater()){
            for(int length:new int[]{20,12}){
                int x=(int)Math.floor(v.getX()+Math.cos(angle)*length),z=(int)Math.floor(v.getZ()+Math.sin(angle)*length);
                if(!level.hasChunk(x>>4,z>>4))continue;
                int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
                var candidate=new BlockPos(x,y,z);
                if(level.getFluidState(candidate.below()).isEmpty()&&attempt(v,candidate,speed,1))return;
            }
        }
        if(WaterTravel.start(v,goal))return;
        if(WorkerBoats.ridden(v)!=null){WorkerBoats.brake(WorkerBoats.ridden(v));return;}
        for(int length:new int[]{20,12,6})for(double turn:new double[]{0,.45,-.45,.9,-.9,1.5,-1.5}){
            int x=(int)Math.floor(v.getX()+Math.cos(angle+turn)*Math.min(length,distance)),z=(int)Math.floor(v.getZ()+Math.sin(angle+turn)*Math.min(length,distance));
            if(!level.hasChunk(x>>4,z>>4))continue;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            if(attempt(v,new BlockPos(x,y,z),speed,1))return;
        }
    }
    private static boolean attempt(Villager v,BlockPos pos,float speed,int radius){
        var path=v.getNavigation().createPath(pos,radius);
        if(path==null||!path.canReach())return false;
        if(v.level() instanceof ServerLevel level)for(int i=0;i<path.getNodeCount();i++){
            var node=path.getNodePos(i);
            if(level.hasChunkAt(node)&&(level.getFluidState(node).is(net.minecraft.tags.FluidTags.WATER)||
                level.getFluidState(node.below()).is(net.minecraft.tags.FluidTags.WATER)))return false;
        }
        v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(pos,speed,radius));
        return v.getNavigation().moveTo(path,speed);
    }
}
