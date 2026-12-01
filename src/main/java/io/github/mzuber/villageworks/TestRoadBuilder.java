package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.road.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Development-only instant application of a validated plan; not a construction job. */
final class TestRoadBuilder {
    private static final int LIMIT=10000;
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
    private record Edit(BlockState before,BlockState after){}
    private record Undo(ServerLevel level,Map<BlockPos,Edit> edits){}
    private final Map<UUID,Undo> undo=new HashMap<>();
    void clear(){undo.clear();}
    private static String id(BlockState state){
        return state.isAir()?"minecraft:air":BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }
    private static BlockState resolve(String id){
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow(()->new IllegalStateException("Unknown block "+id)).defaultBlockState();
    }
    private static void checkPosition(ServerLevel level,BlockPos pos){
        if(!level.isInWorldBounds(pos)||!level.getWorldBorder().isWithinBounds(pos)||!level.hasChunkAt(pos))
            throw new IllegalStateException("Unloaded/out of bounds block at "+pos.toShortString());
    }
    Map<BlockPos,Edit> validate(ServerPlayer player,RoadProject road,ConstructionPlan plan,ConstructionPlan fresh){
        var level=player.level();
        if(!road.owner().equals(player.getUUID())||!road.markers().getFirst().dimension().equals(level.dimension().identifier().toString()))
            throw new IllegalStateException("Visit your road's dimension.");
        if(!plan.buildable())throw new IllegalStateException("Resolve blocked or unloaded cells and refresh the estimate first.");
        for(var marker:road.markers()){
            var pos=new BlockPos(marker.x(),marker.y(),marker.z());checkPosition(level,pos);
            if(!(level.getBlockState(pos).getBlock() instanceof LightningRodBlock))
                throw new IllegalStateException("Registered rod is missing at "+pos.toShortString());
        }
        if(plan.cells().size()>LIMIT)throw new IllegalStateException("Test build is limited to "+LIMIT+" footprint cells.");
        if(!fresh.equals(plan))throw new IllegalStateException("Terrain or plan changed. Refresh estimate before testing.");
        var edits=new LinkedHashMap<BlockPos,Edit>();
        int tasks=0;
        for(var cell:plan.cells()){
            if(cell.status()!=ConstructionPlan.Status.READY)continue;
            for(var task:cell.tasks()){
                if(++tasks>LIMIT)throw new IllegalStateException("Test build is limited to "+LIMIT+" planned operations.");
                var pos=new BlockPos(task.x(),task.y(),task.z());checkPosition(level,pos);
                var existing=edits.get(pos);
                var original=existing==null?level.getBlockState(pos):existing.before;
                var current=existing==null?original:existing.after;
                if(original.hasBlockEntity()||!id(current).equals(task.expected()))
                    throw new IllegalStateException("Unexpected block at "+pos.toShortString()+". Refresh estimate.");
                var result=resolve(task.result());
                if(result.hasBlockEntity())throw new IllegalStateException("Test build cannot place block entities.");
                edits.put(pos,new Edit(original,result));
            }
        }
        edits.entrySet().removeIf(e->e.getValue().before.equals(e.getValue().after));
        return edits;
    }
    int apply(ServerPlayer p,RoadProject road,ConstructionPlan plan,ConstructionPlan fresh){
        var edits=validate(p,road,plan,fresh);
        if(edits.isEmpty())return 0;
        write(p.level(),edits,false);
        var actual=new LinkedHashMap<BlockPos,Edit>();
        edits.forEach((pos,edit)->actual.put(pos,new Edit(edit.before,p.level().getBlockState(pos))));
        undo.put(p.getUUID(),new Undo(p.level(),Collections.unmodifiableMap(actual)));
        return edits.size();
    }
    int undo(ServerPlayer p){
        var snapshot=undo.get(p.getUUID());
        if(snapshot==null)throw new IllegalStateException("No test build to undo in this server session.");
        if(snapshot.level!=p.level())throw new IllegalStateException("Return to the test road's dimension.");
        for(var e:snapshot.edits.entrySet()){
            checkPosition(p.level(),e.getKey());
            if(!p.level().getBlockState(e.getKey()).equals(e.getValue().after))
                throw new IllegalStateException("Test blocks have changed; undo refused at "+e.getKey().toShortString());
        }
        write(p.level(),snapshot.edits,true);undo.remove(p.getUUID());return snapshot.edits.size();
    }
    private static int flags(Edit edit){
        var fence=net.minecraft.world.level.block.Blocks.BIRCH_FENCE;var torch=net.minecraft.world.level.block.Blocks.TORCH;
        return edit.before.is(fence)||edit.after.is(fence)||edit.before.is(torch)||edit.after.is(torch)?Block.UPDATE_ALL:FLAGS;
    }
    private static void write(ServerLevel level,Map<BlockPos,Edit> edits,boolean reverse){
        var applied=new ArrayList<Map.Entry<BlockPos,Edit>>();
        var sequence=new ArrayList<>(edits.entrySet());if(reverse)Collections.reverse(sequence);
        try {
            for(var e:sequence){
                var state=reverse?e.getValue().before:e.getValue().after;
                if(!level.setBlock(e.getKey(),state,flags(e.getValue()))&&!level.getBlockState(e.getKey()).equals(state))
                    throw new IllegalStateException("Failed to change "+e.getKey().toShortString());
                applied.add(e);
                if(!id(level.getBlockState(e.getKey())).equals(id(state)))throw new IllegalStateException("Block did not survive at "+e.getKey().toShortString());
            }
        }catch(RuntimeException ex){
            for(var e:applied.reversed())level.setBlock(e.getKey(),reverse?e.getValue().after:e.getValue().before,flags(e.getValue()));
            throw ex;
        }
    }
}
