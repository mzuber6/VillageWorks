package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.employment.*;
import io.github.mzuber.villageworks.road.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Server-authoritative, single-worker staged construction. No edits outside paid plan. */
final class ConstructionService {
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
    private static final String TOOL="Village Works loaned tool";
    private final Map<UUID,WorkSections> layouts=new HashMap<>();
    private ConstructionSettings settings=new ConstructionSettings(128,128,16,0,12000);
    private int checkpoint;
    void load(){layouts.clear();settings=ConstructionSettings.load();WorkerTravel.maxCenters(settings.travelCenters());}
    void clear(){layouts.clear();}
    static boolean active(ProjectStatus s){return s==ProjectStatus.IN_PROGRESS||s==ProjectStatus.AWAITING_MATERIALS||s==ProjectStatus.BLOCKED;}
    boolean busy(ProjectRegistry roads,UUID worker){
        return roads!=null&&roads.all().stream().anyMatch(p->p instanceof RoadProject r&&active(r.status())&&r.work().map(w->w.worker().equals(worker)).orElse(false));
    }
    boolean running(ProjectRegistry roads,UUID worker){
        return roads!=null&&roads.all().stream().anyMatch(p->p instanceof RoadProject r&&(r.status()==ProjectStatus.IN_PROGRESS||r.status()==ProjectStatus.AWAITING_MATERIALS)&&r.work().map(w->w.worker().equals(worker)).orElse(false));
    }
    WorkSections layout(RoadProject road){
        return layouts.computeIfAbsent(road.id(),id->new WorkSections(road.route(),road.constructionPlan().orElseThrow()));
    }
    private static String id(BlockState state){return state.isAir()?"minecraft:air":BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();}
    private static ItemStack item(String id,int n){return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow(),n);}
    private static boolean plain(ItemStack s){return !s.isEmpty()&&ItemStack.isSameItemSameComponents(s,new ItemStack(s.getItem()));}
    static void clearTool(Villager v){
        var name=v.getMainHandItem().get(DataComponents.CUSTOM_NAME);
        if(name!=null&&name.getString().equals(TOOL)){v.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);v.setDropChance(EquipmentSlot.MAINHAND,.085f);}
    }
    private static ItemStack tool(ConstructionPlan.Task t){
        return new ItemStack(t.expected().equals("minecraft:stone")||t.expected().equals("minecraft:mud_bricks")?Items.IRON_PICKAXE:Items.IRON_SHOVEL);
    }
    private static void swing(Villager v,ItemStack tool){
        clearTool(v);
        if(v.getMainHandItem().isEmpty()){tool.set(DataComponents.CUSTOM_NAME,Component.literal(TOOL));v.setItemSlot(EquipmentSlot.MAINHAND,tool);v.setDropChance(EquipmentSlot.MAINHAND,0);}
        v.swing(InteractionHand.MAIN_HAND,true);
    }
    private static boolean near(Villager v,BlockPos p,double radius){
        return !v.isInWater()&&WorkerBoats.ridden(v)==null&&v.distanceToSqr(p.getX()+.5,p.getY()+.5,p.getZ()+.5)<=radius*radius;
    }
    private static boolean loaded(ServerLevel level,BlockPos p){return level.isInWorldBounds(p)&&level.getWorldBorder().isWithinBounds(p)&&level.hasChunkAt(p);}
    private static void note(RoadConstruction w,String value){w.note(value);}
    private static void halt(RoadProject road,RoadConstruction w,String reason,Runnable save){
        note(w,reason);road.blockConstruction();save.run();
    }
    private static void waitMaterials(RoadProject road,RoadConstruction w,String reason,Runnable save){
        boolean changed=road.status()!=ProjectStatus.AWAITING_MATERIALS||!w.note().equals(reason);
        road.waitForMaterials();note(w,reason);if(changed)save.run();
    }
    private static void move(Villager v,BlockPos p){clearTool(v);WorkerTravel.walk(v,p,.65f,1);}
    private static BlockPos approach(ServerLevel level,Villager v,BlockPos target){
        var best=target;double distance=Double.POSITIVE_INFINITY;var terrain=new PlanningTerrain(level);
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            if(dx==0&&dz==0||dx*dx+dz*dz>5)continue;
            int x=target.getX()+dx,z=target.getZ()+dz;
            var height=terrain.height(x,z);if(height.isEmpty())continue;
            var p=new BlockPos(x,height.getAsInt(),z);
            if(!loaded(level,p)||!level.getBlockState(p).getCollisionShape(level,p).isEmpty()||
                !level.getBlockState(p.above()).getCollisionShape(level,p.above()).isEmpty()||
                !level.getBlockState(p.below()).isFaceSturdy(level,p.below(),net.minecraft.core.Direction.UP)||
                !level.getFluidState(p).isEmpty()||p.distSqr(target)>12)continue;
            double d=v.distanceToSqr(p.getX()+.5,p.getY(),p.getZ()+.5);
            if(d<distance){distance=d;best=p;}
        }
        return best;
    }
    private static List<ItemStack> copy(List<ItemStack> list){return new ArrayList<>(list.stream().map(ItemStack::copy).toList());}
    private static int deposit(List<ItemStack> chest,String id,int amount){
        var sample=item(id,1);
        for(var slot:chest)if(amount>0&&ItemStack.isSameItemSameComponents(slot,sample)){
            int n=Math.min(amount,Math.max(0,slot.getMaxStackSize()-slot.getCount()));slot.grow(n);amount-=n;
        }
        for(int i=0;i<chest.size()&&amount>0;i++)if(chest.get(i).isEmpty()){
            int n=Math.min(amount,sample.getMaxStackSize());chest.set(i,item(id,n));amount-=n;
        }
        return amount;
    }
    private static void unload(List<ItemStack> chest,Map<String,Integer> cargo){
        for(var id:List.copyOf(cargo.keySet())){int rem=deposit(chest,id,cargo.get(id));if(rem==0)cargo.remove(id);else cargo.put(id,rem);}
    }
    private static int withdraw(List<ItemStack> chest,String id,int amount){
        int taken=0;var sample=item(id,1);
        for(var slot:chest)if(amount>0&&ItemStack.isSameItemSameComponents(slot,sample)){
            int n=Math.min(amount,slot.getCount());slot.shrink(n);amount-=n;taken+=n;
        }
        return taken;
    }
    /** Snapshot chest changes and cargo together in the same server tick. */
    private void depot(ServerLevel level,WorkerCamp.Site site,RoadConstruction work,Map<String,Integer> needs,boolean finishing,Runnable save){
        var oldSupply=CampWorld.contents(level,site,false);var oldRecovery=CampWorld.contents(level,site,true);
        var supplies=copy(oldSupply);var recovered=copy(oldRecovery);
        var previousSupply=new TreeMap<>(work.supplies());var previousRecovery=new TreeMap<>(work.recovered());
        var carry=new TreeMap<>(previousSupply);var salvage=new TreeMap<>(previousRecovery);
        unload(recovered,salvage);
        // Return unneeded supplies, then load enough for this section, recovering first.
        for(var id:List.copyOf(carry.keySet())){
            int wanted=finishing?0:Math.min(needs.getOrDefault(id,0),Math.max(1,settings.carryLimit()/Math.max(1,needs.size()))),existing=carry.get(id);
            if(existing>wanted){
                int rem=deposit(supplies,id,existing-wanted);int left=wanted+rem;
                if(left==0)carry.remove(id);else carry.put(id,left);
            }
        }
        if(!finishing){
            int capacity=Math.max(0,settings.carryLimit()-carry.values().stream().mapToInt(Integer::intValue).sum()-salvage.values().stream().mapToInt(Integer::intValue).sum());
            for(var e:needs.entrySet()){
                String id=e.getKey();int quota=Math.max(1,settings.carryLimit()/Math.max(1,needs.size()));
                int need=Math.min(capacity,Math.max(0,Math.min(quota,e.getValue())-carry.getOrDefault(id,0)-salvage.getOrDefault(id,0)));
                int reused=withdraw(recovered,id,need);int fresh=withdraw(supplies,id,need-reused);
                if(reused+fresh>0)carry.merge(id,reused+fresh,Integer::sum);capacity-=reused+fresh;
            }
        }
        if(carry.equals(previousSupply)&&salvage.equals(previousRecovery)&&ItemStack.listMatches(supplies,oldSupply)&&ItemStack.listMatches(recovered,oldRecovery))return;
        CampWorld.putContents(level,site,false,supplies);CampWorld.putContents(level,site,true,recovered);
        work.supplies().clear();work.supplies().putAll(carry);work.recovered().clear();work.recovered().putAll(salvage);
        try{save.run();}catch(RuntimeException ex){
            CampWorld.putContents(level,site,false,oldSupply);CampWorld.putContents(level,site,true,oldRecovery);
            work.supplies().clear();work.supplies().putAll(previousSupply);work.recovered().clear();work.recovered().putAll(previousRecovery);throw ex;
        }
    }
    private static boolean markerConflict(ProjectRegistry roads,String dim,BlockPos pos){
        for(var p:roads.all())if(p instanceof RoadProject r)for(var m:r.markers())
            if(m.dimension().equals(dim)&&m.x()==pos.getX()&&m.z()==pos.getZ())return true;
        return false;
    }
    private static String validate(ServerLevel level,ProjectRegistry roads,ConstructionPlan.Cell cell,ConstructionPlan.Task t,BlockPos pos,BlockState current){
        if(current.hasBlockEntity()||current.getBlock() instanceof LightningRodBlock||markerConflict(roads,CampWorld.dimension(level),pos))return "Protected block/marker at "+pos.toShortString();
        if(!id(current).equals(t.expected())&&!id(current).equals(t.result()))return "Terrain changed at "+pos.toShortString()+" (expected "+t.expected()+")";
        var terrain=new PlanningTerrain(level);
        var kind=terrain.block(pos.getX(),pos.getY(),pos.getZ()).kind();
        if(!id(current).equals(t.result())){
            if(t.kind()==ConstructionPlan.Kind.CLEAR&&kind!=ConstructionPlanner.BlockKind.VEGETATION)return "Protected vegetation";
            if((t.kind()==ConstructionPlan.Kind.CUT||t.kind()==ConstructionPlan.Kind.REPLACE||t.kind()==ConstructionPlan.Kind.CONVERT)&&kind!=ConstructionPlanner.BlockKind.NATURAL)return "Protected ground";
            if(t.kind()==ConstructionPlan.Kind.FILL&&kind!=ConstructionPlanner.BlockKind.AIR)return "Blocked fill";
        }
        // Recheck new headroom and supports; never undermine a newly placed structure.
        for(int y=cell.y();y<=cell.y()+1;y++){
            var b=terrain.block(cell.x(),y,cell.z());
            if(b.kind()==ConstructionPlanner.BlockKind.PROTECTED||b.kind()==ConstructionPlanner.BlockKind.FLUID||((t.kind()==ConstructionPlan.Kind.REPLACE||t.kind()==ConstructionPlan.Kind.CONVERT)&&b.kind()!=ConstructionPlanner.BlockKind.AIR))return "New obstruction at "+cell.x()+", "+y+", "+cell.z();
        }
        if(t.kind()==ConstructionPlan.Kind.FILL&&!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),net.minecraft.core.Direction.UP))return "Missing support under fill";
        if(t.kind()==ConstructionPlan.Kind.CUT){
            var b=terrain.block(pos.getX(),pos.getY()+1,pos.getZ());
            if(b.kind()==ConstructionPlanner.BlockKind.PROTECTED&&!b.id().endsWith("_leaves"))return "Protected object above excavation";
        }
        return null;
    }
    private static boolean readyTask(ServerLevel level,RoadConstruction work,ConstructionPlan.Task task){
        if(task.supply().isEmpty()||work.available(task.supply())>0)return true;
        var pos=new BlockPos(task.x(),task.y(),task.z());
        return loaded(level,pos)&&id(level.getBlockState(pos)).equals(task.result());
    }
    private static boolean actionable(ServerLevel level,ConstructionPlan plan,RoadConstruction work,List<Integer> cells){
        for(int i:cells){var tasks=plan.cells().get(i).tasks();int n=work.done(i);if(n<tasks.size()&&readyTask(level,work,tasks.get(n)))return true;}
        return false;
    }
    private void execute(RoadProject road,RoadConstruction work,int cellIndex,ConstructionPlan.Cell cell,ConstructionPlan.Task task,ServerLevel level,Villager v,ProjectRegistry roads,Runnable save){
        var pos=new BlockPos(task.x(),task.y(),task.z());
        if(!loaded(level,pos)){WorkerTravel.hold(level,pos);note(work,"Loading work section");return;}
        var current=level.getBlockState(pos);String problem=validate(level,roads,cell,task,pos,current);
        if(problem!=null){halt(road,work,problem,save);clearTool(v);return;}
        if(id(current).equals(task.result())){work.advance(cellIndex);save.run();return;}
        if(!near(v,pos,3.5)){move(v,approach(level,v,pos));note(work,"Traveling to work at "+pos.toShortString());return;}
        if(!task.supply().isEmpty()&&work.available(task.supply())==0)return;
        var result=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(task.result())).orElseThrow().defaultBlockState();
        if(result.hasBlockEntity()){halt(road,work,"Unexpected block entity in plan",save);return;}
        if(!result.isAir()&&!result.getCollisionShape(level,pos).isEmpty()&&
            !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(pos)).isEmpty()){
            move(v,approach(level,v,pos));note(work,"Waiting for space to place block");return;
        }
        var tool=tool(task);
        var drops=new TreeMap<String,Integer>();
        if(task.kind()==ConstructionPlan.Kind.CUT||task.kind()==ConstructionPlan.Kind.REPLACE||task.kind()==ConstructionPlan.Kind.CLEAR){
            for(var stack:Block.getDrops(current,level,pos,null,v,tool)){
                if(stack.isEmpty())continue;
                if(!plain(stack)){halt(road,work,"Recovered item has unsupported custom data; clear this block manually",save);return;}
                drops.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
            }
        }
        var prevSupply=new TreeMap<>(work.supplies());var prevRecovery=new TreeMap<>(work.recovered());int prev=work.done(cellIndex);
        if(!level.setBlock(pos,result,FLAGS)&&!level.getBlockState(pos).equals(result)){halt(road,work,"Block placement failed",save);return;}
        work.consume(task.supply());drops.forEach((k,n)->work.recovered().merge(k,n,Integer::sum));work.advance(cellIndex);
        note(work,"Building at "+pos.toShortString());
        try{save.run();}catch(RuntimeException ex){
            level.setBlock(pos,current,FLAGS);work.restoreDone(cellIndex,prev);
            work.supplies().clear();work.supplies().putAll(prevSupply);work.recovered().clear();work.recovered().putAll(prevRecovery);throw ex;
        }
        WorkerTravel.stop(v);v.getNavigation().stop();v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        v.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,new net.minecraft.world.phys.Vec3(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5));
        swing(v,tool);
    }
    void tick(MinecraftServer server,ProjectRegistry roads,EmploymentService employment,Predicate<UUID> busy,Runnable save){
        for(var project:roads.all())if(project instanceof RoadProject road&&road.work().isPresent()&&
            (road.status()==ProjectStatus.IN_PROGRESS||road.status()==ProjectStatus.AWAITING_MATERIALS)){
            try{advance(server,road,roads,employment,busy,save);}
            catch(RuntimeException e){if(Objects.toString(e.getMessage(),"").startsWith("Road storage failed"))return;
                if(road.status()==ProjectStatus.IN_PROGRESS||road.status()==ProjectStatus.AWAITING_MATERIALS){
                System.err.println("Village Works construction "+road.id()+": "+e);halt(road,road.work().orElseThrow(),"Construction paused: "+Objects.toString(e.getMessage(),"unexpected error"),save);
            }}
        }
        if(++checkpoint%10==0&&roads.all().stream().anyMatch(p->p instanceof RoadProject r&&active(r.status())&&r.work().isPresent()))try{employment.checkpoint();}catch(RuntimeException e){System.err.println("Village Works worker checkpoint: "+e);}
    }
    private void advance(MinecraftServer server,RoadProject road,ProjectRegistry roads,EmploymentService employment,Predicate<UUID> busy,Runnable save){
        var work=road.work().orElseThrow();var plan=road.constructionPlan().orElseThrow();
        var worker=employment.worker(work.worker());var camp=employment.campFor(work.worker());
        if(worker==null||worker.deceased()){halt(road,work,"Worker unavailable; select a replacement",save);return;}
        if(employment.travelling(work.worker())){note(work,"Camp relocation in progress");return;}
        if(camp==null||camp.site()==null){halt(road,work,"Worker needs a campsite",save);return;}
        var site=camp.site();var dim=road.markers().getFirst().dimension();
        var level=java.util.stream.StreamSupport.stream(server.getAllLevels().spliterator(),false).filter(l->CampWorld.dimension(l).equals(dim)).findFirst().orElse(null);
        if(level==null||!dim.equals(site.dimension())){halt(road,work,"Camp and road must be in same dimension",save);return;}
        var entity=level.getEntityInAnyDimension(worker.entity());
        if(!(entity instanceof Villager v)||v.level()!=level||!v.isAlive()){
            var loc=worker.lastLocation();if(loc!=null&&dim.equals(loc.dimension()))WorkerTravel.hold(level,CampWorld.origin(loc));
            note(work,"Waiting for worker to load");return;
        }
        WorkerTravel.hold(level,v.blockPosition());WorkerTravel.hold(level,CampWorld.fire(site));
        employment.maintainWorker(worker,v,level,site);
        if(!level.hasChunkAt(CampWorld.fire(site))){note(work,"Loading camp");return;}
        if(!CampWorld.intact(level,site)){halt(road,work,"Camp depot damaged; repair and resume",save);clearTool(v);return;}
        if(v.isOnFire()||v.getLastHurtByMob()!=null){clearTool(v);note(work,"Worker responding to danger");return;}
        boolean daytime=settings.working(level.getOverworldClockTime());
        if(!daytime){
            var bed=CampWorld.bed(site,worker.placement());clearTool(v);
            if(!v.isSleeping()){
                if(near(v,bed,1.5)&&level.getBlockState(bed).getBlock() instanceof BedBlock&&!level.getBlockState(bed).getValue(BedBlock.OCCUPIED)){
                    WorkerTravel.stop(v);v.getNavigation().stop();v.startSleeping(bed);
                }else move(v,bed);
            }
            note(work,"Off duty — returning to camp for the night");return;
        }
        if(v.isSleeping())v.stopSleeping();
        var sections=layout(road);int count=sections.sections().size();
        boolean finishing=sections.current(plan,work)==count;
        int index=sections.firstActionable(plan,work,t->readyTask(level,work,t));
        // Gather across the whole remaining plan, not just the earliest
        // unfinished section. Keep carried supplies between sections.
        if(finishing||work.depot()||index==count||work.carried()>settings.carryLimit()+32||work.recovered().values().stream().mapToInt(Integer::intValue).sum()>=settings.carryLimit()/2){
            var chest=CampWorld.chest(site,false);
            if(!near(v,chest,3)){move(v,approach(level,v,chest));note(work,finishing?"Returning unused and recovered materials":"Collecting supplies at camp");return;}
            clearTool(v);
            depot(level,site,work,WorkSections.needs(plan,work,sections.allCells()),finishing,save);
            if(finishing){
                if(work.carried()>0){waitMaterials(road,work,"Make space in camp chests for remaining cargo",save);return;}
                road.continueConstruction();road.complete();note(work,"Construction complete");save.run();WorkerTravel.stop(v);v.getNavigation().stop();
                var owner=server.getPlayerList().getPlayer(road.owner());if(owner!=null)owner.sendSystemMessage(Component.literal("Road complete: "+road.name()));return;
            }
            index=sections.firstActionable(plan,work,t->readyTask(level,work,t));
            if(index==count){waitMaterials(road,work,"Missing materials — all currently possible work finished",save);return;}
            if(work.carried()>=settings.carryLimit()&&work.recovered().values().stream().mapToInt(Integer::intValue).sum()>=settings.carryLimit()/2){
                waitMaterials(road,work,"Make room in recovered materials chest",save);return;
            }
            work.depot(false);road.continueConstruction();save.run();
        }
        var cells=sections.sections().get(index);
        if(work.relocationChecked()!=index){
            // Check only upon selecting a different actionable section. Skips
            // due to missing materials don't discard the prior task cursors.
            var c=plan.cells().get(cells.getFirst());var next=new BlockPos(c.x(),c.y(),c.z());
            WorkerTravel.hold(level,next);
            if(!level.hasChunkAt(next)){note(work,"Loading next section");return;}
            boolean shouldMove=camp.autoRelocate()&&CampWorld.fire(site).distSqr(next)>=(double)settings.relocationDistance()*settings.relocationDistance();
            boolean relocated=employment.autoMove(worker,level,next,roads,busy,settings.relocationDistance());
            if(shouldMove&&!relocated){
                var owner=server.getPlayerList().getPlayer(road.owner());
                if(owner!=null)owner.sendSystemMessage(Component.literal("No safe automatic camp relocation for "+road.name()+"; retaining the current camp."));
            }
            work.relocationChecked(index);save.run();
            if(relocated){note(work,"Relocating camp to next section");return;}
        }
        // Each column's task order is preserved. Skip material-starved columns
        // across all sections so free conversions/clearing/cuts can still proceed.
        for(int cellIndex:cells){
            var cell=plan.cells().get(cellIndex);int n=work.done(cellIndex);
            if(n>=cell.tasks().size())continue;
            var task=cell.tasks().get(n);
            if(!readyTask(level,work,task))continue;
            execute(road,work,cellIndex,cell,task,level,v,roads,save);return;
        }
        work.depot(true);save.run();
    }
    void returnCargo(ServerPlayer p,RoadConstruction work){
        for(var cargo:List.of(work.supplies(),work.recovered())){
            for(var e:cargo.entrySet()){
                int rem=e.getValue();while(rem>0){var stack=item(e.getKey(),1);int count=Math.min(rem,stack.getMaxStackSize());stack.setCount(count);p.getInventory().placeItemBackInInventory(stack);rem-=count;}
            }
            cargo.clear();
        }
    }
}
