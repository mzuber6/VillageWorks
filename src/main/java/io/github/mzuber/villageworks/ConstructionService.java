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

/** Server-authoritative, multiworker staged construction. No edits outside paid plan. */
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
        return roads!=null&&roads.all().stream().anyMatch(p->p instanceof RoadProject r&&active(r.status())&&r.work().map(w->w.hasWorker(worker)).orElse(false));
    }
    boolean running(ProjectRegistry roads,UUID worker){
        return roads!=null&&roads.all().stream().anyMatch(p->p instanceof RoadProject r&&(r.status()==ProjectStatus.IN_PROGRESS||r.status()==ProjectStatus.AWAITING_MATERIALS)&&r.work().map(w->w.hasWorker(worker)).orElse(false));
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
        if(t.kind()==ConstructionPlan.Kind.FELL_LOG)return new ItemStack(Items.IRON_AXE);
        if(t.kind()==ConstructionPlan.Kind.TRIM_LEAF)return new ItemStack(Items.SHEARS);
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
    private void depot(ServerLevel level,WorkerCamp.Site site,RoadConstruction.Member member,Map<String,Integer> needs,boolean finishing,Runnable save){
        var oldSupply=CampWorld.contents(level,site,false);var oldRecovery=CampWorld.contents(level,site,true);
        var supplies=copy(oldSupply);var recovered=copy(oldRecovery);
        var previousSupply=new TreeMap<>(member.supplies());var previousRecovery=new TreeMap<>(member.recovered());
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
        member.supplies().clear();member.supplies().putAll(carry);member.recovered().clear();member.recovered().putAll(salvage);
        try{save.run();}catch(RuntimeException ex){
            CampWorld.putContents(level,site,false,oldSupply);CampWorld.putContents(level,site,true,oldRecovery);
            member.supplies().clear();member.supplies().putAll(previousSupply);member.recovered().clear();member.recovered().putAll(previousRecovery);throw ex;
        }
    }
    private static boolean markerConflict(ProjectRegistry roads,String dim,BlockPos pos){
        for(var p:roads.all())if(p instanceof RoadProject r)for(var m:r.markers())
            if(m.dimension().equals(dim)&&m.x()==pos.getX()&&m.z()==pos.getZ())return true;
        return false;
    }
    private static boolean featureConflict(ServerLevel level,ProjectRegistry roads,RoadProject road,EmploymentService employment,BlockPos pos){
        if(employment.campReserved(level).test(pos))return true;
        String dim=CampWorld.dimension(level);
        for(var project:roads.all())if(project instanceof RoadProject other&&!other.id().equals(road.id())&&!other.markers().isEmpty()&&other.markers().getFirst().dimension().equals(dim)){
            boolean occupied=other.footprint().map(plan->plan.cells().stream().anyMatch(c->
                c.status()==ConstructionPlan.Status.READY&&c.x()==pos.getX()&&c.z()==pos.getZ()))
                .orElseGet(()->other.route().stream().anyMatch(p->p.x()==pos.getX()&&p.z()==pos.getZ()));
            if(occupied)return true;
        }
        return false;
    }
    private static String validate(ServerLevel level,ProjectRegistry roads,RoadProject road,EmploymentService employment,ConstructionPlan.Cell cell,ConstructionPlan.Task t,BlockPos pos,BlockState current){
        if(current.hasBlockEntity()||current.getBlock() instanceof LightningRodBlock||markerConflict(roads,CampWorld.dimension(level),pos))return "Protected block/marker at "+pos.toShortString();
        if(!id(current).equals(t.expected())&&!id(current).equals(t.result()))return "Terrain changed at "+pos.toShortString()+" (expected "+t.expected()+")";
        var terrain=new PlanningTerrain(level);
        if(t.kind()==ConstructionPlan.Kind.MAINTAIN){
            if(featureConflict(level,roads,road,employment,pos))return "Maintenance overlaps another project or camp";
            if(id(current).equals(t.result()))return null;
            var result=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(t.result())).orElseThrow().defaultBlockState();
            if(!result.canSurvive(level,pos))return "Missing support for road repair";
            if(!t.result().equals("minecraft:torch")&&level.getBlockState(pos.below()).isAir())return "Missing foundation below road repair";
            return null;
        }
        if(cell.material()==RoadMaterial.TREE_WORK){
            if(featureConflict(level,roads,road,employment,pos))return "Tree work overlaps another project or camp";
            if(id(current).equals(t.result()))return null;
            if(t.kind()==ConstructionPlan.Kind.FELL_LOG)
                return terrain.uprightLog(pos.getX(),pos.getY(),pos.getZ())?null:"Tree trunk changed";
            if(t.kind()==ConstructionPlan.Kind.TRIM_LEAF)
                return terrain.naturalLeaf(pos.getX(),pos.getY(),pos.getZ())?null:"Protected leaves";
            var sapling=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(t.result())).orElseThrow().defaultBlockState();
            return current.isAir()&&sapling.canSurvive(level,pos)?null:"Replacement sapling site changed";
        }
        if(t.kind()==ConstructionPlan.Kind.SLAB||t.kind()==ConstructionPlan.Kind.RETAIN_CUT||t.kind()==ConstructionPlan.Kind.RETAIN_FILL){
            if(featureConflict(level,roads,road,employment,pos))return "Grade feature overlaps another project or camp";
            if(t.kind()==ConstructionPlan.Kind.SLAB){
                if(!id(level.getBlockState(pos.below())).equals(cell.material().id))return "Slab needs its planned road surface";
                if(!level.getBlockState(pos.above()).isAir()||!level.getBlockState(pos.above(2)).isAir())return "Slab needs clear headroom";
                if(id(current).equals(t.result())&&(!(current.getBlock() instanceof net.minecraft.world.level.block.SlabBlock)||
                    current.getValue(net.minecraft.world.level.block.SlabBlock.TYPE)!=net.minecraft.world.level.block.state.properties.SlabType.BOTTOM||
                    !current.getFluidState().isEmpty()))return "Existing slab is not a dry bottom slab";
                return null;
            }
            if(t.kind()==ConstructionPlan.Kind.RETAIN_CUT){
                if(!id(current).equals(t.result())&&!terrain.sturdy(pos.getX(),pos.getY(),pos.getZ()))return "Protected retaining face";
                if(!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),net.minecraft.core.Direction.UP))return "Missing retaining face support";
                // Never touch a newly placed protected object above the panel.
                int upper=cell.material()==RoadMaterial.RETAINING_WALL?cell.tasks().getLast().y()+1:cell.y();
                var b=terrain.block(pos.getX(),upper,pos.getZ());
                if(b.kind()==ConstructionPlanner.BlockKind.PROTECTED||b.kind()==ConstructionPlanner.BlockKind.FLUID)return "Retaining face supports a protected object";
                return null;
            }
        }
        if(cell.material()==RoadMaterial.ROAD_LIGHT){
            var reserved=employment.campReserved(level);String dim=CampWorld.dimension(level);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)if(reserved.test(pos.offset(dx,0,dz)))return "Camp too close to planned light";
            for(var project:roads.all())if(project instanceof RoadProject other&&!other.id().equals(road.id())&&!other.markers().isEmpty()&&other.markers().getFirst().dimension().equals(dim)){
                if(other.markers().stream().anyMatch(m->Math.max(Math.abs(m.x()-pos.getX()),Math.abs(m.z()-pos.getZ()))<=1)||
                   other.route().stream().anyMatch(m->Math.max(Math.abs(m.x()-pos.getX()),Math.abs(m.z()-pos.getZ()))<=1)||
                   other.footprint().map(plan->plan.cells().stream().anyMatch(c->Math.max(Math.abs(c.x()-pos.getX()),Math.abs(c.z()-pos.getZ()))<=1)).orElse(false))return "Another road is too close to planned light";
            }
            if(!terrain.sturdy(cell.x(),cell.y()-1,cell.z()))return "Missing lamp foundation";
            for(int y=cell.y();y<=cell.y()+1;y++){
                int h=y;String actual=terrain.block(cell.x(),y,cell.z()).id();
                if(cell.tasks().stream().filter(task->task.y()==h).noneMatch(task->task.expected().equals(actual)||task.result().equals(actual)))return "Light site obstructed";
            }
            if(t.kind()==ConstructionPlan.Kind.CLEAR){
                if(!id(current).equals(t.result())&&terrain.block(pos.getX(),pos.getY(),pos.getZ()).kind()!=ConstructionPlanner.BlockKind.VEGETATION)return "Protected vegetation";
            }else if(t.kind()==ConstructionPlan.Kind.LIGHT_POST){
                if(!level.getBlockState(pos.above()).isAir()&&!level.getBlockState(pos.above()).is(Blocks.TORCH))return "Space above lamp obstructed";
            }else if(t.kind()==ConstructionPlan.Kind.LIGHT_TORCH){
                if(!level.getBlockState(pos.below()).is(Blocks.BIRCH_FENCE)||!Blocks.TORCH.defaultBlockState().canSurvive(level,pos))return "Lamp torch needs its fence support";
            }else return "Invalid light task";
            return null;
        }
        if(featureConflict(level,roads,road,employment,pos))return "Road task overlaps another project or camp";
        var kind=terrain.block(pos.getX(),pos.getY(),pos.getZ()).kind();
        if(!id(current).equals(t.result())){
            if(t.kind()==ConstructionPlan.Kind.CLEAR&&kind!=ConstructionPlanner.BlockKind.VEGETATION)return "Protected vegetation";
            if((t.kind()==ConstructionPlan.Kind.CUT||t.kind()==ConstructionPlan.Kind.REPLACE||t.kind()==ConstructionPlan.Kind.CONVERT)&&kind!=ConstructionPlanner.BlockKind.NATURAL)return "Protected ground";
            if((t.kind()==ConstructionPlan.Kind.FILL||t.kind()==ConstructionPlan.Kind.RETAIN_FILL)&&kind!=ConstructionPlanner.BlockKind.AIR)return "Blocked fill";
        }
        // Recheck new headroom and supports; never undermine a newly placed structure.
        for(int y=cell.y();y<=cell.y()+1;y++){
            var b=terrain.block(cell.x(),y,cell.z());
            if(b.kind()==ConstructionPlanner.BlockKind.PROTECTED||b.kind()==ConstructionPlanner.BlockKind.FLUID||((t.kind()==ConstructionPlan.Kind.REPLACE||t.kind()==ConstructionPlan.Kind.CONVERT)&&b.kind()!=ConstructionPlanner.BlockKind.AIR))return "New obstruction at "+cell.x()+", "+y+", "+cell.z();
        }
        if((t.kind()==ConstructionPlan.Kind.FILL||t.kind()==ConstructionPlan.Kind.RETAIN_FILL)&&!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),net.minecraft.core.Direction.UP))return "Missing support under fill";
        if(t.kind()==ConstructionPlan.Kind.CUT){
            var b=terrain.block(pos.getX(),pos.getY()+1,pos.getZ());
            if(b.kind()==ConstructionPlanner.BlockKind.PROTECTED&&!b.id().endsWith("_leaves"))return "Protected object above excavation";
        }
        return null;
    }
    private static boolean readyTask(ServerLevel level,RoadConstruction.Member member,ConstructionPlan.Task task){
        if(task.supply().isEmpty()||member.available(task.supply())>0)return true;
        var pos=new BlockPos(task.x(),task.y(),task.z());
        return loaded(level,pos)&&id(level.getBlockState(pos)).equals(task.result());
    }
    private void execute(RoadProject road,RoadConstruction work,RoadConstruction.Member member,int cellIndex,ConstructionPlan.Cell cell,ConstructionPlan.Task task,ServerLevel level,Villager v,ProjectRegistry roads,EmploymentService employment,Runnable save){
        if(member.claim()!=cellIndex||work.claimedByOther(member,cellIndex))throw new IllegalStateException("Lost work claim");
        var pos=new BlockPos(task.x(),task.y(),task.z());
        if(!loaded(level,pos)){WorkerTravel.hold(level,pos);member.note("Loading work section");return;}
        var current=level.getBlockState(pos);String problem=validate(level,roads,road,employment,cell,task,pos,current);
        if(problem!=null){member.note(problem);halt(road,work,problem,save);clearTool(v);return;}
        if(id(current).equals(task.result())){work.advance(cellIndex);if(work.done(cellIndex)==cell.tasks().size())work.release(member);save.run();return;}
        var workPos=task.kind().clearingTree()?new BlockPos(cell.x(),cell.y(),cell.z()):pos;
        if(!near(v,workPos,3.5)){move(v,approach(level,v,workPos));member.note("Traveling to work at "+pos.toShortString());return;}
        if(!task.supply().isEmpty()&&member.available(task.supply())==0)return;
        var result=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(task.result())).orElseThrow().defaultBlockState();
        if(task.kind()==ConstructionPlan.Kind.SLAB)result=result.setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.BOTTOM);
        if(result.hasBlockEntity()){halt(road,work,"Unexpected block entity in plan",save);return;}
        if(!result.isAir()&&!result.getCollisionShape(level,pos).isEmpty()&&
            !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,result.getCollisionShape(level,pos).bounds().move(pos)).isEmpty()){
            move(v,approach(level,v,pos));member.note("Waiting for space to place block");return;
        }
        var tool=tool(task);
        var drops=new TreeMap<String,Integer>();
        if(task.kind()==ConstructionPlan.Kind.CUT||task.kind()==ConstructionPlan.Kind.REPLACE||task.kind()==ConstructionPlan.Kind.CLEAR||task.kind()==ConstructionPlan.Kind.RETAIN_CUT||task.kind().clearingTree()||task.kind()==ConstructionPlan.Kind.MAINTAIN&&!current.isAir()){
            for(var stack:Block.getDrops(current,level,pos,null,v,tool)){
                if(stack.isEmpty())continue;
                if(!plain(stack)){halt(road,work,"Recovered item has unsupported custom data; clear this block manually",save);return;}
                drops.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
            }
        }
        var prevSupply=new TreeMap<>(member.supplies());var prevRecovery=new TreeMap<>(member.recovered());int prev=work.done(cellIndex);
        int flags=(cell.material()==RoadMaterial.ROAD_LIGHT||task.kind().clearingTree()||task.kind()==ConstructionPlan.Kind.MAINTAIN)?Block.UPDATE_ALL:FLAGS;
        boolean changed=level.setBlock(pos,result,flags);
        if((!changed&&!level.getBlockState(pos).equals(result))||!id(level.getBlockState(pos)).equals(task.result())){
            level.setBlock(pos,current,flags);halt(road,work,"Block placement failed",save);return;
        }
        member.consume(task.supply());drops.forEach((k,n)->member.recovered().merge(k,n,Integer::sum));work.advance(cellIndex);if(work.done(cellIndex)==cell.tasks().size())work.release(member);
        String activity=switch(task.kind()){
            case FELL_LOG -> "Felling tree at ";
            case TRIM_LEAF -> "Clearing branches at ";
            case PLANT_SAPLING -> "Planting replacement at ";
            case MAINTAIN -> "Maintaining road at ";
            default -> "Building at ";
        };
        member.note(activity+pos.toShortString());
        try{save.run();}catch(RuntimeException ex){
            level.setBlock(pos,current,flags);work.restoreDone(cellIndex,prev);work.claim(member,cellIndex);
            member.supplies().clear();member.supplies().putAll(prevSupply);member.recovered().clear();member.recovered().putAll(prevRecovery);throw ex;
        }
        WorkerTravel.stop(v);v.getNavigation().stop();v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        v.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,new net.minecraft.world.phys.Vec3(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5));
        swing(v,tool);
    }
    private enum Shift { ACTIVE, WAIT, UNAVAILABLE, FINISHED }
    private static void releaseClaim(RoadConstruction work,RoadConstruction.Member member,Runnable save){
        if(member.claim()>=0){work.release(member);save.run();}
    }
    private static void status(RoadProject road,RoadConstruction work,ProjectStatus target,String message,Runnable save){
        boolean changed=road.status()!=target||!work.note().equals(message);
        if(road.status()!=target){
            if(target==ProjectStatus.IN_PROGRESS)road.continueConstruction();
            else if(target==ProjectStatus.AWAITING_MATERIALS)road.waitForMaterials();
            else if(target==ProjectStatus.BLOCKED)road.blockConstruction();
        }
        work.note(message);if(changed)save.run();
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
    private static boolean viable(EmploymentService employment,RoadConstruction.Member m){
        var worker=employment.worker(m.worker());var camp=employment.campFor(m.worker());
        return worker!=null&&!worker.deceased()&&camp!=null&&camp.site()!=null;
    }
    private void advance(MinecraftServer server,RoadProject road,ProjectRegistry roads,EmploymentService employment,Predicate<UUID> busy,Runnable save){
        var work=road.work().orElseThrow();var plan=road.constructionPlan().orElseThrow();var sections=layout(road);
        var crew=work.members();
        var viable=crew.stream().filter(m->viable(employment,m)).toList();
        for(var member:crew)if(!viable.contains(member)){
            releaseClaim(work,member,save);member.note("Unavailable — replace or remove worker");
            var record=employment.worker(member.worker());
            // Job cargo is virtual and remains in the saved road. If a worker
            // dies, hand their remaining cargo to another member exactly once.
            if((record==null||record.deceased())&&member.carried()>0&&!viable.isEmpty()){
                work.handoff(member,viable.getFirst());save.run();
            }
        }
        if(viable.isEmpty()){
            if(sections.current(plan,work)==sections.sections().size()&&work.carried()==0){finish(server,road,work,save);return;}
            status(road,work,ProjectStatus.BLOCKED,"No available crew — replace a worker",save);return;
        }
        int active=0,waiting=0,unavailable=crew.size()-viable.size();
        for(var member:viable){
            var shift=advanceMember(server,road,work,member,plan,sections,roads,employment,busy,viable.size(),save);
            if(road.status()==ProjectStatus.BLOCKED)return; // terrain checks stop the paid road safely
            switch(shift){case ACTIVE -> active++;case WAIT -> waiting++;case UNAVAILABLE -> unavailable++;case FINISHED -> {}}
        }
        if(sections.current(plan,work)==sections.sections().size()&&work.carried()==0){finish(server,road,work,save);return;}
        if(active>0)status(road,work,ProjectStatus.IN_PROGRESS,active+" working / traveling | "+waiting+" waiting | "+unavailable+" unavailable",save);
        else if(unavailable>0&&waiting==0)status(road,work,ProjectStatus.BLOCKED,"Crew unavailable; repair camp or replace worker",save);
        else status(road,work,ProjectStatus.AWAITING_MATERIALS,"All available workers waiting — add supplies or check crew status",save);
    }
    private void finish(MinecraftServer server,RoadProject road,RoadConstruction work,Runnable save){
        boolean maintenance=road.maintaining();
        road.continueConstruction();road.complete();work.note("Construction complete");
        if(maintenance)road.closeMaintenance();
        save.run();
        var owner=server.getPlayerList().getPlayer(road.owner());if(owner!=null)owner.sendSystemMessage(Component.literal((maintenance?"Road maintenance complete: ":"Road complete: ")+road.name()));
    }
    private Shift advanceMember(MinecraftServer server,RoadProject road,RoadConstruction work,RoadConstruction.Member member,ConstructionPlan plan,WorkSections sections,ProjectRegistry roads,EmploymentService employment,Predicate<UUID> busy,int count,Runnable save){
        var worker=employment.worker(member.worker());var camp=employment.campFor(member.worker());
        if(employment.travelling(member.worker())){member.note("Camp relocation in progress");return Shift.ACTIVE;}
        var site=camp.site();var dim=road.markers().getFirst().dimension();
        var level=java.util.stream.StreamSupport.stream(server.getAllLevels().spliterator(),false).filter(l->CampWorld.dimension(l).equals(dim)).findFirst().orElse(null);
        if(level==null||!dim.equals(site.dimension())){releaseClaim(work,member,save);member.note("Camp and road must be in same dimension");return Shift.UNAVAILABLE;}
        var entity=level.getEntityInAnyDimension(worker.entity());
        if(!(entity instanceof Villager v)||v.level()!=level||!v.isAlive()){
            var loc=worker.lastLocation();if(loc!=null&&dim.equals(loc.dimension()))WorkerTravel.hold(level,CampWorld.origin(loc));
            releaseClaim(work,member,save);member.note("Waiting for worker to load");return Shift.ACTIVE;
        }
        WorkerTravel.hold(level,v.blockPosition());WorkerTravel.hold(level,CampWorld.fire(site));
        employment.maintainWorker(worker,v,level,site);
        if(!level.hasChunkAt(CampWorld.fire(site))){member.note("Loading camp");return Shift.ACTIVE;}
        if(!CampWorld.intact(level,site)){releaseClaim(work,member,save);member.note("Camp depot damaged; repair and resume");clearTool(v);return Shift.UNAVAILABLE;}
        if(v.isOnFire()||v.getLastHurtByMob()!=null){releaseClaim(work,member,save);clearTool(v);member.note("Responding to danger");return Shift.ACTIVE;}
        boolean daytime=settings.working(level.getOverworldClockTime());
        if(!daytime){
            releaseClaim(work,member,save);var bed=CampWorld.bed(site,worker.placement());clearTool(v);
            if(!v.isSleeping()){
                if(near(v,bed,1.5)&&level.getBlockState(bed).getBlock() instanceof BedBlock&&!level.getBlockState(bed).getValue(BedBlock.OCCUPIED)){
                    WorkerTravel.stop(v);v.getNavigation().stop();v.startSleeping(bed);
                }else move(v,bed);
            }
            member.note("Off duty — returning to camp for the night");return Shift.ACTIVE;
        }
        if(v.isSleeping())v.stopSleeping();
        boolean finishing=sections.current(plan,work)==sections.sections().size();
        if(finishing&&member.carried()==0){releaseClaim(work,member,save);member.note("Finished");clearTool(v);WorkerTravel.stop(v);v.getNavigation().stop();return Shift.FINISHED;}
        boolean clearing=WorkSections.hasTreeClearing(plan,work);
        java.util.function.Predicate<ConstructionPlan.Task> ready=t->(!clearing||t.kind().clearingTree())&&readyTask(level,member,t);
        int cellIndex=sections.pick(plan,work,member,ready);
        if(finishing||member.depot()||cellIndex<0||member.carried()>settings.carryLimit()+32||member.recovered().values().stream().mapToInt(Integer::intValue).sum()>=settings.carryLimit()/2){
            releaseClaim(work,member,save);
            var chest=CampWorld.chest(site,false);
            if(!near(v,chest,3)){move(v,approach(level,v,chest));member.note(finishing?"Returning unused and recovered materials":"Collecting supplies at camp");return Shift.ACTIVE;}
            clearTool(v);
            var needs=WorkSections.needs(plan,work,sections.allCells());
            // Divide desired stock among crew so the first visitor cannot
            // monopolize all material for a small road. Actual chest debits
            // are sequential on the server thread.
            if(count>1)needs.replaceAll((id,n)->(n+count-1)/count);
            depot(level,site,member,needs,finishing,save);
            if(finishing){
                if(member.carried()>0){member.note("Make space in camp chests for remaining cargo");return Shift.WAIT;}
                member.note("Finished");return Shift.FINISHED;
            }
            cellIndex=sections.pick(plan,work,member,ready);
            if(cellIndex<0){member.note("Waiting for supplies or another worker's claim");return Shift.WAIT;}
            if(member.carried()>=settings.carryLimit()&&member.recovered().values().stream().mapToInt(Integer::intValue).sum()>=settings.carryLimit()/2){
                member.note("Make room in recovered materials chest");return Shift.WAIT;
            }
            member.depot(false);save.run();
        }
        if(member.claim()!=cellIndex){work.claim(member,cellIndex);save.run();}
        int section=sections.sectionOf(cellIndex);var cell=plan.cells().get(cellIndex);
        if(member.relocationChecked()!=section){
            var next=new BlockPos(cell.x(),cell.y(),cell.z());
            WorkerTravel.hold(level,next);
            if(!level.hasChunkAt(next)){member.note("Loading next section");return Shift.ACTIVE;}
            boolean shouldMove=camp.autoRelocate()&&CampWorld.fire(site).distSqr(next)>=(double)settings.relocationDistance()*settings.relocationDistance();
            // A shared camp only relocates if every other active builder
            // based there also has a far-away claim; unrelated work still vetoes.
            boolean crewReady=work.members().stream().filter(m->m!=member&&viable(employment,m)&&camp.id().equals(employment.campFor(m.worker()).id())).allMatch(m->{
                if(m.claim()<0)return false;var c=plan.cells().get(m.claim());
                return CampWorld.fire(site).distSqr(new BlockPos(c.x(),c.y(),c.z()))>=(double)settings.relocationDistance()*settings.relocationDistance();
            });
            boolean relocated=shouldMove&&crewReady&&employment.autoMove(worker,level,next,roads,id->busy.test(id)&&!work.hasWorker(id),settings.relocationDistance());
            member.relocationChecked(section);save.run();
            if(relocated){member.note("Relocating camp to next section");return Shift.ACTIVE;}
            if(shouldMove&&!relocated){
                var owner=server.getPlayerList().getPlayer(road.owner());if(owner!=null)owner.sendSystemMessage(Component.literal("Retaining camp for "+road.name()+" (other workers or no safe relocation site)."));
            }
        }
        int n=work.done(cellIndex);if(n<cell.tasks().size()){
            execute(road,work,member,cellIndex,cell,cell.tasks().get(n),level,v,roads,employment,save);return Shift.ACTIVE;
        }
        releaseClaim(work,member,save);return Shift.ACTIVE;
    }
    void returnCargo(ServerPlayer p,RoadConstruction work){
        for(var member:work.members())for(var cargo:List.of(member.supplies(),member.recovered())){
            for(var e:cargo.entrySet()){
                int rem=e.getValue();while(rem>0){var stack=item(e.getKey(),1);int count=Math.min(rem,stack.getMaxStackSize());stack.setCount(count);p.getInventory().placeItemBackInInventory(stack);rem-=count;}
            }
            cargo.clear();
        }
    }
}
