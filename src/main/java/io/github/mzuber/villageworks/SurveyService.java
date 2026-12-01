package io.github.mzuber.villageworks;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.road.*;
import net.minecraft.commands.CommandSourceStack;
import static net.minecraft.commands.Commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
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
    private PlanningCosts costs=new PlanningCosts(3,40);
    private final Map<UUID, UUID> selected = new HashMap<>();
    private final Map<UUID, RoadMarker> clicked = new HashMap<>();
    private record OrderOffer(UUID token,UUID road,List<RoadMarker> markers) {}
    private final Map<UUID,OrderOffer> orderOffers=new HashMap<>();
    private final MarkerLabels labels=new MarkerLabels();
    private final EmploymentService employment=new EmploymentService();
    private final ConstructionService construction=new ConstructionService();
    private record BuildOffer(UUID road,UUID worker,ConstructionPlan plan,int fee,UUID replacement,boolean adding){}
    private record CrewTarget(UUID road,UUID worker){}
    private final Map<UUID,CrewTarget> crewTargets=new HashMap<>(),removeOffers=new HashMap<>();
    private final Map<UUID,BuildOffer> buildOffers=new HashMap<>();
    private final Map<UUID,UUID> cancelOffers=new HashMap<>();
    private final Map<UUID, RoadMarker> pending = new HashMap<>();
    private final Map<UUID, SurveyJob> jobs = new HashMap<>();
    private record SurveyOffer(Villager villager, UUID roadId,RoadStyle style,GradingMode grading) {}
    private final Map<UUID, SurveyOffer> surveyOffers = new HashMap<>();
    private final Map<UUID,Villager> surveyCandidates=new HashMap<>();
    private final TestRoadBuilder testBuilder=new TestRoadBuilder();
    private record TestOffer(UUID token,UUID road,ConstructionPlan plan) {}
    private final Map<UUID,TestOffer> testOffers=new HashMap<>();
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
        costs=PlanningCosts.load();construction.load();
        employment.load(server);
        store = new RoadStore(server.getWorldPath(LevelResource.ROOT).resolve("villageworks/roads.dat"));
        try { registry = store.load(); } catch (IOException | RuntimeException e) {
            registry = null; System.err.println("Village Works disabled: " + e);
        }
    }
    void stop(MinecraftServer server) {
        for (var job : jobs.values()) releaseWorker(job.villager);
        construction.clear();buildOffers.clear();cancelOffers.clear();crewTargets.clear();removeOffers.clear();WorkerTravel.clear();employment.stop();labels.clear(server); surveyCandidates.clear();testOffers.clear();testBuilder.clear();clicked.clear(); orderOffers.clear(); jobs.clear(); surveyOffers.clear(); selected.clear(); pending.clear(); preview.clear(); registry = null;
    }
    void workerDeath(Entity entity){if(entity instanceof Villager v)WorkerBoats.recover(v);employment.death(entity);}
    private boolean surveyOnly(UUID worker){return jobs.values().stream().anyMatch(job->job.workerId().equals(worker));}
    private boolean surveying(UUID worker){return surveyOnly(worker)||construction.busy(registry,worker);}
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
            preview.remove(p.getUUID()); testOffers.remove(p.getUUID()); surveyOffers.remove(p.getUUID()); clicked.remove(p.getUUID()); orderOffers.remove(p.getUUID());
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
             ) return InteractionResult.PASS;
        var block=level.getBlockState(hit.getBlockPos()).getBlock();
        if(block instanceof net.minecraft.world.level.block.CampfireBlock){
            var camp=employment.atMarker(p.level(),hit.getBlockPos());
            try{if(camp.isPresent()){employment.campMenu(p,camp.get().id(),registry,this::surveying);return InteractionResult.SUCCESS_SERVER;}
                if(employment.markerAction(p,hit.getBlockPos(),registry))return InteractionResult.SUCCESS_SERVER;
            }catch(RuntimeException e){message(p,e.getMessage());return InteractionResult.SUCCESS_SERVER;}
            return InteractionResult.PASS;
        }
        if(!(block instanceof LightningRodBlock))return InteractionResult.PASS;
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
            .then(literal("camps").executes(c->run(c.getSource(),p->employment.camps(p,registry))))
            .then(literal("camp").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->employment.campMenu(p,UUID.fromString(StringArgumentType.getString(c,"id")),registry,this::surveying)))))
            .then(literal("worker").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->employment.workerMenu(p,UUID.fromString(StringArgumentType.getString(c,"id")),registry,this::surveying)))))
            .then(literal("workersurvey").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->{
                var v=employment.surveyWorker(p,UUID.fromString(StringArgumentType.getString(c,"id")));
                surveyCandidates.put(p.getUUID(),v);surveyOffers.remove(p.getUUID());surveyRoads(p);
            }))))
            .then(literal("transferlist").executes(c->run(c.getSource(),p->employment.transferList(p,registry,this::surveying))))
            .then(literal("transfercamp").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->employment.transfer(p,UUID.fromString(StringArgumentType.getString(c,"id")),registry,this::surveying)))))
            .then(literal("assignlist").executes(c->run(c.getSource(),p->employment.assignList(p,registry))))
            .then(literal("assignroad").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->employment.assign(p,UUID.fromString(StringArgumentType.getString(c,"id")),registry,this::surveying)))))
            .then(literal("unassign").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->employment.unassign(p,UUID.fromString(StringArgumentType.getString(c,"id")),registry,this::surveying)))))
            .then(literal("campmove").executes(c->run(c.getSource(),p->employment.move(p,this::surveying))))
            .then(literal("campmoveconfirm").executes(c->run(c.getSource(),p->employment.confirmMove(p,registry,this::surveying))))
            .then(literal("campauto").executes(c->run(c.getSource(),p->employment.toggleAuto(p,registry,this::surveying))))
            .then(literal("dismissworker").executes(c->run(c.getSource(),p->employment.dismissOffer(p,this::surveying))))
            .then(literal("dismissconfirm").executes(c->run(c.getSource(),p->employment.dismiss(p,registry,this::surveying))))
            .then(literal("hirelist").executes(c->run(c.getSource(),p->employment.hireList(p,candidate(p),registry))))
            .then(literal("hireoffer").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->employment.hireOffer(p,candidate(p),UUID.fromString(StringArgumentType.getString(c,"id")),registry)))))
            .then(literal("hireconfirm").executes(c->run(c.getSource(),p->employment.hireConfirm(p,candidate(p),registry))))
            .then(literal("marker").executes(c -> run(c.getSource(),this::newMarkerMenu)))
            .then(literal("reorder").executes(c -> run(c.getSource(),this::openOrder)))
            .then(literal("applyorder").then(argument("token",StringArgumentType.word()).then(argument("order",StringArgumentType.greedyString())
                .executes(c -> run(c.getSource(),p -> applyOrder(p,UUID.fromString(StringArgumentType.getString(c,"token")),StringArgumentType.getString(c,"order")))))))
            .then(literal("extend").then(argument("waypoint",IntegerArgumentType.integer(1,256))
                .executes(c->run(c.getSource(),p->extendRoad(p,IntegerArgumentType.getInteger(c,"waypoint"))))))
            .then(literal("maintenance").executes(c->run(c.getSource(),p->maintenanceMenu(p,0)))
                .then(argument("section",IntegerArgumentType.integer(0))
                    .executes(c->run(c.getSource(),p->maintenanceMenu(p,IntegerArgumentType.getInteger(c,"section"))))))
            .then(literal("maintenancequote").then(argument("section",IntegerArgumentType.integer(0))
                .then(argument("material",StringArgumentType.word()).executes(c->run(c.getSource(),p->{
                    String material=StringArgumentType.getString(c,"material");
                    maintenanceQuote(p,IntegerArgumentType.getInteger(c,"section"),
                        material.equals("repair")?null:RoadMaterial.valueOf(material.toUpperCase(Locale.ROOT)));
                })))))
            .then(literal("maintenancediscard").executes(c->run(c.getSource(),p->{
                active(p).discardMaintenance();save();maintenanceMenu(p,0);
            })))
            .then(literal("construction").executes(c->run(c.getSource(),this::constructionMenu)))
            .then(literal("buildworkers").executes(c->run(c.getSource(),p->constructionWorkers(p,false))))
            .then(literal("replaceworker").executes(c->run(c.getSource(),p->constructionWorkers(p,true))))
            .then(literal("buildoffer").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->constructionOffer(p,UUID.fromString(StringArgumentType.getString(c,"id")),false)))))
            .then(literal("replaceoffer").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->constructionOffer(p,UUID.fromString(StringArgumentType.getString(c,"id")),true)))))
            .then(literal("crewmember").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->crewMemberMenu(p,UUID.fromString(StringArgumentType.getString(c,"id")))))))
            .then(literal("crewreplace").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->crewReplace(p,UUID.fromString(StringArgumentType.getString(c,"id")))))))
            .then(literal("crewremove").then(argument("id",StringArgumentType.word()).executes(c->run(c.getSource(),p->crewRemoveOffer(p,UUID.fromString(StringArgumentType.getString(c,"id")))))))
            .then(literal("crewremoveconfirm").executes(c->run(c.getSource(),this::crewRemove)))
            .then(literal("buildconfirm").executes(c->run(c.getSource(),this::constructionConfirm)))
            .then(literal("buildpause").executes(c->run(c.getSource(),this::constructionPause)))
            .then(literal("buildresume").executes(c->run(c.getSource(),this::constructionResume)))
            .then(literal("buildcancel").executes(c->run(c.getSource(),this::constructionCancelOffer)))
            .then(literal("buildcancelconfirm").executes(c->run(c.getSource(),this::constructionCancel)))
            .then(literal("planning").executes(c -> run(c.getSource(),p -> planningMenu(p,active(p)))))
            .then(literal("lighting").then(argument("enabled",com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c->run(c.getSource(),p->{
                var road=active(p);road.configureLighting(com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"enabled"));save();
                if(road.status()==ProjectStatus.READY)refreshPlan(p,road);planningMenu(p,road);
            }))))
            .then(literal("slabs").then(argument("enabled",com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c->run(c.getSource(),p->{
                var road=active(p);road.configureSlabs(com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"enabled"));save();
                if(road.status()==ProjectStatus.READY)refreshPlan(p,road);planningMenu(p,road);
            }))))
            .then(literal("walls").then(argument("enabled",com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c->run(c.getSource(),p->{
                var road=active(p);road.configureWalls(com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"enabled"));save();
                if(road.status()==ProjectStatus.READY)refreshPlan(p,road);planningMenu(p,road);
            }))))
            .then(literal("trees").then(argument("enabled",BoolArgumentType.bool()).executes(c->run(c.getSource(),p->{
                var road=active(p);road.configureTreeClearing(BoolArgumentType.getBool(c,"enabled"));save();
                if(road.status()==ProjectStatus.READY)refreshPlan(p,road);planningMenu(p,road);
            }))))
            .then(literal("palettes").executes(c->run(c.getSource(),p->paletteMenu(p,false)))
                .then(argument("lane",BoolArgumentType.bool()).executes(c->run(c.getSource(),p->paletteMenu(p,BoolArgumentType.getBool(c,"lane"))))))
            .then(literal("palette").then(argument("lane",BoolArgumentType.bool())
                .then(literal("reset").executes(c->run(c.getSource(),p->{
                    boolean edge=BoolArgumentType.getBool(c,"lane");
                    updatePalette(p,active(p).palette().reset(edge),edge);
                })))
                .then(argument("material",StringArgumentType.word()).then(argument("weight",IntegerArgumentType.integer(0,100))
                    .executes(c->run(c.getSource(),p->{
                        boolean edge=BoolArgumentType.getBool(c,"lane");
                        var material=RoadMaterial.valueOf(StringArgumentType.getString(c,"material").toUpperCase(Locale.ROOT));
                        updatePalette(p,active(p).palette().withWeight(edge,material,IntegerArgumentType.getInteger(c,"weight")),edge);
                    }))))))
            .then(literal("style").then(argument("value",StringArgumentType.word()).executes(c -> run(c.getSource(),p -> {
                var road=active(p); configure(p,road,RoadStyle.valueOf(StringArgumentType.getString(c,"value")),road.grading());
            }))))
            .then(literal("grading").then(argument("value",StringArgumentType.word()).executes(c -> run(c.getSource(),p -> {
                var road=active(p); configure(p,road,road.style(),GradingMode.valueOf(StringArgumentType.getString(c,"value")));
            }))))
            .then(literal("estimate").executes(c -> run(c.getSource(),p -> {
                var road=active(p); refreshPlan(p,road); planningMenu(p,road);
            })))
            .then(literal("focus").then(argument("position",IntegerArgumentType.integer(1,256)).executes(c -> run(c.getSource(),p -> {
                var road=active(p);clicked.put(p.getUUID(),road.markers().get(IntegerArgumentType.getInteger(c,"position")-1));show(p,road);
            }))))
            .then(literal("surveyroads").executes(c -> run(c.getSource(),this::surveyRoads)))
            .then(literal("offersurvey").then(argument("id",StringArgumentType.word()).executes(c -> run(c.getSource(),p -> offerSurvey(p,UUID.fromString(StringArgumentType.getString(c,"id")))))))
            .then(literal("surveysetup").executes(c -> run(c.getSource(),p->surveySetup(p,active(p),""))))
            .then(literal("surveywidths").executes(c -> run(c.getSource(),p->surveyWidths(p,active(p)))))
            .then(literal("surveygrades").executes(c -> run(c.getSource(),this::surveyGrades)))
            .then(literal("surveygrade").then(argument("grading",StringArgumentType.word()).executes(c -> run(c.getSource(),p->chooseSurveyGrade(p,GradingMode.valueOf(StringArgumentType.getString(c,"grading")))))))
            .then(literal("surveywidth").then(argument("style",StringArgumentType.word()).executes(c -> run(c.getSource(),p->chooseSurveyWidth(p,RoadStyle.valueOf(StringArgumentType.getString(c,"style")))))))
            .then(literal("testbuild").requires(hasPermission(LEVEL_GAMEMASTERS))
                .executes(c -> run(c.getSource(),this::offerTestBuild))
                .then(literal("confirm").then(argument("token",StringArgumentType.word()).executes(c -> run(c.getSource(),p->confirmTestBuild(p,UUID.fromString(StringArgumentType.getString(c,"token"))))))))
            .then(literal("testundo").requires(hasPermission(LEVEL_GAMEMASTERS)).executes(c -> run(c.getSource(),p->{
                requireCreative(p);int count=testBuilder.undo(p);message(p,"Restored "+count+" test blocks.");
            })))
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
            .then(literal("survey").executes(c -> run(c.getSource(),p->confirmSurvey(p,false))))
            .then(literal("surveyrelocate").executes(c -> run(c.getSource(),p->confirmSurvey(p,true))))
            .then(literal("preview").executes(c -> run(c.getSource(),p -> {
                var road=active(p); if(road.status()!=ProjectStatus.READY&&road.work().isEmpty()) throw new IllegalStateException("No current survey");
                if(!preview.add(p.getUUID())) { preview.remove(p.getUUID()); message(p,"Preview off"); }
                else {
                    if(road.constructionPlan().isEmpty()) {
                        try { refreshPlan(p,road); } catch(RuntimeException e){preview.remove(p.getUUID());throw e;}
                    }
                    message(p,"Preview on. Surface colors = planned materials; orange = cut; blue = fill; red = blocked; yellow = marker.");
                }
            }))));
    }
    private int run(CommandSourceStack source, java.util.function.Consumer<ServerPlayer> action) {
        var p=source.getPlayer(); if(p==null) return 0;
        if(registry==null) { message(p,"Village Works storage unavailable."); return 0; }
        try { action.accept(p); return 1; } catch(RuntimeException e) { message(p,"Village Works: "+(e.getMessage()==null?"Invalid selection":e.getMessage())); return 0; }
    }
    private static RoadMenuPayload.Row row(String label,String detail,String command,boolean selected){
        return new RoadMenuPayload.Row(label,detail,command,selected);
    }
    private static RoadMenuPayload.Row action(String label,String command){return row(label,"",command,false);}
    private boolean menu(ServerPlayer p,String mode,String title,String subtitle,List<RoadMenuPayload.Row> rows,List<RoadMenuPayload.Row> actions){
        if(!net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,RoadMenuPayload.TYPE))return false;
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new RoadMenuPayload(mode,title,subtitle,rows,actions));
        return true;
    }
    private List<RoadMenuPayload.Row> projectRows(ServerPlayer p){
        return registry.ownedBy(p.getUUID()).stream().map(r->(RoadProject)r).limit(512)
            .map(r->row(r.name(),r.status()+" | "+r.markers().size()+" waypoints","vw select "+r.id(),Objects.equals(r.id(),selected.get(p.getUUID())))).toList();
    }
    private void list(ServerPlayer p) {
        var actions=new ArrayList<RoadMenuPayload.Row>();
        if(pending.containsKey(p.getUUID()))actions.add(action("Register marker","vw marker"));
        actions.add(action("Worker camps","vw camps"));
        if(menu(p,"roads","Your road projects","Select a road to view its waypoints and plan.",projectRows(p),actions))return;
        var buttons=new ArrayList<ActionButton>();
        for(var r:registry.ownedBy(p.getUUID())) buttons.add(SurveyDialogs.button(r.name()+" — "+r.status(),"/vw select "+r.id()));
        if(pending.containsKey(p.getUUID())) buttons.add(SurveyDialogs.button("Register marker","/vw marker"));
        buttons.add(SurveyDialogs.button("Worker camps","/vw camps"));
        SurveyDialogs.open(p,"Village Works","Select a road project, or register a lightning rod with a name tag.",List.of(),buttons);
    }
    private void newMarkerMenu(ServerPlayer p) {
        var m=checkedPending(p);
        if(menu(p,"register","Register road marker","Marker at "+m.x()+", "+m.y()+", "+m.z(),projectRows(p),List.of()))return;
        var buttons=new ArrayList<ActionButton>();
        buttons.add(SurveyDialogs.template("Create road","/vw create $(name)"));
        if(selected.containsKey(p.getUUID())) buttons.add(SurveyDialogs.button("Append to selected road","/vw append"));
        buttons.add(SurveyDialogs.button("Existing projects","/vw list"));
        SurveyDialogs.open(p,"Register road marker","Marker at "+m.x()+", "+m.y()+", "+m.z()+
            ". Create a road or select an existing project to insert this marker.",
            List.of(SurveyDialogs.text("name","Road name","",80)),buttons);
    }
    private void show(ServerPlayer p,RoadProject road) {
        var focus=clicked.get(p.getUUID());int focusIndex=focus==null?-1:road.markers().indexOf(focus);
        var rows=new ArrayList<RoadMenuPayload.Row>();var actions=new ArrayList<RoadMenuPayload.Row>();
        if(road.status()==ProjectStatus.PLANNING){
            String next=road.markers().size()<2?"Register at least two waypoints.":"Talk to a roadworker or an unemployed adult villager.";
            rows.add(row("Next · Commission a survey",next,"",false));
        }else if(road.status()==ProjectStatus.SURVEYING){
            rows.add(row("Survey under way","The worker will report when the plan is ready.","",false));
        }else if(road.status()==ProjectStatus.READY){
            rows.add(row("Next · Review the construction plan","Check the footprint and materials before commissioning.",road.maintaining()?"vw construction":"vw planning",false));
        }
        for(int i=0;i<road.markers().size();i++){
            var m=road.markers().get(i);
            String label=i==0&&road.parentRoad().isPresent()?"Waypoint 1 · shared":"Waypoint "+(i+1);
            rows.add(row(label+(i==focusIndex?" — selected":""),m.x()+", "+m.y()+", "+m.z(),"vw focus "+(i+1),i==focusIndex));
        }
        boolean editable=!road.maintaining()&&(road.status()==ProjectStatus.READY||road.status()==ProjectStatus.PLANNING);
        if(road.status()==ProjectStatus.COMPLETED){
            actions.add(action("Road maintenance","vw maintenance"));
            if(focusIndex>=0)actions.add(action("Extend from waypoint "+(focusIndex+1),"vw extend "+(focusIndex+1)));
        }
        road.parentRoad().flatMap(registry::find).ifPresent(parent->actions.add(action("Parent road","vw select "+parent.id())));
        if(editable){
            actions.add(action("Construction planning","vw planning"));
            if(!road.markers().isEmpty())actions.add(action("Reorder waypoints","vw reorder"));
            if(pending.containsKey(p.getUUID())){
                actions.add(action("Append marker","vw append"));
                if(focusIndex>=0)actions.add(action("Insert before "+(focusIndex+1),"vw insert "+(focusIndex+1)));
            }
            if(focusIndex>=0)actions.add(action("Remove waypoint "+(focusIndex+1),"vw remove "+(focusIndex+1)));
        }
        if(road.status()==ProjectStatus.READY||road.work().isPresent())actions.add(action(road.work().isPresent()?"Construction progress":"Commission construction","vw construction"));
        if(road.status()==ProjectStatus.READY||road.work().isPresent())actions.add(action(preview.contains(p.getUUID())?"Hide preview":"Show preview","vw preview"));
        actions.add(action("All roads","vw list"));
        String summary=road.status()+" | "+(road.work().isPresent()?"Labor paid: "+road.work().get().fee()+" emeralds":feeLabel(p,road))+" | "+road.style().label+
            (road.status()==ProjectStatus.READY?" | "+String.format(Locale.ROOT,"%.1f",RoadPlanner.length(road.route()))+" blocks":"");
        if(menu(p,"road",road.name(),summary,rows,actions))return;
        var body=new StringBuilder(road.status()+" | "+feeLabel(p,road)+"\n");
        var clickedMarker=clicked.get(p.getUUID());
        int clickedIndex=clickedMarker==null?-1:road.markers().indexOf(clickedMarker);
        if(clickedIndex>=0) body.append("You clicked waypoint ").append(clickedIndex+1).append("\n");
        for(int i=0;i<road.markers().size();i++) {
            var m=road.markers().get(i); body.append(i+1).append(i==clickedIndex?" [clicked]: ":": ").append(m.x()).append(", ").append(m.y()).append(", ").append(m.z()).append("\n");
        }
        var buttons=new ArrayList<ActionButton>();
        if(road.status()==ProjectStatus.COMPLETED){
            buttons.add(SurveyDialogs.button("Road maintenance","/vw maintenance"));
            if(focusIndex>=0)buttons.add(SurveyDialogs.button("Extend from waypoint "+(focusIndex+1),"/vw extend "+(focusIndex+1)));
        }
        if(road.maintaining())buttons.add(SurveyDialogs.button("Maintenance progress","/vw construction"));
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
        body.append("\nStyle: ").append(road.style().label).append(" | Grading: ").append(road.grading().label);
        if(road.status()==ProjectStatus.READY && road.constructionPlan().isPresent()) {
            var plan=road.constructionPlan().get();
            body.append("\nEstimated labor: ").append(costs.fee(plan)).append(" emeralds");
        }
        if(road.status()==ProjectStatus.PLANNING||road.status()==ProjectStatus.READY)
            buttons.add(SurveyDialogs.button("Construction planning","/vw planning"));
        if(road.status()==ProjectStatus.READY||road.work().isPresent())buttons.add(SurveyDialogs.button("Construction","/vw construction"));
        buttons.add(SurveyDialogs.button("All roads","/vw list"));
        SurveyDialogs.open(p,road.name(),body.toString(),inputs,buttons);
    }
    private void constructionDialog(ServerPlayer p,String title,String subtitle,List<RoadMenuPayload.Row> rows,List<RoadMenuPayload.Row> actions){
        if(menu(p,"construction",title,subtitle,rows,actions))return;
        var body=new StringBuilder(subtitle);var buttons=new ArrayList<ActionButton>();
        for(var r:rows){body.append("\n").append(r.label()).append(": ").append(r.detail());if(!r.command().isEmpty())buttons.add(SurveyDialogs.button(r.label(),"/"+r.command()));}
        for(var r:actions)buttons.add(SurveyDialogs.button(r.label(),"/"+r.command()));
        SurveyDialogs.open(p,title,body.toString(),List.of(),buttons);
    }
    private void constructionMenu(ServerPlayer p){
        var road=active(p);
        if(road.status()==ProjectStatus.COMPLETED){maintenanceMenu(p,0);return;}
        var plan=road.constructionPlan().orElseThrow(()->new IllegalStateException("Refresh or commission a survey first."));
        var rows=new ArrayList<RoadMenuPayload.Row>();var actions=new ArrayList<RoadMenuPayload.Row>();
        if(road.work().isEmpty()){
            if(road.status()!=ProjectStatus.READY)throw new IllegalStateException("Survey the road first.");
            rows.add(row("Labor",costs.fee(plan)+" emeralds"+(p.isCreative()?" (free in Creative)":""),"",false));
            rows.add(row("Operations",Integer.toString(WorkSections.total(plan)),"",false));
            plan.materials().forEach((id,n)->rows.add(row(id.replace("minecraft:","").replace('_',' '),n+" required","",false)));
            if(plan.buildable())actions.add(action("Choose worker","vw buildworkers"));
            if(road.maintaining()){
                actions.add(action(preview.contains(p.getUUID())?"Hide preview":"Show preview","vw preview"));
                actions.add(action("Discard estimate","vw maintenancediscard"));
            }
            if(!plan.buildable())rows.add(row("Not buildable","Resolve survey issues and refresh estimate.","",false));
        }else{
            var work=road.work().get();var layout=construction.layout(road);int total=WorkSections.total(plan),section=layout.current(plan,work);
            rows.add(row("Progress",work.completed()+" / "+total+" operations ("+(total==0?100:100L*work.completed()/total)+"%)","",false));
            rows.add(row("Earliest unfinished section",Math.min(section+1,layout.sections().size())+" / "+layout.sections().size(),"",false));
            rows.add(row("Crew",work.size()+" workers · select a member to manage","",false));
            for(var member:work.members()){
                String detail=(member.claim()<0?"":("Section "+(layout.sectionOf(member.claim())+1)+" | "))+member.note()+" | "+member.carried()+" carried";
                rows.add(row(workerName(p,member.worker()),detail,"vw crewmember "+member.worker(),false));
            }
            rows.add(row("Status",work.note(),"",false));
            rows.add(row("Paid labor",work.fee()+" emeralds","",false));
            rows.add(row("Carried items",Integer.toString(work.carried()),"",false));
            var remaining=new ArrayList<Integer>();for(int i=0;i<plan.cells().size();i++)remaining.add(i);
            WorkSections.needs(plan,work,remaining).forEach((id,n)->rows.add(row(id.replace("minecraft:","").replace('_',' '),n+" remaining | "+work.available(id)+" carried","",false)));
            if(ConstructionService.active(road.status()))actions.add(action("Pause","vw buildpause"));
            if(road.status()==ProjectStatus.PAUSED||road.status()==ProjectStatus.BLOCKED)actions.add(action("Resume / retry","vw buildresume"));
            if((ConstructionService.active(road.status())||road.status()==ProjectStatus.PAUSED)&&work.size()<RoadConstruction.MAX_CREW)actions.add(action("Add worker","vw buildworkers"));
            if(ConstructionService.active(road.status())||road.status()==ProjectStatus.PAUSED)actions.add(action("Cancel construction","vw buildcancel"));
        }
        actions.add(action("Back to road","vw details"));
        constructionDialog(p,road.name()+(road.maintaining()?" maintenance":" construction"),road.status()+" | Materials come from camp chests.",rows,actions);
    }
    private String workerName(ServerPlayer p,UUID id){
        var record=employment.worker(id);var e=p.level().getEntityInAnyDimension(id);
        if(e instanceof Villager v&&v.getCustomName()!=null)return v.getCustomName().getString();
        if(record==null)return "Missing worker";
        var camp=employment.campFor(id);String campName=camp==null?"No camp":registry.find(camp.homeProject()).map(AbstractProject::name).orElse("Camp");
        return "Roadworker "+(record.tent()+1)+" · "+campName+(record.deceased()?" (deceased)":"");
    }
    private boolean crewEditable(RoadProject road){return road.work().isPresent()&&(ConstructionService.active(road.status())||road.status()==ProjectStatus.PAUSED);}
    private boolean replaceAllowed(RoadProject road,UUID id){
        if(!crewEditable(road)||!road.work().get().hasWorker(id))return false;
        var record=employment.worker(id);
        return road.status()==ProjectStatus.PAUSED||road.status()==ProjectStatus.BLOCKED||record==null||record.deceased()||employment.campFor(id)==null||employment.campFor(id).site()==null;
    }
    private void crewMemberMenu(ServerPlayer p,UUID id){
        var road=active(p);var work=road.work().orElseThrow();var member=work.member(id);
        if(member==null)throw new IllegalStateException("Worker is no longer in this crew.");
        var rows=new ArrayList<RoadMenuPayload.Row>();
        rows.add(row("Status",member.note(),"",false));
        rows.add(row("Claim",member.claim()<0?"None":"Section "+(construction.layout(road).sectionOf(member.claim())+1),"",false));
        member.supplies().forEach((k,n)->rows.add(row("Supply: "+k.replace("minecraft:",""),Integer.toString(n),"",false)));
        member.recovered().forEach((k,n)->rows.add(row("Recovered: "+k.replace("minecraft:",""),Integer.toString(n),"",false)));
        var actions=new ArrayList<RoadMenuPayload.Row>();
        if(replaceAllowed(road,id))actions.add(action("Replace worker","vw crewreplace "+id));
        if(crewEditable(road)&&work.size()>1)actions.add(action("Remove from crew","vw crewremove "+id));
        actions.add(action("Back","vw construction"));
        constructionDialog(p,workerName(p,id),"Crew member | Pause before replacing a healthy worker.",rows,actions);
    }
    private void crewReplace(ServerPlayer p,UUID id){
        var road=active(p);if(!replaceAllowed(road,id))throw new IllegalStateException("Pause construction before replacing this worker.");
        crewTargets.put(p.getUUID(),new CrewTarget(road.id(),id));constructionWorkers(p,true);
    }
    private void crewRemoveOffer(ServerPlayer p,UUID id){
        var road=active(p);var work=road.work().orElseThrow();
        if(!crewEditable(road)||work.size()<=1||!work.hasWorker(id))throw new IllegalStateException("Worker cannot be removed.");
        removeOffers.put(p.getUUID(),new CrewTarget(road.id(),id));
        constructionDialog(p,"Remove crew member","Release their claim and transfer remaining job cargo to the crew. Labor is not refunded.",List.of(),List.of(action("Confirm removal","vw crewremoveconfirm"),action("Back","vw construction")));
    }
    private void crewRemove(ServerPlayer p){
        var road=active(p);var offer=removeOffers.remove(p.getUUID());var work=road.work().orElseThrow();
        if(offer==null||!offer.road.equals(road.id())||!crewEditable(road)||work.size()<=1||!work.hasWorker(offer.worker))throw new IllegalStateException("Reopen removal confirmation.");
        work.remove(offer.worker);save();employment.detachConstruction(offer.worker,road.id());stopBuilder(p,offer.worker);constructionMenu(p);
    }
    private void constructionWorkers(ServerPlayer p,boolean replace){
        var road=active(p);var plan=road.constructionPlan().orElseThrow(()->new IllegalStateException("Survey required"));
        boolean adding=road.work().isPresent()&&!replace;
        if(replace){
            var target=crewTargets.get(p.getUUID());
            if(target==null||!target.road.equals(road.id())||!replaceAllowed(road,target.worker)){
                if(road.work().isPresent()&&road.work().get().size()==1&&replaceAllowed(road,road.work().get().worker()))
                    crewTargets.put(p.getUUID(),new CrewTarget(road.id(),road.work().get().worker()));
                else throw new IllegalStateException("Select a crew member to replace.");
            }
        }else if(adding){
            if(!crewEditable(road)||road.work().get().size()>=RoadConstruction.MAX_CREW)throw new IllegalStateException("Crew unavailable or full.");
        }else if(road.status()!=ProjectStatus.READY||!plan.buildable())throw new IllegalStateException("Road is not available.");
        var workers=employment.constructionWorkers(p.getUUID(),road.markers().getFirst().dimension(),this::surveying);
        var rows=workers.stream().filter(w->road.work().map(job->!job.hasWorker(w.entity())).orElse(true)).map(w->
            row(workerName(p,w.entity()),w.assignments().contains(road.id())?"Assigned to this road":"Available worker",(replace?"vw replaceoffer ":"vw buildoffer ")+w.entity(),false)).toList();
        constructionDialog(p,replace?"Replace worker":adding?"Add construction worker":"Choose first construction worker",rows.isEmpty()?"Hire an available worker with a campsite first.":adding?"No additional road labor charge. Crew shares the paid plan.":"Pay labor once for this road; add more workers after commissioning.",rows,List.of(action("Back","vw construction")));
    }
    private void constructionOffer(ServerPlayer p,UUID worker,boolean replacement){
        var road=active(p);var plan=road.constructionPlan().orElseThrow();
        boolean adding=road.work().isPresent()&&!replacement;UUID replaceId=null;
        if(replacement){
            var target=crewTargets.get(p.getUUID());
            if(target==null||!target.road.equals(road.id())||!replaceAllowed(road,target.worker))throw new IllegalStateException("Choose crew member to replace.");
            replaceId=target.worker;
        }else if(adding){
            if(!crewEditable(road)||road.work().get().size()>=RoadConstruction.MAX_CREW)throw new IllegalStateException("Crew unavailable or full.");
        }else if(road.status()!=ProjectStatus.READY||!plan.buildable())throw new IllegalStateException("Road is not available.");
        if(road.work().map(w->w.hasWorker(worker)).orElse(false)||
           employment.constructionWorkers(p.getUUID(),road.markers().getFirst().dimension(),this::surveying).stream().noneMatch(w->w.entity().equals(worker)))throw new IllegalStateException("Worker unavailable.");
        int fee=replacement||adding||p.isCreative()?0:costs.fee(plan);
        buildOffers.put(p.getUUID(),new BuildOffer(road.id(),worker,plan,fee,replaceId,adding));
        long trees=replacement||adding?0:plan.operations(ConstructionPlan.Kind.PLANT_SAPLING);
        var rows=trees==0?List.<RoadMenuPayload.Row>of():List.of(row("Tree clearing and replanting",treeSummary(plan),"",true));
        String start=trees==0?"Pay & start construction":"Approve clearing & build";
        constructionDialog(p,replacement?"Confirm replacement":adding?"Confirm additional worker":"Confirm construction",
            road.name()+" | "+fee+" emeralds. Supply real blocks in camp chests.",rows,
            List.of(action(replacement?"Replace worker":adding?"Add worker":start,"vw buildconfirm"),action("Back","vw construction")));
    }
    private void constructionConfirm(ServerPlayer p){
        var road=active(p);var offer=buildOffers.remove(p.getUUID());var plan=road.constructionPlan().orElseThrow();
        if(offer==null||!offer.road.equals(road.id())||!offer.plan.equals(plan))throw new IllegalStateException("Reopen the construction offer.");
        if(offer.replacement!=null){
            if(!replaceAllowed(road,offer.replacement))throw new IllegalStateException("Worker state changed.");
        }else if(offer.adding){
            if(!crewEditable(road)||road.work().get().size()>=RoadConstruction.MAX_CREW)throw new IllegalStateException("Crew state changed.");
        }else if(road.status()!=ProjectStatus.READY||!plan.buildable())throw new IllegalStateException("Road state changed.");
        if(!offer.adding&&offer.replacement==null&&plan.count(ConstructionPlan.Status.SHARED)>0){
            if(!road.markers().getFirst().dimension().equals(CampWorld.dimension(p.level())))
                throw new IllegalStateException("Visit the road to validate its intersections.");
            var terrain=surveyTerrain(road,p.level());
            for(var cell:plan.cells())if(cell.status()==ConstructionPlan.Status.SHARED){
                var junction=terrain.junction(cell.x(),cell.z());
                if(junction==null||junction.y()!=cell.y()||junction.material()!=cell.material())
                    throw new IllegalStateException("A shared intersection changed. Refresh the estimate before commissioning.");
            }
        }
        if(!offer.adding&&offer.replacement==null&&plan.operations(ConstructionPlan.Kind.FELL_LOG)>0&&
            (!road.markers().getFirst().dimension().equals(CampWorld.dimension(p.level()))||!planRoad(road,p.level()).equals(plan)))
            throw new IllegalStateException("Tree plan changed. Visit the road and refresh the estimate before commissioning.");
        if(road.work().map(w->w.hasWorker(offer.worker)).orElse(false))throw new IllegalStateException("Already in crew.");
        var w=employment.constructionWorkers(p.getUUID(),road.markers().getFirst().dimension(),this::surveying).stream().filter(x->x.entity().equals(offer.worker)).findFirst().orElseThrow(()->new IllegalStateException("Worker unavailable."));
        int fee=offer.replacement!=null||offer.adding||p.isCreative()?0:costs.fee(plan);
        if(fee!=offer.fee)throw new IllegalStateException("Labor quote changed. Reopen offer.");
        var inv=p.getInventory();int total=0;for(int i=0;i<36;i++)if(inv.getItem(i).is(Items.EMERALD))total+=inv.getItem(i).getCount();
        if(total<fee)throw new IllegalStateException("Labor costs "+fee+" emeralds.");
        employment.assignConstruction(w,road.id());
        var before=new HashMap<Integer,net.minecraft.world.item.ItemStack>();int remaining=fee;
        for(int i=0;i<36&&remaining>0;i++)if(inv.getItem(i).is(Items.EMERALD)){
            var stack=inv.getItem(i);before.put(i,stack.copy());int n=Math.min(remaining,stack.getCount());stack.shrink(n);remaining-=n;
        }
        try{
            if(offer.replacement!=null){
                road.work().get().replace(offer.replacement,w.entity());road.work().get().note("Replacement worker assigned");
            }else if(offer.adding){
                var work=road.work().get();work.add(w.entity());work.note("Crew expanded");
                // Rebalance stock at the depot now that another worker joins.
                for(var m:work.members()){m.depot(true);work.release(m);}
            }else road.commissionConstruction(w.entity(),fee);
            save();
        }catch(RuntimeException e){before.forEach(inv::setItem);inv.setChanged();throw e;}
        if(offer.replacement!=null){employment.detachConstruction(offer.replacement,road.id());stopBuilder(p,offer.replacement);}
        inv.setChanged();constructionMenu(p);
    }
    private void constructionPause(ServerPlayer p){
        var road=active(p);var w=road.work().orElseThrow();road.pause();w.note("Paused by owner");save();stopBuilder(p,w);constructionMenu(p);
    }
    private void stopBuilder(ServerPlayer p,UUID id){
        if(surveyOnly(id)||construction.running(registry,id))return;
        var entity=p.level().getEntityInAnyDimension(id);if(entity instanceof Villager v){releaseWorker(v);ConstructionService.clearTool(v);}
    }
    private void stopBuilder(ServerPlayer p,RoadConstruction w){for(var m:w.members())stopBuilder(p,m.worker());}
    private void constructionResume(ServerPlayer p){
        var road=active(p);var w=road.work().orElseThrow();
        if(road.status()!=ProjectStatus.PAUSED&&road.status()!=ProjectStatus.BLOCKED)throw new IllegalStateException("Construction is not paused.");
        boolean viable=false;
        for(var member:w.members()){
            var id=member.worker();var record=employment.worker(id);var camp=employment.campFor(id);
            if(record==null||record.deceased()||camp==null||camp.site()==null)continue;
            if(surveyOnly(id)||employment.travelling(id)||
               registry.all().stream().anyMatch(x->!x.id().equals(road.id())&&x instanceof RoadProject other&&ConstructionService.active(other.status())&&other.work().map(o->o.hasWorker(id)).orElse(false)))
                throw new IllegalStateException("A crew member is busy. Wait, remove or replace that worker first.");
            viable=true;
        }
        if(!viable)throw new IllegalStateException("No available workers. Choose a replacement.");
        road.continueConstruction();w.note("Resuming construction");save();constructionMenu(p);
    }
    private void constructionCancelOffer(ServerPlayer p){
        var road=active(p);if(road.work().isEmpty()||!(ConstructionService.active(road.status())||road.status()==ProjectStatus.PAUSED))throw new IllegalStateException("No active construction.");
        cancelOffers.put(p.getUUID(),road.id());
        constructionDialog(p,"Cancel construction",road.name()+" | Completed blocks remain. Paid labor is not refunded; carried supplies and recovered items return to you.",List.of(),List.of(action("Confirm cancellation","vw buildcancelconfirm"),action("Back","vw construction")));
    }
    private void constructionCancel(ServerPlayer p){
        var road=active(p);if(!road.id().equals(cancelOffers.remove(p.getUUID()))||!(ConstructionService.active(road.status())||road.status()==ProjectStatus.PAUSED))throw new IllegalStateException("Open cancellation confirmation first.");
        var w=road.work().orElseThrow();construction.returnCargo(p,w);road.cancel();w.note("Cancelled by owner");road.closeMaintenance();save();stopBuilder(p,w);constructionMenu(p);
    }
    private RoadProject completedRoad(ServerPlayer p){
        var road=active(p);
        if(road.status()!=ProjectStatus.COMPLETED||road.footprint().isEmpty())
            throw new IllegalStateException("Finish building this road before commissioning maintenance.");
        if(!road.markers().getFirst().dimension().equals(CampWorld.dimension(p.level())))
            throw new IllegalStateException("Visit the road's dimension to inspect it.");
        return road;
    }
    private void maintenanceMenu(ServerPlayer p,int section){
        var road=completedRoad(p);
        var layout=new WorkSections(road.route(),road.footprint().orElseThrow());
        int count=layout.sections().size();
        if(section>count)throw new IllegalStateException("Unknown road section.");
        var rows=new ArrayList<RoadMenuPayload.Row>();
        rows.add(row("Scan for repairs","Find missing road blocks and fixtures.","vw maintenancequote "+section+" repair",false));
        for(var material:RoadPalette.MATERIALS)
            rows.add(row("Resurface with "+material.label,"Upgrade paving in the chosen area.","vw maintenancequote "+section+" "+material.name(),false));
        var actions=new ArrayList<RoadMenuPayload.Row>();
        if(section!=0)actions.add(action("Whole road","vw maintenance 0"));
        if(section>1)actions.add(action("Previous section","vw maintenance "+(section-1)));
        if(section<count)actions.add(action(section==0?"Select section 1":"Next section","vw maintenance "+(section+1)));
        actions.add(action("Back to road","vw details"));
        constructionDialog(p,road.name()+" maintenance",section==0?"Whole road":"Section "+section+" of "+count,rows,actions);
    }
    private void maintenanceQuote(ServerPlayer p,int section,RoadMaterial upgrade){
        var road=completedRoad(p);
        var footprint=road.footprint().orElseThrow();
        var layout=new WorkSections(road.route(),footprint);
        if(section>layout.sections().size()||upgrade!=null&&!RoadPalette.MATERIALS.contains(upgrade))
            throw new IllegalStateException("Choose a valid section and paving material.");
        var level=p.level();
        var reserved=employment.campReserved(level);
        var occupied=surveyTerrain(road,level);
        var quote=new RoadMaintenance().quote(footprint,new PlanningTerrain(level),
            (x,z)->occupied.junction(x,z)!=null||reserved.test(new BlockPos(x,0,z)),
            index->section==0||layout.sectionOf(index)==section-1,upgrade);
        String skipped=quote.conflicts()+" conflicting blocks · "+quote.unloaded()+" unloaded columns skipped";
        if(quote.plan().cells().isEmpty()){
            constructionDialog(p,"No maintenance work found",skipped,List.of(),List.of(action("Back","vw maintenance "+section)));
            return;
        }
        road.stageMaintenance(quote.plan());
        save();
        message(p,"Maintenance estimate ready. "+skipped+".");
        constructionMenu(p);
    }
    private static long columnKey(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}

    private void paletteMenu(ServerPlayer p,boolean edge){
        var road=active(p);
        var weights=road.palette().weights(edge);
        boolean editable=!road.maintaining()&&(road.status()==ProjectStatus.PLANNING||road.status()==ProjectStatus.READY);
        int total=weights.values().stream().mapToInt(Integer::intValue).sum();
        var rows=new ArrayList<RoadMenuPayload.Row>();
        for(var material:RoadPalette.MATERIALS){
            int weight=weights.getOrDefault(material,0);
            int share=0;
            if(total==0){
                for(int roll=0;roll<100;roll++)if(road.style().material(edge,roll)==material)share++;
            }
            String detail=total==0?share+"% in style default":
                String.format(Locale.ROOT,"%d weight · %.1f%% of mix",weight,100.0*weight/total);
            String command=editable?"vw palette "+edge+" "+material.name()+" "+(weight>=100?0:Math.min(100,weight+25)):"";
            rows.add(row(material.label,detail,command,weight>0));
        }
        var actions=new ArrayList<RoadMenuPayload.Row>();
        actions.add(action(edge?"Edit road surface":"Edit road edges","vw palettes "+!edge));
        if(editable&&!weights.isEmpty())actions.add(action("Restore style default","vw palette "+edge+" reset"));
        actions.add(action("Back to planning","vw planning"));
        String title=road.name()+" · "+(edge?"Road edge palette":"Road surface palette");
        String subtitle=editable?"Click a material to cycle its weight. Zero excludes it from a custom mix.":"Palette is locked during construction.";
        if(menu(p,"palette",title,subtitle,rows,actions))return;
        var buttons=new ArrayList<ActionButton>();
        for(var row:rows)if(!row.command().isEmpty())buttons.add(SurveyDialogs.button(row.label()+" · "+row.detail(),"/"+row.command()));
        for(var action:actions)buttons.add(SurveyDialogs.button(action.label(),"/"+action.command()));
        SurveyDialogs.open(p,title,subtitle,List.of(),buttons);
    }
    private void updatePalette(ServerPlayer p,RoadPalette palette,boolean edge){
        var road=active(p);
        if(road.status()==ProjectStatus.READY&&!road.markers().getFirst().dimension().equals(CampWorld.dimension(p.level())))
            throw new IllegalStateException("Visit the road's dimension to edit its palette.");
        var previous=road.palette();
        var previousPlan=road.constructionPlan();
        road.configurePalette(palette);
        try{
            if(road.status()==ProjectStatus.READY)refreshPlan(p,road);
            else save();
        }catch(RuntimeException failure){
            road.configurePalette(previous);
            previousPlan.ifPresent(road::setConstructionPlan);
            throw failure;
        }
        paletteMenu(p,edge);
    }
    private void configure(ServerPlayer p,RoadProject road,RoadStyle style,GradingMode grading) {
        road.configure(style,grading);
        save();
        if(road.status()==ProjectStatus.READY) refreshPlan(p,road);
        planningMenu(p,road);
    }
    private void refreshPlan(ServerPlayer p,RoadProject road) {
        if(road.maintaining())throw new IllegalStateException("Discard the maintenance estimate to scan again.");
        if(road.status()!=ProjectStatus.READY)throw new IllegalStateException("Commission a survey first.");
        if(!road.markers().getFirst().dimension().equals(p.level().dimension().identifier().toString()))
            throw new IllegalStateException("Visit the road's dimension to refresh its plan.");
        generatePlan(road,p.level());
        save();
    }
    private RoadJunctions surveyTerrain(RoadProject road,ServerLevel level){
        var terrain=new RoadJunctions(new PlanningTerrain(level));
        String dimension=CampWorld.dimension(level);
        for(var project:registry.all()){
            if(!(project instanceof RoadProject other)||other==road||other.markers().isEmpty()||
                !other.markers().getFirst().dimension().equals(dimension))continue;
            other.footprint().ifPresentOrElse(plan->terrain.include(plan,other.status()==ProjectStatus.COMPLETED),
                ()->other.route().forEach(point->terrain.reserve(point.x(),point.z())));
            for(var marker:other.markers())terrain.reserve(marker.x(),marker.z());
        }
        return terrain;
    }
    private ConstructionPlan planFeatures(RoadProject road,List<RoadPlanner.Point> route,ConstructionPlan base,ServerLevel level,
                                          RoadStyle style,GradingMode grading,boolean trees){
        if(!trees&&!road.lighting()&&!road.slabs()&&!road.walls())return base;
        String dimension=CampWorld.dimension(level);var occupied=new HashSet<Long>();
        for(var project:registry.all())if(project instanceof RoadProject other&&!other.id().equals(road.id())&&!other.markers().isEmpty()&&other.markers().getFirst().dimension().equals(dimension)){
            for(var m:other.markers())occupied.add(((long)m.x()<<32)^(m.z()&0xffffffffL));
            for(var c:other.route())occupied.add(((long)c.x()<<32)^(c.z()&0xffffffffL));
            other.footprint().ifPresent(plan->{for(var c:plan.cells())occupied.add(((long)c.x()<<32)^(c.z()&0xffffffffL));});
        }
        var camps=employment.campReserved(level);
        java.util.function.BiPredicate<Integer,Integer> excluded=(x,z)->occupied.contains(((long)x<<32)^(z&0xffffffffL))||camps.test(new BlockPos(x,0,z));
        var terrain=surveyTerrain(road,level);
        if(!trees)return decorateRoad(road,route,base,style,terrain,excluded);
        java.util.function.BiPredicate<Integer,Integer> reserved=(x,z)->excluded.test(x,z)||
            road.markers().stream().anyMatch(m->m.x()==x&&m.z()==z);
        var decorated=decorateRoad(road,route,base,style,terrain,excluded);
        return new TreePlanner().plan(decorated,terrain,reserved,cleared->decorateRoad(road,route,
            new ConstructionPlanner().plan(road.id(),route,road.markers(),style,grading,cleared,road.palette()),style,cleared,excluded));
    }
    private ConstructionPlan decorateRoad(RoadProject road,List<RoadPlanner.Point> route,ConstructionPlan base,RoadStyle style,
                                          ConstructionPlanner.Terrain terrain,java.util.function.BiPredicate<Integer,Integer> excluded){
        var features=new GradeFeatures().add(base,route,road.markers(),style,road.slabs(),road.walls(),terrain,excluded);
        return road.lighting()?new LightingPlanner().add(features,route,road.markers(),terrain,excluded):features;
    }
    private ConstructionPlan planRoad(RoadProject road,ServerLevel level){
        var base=new ConstructionPlanner().plan(road.id(),road.route(),road.markers(),road.style(),road.grading(),surveyTerrain(road,level),road.palette());
        return planFeatures(road,road.route(),base,level,road.style(),road.grading(),road.treeClearing());
    }
    private void generatePlan(RoadProject road,ServerLevel level) {road.setConstructionPlan(planRoad(road,level));}
    private static String treeSummary(ConstructionPlan plan){
        long trees=plan.operations(ConstructionPlan.Kind.PLANT_SAPLING);
        return trees+" trees to fell · "+trees+" matching saplings to plant";
    }
    private void planningMenu(ServerPlayer p,RoadProject road) {
        if(road.maintaining()){constructionMenu(p);return;}
        if(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,PlanningPayload.TYPE)){
            var overview=new ArrayList<String>();var materials=new ArrayList<String>();var issues=new ArrayList<String>();
            boolean ready=road.status()==ProjectStatus.READY;
            var plan=ready?road.constructionPlan().orElse(null):null;
            if(plan!=null){
                overview.add("Labor fee: "+costs.fee(plan)+" emeralds");
                overview.add("Difficulty: "+plan.difficulty(costs.labor(plan)));
                overview.add("Labor units: "+costs.labor(plan));
                overview.add("Footprint: "+plan.cells().size()+" cells");
                overview.add("Excavate: "+plan.operations(ConstructionPlan.Kind.CUT));
                overview.add("Fill: "+plan.operations(ConstructionPlan.Kind.FILL));
                overview.add("Clear vegetation: "+plan.operations(ConstructionPlan.Kind.CLEAR));
                overview.add("Roadside lights: "+plan.operations(ConstructionPlan.Kind.LIGHT_POST));
                overview.add("Slab half-steps: "+plan.operations(ConstructionPlan.Kind.SLAB));
                overview.add("Retaining blocks: "+(plan.operations(ConstructionPlan.Kind.RETAIN_CUT)+plan.operations(ConstructionPlan.Kind.RETAIN_FILL)));
                if(plan.operations(ConstructionPlan.Kind.PLANT_SAPLING)>0)overview.add(treeSummary(plan));
                if(road.lighting())issues.add("Skipped light sites: "+Math.max(0,LightingPlanner.stations(road.route()).size()-plan.operations(ConstructionPlan.Kind.LIGHT_POST)));
                plan.materials().forEach((id,n)->materials.add(id.replace("minecraft:","").replace('_',' ')+": "+n));
                issues.add("Blocked: "+plan.count(ConstructionPlan.Status.BLOCKED));
                issues.add("Unloaded: "+plan.count(ConstructionPlan.Status.UNLOADED));
                issues.add("Reserved rods: "+plan.count(ConstructionPlan.Status.MARKER));
                if(plan.count(ConstructionPlan.Status.SHARED)>0)issues.add("Shared paving: "+plan.count(ConstructionPlan.Status.SHARED)+" cells · no materials or work");
                issues.add("Blue-green: shared paving");
                if(!plan.buildable()){issues.add("Local corridor could not fit the entire road.");issues.add("Try a new survey (3 emeralds), adjust waypoints, or clear blocked cells.");}
                plan.cells().stream().filter(c->c.status()==ConstructionPlan.Status.BLOCKED).limit(5)
                    .forEach(c->issues.add(c.x()+", "+c.z()+" — "+c.reason()));
            }else overview.add(ready?"Refresh to calculate this estimate.":"Commission a survey first.");
            issues.add("Orange: cut | Blue: fill | Red: blocked");
            issues.add("Yellow: marker | Tan: dirt path | Brown: coarse dirt");
            issues.add("Clay: packed mud | Rose: mud bricks | Gray: stone");
            issues.add("Slate: cobblestone | Lavender: stone bricks | Rust: bricks");
            issues.add("Gold elevated particles: roadside lights");
            issues.add("Turquoise: slab steps | Purple: retaining faces");
            issues.add("Pink: tree clearing | Green: replacement saplings");
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new PlanningPayload(road.name(),road.style().name(),road.grading().name(),road.lighting(),road.slabs(),road.walls(),road.treeClearing(),ready,preview.contains(p.getUUID()),overview,materials,issues));
            return;
        }
        var body=new StringBuilder("Style: "+road.style().label+" ("+road.style().minWidth+"–"+road.style().maxWidth+" blocks)\n"
            +"Grading: "+road.grading().label+(road.grading()==GradingMode.EXTENSIVE?" (no fixed grading depth limit)":" (max cut/fill "+road.grading().limit+" blocks)")+"\n");
        var buttons=new ArrayList<ActionButton>();
        for(var style:RoadStyle.values())buttons.add(SurveyDialogs.button((style==road.style()?"✓ ":"")+style.label+" ("+style.minWidth+"–"+style.maxWidth+")","/vw style "+style.name()));
        for(var grade:GradingMode.values())buttons.add(SurveyDialogs.button((grade==road.grading()?"✓ ":"")+grade.label,"/vw grading "+grade.name()));
        buttons.add(SurveyDialogs.button("Road material palettes","/vw palettes"));
        buttons.add(SurveyDialogs.button("Roadside lights: "+(road.lighting()?"on":"off"),"/vw lighting "+!road.lighting()));
        buttons.add(SurveyDialogs.button("Slab transitions: "+(road.slabs()?"on":"off"),"/vw slabs "+!road.slabs()));
        buttons.add(SurveyDialogs.button("Retaining walls: "+(road.walls()?"on":"off"),"/vw walls "+!road.walls()));
        buttons.add(SurveyDialogs.button("Propose tree clearing: "+(road.treeClearing()?"on":"off"),"/vw trees "+!road.treeClearing()));
        if(road.status()==ProjectStatus.READY){
            if(road.constructionPlan().isPresent()){
                var plan=road.constructionPlan().get();
                body.append("\nFootprint: ").append(plan.cells().size()).append(" cells\n")
                    .append("Roadside lights: ").append(plan.operations(ConstructionPlan.Kind.LIGHT_POST)).append("\n")
                    .append("Slab half-steps: ").append(plan.operations(ConstructionPlan.Kind.SLAB)).append("\n")
                    .append("Retaining blocks: ").append(plan.operations(ConstructionPlan.Kind.RETAIN_CUT)+plan.operations(ConstructionPlan.Kind.RETAIN_FILL)).append("\n")
                    .append("Labor: ").append(costs.labor(plan)).append(" units / ").append(costs.fee(plan))
                    .append(" emeralds (").append(plan.difficulty(costs.labor(plan))).append(")\n")
                    .append("Cut: ").append(plan.operations(ConstructionPlan.Kind.CUT)).append(" | Fill: ").append(plan.operations(ConstructionPlan.Kind.FILL))
                    .append(" | Clear: ").append(plan.operations(ConstructionPlan.Kind.CLEAR)).append("\n")
                    .append("Blocked: ").append(plan.count(ConstructionPlan.Status.BLOCKED)).append(" | Unloaded: ").append(plan.count(ConstructionPlan.Status.UNLOADED))
                    .append(" | Reserved rods: ").append(plan.count(ConstructionPlan.Status.MARKER)).append("\n");
                if(plan.operations(ConstructionPlan.Kind.PLANT_SAPLING)>0)body.append(treeSummary(plan)).append("\n");
                if(!plan.buildable())body.append("Local corridor could not fit the entire road. Try a new survey (3 emeralds) or adjust waypoints.\n");
                body.append("\nPreview: tan dirt path, brown coarse dirt, clay packed mud, rose mud bricks, gray stone. Orange cut, blue fill, red blocked, yellow rods.\n")
                    .append("\nMaterials (gross, no recovery credit):\n");
                if(plan.materials().isEmpty())body.append("None\n");
                plan.materials().forEach((id,n)->body.append(id.replace("minecraft:","").replace('_',' ')).append(": ").append(n).append("\n"));
                plan.cells().stream().filter(c->c.status()==ConstructionPlan.Status.BLOCKED).limit(3)
                    .forEach(c->body.append("Blocked ").append(c.x()).append(", ").append(c.z()).append(": ").append(c.reason()).append("\n"));
            }else body.append("Refresh estimate to plan this surveyed route.\n");
            buttons.add(SurveyDialogs.button("Refresh estimate","/vw estimate"));
            buttons.add(SurveyDialogs.button(preview.contains(p.getUUID())?"Hide preview":"Show preview","/vw preview"));
        }else body.append("Commission a survey to unlock the construction estimate.");
        buttons.add(SurveyDialogs.button("Back to road","/vw details"));
        SurveyDialogs.open(p,"Construction planning",body.toString(),List.of(),buttons);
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
        return feeLabel(p,road,road.style(),road.grading());
    }
    private static String feeLabel(ServerPlayer p,RoadProject road,RoadStyle style,GradingMode grading){
        return p.isCreative()?"Survey: free in Creative":road.surveyFeeFor(style,grading)==0?"Free interrupted-survey retry":"Survey: 3 emeralds";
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
    private void extendRoad(ServerPlayer p,int waypoint){
        var parent=completedRoad(p);
        if(waypoint>parent.markers().size()||registry.all().size()>=10000)
            throw new IllegalStateException("Choose an existing waypoint. The world must have room for another project.");
        var anchor=parent.markers().get(waypoint-1);
        if(!p.level().hasChunkAt(pos(anchor))||!(p.level().getBlockState(pos(anchor)).getBlock() instanceof LightningRodBlock))
            throw new IllegalStateException("The shared waypoint rod must be present and loaded.");
        String suffix=" extension "+(1+registry.ownedBy(p.getUUID()).stream()
            .filter(project->project instanceof RoadProject road&&road.parentRoad().filter(parent.id()::equals).isPresent()).count());
        String name=parent.name().substring(0,Math.min(parent.name().length(),80-suffix.length()))+suffix;
        var road=new RoadProject(UUID.randomUUID(),p.getUUID(),name);
        road.insertMarker(1,anchor);
        road.linkExtension(parent.id());
        road.configure(parent.style(),parent.grading());
        road.configurePalette(parent.palette());
        road.configureLighting(parent.lighting());
        road.configureSlabs(parent.slabs());
        road.configureWalls(parent.walls());
        road.configureTreeClearing(parent.treeClearing());
        registry.register(road);
        save();
        select(p,road.id());
        message(p,"Extension created. Register a new rod as the next waypoint, then commission a survey.");
        show(p,road);
    }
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
        if(player instanceof ServerPlayer p&&WorkerBoats.marked(entity)){message(p,"This boat is a roadworker's travel equipment.");return InteractionResult.SUCCESS_SERVER;}
        if(!(player instanceof ServerPlayer p)||hand!=InteractionHand.MAIN_HAND||registry==null||!(entity instanceof Villager v))return InteractionResult.PASS;
        if(employment.employed(v)||WorkerProfession.isWorker(v)){
            try{employment.workerMenu(p,v.getUUID(),registry,this::surveying);}catch(RuntimeException e){message(p,"Village Works: "+e.getMessage());}
            return InteractionResult.SUCCESS_SERVER;
        }
        if(!p.getMainHandItem().isEmpty()||!employment.eligible(p,v))return InteractionResult.PASS;
        surveyCandidates.put(p.getUUID(),v);surveyOffers.remove(p.getUUID());
        try{surveyRoads(p);}catch(RuntimeException e){message(p,"Village Works: "+e.getMessage());}
        return InteractionResult.SUCCESS_SERVER;
    }
    private Villager candidate(ServerPlayer p){
        var v=surveyCandidates.get(p.getUUID());
        if(v==null||v.level()!=p.level()||p.distanceToSqr(v)>36||!employment.eligible(p,v)||surveying(v.getUUID()))
            throw new IllegalStateException("Talk to a nearby available villager or roadworker first.");
        return v;
    }
    private boolean eligibleSurvey(ServerPlayer p,RoadProject road){
        return !road.maintaining()&&road.owner().equals(p.getUUID())&&road.markers().size()>=2&&
            (road.status()==ProjectStatus.PLANNING||road.status()==ProjectStatus.READY)&&
            road.markers().getFirst().dimension().equals(p.level().dimension().identifier().toString());
    }
    private void surveyRoads(ServerPlayer p){
        var worker=candidate(p);
        var roads=registry.ownedBy(p.getUUID()).stream().map(r->(RoadProject)r).filter(r->eligibleSurvey(p,r)).limit(512).toList();
        var rows=roads.stream().map(r->row(r.name(),feeLabel(p,r)+" | "+r.markers().size()+" waypoints","vw offersurvey "+r.id(),false)).toList();
        String subtitle=rows.isEmpty()?"No eligible roads. Register at least two waypoints.":"Choose the road to survey. Payment is confirmed next.";
        if(menu(p,"survey","Commission a survey",subtitle,rows,employment.employed(worker)?List.of():List.of(action("Hire for surveyed road","vw hirelist"))))return;
        var buttons=new ArrayList<ActionButton>();
        for(var road:roads)buttons.add(SurveyDialogs.button(road.name()+" — "+feeLabel(p,road),"/vw offersurvey "+road.id()));
        if(!employment.employed(worker))buttons.add(SurveyDialogs.button("Hire for surveyed road","/vw hirelist"));
        SurveyDialogs.open(p,"Commission a survey",subtitle,List.of(),buttons);
    }
    private void offerSurvey(ServerPlayer p,UUID id){
        var v=candidate(p);
        var road=registry.find(id).filter(r->r instanceof RoadProject).map(r->(RoadProject)r).filter(r->eligibleSurvey(p,r))
            .orElseThrow(()->new IllegalStateException("Road is not eligible"));
        select(p,id);surveyOffers.put(p.getUUID(),new SurveyOffer(v,id,road.style(),road.grading()));
        surveySetup(p,road,"");
    }
    private SurveyOffer currentSurveyOffer(ServerPlayer p,RoadProject road){
        var v=candidate(p);
        var offer=surveyOffers.get(p.getUUID());
        if(offer==null||offer.villager!=v||!offer.roadId.equals(road.id())||!eligibleSurvey(p,road))
            throw new IllegalStateException("Choose a road with an available villager first.");
        return offer;
    }
    private void surveyWidths(ServerPlayer p,RoadProject road){
        var offer=currentSurveyOffer(p,road);
        var rows=Arrays.stream(RoadStyle.values()).map(style->row(style.label,
            style.minWidth+"–"+style.maxWidth+" blocks","vw surveywidth "+style.name(),style==offer.style)).toList();
        surveyMenu(p,"Road width",road.name(),rows,List.of(action("Back to survey setup","vw surveysetup")));
    }
    private void surveyGrades(ServerPlayer p){
        var road=active(p);var offer=currentSurveyOffer(p,road);
        var rows=Arrays.stream(GradingMode.values()).map(grade->row(grade.label,
            gradingDescription(grade),"vw surveygrade "+grade.name(),grade==offer.grading)).toList();
        surveyMenu(p,"Terrain grading",road.name(),rows,List.of(action("Back to survey setup","vw surveysetup")));
    }
    private static String gradingDescription(GradingMode grading){
        return switch(grading){
            case MINIMAL -> "Follow the existing surface";
            case MODERATE -> "Allow up to one block of cut or fill";
            case EXTENSIVE -> "Allow deeper cuts and fills";
        };
    }
    private void chooseSurveyWidth(ServerPlayer p,RoadStyle style){
        var road=active(p);var offer=currentSurveyOffer(p,road);
        surveyOffers.put(p.getUUID(),new SurveyOffer(offer.villager,road.id(),style,offer.grading));
        surveySetup(p,road,"");
    }
    private void chooseSurveyGrade(ServerPlayer p,GradingMode grading){
        var road=active(p);var offer=currentSurveyOffer(p,road);
        surveyOffers.put(p.getUUID(),new SurveyOffer(offer.villager,road.id(),offer.style,grading));
        surveySetup(p,road,"");
    }
    private void surveySetup(ServerPlayer p,RoadProject road,String problem){
        var offer=currentSurveyOffer(p,road);
        var style=offer.style;var grading=offer.grading;
        String detail=feeLabel(p,road,style,grading);
        int recruitment=p.isCreative()?0:employment.recruitment(p,offer.villager,road);
        if(recruitment>0)detail+=" + "+recruitment+" recruitment";
        boolean relocation=employment.canRelocate(offer.villager,road);
        var rows=new ArrayList<RoadMenuPayload.Row>();
        if(!problem.isEmpty())rows.add(row("No buildable route · no charge",problem,"",true));
        rows.add(row("Width · "+style.label,style.minWidth+"–"+style.maxWidth+" blocks · Click to change","vw surveywidths",false));
        rows.add(row("Grading · "+grading.label,gradingDescription(grading)+" · Click to change","vw surveygrades",false));
        var actions=new ArrayList<RoadMenuPayload.Row>();
        actions.add(action(relocation?"Survey from current camp":"Commission survey","vw survey"));
        if(relocation)actions.add(action("Relocate & survey","vw surveyrelocate"));
        actions.add(action("Choose another road","vw surveyroads"));
        surveyMenu(p,road.name()+" · Survey setup",detail,rows,actions);
    }
    private void surveyMenu(ServerPlayer p,String title,String detail,List<RoadMenuPayload.Row> rows,List<RoadMenuPayload.Row> actions){
        if(menu(p,"survey",title,detail,rows,actions))return;
        var buttons=new ArrayList<ActionButton>();
        for(var row:rows)if(!row.command().isEmpty())buttons.add(SurveyDialogs.button(row.label(),"/"+row.command()));
        for(var action:actions)buttons.add(SurveyDialogs.button(action.label(),"/"+action.command()));
        var description=new StringBuilder(detail);
        for(var row:rows)description.append("\n").append(row.label()).append(" · ").append(row.detail());
        SurveyDialogs.open(p,title,description.toString(),List.of(),buttons);
    }
    private void confirmSurvey(ServerPlayer p,boolean relocate){
        var offer=surveyOffers.get(p.getUUID());
        if(offer==null||!offer.roadId.equals(active(p).id()))throw new IllegalStateException("Select the offered road and talk to the villager again.");
        var v=offer.villager;
        if(v==null||!v.isAlive()||v.level()!=p.level()||p.distanceToSqr(v)>36||!employment.eligible(p,v)||surveying(v.getUUID()))
            throw new IllegalStateException("Talk to a nearby available roadworker or unemployed villager first.");
        if(relocate&&!employment.canRelocate(v,active(p)))throw new IllegalStateException("This worker already belongs to this road's camp.");
        if(!commission(p,v,offer.style,offer.grading,relocate))return;
        surveyOffers.remove(p.getUUID());surveyCandidates.remove(p.getUUID());
        show(p,active(p));
    }
    private static void requireCreative(ServerPlayer p){
        if(!p.isCreative())throw new IllegalStateException("Test building is Creative-only.");
    }
    private void offerTestBuild(ServerPlayer p){
        requireCreative(p);var road=active(p);
        if(road.status()!=ProjectStatus.READY)throw new IllegalStateException("Survey the road first.");
        var plan=road.constructionPlan().orElseThrow(()->new IllegalStateException("Refresh the construction estimate first."));
        testBuilder.validate(p,road,plan,road.maintaining()?plan:planRoad(road,p.level()));
        UUID token=UUID.randomUUID();testOffers.put(p.getUUID(),new TestOffer(token,road.id(),plan));
        SurveyDialogs.open(p,"Test build — "+road.name(),
            "This immediately changes real blocks, without materials or emeralds. Use only in a test world. "+plan.cells().size()+" footprint cells; reserved rods remain untouched. One undo is available until restart. "+(plan.operations(ConstructionPlan.Kind.PLANT_SAPLING)>0?treeSummary(plan)+".":""),
            List.of(),List.of(SurveyDialogs.button("Apply test road","/vw testbuild confirm "+token)));
    }
    private void confirmTestBuild(ServerPlayer p,UUID token){
        requireCreative(p);var road=active(p);var offer=testOffers.remove(p.getUUID());
        if(offer==null||!offer.token.equals(token)||!offer.road.equals(road.id())||
            road.status()!=ProjectStatus.READY||!road.constructionPlan().orElseThrow().equals(offer.plan))
            throw new IllegalStateException("Plan changed; reopen test build.");
        int changes=testBuilder.apply(p,road,offer.plan,road.maintaining()?offer.plan:planRoad(road,p.level()));preview.remove(p.getUUID());
        message(p,"Test road placed: "+changes+" blocks changed. No payment or materials used. /vw testundo to restore.");
    }
    private boolean commission(ServerPlayer p,Villager v,RoadStyle style,GradingMode grading,boolean relocate) {
        var road=active(p);
        if(road.maintaining()||road.status()!=ProjectStatus.PLANNING&&road.status()!=ProjectStatus.READY)
            throw new IllegalStateException("Road is busy");
        if(road.markers().size()<2 || jobs.values().stream().anyMatch(j -> j.villager==v)) throw new IllegalStateException("Need two markers and an available worker");
        if(road.markers().stream().anyMatch(m -> !m.dimension().equals(p.level().dimension().identifier().toString()) ||
             !p.level().hasChunkAt(pos(m)) || !(p.level().getBlockState(pos(m)).getBlock() instanceof LightningRodBlock)))
            throw new IllegalStateException("All markers must exist in loaded chunks in this dimension");
        int fee=road.surveyFeeFor(style,grading)+employment.recruitment(p,v,road), total=0;
        var inv=p.getInventory();
        for(int i=0;i<36;i++) if(inv.getItem(i).is(Items.EMERALD)) total+=inv.getItem(i).getCount();
        if(total<fee && !p.isCreative()) throw new IllegalStateException("Survey costs "+fee+" emeralds");
        var site=surveyTerrain(road,p.level());
        var ownMarkers=new HashSet<Long>();
        for(var marker:road.markers())ownMarkers.add(columnKey(marker.x(),marker.z()));
        RoadPlanner.Terrain walkable=(x,z)->{
            var junction=site.junction(x,z);
            if(junction!=null&&!ownMarkers.contains(columnKey(x,z)))
                return junction.shareable()?new RoadPlanner.Surface(junction.y(),2):null;
            return surface(p.level(),x,z);
        };
        var surveyed=new SurveyRoutePlanner().plan(road.id(),road.markers(),style,grading,walkable,site,road.palette());
        var proposal=surveyed.map(result->new SurveyRoutePlanner.Result(result.route(),
            planFeatures(road,result.route(),result.plan(),p.level(),style,grading,road.treeClearing())));
        if(proposal.isEmpty()&&road.treeClearing()){
            // A worker must still be able to walk the centerline before any
            // clearing. The proposed trees can unblock the wider footprint.
            proposal=new RoadPlanner().plan(road.markers(),walkable).map(route->{
                var base=new ConstructionPlanner().plan(road.id(),route,road.markers(),style,grading,site,road.palette());
                return new SurveyRoutePlanner.Result(route,planFeatures(road,route,base,p.level(),style,grading,true));
            }).filter(result->result.plan().buildable());
        }
        if(proposal.isEmpty()){
            surveySetup(p,road,grading==GradingMode.EXTENSIVE?"Try a narrower road or adjust waypoints.":"Try more grading, a narrower road, or adjust waypoints.");
            return false;
        }
        var route=proposal.get().route();
        var proposed=proposal.get().plan();

        // Take a snapshot of touched slots so a synchronous storage failure refunds payment.
        var before=new HashMap<Integer,net.minecraft.world.item.ItemStack>();
        if(!p.isCreative()) for(int i=0;i<36 && fee>0;i++) {
            var stack=inv.getItem(i);
            if(stack.is(Items.EMERALD)) {
                before.put(i,stack.copy()); int n=Math.min(fee,stack.getCount()); stack.shrink(n); fee-=n;
            }
        }
        try { if(relocate)employment.relocateForSurvey(p,v,road,registry,proposed);else employment.hire(p,v,road,registry,proposed);road.configure(style,grading); road.beginSurvey(); road.clearConstructionPlan(); save(); } catch(RuntimeException e) {
            before.forEach(inv::setItem); inv.setChanged(); throw e;
        }
        inv.setChanged();
        jobs.put(road.id(),new SurveyJob(road,v,route,0,0));
        message(p,"Survey commissioned"+(p.isCreative()?" (Creative: no emeralds consumed)":"")+(relocate?". Worker will pack, relocate and set up camp before surveying.":". Worker is checking a "+style.label+" route."));
        return true;
    }
    private RoadPlanner.Surface surface(ServerLevel level,int x,int z) {
        var terrain=new PlanningTerrain(level);
        var height=terrain.height(x,z);
        if(height.isEmpty())return null;
        int y=height.getAsInt();
        var ground=terrain.block(x,y-1,z);
        if(ground.kind()!=ConstructionPlanner.BlockKind.NATURAL)return null;
        for(int dy=0;dy<2;dy++){
            var b=terrain.block(x,y+dy,z);
            if(b.kind()!=ConstructionPlanner.BlockKind.AIR && b.kind()!=ConstructionPlanner.BlockKind.VEGETATION &&
                !(dy==0&&level.getBlockState(new BlockPos(x,y,z)).getBlock() instanceof LightningRodBlock))return null;
        }
        return new RoadPlanner.Surface(y,ground.id().equals("minecraft:dirt_path")?1:2);
    }
    private static void releaseWorker(Villager v) {
        SurveyActivity.release(v);WorkerTravel.stop(v);v.getNavigation().stop(); v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }
    private static int previewColor(ConstructionPlan.Cell cell,PlanningTerrain terrain) {
        if(cell.status()==ConstructionPlan.Status.SHARED)return 0x24B6A2;
        if(cell.status()==ConstructionPlan.Status.MARKER)
            return terrain.block(cell.x(),cell.y(),cell.z()).id().contains("lightning_rod") ||
                terrain.block(cell.x(),cell.y()-1,cell.z()).id().contains("lightning_rod")?0xFFF35A:0xFF3333;
        if(cell.status()!=ConstructionPlan.Status.READY)return 0xFF3333;
        if(cell.material()==RoadMaterial.TREE_WORK)
            return cell.tasks().getFirst().kind()==ConstructionPlan.Kind.PLANT_SAPLING?0x72DD56:0xFF72BC;
        if(cell.material()==RoadMaterial.RETAINING_WALL){
            for(var task:cell.tasks()){
                String actual=terrain.block(task.x(),task.y(),task.z()).id();
                if(!actual.equals(task.expected())&&!actual.equals(task.result()))return 0xFF3333;
            }
            return 0xBA86EE;
        }
        if(cell.material()==RoadMaterial.ROAD_LIGHT){
            if(!terrain.sturdy(cell.x(),cell.y()-1,cell.z()))return 0xFF3333;
            for(int y=cell.y();y<=cell.y()+1;y++){
                int at=y;var current=terrain.block(cell.x(),y,cell.z());
                boolean known=cell.tasks().stream().filter(t->t.y()==at).anyMatch(t->t.expected().equals(current.id())||t.result().equals(current.id()));
                if(!known)return 0xFF3333;
            }
            return 0xFFCE38;
        }
        // Validate the first expected state at each coordinate; later tasks may depend on earlier ones.
        var checked=new HashSet<Integer>();
        int expectedHeight=cell.y();
        for(var task:cell.tasks()){
            if(task.kind()==ConstructionPlan.Kind.CUT)expectedHeight=Math.max(expectedHeight,task.y()+1);
            if(task.kind()==ConstructionPlan.Kind.FILL||task.kind()==ConstructionPlan.Kind.RETAIN_FILL)expectedHeight=Math.min(expectedHeight,task.y());
        }
        if(terrain.height(cell.x(),cell.z()).orElse(Integer.MIN_VALUE)!=expectedHeight)return 0xFF3333;
        if(cell.tasks().isEmpty()&&!terrain.block(cell.x(),cell.y()-1,cell.z()).id().equals(cell.material().id))return 0xFF3333;
        for(var t:cell.tasks())if(checked.add(t.y())&&!terrain.block(t.x(),t.y(),t.z()).id().equals(t.expected()))return 0xFF3333;
        for(int y=cell.y();y<cell.y()+2;y++){
            final int at=y;
            boolean plannedClear=cell.tasks().stream().anyMatch(t->t.y()==at&&t.result().equals("minecraft:air"));
            if(!plannedClear&&terrain.block(cell.x(),y,cell.z()).kind()!=ConstructionPlanner.BlockKind.AIR)return 0xFF3333;
        }
        if(cell.tasks().stream().anyMatch(t->t.kind()==ConstructionPlan.Kind.SLAB))return 0x42E0DC;
        if(cell.tasks().stream().anyMatch(t->t.kind()==ConstructionPlan.Kind.RETAIN_FILL||t.kind()==ConstructionPlan.Kind.RETAIN_CUT))return 0xBA86EE;
        if(cell.tasks().stream().anyMatch(t->t.kind()==ConstructionPlan.Kind.CUT))return 0xFF8B24;
        if(cell.tasks().stream().anyMatch(t->t.kind()==ConstructionPlan.Kind.FILL))return 0x44AFFF;
        return switch(cell.material()){
            case DIRT_PATH -> 0xE5C36F;
            case COARSE_DIRT -> 0x986644;
            case PACKED_MUD -> 0xC58C59;
            case MUD_BRICKS -> 0xBD7765;
            case STONE -> 0xB8BDC5;
            case COBBLESTONE -> 0x748793;
            case STONE_BRICKS -> 0xBBB0D0;
            case BRICKS -> 0xB25039;
            case ROAD_LIGHT -> 0xFFCE38;
            case RETAINING_WALL -> 0xBA86EE;
            case TREE_WORK -> 0xFF72BC;
        };
    }
    void tick(MinecraftServer server) {
        if(registry==null)return;
        WorkerTravel.tickSwimmers();
        labels.updateHover(server);
        if(++ticks%20!=0)return;
        clicked.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        orderOffers.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        labels.update(server,registry,employment.markerLabels(registry));
        WorkerTravel.beginTick();
        employment.tick(server,registry,id->surveyOnly(id)||construction.running(registry,id));
        construction.tick(server,registry,employment,this::surveying,this::save);
        if(registry==null)return;
        pending.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        selected.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        surveyOffers.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        surveyCandidates.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        testOffers.keySet().removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        buildOffers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);cancelOffers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);crewTargets.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);removeOffers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        preview.removeIf(id -> server.getPlayerList().getPlayer(id)==null);
        for(var id:List.copyOf(jobs.keySet())) {
            var j=jobs.get(id); var v=j.villager; var point=j.route.get(j.index);
            if(employment.travelling(v.getUUID())){SurveyActivity.release(v);continue;}
            if(!v.isAlive() || v.isRemoved() || !WorkerProfession.isWorker(v)) {
                releaseWorker(v); j.road.finishSurvey(false); jobs.remove(id); save();
                var owner=server.getPlayerList().getPlayer(j.road.owner()); if(owner!=null) message(owner,"Survey interrupted; retry the same road settings for free."); continue;
            }
            if(v.level() instanceof ServerLevel level)WorkerTravel.hold(level,v.blockPosition());
            int index=j.index;
            if(WorkerBoats.ridden(v)==null&&!v.isInWater()&&v.distanceToSqr(point.x()+.5,point.y(),point.z()+.5)<2.25) {
                if(index==j.route.size()-1) {
                    releaseWorker(v);j.road.publishSurvey(j.route); jobs.remove(id);
                    if(v.level() instanceof ServerLevel level)generatePlan(j.road,level);
                    save();
                    var owner=server.getPlayerList().getPlayer(j.road.owner()); if(owner!=null) {message(owner,"Survey complete: "+j.road.name());button(owner,"[View road]","/vw select "+j.road.id());} continue;
                }
                index=Math.min(index+2,j.route.size()-1);
            }
            point=j.route.get(index);
            if(v.level() instanceof ServerLevel level && SurveyActivity.claim(level,v)) {
                WorkerTravel.walk(v,new BlockPos(point.x(),point.y(),point.z()),.65f,1);
            }
            jobs.put(id,new SurveyJob(j.road,v,j.route,index,j.elapsed+1));
        }
        for(var p:server.getPlayerList().getPlayers()) if(preview.contains(p.getUUID())) {
            var road=registry.find(selected.get(p.getUUID())).map(r->(RoadProject)r).orElse(null);
            if(road==null || (road.status()!=ProjectStatus.READY&&road.work().isEmpty()) || !road.markers().getFirst().dimension().equals(p.level().dimension().identifier().toString())) continue;
            var plan=road.constructionPlan().orElse(null);
            if(plan==null)continue;
            var terrain=new PlanningTerrain(p.level());
            int rendered=0;
            int cellIndex=-1;
            for(var cell:plan.cells()) {
                cellIndex++;
                if(p.distanceToSqr(cell.x()+.5,cell.y(),cell.z()+.5)>48*48||!p.level().hasChunk(cell.x()>>4,cell.z()>>4))continue;
                int color=road.work().isPresent()&&road.work().get().done(cellIndex)==cell.tasks().size()&&cell.status()==ConstructionPlan.Status.READY?0x6EE7A0:previewColor(cell,terrain);
                int displayY=cell.material()==RoadMaterial.TREE_WORK?(cell.tasks().getFirst().kind()==ConstructionPlan.Kind.PLANT_SAPLING?cell.y():cell.tasks().getFirst().y()):cell.material()==RoadMaterial.ROAD_LIGHT?cell.y()+1:cell.material()==RoadMaterial.RETAINING_WALL?cell.tasks().getLast().y()+1:Math.max(cell.y(),terrain.height(cell.x(),cell.z()).orElse(cell.y()));
                p.level().sendParticles(p,new DustParticleOptions(color,.9f),false,false,
                    cell.x()+.5,displayY+.15,cell.z()+.5,1,0,0,0,0);
                if(++rendered>=1200)break;
            }
        }
    }
}
