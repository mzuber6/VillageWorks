package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.employment.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.Heightmap;

final class CampWorld {
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
    static BlockPos origin(WorkerCamp.Site s){return new BlockPos(s.x(),s.y(),s.z());}
    static BlockPos at(WorkerCamp.Site s,CampLayout.Tile t){return origin(s).offset(t.x(),t.y(),t.z());}
    static BlockPos fire(WorkerCamp.Site s){return origin(s).offset(0,0,2);}
    static BlockPos bed(WorkerCamp.Site s,CampLayout.Placement placement){return at(s,placement.transform(new CampLayout.Tile(0,0,-3,CampLayout.Material.BED_HEAD)));}
    static Optional<CampLayout.Placement> findTent(ServerLevel level,WorkerCamp.Site site,List<CampLayout.Placement> occupied,Predicate<BlockPos> reserved){
        var used=new ArrayList<>(CampLayout.shared(true));for(var p:occupied)used.addAll(CampLayout.footprint(p));
        for(var p:CampLayout.candidates()){
            var footprint=CampLayout.footprint(p);
            if(CampLayout.overlaps(footprint,used))continue;
            if(fits(level,site,footprint,reserved))return Optional.of(p);
        }
        return Optional.empty();
    }
    static BlockPos chest(WorkerCamp.Site s,boolean recovered){return origin(s).offset(recovered?2:-2,0,0);}
    static String dimension(ServerLevel level){return level.dimension().identifier().toString();}
    private static Block block(String id){return BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:"+id));}
    private static BlockState state(CampLayout.Tile t){
        Direction facing=Direction.NORTH;for(int i=0;i<t.rotation();i++)facing=facing.getClockWise();
        return switch(t.material()){
            case ROD -> block("lightning_rod").defaultBlockState().setValue(BlockStateProperties.FACING,Direction.UP);
            case SUPPLIES,RECOVERED -> Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);
            case CAMPFIRE -> Blocks.CAMPFIRE.defaultBlockState();
            case FENCE -> Blocks.OAK_FENCE.defaultBlockState().setValue(BlockStateProperties.NORTH,t.rotation()%2==0).setValue(BlockStateProperties.SOUTH,t.rotation()%2==0).setValue(BlockStateProperties.EAST,t.rotation()%2==1).setValue(BlockStateProperties.WEST,t.rotation()%2==1);
            case WOOL -> block("brown_wool").defaultBlockState();
            case BED_FOOT,BED_HEAD -> block("white_bed").defaultBlockState().setValue(BedBlock.FACING,facing)
                .setValue(BedBlock.PART,t.material()==CampLayout.Material.BED_HEAD?BedPart.HEAD:BedPart.FOOT);
        };
    }
    private static boolean loaded(ServerLevel level,BlockPos p){return level.isInWorldBounds(p)&&level.getWorldBorder().isWithinBounds(p)&&level.hasChunkAt(p);}
    static boolean fits(ServerLevel level,WorkerCamp.Site site,List<CampLayout.Tile> tiles,Predicate<BlockPos> reserved){
        if(!site.dimension().equals(dimension(level)))return false;
        var tilesByPos=new HashMap<BlockPos,CampLayout.Tile>();for(var t:tiles)tilesByPos.put(at(site,t),t);
        var columns=new HashMap<Long,BlockPos>();
        for(var t:tiles){
            var p=at(site,t);
            if(!loaded(level,p)||reserved.test(p)||!level.getBlockState(p).isAir())return false;
            // Roof-only columns still need ground at the tent floor, including elevated tents.
            int base=p.getY()-(t.material()==CampLayout.Material.WOOL? (tiles.stream().anyMatch(u->u.x()==t.x()&&u.z()==t.z()&&u.material()==CampLayout.Material.FENCE)?1:2):0);
            long key=((long)p.getX()<<32)^(p.getZ()&0xffffffffL);
            columns.merge(key,new BlockPos(p.getX(),base,p.getZ()),(a,b)->a.getY()<=b.getY()?a:b);
            if(t.material()==CampLayout.Material.SUPPLIES||t.material()==CampLayout.Material.RECOVERED)
                for(var dir:new Direction[]{Direction.EAST,Direction.WEST,Direction.NORTH,Direction.SOUTH})
                    if(!loaded(level,p.relative(dir))||level.getBlockState(p.relative(dir)).getBlock() instanceof ChestBlock)return false;
        }
        for(var p:columns.values()){
            if(!loaded(level,p.below())||!level.getBlockState(p.below()).isFaceSturdy(level,p.below(),Direction.UP))return false;
            for(int dy=0;dy<3;dy++){
                var q=p.above(dy);
                if(!loaded(level,q)||(!tilesByPos.containsKey(q)&&!level.getBlockState(q).isAir()))return false;
            }
        }
        return true;
    }
    static Optional<WorkerCamp.Site> find(ServerLevel level,BlockPos center,List<Integer> slots,Predicate<BlockPos> reserved){
        return find(level,center,slots,reserved,6,24);
    }
    static Optional<WorkerCamp.Site> find(ServerLevel level,BlockPos center,List<Integer> slots,Predicate<BlockPos> reserved,int min,int max){
        for(int r=min;r<=max;r+=2)for(int dx=-r;dx<=r;dx+=2)for(int dz=-r;dz<=r;dz+=2){
            if(Math.abs(dx)!=r&&Math.abs(dz)!=r)continue;
            int x=center.getX()+dx,z=center.getZ()+dz;
            if(!level.hasChunk(x>>4,z>>4))continue;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            var site=new WorkerCamp.Site(dimension(level),x,y,z,false);
            if(fits(level,site,CampLayout.all(false,slots),reserved)&&fits(level,site,CampLayout.footprint(CampLayout.legacy(0)),reserved))return Optional.of(site);
        }
        return Optional.empty();
    }
    static void place(ServerLevel level,WorkerCamp.Site site,List<CampLayout.Tile> tiles,Predicate<BlockPos> reserved){
        if(!fits(level,site,tiles,reserved))throw new IllegalStateException("Camp needs flat, empty, loaded space away from roads.");
        var done=new ArrayList<BlockPos>();
        try{
            for(var tile:tiles){
                var p=at(site,tile);var state=state(tile);
                if(!level.setBlock(p,state,FLAGS)&&!level.getBlockState(p).equals(state))throw new IllegalStateException("Failed to place camp");
                done.add(p);
            }
        }catch(RuntimeException e){for(var p:done.reversed())level.setBlock(p,Blocks.AIR.defaultBlockState(),FLAGS);throw e;}
    }
    private static boolean matches(BlockState actual,CampLayout.Tile tile){
        var expected=state(tile);
        // Copper weathering, fence connectivity, bed occupancy and campfire
        // extinguishing are normal changes, not replacement by a new structure.
        if(tile.material()==CampLayout.Material.ROD)return actual.getBlock() instanceof LightningRodBlock&&actual.getValue(BlockStateProperties.FACING)==Direction.UP;
        if(actual.getBlock()!=expected.getBlock())return false;
        return switch(tile.material()){
            case BED_FOOT,BED_HEAD -> actual.getValue(BedBlock.PART)==expected.getValue(BedBlock.PART)&&actual.getValue(BedBlock.FACING)==expected.getValue(BedBlock.FACING);
            case SUPPLIES,RECOVERED -> actual.getValue(ChestBlock.FACING)==Direction.SOUTH&&actual.getValue(ChestBlock.TYPE)==ChestType.SINGLE;
            default -> true;
        };
    }
    static void requireLoaded(ServerLevel level,WorkerCamp.Site site,List<CampLayout.Tile> tiles){
        if(!dimension(level).equals(site.dimension()))throw new IllegalStateException("Visit the camp's dimension.");
        for(var tile:tiles)if(!loaded(level,at(site,tile)))throw new IllegalStateException("Load the camp chunks first.");
    }
    static boolean intact(ServerLevel level,WorkerCamp.Site site){
        if(!loaded(level,fire(site))||!(level.getBlockState(fire(site)).getBlock() instanceof CampfireBlock))return false;
        for(var t:CampLayout.shared(false)){var p=at(site,t);if(!loaded(level,p)||!matches(level.getBlockState(p),t))return false;}
        return true;
    }
    static List<ItemStack> contents(ServerLevel level,WorkerCamp.Site site,boolean recovered){
        var pos=chest(site,recovered);
        var tile=new CampLayout.Tile(recovered?2:-2,0,0,recovered?CampLayout.Material.RECOVERED:CampLayout.Material.SUPPLIES);
        if(!loaded(level,pos)||!matches(level.getBlockState(pos),tile)||!(level.getBlockEntity(pos) instanceof Container c))
            throw new IllegalStateException("Camp chest missing or changed; repair it before moving/dismissing the camp.");
        var list=new ArrayList<ItemStack>();for(int i=0;i<c.getContainerSize();i++)list.add(c.getItem(i).copy());return list;
    }
    static void putContents(ServerLevel level,WorkerCamp.Site site,boolean recovered,List<ItemStack> items){
        if(!(level.getBlockEntity(chest(site,recovered)) instanceof Container c)||c.getContainerSize()!=items.size())
            throw new IllegalStateException("Camp chest unavailable");
        for(int i=0;i<items.size();i++)c.setItem(i,items.get(i).copy());c.setChanged();
    }
    static void removeLegacyRod(ServerLevel level,WorkerCamp.Site site){
        if(site.generatedMarker()&&loaded(level,origin(site))&&matches(level.getBlockState(origin(site)),new CampLayout.Tile(0,0,0,CampLayout.Material.ROD)))
            level.setBlock(origin(site),Blocks.AIR.defaultBlockState(),FLAGS);
    }
    static void remove(ServerLevel level,WorkerCamp.Site site,List<CampLayout.Tile> tiles){
        requireLoaded(level,site,tiles);
        for(var t:tiles.reversed()){
            var p=at(site,t);
            if(matches(level.getBlockState(p),t))level.setBlock(p,Blocks.AIR.defaultBlockState(),FLAGS);
        }
    }
}
