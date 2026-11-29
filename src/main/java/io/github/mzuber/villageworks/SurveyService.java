package io.github.mzuber.villageworks;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.road.*;
import net.minecraft.commands.CommandSourceStack;
import static net.minecraft.commands.Commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import java.util.*;
import java.io.IOException;

final class SurveyService {
    private ProjectRegistry registry;
    private RoadStore store;
    private final Map<UUID, UUID> selected = new HashMap<>();
    private final Map<UUID, RoadMarker> clicked = new HashMap<>();
    private record OrderOffer(UUID token,UUID road,List<RoadMarker> markers) {}
    private final Map<UUID,OrderOffer> orderOffers=new HashMap<>();
    private final MarkerLabels labels=new MarkerLabels();
    private final Map<UUID, RoadMarker> pending = new HashMap<>();
    private final Map<UUID, SurveyJob> jobs = new HashMap<>();
    private record SurveyOffer(Villager villager, UUID roadId) {}
    private final Map<UUID, SurveyOffer> surveyOffers = new HashMap<>();
    private final Set<UUID> preview = new HashSet<>();
    private int ticks;
    private static final class SurveyJob extends AbstractJob {
        final RoadProject road;
        final Villager villager;
        final List<RoadPlanner.Point> route;
        final int index, elapsed;
        SurveyJob(RoadProject road, Villager villager, List<RoadPlanner.Point> route,int index,int elapsed) {
            super(road.id(),villager.getUUID());
            this.road=road; this.villager=villager; this.route=List.copyOf(route); this.index=index; this.elapsed=elapsed;
        }
    }
    void load(MinecraftServer server) {
        store = new RoadStore(server.getWorldPath(LevelResource.ROOT).resolve("villageworks/roads.dat"));
        try { registry = store.load(); } catch (IOException | RuntimeException e) {
            registry = null; System.err.println("Village Works disabled: " + e);
        }
    }
    void stop(MinecraftServer server) {
        for (var job : jobs.values()) releaseWorker(job.villager);
        labels.clear(server); clicked.clear(); orderOffers.clear(); jobs.clear(); surveyOffers.clear(); selected.clear(); pending.clear(); preview.clear(); registry = null;
    }
    private void save() {
        try { store.save(registry); } catch (IOException e) {
            registry = null;
            throw new IllegalStateException("Road storage failed; Village Works disabled until restart", e);
        }
    }
    private static void message(ServerPlayer p, String s) { p.sendSystemMessage(Component.literal(s)); }
    private static void button(ServerPlayer p, String label, String command) {
        p.sendSystemMessage(Component.literal(label).withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand(command))));
    }
    private void select(ServerPlayer p,UUID id) {
        if(!Objects.equals(selected.put(p.getUUID(),id),id)) {
            preview.remove(p.getUUID()); surveyOffers.remove(p.getUUID()); clicked.remove(p.getUUID()); orderOffers.remove(p.getUUID());
        }
    }
    private RoadProject active(ServerPlayer p) {
        return registry.find(selected.get(p.getUUID())).filter(r -> r.owner().equals(p.getUUID()))
            .map(r -> (RoadProject)r).orElseThrow(() -> new IllegalStateException("Select a road first: /vw list"));
    }
    private static RoadMarker marker(Level l, BlockPos pos) {
        return new RoadMarker(l.dimension().identifier().toString(),pos.getX(),pos.getY(),pos.getZ());
    }
    private static BlockPos pos(RoadMarker m) { return new BlockPos(m.x(),m.y(),m.z()); }
    private Optional<RoadProject> at(RoadMarker marker) {
        return registry.all().stream().map(r -> (RoadProject)r).filter(r -> r.markers().contains(marker)).findFirst();
    }
    InteractionResult useBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer p) || hand != InteractionHand.MAIN_HAND || registry == null
            || !(level.getBlockState(hit.getBlockPos()).getBlock() instanceof LightningRodBlock)) return InteractionResult.PASS;
        var m = marker(level, hit.getBlockPos());
        var road = at(m);
        if (road.isPresent()) {
            if (!road.get().owner().equals(p.getUUID())) { message(p,"This marker belongs to another player."); return InteractionResult.SUCCESS_SERVER; }
            select(p,road.get().id()); clicked.put(p.getUUID(),m); show(p,road.get()); return InteractionResult.SUCCESS_SERVER;
        }
        if (!p.getMainHandItem().is(Items.NAME_TAG)) return InteractionResult.PASS;
        pending.put(p.getUUID(),m);
        newMarkerMenu(p);
        return InteractionResult.SUCCESS_SERVER;
    }
    void commands(CommandDispatcher<CommandSourceStack> d) {
        d.register(literal("vw")
            .executes(c -> run(c.getSource(),this::list))
            .then(literal("list").executes(c -> run(c.getSource(),this::list)))
            .then(literal("marker").executes(c -> run(c.getSource(),this::newMarkerMenu)))
            .then(literal("reorder").executes(c -> run(c.getSource(),this::openOrder)))
            .then(literal("applyorder").then(argument("token",StringArgumentType.word()).then(argument("order",StringArgumentType.greedyString())
                .executes(c -> run(c.getSource(),p -> applyOrder(p,UUID.fromString(StringArgumentType.getString(c,"token")),StringArgumentType.getString(c,"order")))))))
            .then(literal("details").executes(c -> run(c.getSource(),p -> show(p,active(p)))))
            .then(literal("create").then(argument("name",StringArgumentType.greedyString()).executes(c -> run(c.getSource(),p -> create(p,StringArgumentType.getString(c,"name"))))))
            .then(literal("select").then(argument("id",StringArgumentType.word()).executes(c -> run(c.getSource(),p -> {
                var road = registry.find(UUID.fromString(StringArgumentType.getString(c,"id"))).filter(r -> r.owner().equals(p.getUUID())).orElseThrow();
                select(p,road.id()); show(p,(RoadProject)road);
            }))))
            .then(literal("append").executes(c -> run(c.getSource(),p -> insert(p,active(p).markers().size()+1))))
            .then(literal("insert").then(argument("position",IntegerArgumentType.integer(1,256)).executes(c -> run(c.getSource(),p -> insert(p,IntegerArgumentType.getInteger(c,"position"))))))
            .then(literal("remove").then(argument("position",IntegerArgumentType.integer(1,256)).executes(c -> run(c.getSource(),p -> {
                var road=active(p); road.removeMarker(IntegerArgumentType.getInteger(c,"position")); save(); show(p,road);
            }))))
            .then(literal("move").then(argument("from",IntegerArgumentType.integer(1,256)).then(argument("to",IntegerArgumentType.integer(1,256)).executes(c -> run(c.getSource(),p -> {
                var road=active(p); road.moveMarker(IntegerArgumentType.getInteger(c,"from"),IntegerArgumentType.getInteger(c,"to")); save(); show(p,road);
            })))))
            .then(literal("survey").executes(c -> run(c.getSource(),p -> {
                var offer=surveyOffers.get(p.getUUID());
                if(offer==null || !offer.roadId.equals(active(p).id())) throw new IllegalStateException("Select the offered road and talk to the villager again.");
                var v=offer.villager;
                if(v==null || !v.isAlive() || v.level()!=p.level() || p.distanceToSqr(v)>36 ||
                    v.isBaby() || !v.getVillagerData().profession().is(VillagerProfession.NONE))
                    throw new IllegalStateException("Talk to a nearby unemployed villager first.");
                commission(p,v); surveyOffers.remove(p.getUUID());
            })))
            .then(literal("preview").executes(c -> run(c.getSource(),p -> {
                var road=active(p); if(road.status()!=ProjectStatus.READY) throw new IllegalStateException("No current survey");
                if(!preview.add(p.getUUID())) { preview.remove(p.getUUID()); message(p,"Preview off"); } else message(p,"Preview on. Green = surveyed route; red = terrain changed or obstructed.");
            }))));
    }
    private int run(CommandSourceStack source, java.util.function.Consumer<ServerPlayer> action) {
        var p=source.getPlayer(); if(p==null) return 0;
        if(registry==null) { message(p,"Village Works storage unavailable."); return 0; }
        try { action.accept(p); return 1; } catch(RuntimeException e) { message(p,"Village Works: "+(e.getMessage()==null?"Invalid selection":e.getMessage())); return 0; }
    }
    private void list(ServerPlayer p) {
        var buttons=new ArrayList<ActionButton>();
        for(var r:registry.ownedBy(p.getUUID())) buttons.add(SurveyDialogs.button(r.name()+" — "+r.status(),"/vw select "+r.id()));
        if(pending.containsKey(p.getUUID())) buttons.add(SurveyDialogs.button("Register marker","/vw marker"));
        SurveyDialogs.open(p,"Village Works","Select a road project, or register a lightning rod with a name tag.",List.of(),buttons);
    }
    private void newMarkerMenu(ServerPlayer p) {
        var m=checkedPending(p);
        var buttons=new ArrayList<ActionButton>();
        buttons.add(SurveyDialogs.template("Create road","/vw create $(name)"));
        if(selected.containsKey(p.getUUID())) buttons.add(SurveyDialogs.button("Append to selected road","/vw append"));
        buttons.add(SurveyDialogs.button("Existing projects","/vw list"));
        SurveyDialogs.open(p,"Register road marker","Marker at "+m.x()+", "+m.y()+", "+m.z()+
            ". Create a road or select an existing project to insert this marker.",
            List.of(SurveyDialogs.text("name","Road name","",80)),buttons);
    }
    private void show(ServerPlayer p,RoadProject road) {
        var body=new StringBuilder(road.status()+" | "+feeLabel(p,road)+"\n");
        var clickedMarker=clicked.get(p.getUUID());
        int clickedIndex=clickedMarker==null?-1:road.markers().indexOf(clickedMarker);
        if(clickedIndex>=0) body.append("You clicked waypoint ").append(clickedIndex+1).append("\n");
        for(int i=0;i<road.markers().size();i++) {
            var m=road.markers().get(i); body.append(i+1).append(i==clickedIndex?" [clicked]: ":": ").append(m.x()).append(", ").append(m.y()).append(", ").append(m.z()).append("\n");
        }
        var buttons=new ArrayList<ActionButton>();
        var inputs=new ArrayList<net.minecraft.server.dialog.Input>();
        if(road.status()==ProjectStatus.READY) {
            body.append("Route length: ").append(String.format(Locale.ROOT,"%.1f",RoadPlanner.length(road.route()))).append(" blocks.\n");
            buttons.add(SurveyDialogs.button(preview.contains(p.getUUID())?"Hide preview":"Show preview","/vw preview"));
        } else body.append("Talk to an adult unemployed villager to commission a survey.");
        if(road.status()==ProjectStatus.READY || road.status()==ProjectStatus.PLANNING) {
            if(pending.containsKey(p.getUUID())) {
                buttons.add(SurveyDialogs.button("Append marker","/vw append"));
                inputs.add(SurveyDialogs.text("insert","Insert at position","1",3));
                buttons.add(SurveyDialogs.template("Insert marker","/vw insert $(insert)"));
            }
            if(!road.markers().isEmpty()) {
                buttons.add(SurveyDialogs.button("Reorder waypoints","/vw reorder"));
                if(clickedIndex>=0) buttons.add(SurveyDialogs.button("Remove waypoint "+(clickedIndex+1),"/vw remove "+(clickedIndex+1)));
                else {
                    inputs.add(SurveyDialogs.text("remove","Waypoint to remove","1",3));
                    buttons.add(SurveyDialogs.template("Remove waypoint","/vw remove $(remove)"));
                }
            }
        }
        buttons.add(SurveyDialogs.button("All roads","/vw list"));
        SurveyDialogs.open(p,road.name(),body.toString(),inputs,buttons);
    }
    private void openOrder(ServerPlayer p) {
        var road=active(p);
        if(road.status()!=ProjectStatus.READY && road.status()!=ProjectStatus.PLANNING) throw new IllegalStateException("Road is busy");
        if(!net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,WaypointPayload.TYPE)) {
            var buttons=new ArrayList<ActionButton>();
            for(int i=1;i<=road.markers().size();i++){
                if(i>1)buttons.add(SurveyDialogs.button("Waypoint "+i+" up","/vw move "+i+" "+(i-1)));
                if(i<road.markers().size())buttons.add(SurveyDialogs.button("Waypoint "+i+" down","/vw move "+i+" "+(i+1)));
            }
            buttons.add(SurveyDialogs.button("Back","/vw details"));
            SurveyDialogs.open(p,"Reorder "+road.name(),"Install Village Works on your client for drag and drop. Use up/down here.",List.of(),buttons);
            return;
        }
        var snapshot=road.markers(); var token=UUID.randomUUID();
        orderOffers.put(p.getUUID(),new OrderOffer(token,road.id(),snapshot));
        var selectedMarker=clicked.get(p.getUUID());
        int index=selectedMarker==null?-1:snapshot.indexOf(selectedMarker);
        var rows=snapshot.stream().map(m->m.x()+", "+m.y()+", "+m.z()).toList();
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new WaypointPayload(token,road.name(),rows,index));
    }
    private void applyOrder(ServerPlayer p,UUID token,String csv) {
        var offer=orderOffers.remove(p.getUUID()); var road=active(p);
        if(offer==null||!offer.token.equals(token)||!offer.road.equals(road.id())||csv.length()>1024)
            throw new IllegalStateException("Reopen the waypoint list.");
        var order=Arrays.stream(csv.split(",",-1)).map(Integer::parseInt).toList();
        road.reorderMarkers(offer.markers,order); save(); show(p,road);
    }
    private static String feeLabel(ServerPlayer p,RoadProject road) {
        return road.surveyFee()==0 ? "Free resurvey" : p.isCreative() ? "Survey: free in Creative" : "Survey: 3 emeralds";
    }
    private RoadMarker checkedPending(ServerPlayer p) {
        var m=pending.get(p.getUUID());
        if(m==null || !m.dimension().equals(p.level().dimension().identifier().toString())
            || p.distanceToSqr(m.x()+.5,m.y()+.5,m.z()+.5)>36
            || !(p.level().getBlockState(pos(m)).getBlock() instanceof LightningRodBlock)
            || !p.getMainHandItem().is(Items.NAME_TAG) || at(m).isPresent())
            throw new IllegalStateException("Right-click an unregistered rod with a name tag first and stay nearby.");
        return m;
    }
    private void consumeTag(ServerPlayer p) { if(!p.isCreative()) p.getMainHandItem().shrink(1); pending.remove(p.getUUID()); }
    private void create(ServerPlayer p,String name) {
        if(name.length()>80 || registry.all().size()>=10000) throw new IllegalArgumentException("Project limit");
        var marker=checkedPending(p);
        var road=new RoadProject(UUID.randomUUID(),p.getUUID(),name);
        road.insertMarker(1,marker); registry.register(road); save(); consumeTag(p);
        select(p,road.id()); clicked.put(p.getUUID(),marker); show(p,road);
    }
    private void insert(ServerPlayer p,int index) {
        var road=active(p); if(road.markers().size()>=256) throw new IllegalStateException("Marker limit");
        var marker=checkedPending(p); road.insertMarker(index,marker); save(); consumeTag(p); clicked.put(p.getUUID(),marker); show(p,road);
    }
    InteractionResult useEntity(Player player,Level level,InteractionHand hand,Entity entity,EntityHitResult hit) {
        if(!(player instanceof ServerPlayer p) || hand!=InteractionHand.MAIN_HAND || registry==null
            || !p.getMainHandItem().isEmpty() || !(entity instanceof Villager v)
            || v.isBaby() || !v.getVillagerData().profession().is(VillagerProfession.NONE)
            || !selected.containsKey(p.getUUID())) return InteractionResult.PASS;
        var road=active(p);
        surveyOffers.put(p.getUUID(),new SurveyOffer(v,road.id()));
        SurveyDialogs.open(p,"Commission survey",road.name()+" — "+feeLabel(p,road),List.of(),List.of(SurveyDialogs.button("Commission survey","/vw survey")));
        return InteractionResult.SUCCESS_SERVER;
    }
    private void commission(ServerPlayer p,Villager v) {
        var road=active(p);
        if(road.status()!=ProjectStatus.PLANNING && road.status()!=ProjectStatus.READY) throw new IllegalStateException("Road is busy");
        if(road.markers().size()<2 || jobs.values().stream().anyMatch(j -> j.villager==v)) throw new IllegalStateException("Need two markers and an available worker");
        if(road.markers().stream().anyMatch(m -> !m.dimension().equals(p.level().dimension().identifier().toString()) ||
             !p.level().hasChunkAt(pos(m)) || !(p.level().getBlockState(pos(m)).getBlock() instanceof LightningRodBlock)))
            throw new IllegalStateException("All markers must exist in loaded chunks in this dimension");
        int fee=road.surveyFee(), total=0;
        var inv=p.getInventory();
        for(int i=0;i<36;i++) if(inv.getItem(i).is(Items.EMERALD)) total+=inv.getItem(i).getCount();
        if(total<fee && !p.isCreative()) throw new IllegalStateException("Survey costs "+fee+" emeralds");
        var route=new RoadPlanner().plan(road.markers(),(x,z)->surface(p.level(),x,z)).orElseThrow(()->new IllegalStateException("No walkable route in loaded terrain; adjust markers or load nearby chunks."));
        var first=route.getFirst();
        if(v.distanceToSqr(first.x()+.5,first.y(),first.z()+.5)>64*64) throw new IllegalStateException("Bring a villager within 64 blocks of the first marker.");
        // Take a snapshot of touched slots so a synchronous storage failure refunds payment.
        var before=new HashMap<Integer,net.minecraft.world.item.ItemStack>();
        if(!p.isCreative()) for(int i=0;i<36 && fee>0;i++) {
            var stack=inv.getItem(i);
            if(stack.is(Items.EMERALD)) {
                before.put(i,stack.copy()); int n=Math.min(fee,stack.getCount()); stack.shrink(n); fee-=n;
            }
        }
        try { road.beginSurvey(); save(); } catch(RuntimeException e) {
            before.forEach(inv::setItem); inv.setChanged(); throw e;
        }
        inv.setChanged();
        jobs.put(road.id(),new SurveyJob(road,v,route,0,0));
        message(p,"Survey commissioned"+(p.isCreative()?" (Creative: no emeralds consumed)":"")+". Worker is checking the route.");
    }
    private RoadPlanner.Surface surface(ServerLevel level,int x,int z) {
        if(!level.hasChunk(x>>4,z>>4)) return null;
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
        var pos=new BlockPos(x,y,z);
        var ground=level.getBlockState(pos.below());
        if(ground.getBlock() instanceof LightningRodBlock) { pos=pos.below(); y--; ground=level.getBlockState(pos.below()); }
        if(!ground.getFluidState().isEmpty() ||
            !(ground.is(Blocks.GRASS_BLOCK)||ground.is(Blocks.DIRT)||ground.is(Blocks.COARSE_DIRT)||ground.is(Blocks.DIRT_PATH)||ground.is(Blocks.PODZOL)||ground.is(Blocks.SAND)||ground.is(Blocks.GRAVEL)||ground.is(Blocks.PACKED_MUD))) return null;
        var feet = level.getBlockState(pos);
        var head = level.getBlockState(pos.above());
        if(!(feet.isAir() || feet.getBlock() instanceof LightningRodBlock ||
                feet.is(Blocks.SHORT_GRASS) || feet.is(Blocks.TALL_GRASS) || feet.is(Blocks.FERN))
                || !(head.isAir() || head.is(Blocks.TALL_GRASS))) return null;
        return new RoadPlanner.Surface(y,ground.is(Blocks.DIRT_PATH)?1:2);
    }
    private static void releaseWorker(Villager v) {
        v.getNavigation().stop(); v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }
    void tick(MinecraftServer server) {
        if(registry==null || ++ticks%20!=0) return;
        clicked.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        orderOffers.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        labels.update(server,registry);
        pending.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        selected.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        surveyOffers.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        preview.removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        for(var id:List.copyOf(jobs.keySet())) {
            var j=jobs.get(id); var v=j.villager; var point=j.route.get(j.index);
            if(!v.isAlive() || v.isRemoved() || j.elapsed>=1200 || !v.getVillagerData().profession().is(VillagerProfession.NONE)) {
                releaseWorker(v); j.road.finishSurvey(false); jobs.remove(id); save();
                var owner=server.getPlayerList().getPlayer(j.road.owner()); if(owner!=null) message(owner,"Survey interrupted; retry for free."); continue;
            }
            int index=j.index;
            if(v.distanceToSqr(point.x()+.5,point.y(),point.z()+.5)<2.25) {
                if(index==j.route.size()-1) {
                    releaseWorker(v);j.road.publishSurvey(j.route); jobs.remove(id);save();
                    var owner=server.getPlayerList().getPlayer(j.road.owner()); if(owner!=null) {message(owner,"Survey complete: "+j.road.name());button(owner,"[View road]","/vw select "+j.road.id());} continue;
                }
                index=Math.min(index+2,j.route.size()-1);
            }
            point=j.route.get(index);
            if(!v.isSleeping() && !v.isOnFire() && v.getLastHurtByMob()==null) {
                v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(new BlockPos(point.x(),point.y(),point.z()),.65f,1));
                v.getNavigation().moveTo(point.x()+.5,point.y(),point.z()+.5,.65);
            }
            jobs.put(id,new SurveyJob(j.road,v,j.route,index,j.elapsed+1));
        }
        for(var p:server.getPlayerList().getPlayers()) if(preview.contains(p.getUUID())) {
            var road=registry.find(selected.get(p.getUUID())).map(r->(RoadProject)r).orElse(null);
            if(road==null || road.status()!=ProjectStatus.READY || !road.markers().getFirst().dimension().equals(p.level().dimension().identifier().toString())) continue;
            for(var point:road.route()) if(p.distanceToSqr(point.x()+.5,point.y(),point.z()+.5)<48*48
                && p.level().hasChunk(point.x()>>4,point.z()>>4)) {
                var current=surface(p.level(),point.x(),point.z());
                p.level().sendParticles(p,current!=null && current.y()==point.y()?ParticleTypes.HAPPY_VILLAGER:ParticleTypes.ANGRY_VILLAGER,
                    false,false,point.x()+.5,point.y()+.12,point.z()+.5,1,0,0,0,0);
            }
        }
    }
}
