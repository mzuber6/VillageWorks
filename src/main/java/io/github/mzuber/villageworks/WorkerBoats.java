package io.github.mzuber.villageworks;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.Items;
import net.minecraft.tags.FluidTags;

/** A worker's reusable travel equipment. Only tagged, worker-owned boats are recovered. */
final class WorkerBoats {
    private static final String TAG="villageworks_travel_boat";
    private static final String OWNER="villageworks_boat_owner_";
    private static final Map<Boat,Integer> tracked=new HashMap<>();
    static boolean marked(Entity e){return e instanceof Boat&&e.entityTags().contains(TAG);}
    private static boolean owned(Boat b,Villager v){return marked(b)&&b.entityTags().contains(OWNER+v.getUUID());}
    static Boat ridden(Villager v){return v.getVehicle() instanceof Boat b&&owned(b,v)?b:null;}
    static void loaded(Entity e){if(e instanceof Boat b&&marked(b))tracked.put(b,0);}
    static void clear(){tracked.clear();}
    static Boat launch(Villager v,BlockPos water,ServerLevel level){
        if(v.isPassenger()||!level.hasChunkAt(water)||!level.getFluidState(water).is(FluidTags.WATER)||
            v.distanceToSqr(water.getX()+.5,water.getY()+.9,water.getZ()+.5)>9)return null;
        var boat=new Boat(EntityTypes.OAK_BOAT,level,()->Items.OAK_BOAT);
        // An ordinary vanilla boat, created on the water surface only.
        double dx=water.getX()+.5-v.getX(),dz=water.getZ()+.5-v.getZ(),length=Math.hypot(dx,dz);
        boolean valid=false;
        for(double offset:new double[]{0,.3,.55}){
            double x=water.getX()+.5+(length>.01?dx/length*offset:0),z=water.getZ()+.5+(length>.01?dz/length*offset:0);
            var cell=BlockPos.containing(x,water.getY(),z);
            if(!level.hasChunkAt(cell)||!level.getFluidState(cell).is(FluidTags.WATER))continue;
            boat.setPos(x,water.getY()+.9,z);
            if(level.noCollision(boat)){valid=true;break;}
        }
        if(!valid)return null;
        boat.addTag(TAG);boat.addTag(OWNER+v.getUUID());
        // Loaned equipment cannot be farmed for free boat items in Survival.
        boat.setInvulnerable(true);
        boat.setYRot((float)(Math.atan2(dz,dx)*180/Math.PI-90));
        if(!level.addFreshEntity(boat))return null;
        if(!v.startRiding(boat,true,true)){boat.discard();return null;}
        tracked.put(boat,0);return boat;
    }
    static boolean clearWaterCell(ServerLevel level,BlockPos pos){
        // Sample the actual hull width at the waterline rather than treating
        // a boat like a one-block-wide villager. A flush bank is not a wall.
        double x=pos.getX()+.5,y=pos.getY()+1.0,z=pos.getZ()+.5;
        var hull=new net.minecraft.world.phys.AABB(x-.70,y,z-.70,x+.70,y+.65,z+.70);
        for(int dx:new int[]{-1,1})for(int dz:new int[]{-1,1})if(!level.hasChunk((pos.getX()+dx)>>4,(pos.getZ()+dz)>>4))return false;
        return !level.getBlockCollisions(null,hull).iterator().hasNext();
    }
    private static boolean clearStep(Boat b,double dx,double dz){
        return !b.level().getBlockCollisions(b,b.getBoundingBox().move(dx,0,dz)).iterator().hasNext();
    }
    static void drive(Boat b,BlockPos target){
        double dx=target.getX()+.5-b.getX(),dz=target.getZ()+.5-b.getZ(),length=Math.hypot(dx,dz);
        if(length<.04){b.setDeltaMovement(0,b.getDeltaMovement().y,0);b.setPaddleState(false,false);return;}
        double speed=Math.min(.23,length*.45);
        double vx=dx/length*speed,vz=dz/length*speed;
        if(!clearStep(b,vx,vz)){
            // Don't keep pushing diagonally into a corner. Slide along a
            // clear axis first; the route-level stall detector can reroute.
            if(Math.abs(vx)>0.015&&clearStep(b,vx,0))vz=0;
            else if(Math.abs(vz)>0.015&&clearStep(b,0,vz))vx=0;
            else {brake(b);return;}
        }
        b.setYRot((float)(Math.atan2(vz,vx)*180/Math.PI-90));
        b.setDeltaMovement(vx,b.getDeltaMovement().y,vz);
        b.setPaddleState(true,true);
    }
    static void brake(Boat b){b.setDeltaMovement(0,b.getDeltaMovement().y,0);b.setPaddleState(false,false);}
    static void recover(Villager v){
        var boat=ridden(v);if(boat==null)return;
        v.stopRiding();boat.setPaddleState(false,false);boat.discard();tracked.remove(boat);
    }
    static void tick(){
        for(var entry:List.copyOf(tracked.entrySet())){
            var b=entry.getKey();
            if(b.isRemoved()){tracked.remove(b);continue;}
            if(b.getPassengers().stream().anyMatch(p->p instanceof Villager v&&owned(b,v)&&v.isAlive()&&WorkerProfession.isWorker(v))){
                tracked.put(b,0);continue;
            }
            int elapsed=entry.getValue()+1;
            if(elapsed>=80){b.discard();tracked.remove(b);}else tracked.put(b,elapsed);
        }
    }
}
