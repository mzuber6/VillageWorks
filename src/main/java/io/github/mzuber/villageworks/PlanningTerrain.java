package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.road.ConstructionPlanner;
import static io.github.mzuber.villageworks.road.ConstructionPlanner.BlockKind.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;

final class PlanningTerrain implements ConstructionPlanner.Terrain {
    private final ServerLevel level;
    PlanningTerrain(ServerLevel level){this.level=level;}
    @Override public boolean sturdy(int x,int y,int z){
        var p=new BlockPos(x,y,z);return level.hasChunkAt(p)&&block(x,y,z).kind()==NATURAL&&level.getBlockState(p).isFaceSturdy(level,p,net.minecraft.core.Direction.UP);
    }
    @Override public boolean naturalLeaf(int x,int y,int z){
        var p=new BlockPos(x,y,z);
        if(!level.hasChunkAt(p))return false;
        var state=level.getBlockState(p);
        var persistent=net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
        return state.is(BlockTags.LEAVES)&&state.hasProperty(persistent)&&!state.getValue(persistent);
    }
    @Override public boolean uprightLog(int x,int y,int z){
        var p=new BlockPos(x,y,z);
        if(!level.hasChunkAt(p))return false;
        var state=level.getBlockState(p);
        var axis=net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
        return state.is(BlockTags.LOGS)&&state.hasProperty(axis)&&state.getValue(axis)==net.minecraft.core.Direction.Axis.Y;
    }
    @Override public int minY(){return level.getMinY();}
    @Override public int maxY(){return level.getMaxY();}
    @Override public OptionalInt height(int x,int z){
        if(!level.hasChunk(x>>4,z>>4))return OptionalInt.empty();
        int top=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        // Find ground beneath overhead canopy/branches, but bound the scan.
        int bottom=Math.max(level.getMinY(),top-32);
        for(int y=top-1;y>=bottom;y--){
            var b=block(x,y,z);
            if(b.kind()==NATURAL || b.kind()==FLUID)return OptionalInt.of(y+1);
        }
        // A wholly protected column is still an obstruction, not unloaded terrain.
        return OptionalInt.of(top);
    }
    @Override public ConstructionPlanner.Block block(int x,int y,int z){
        var state=level.getBlockState(new BlockPos(x,y,z));
        String id=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        var kind= !state.getFluidState().isEmpty()?FLUID:state.isAir()?AIR:
            (state.is(BlockTags.FLOWERS)&&!state.is(BlockTags.LEAVES))||state.is(Blocks.SHORT_GRASS)||state.is(Blocks.TALL_GRASS)||
            state.is(Blocks.FERN)||state.is(Blocks.LARGE_FERN)||state.is(Blocks.LEAF_LITTER)||
            state.is(Blocks.PINK_PETALS)||state.is(Blocks.WILDFLOWERS)||state.is(Blocks.SHORT_DRY_GRASS)||
            state.is(Blocks.TALL_DRY_GRASS)||state.is(Blocks.DEAD_BUSH)||state.is(Blocks.BUSH)?VEGETATION:
            state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT)||state.is(Blocks.COARSE_DIRT)||state.is(Blocks.DIRT_PATH)||
            state.is(Blocks.PODZOL)||state.is(Blocks.SAND)||state.is(Blocks.GRAVEL)||state.is(Blocks.PACKED_MUD)||
            state.is(Blocks.MUD_BRICKS)||state.is(Blocks.STONE)||state.is(Blocks.ROOTED_DIRT)||state.is(Blocks.MYCELIUM)?NATURAL:PROTECTED;
        return new ConstructionPlanner.Block(kind==AIR?"minecraft:air":id,kind);
    }
}
