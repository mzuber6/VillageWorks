package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.core.*;
import io.github.mzuber.villageworks.employment.*;
import io.github.mzuber.villageworks.road.*;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.ai.memory.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.storage.LevelResource;

final class EmploymentService {
    private EmploymentRegistry data;
    private EmploymentStore store;
    private int recruitmentFee=5;
    private int journalTicks;
    private final Map<UUID,UUID> chosenCamp=new HashMap<>(),chosenWorker=new HashMap<>();
    private final Map<UUID,WorkerCamp.Site> moveOffers=new HashMap<>();
    private final Set<UUID> moving=new HashSet<>();
    private final Map<UUID,UUID> dismissOffers=new HashMap<>();
    private record HireOffer(Villager villager,UUID road,int fee){}
    private final Map<UUID,HireOffer> hireOffers=new HashMap<>();
    private record Prepared(WorkerCamp camp,WorkerRecord worker,boolean newCamp,WorkerCamp.Site site){}
    boolean travelling(UUID worker){return data!=null&&data.journeys().stream().anyMatch(j->j.tents().containsKey(worker));}
    private void requireIdle(UUID camp){if(data.journey(camp)!=null)throw new IllegalStateException("Camp is already moving or being set up.");}
    private static void msg(ServerPlayer p,String s){p.sendSystemMessage(Component.literal(s));}
    void load(MinecraftServer server){
        store=new EmploymentStore(server.getWorldPath(LevelResource.ROOT).resolve("villageworks/employment.dat"));
        try{data=store.load();}catch(IOException|RuntimeException e){data=null;System.err.println("Village Works employment disabled: "+e);}
        try{
            var path=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("village-works.properties");
            var props=new Properties();if(java.nio.file.Files.exists(path))try(var in=java.nio.file.Files.newInputStream(path)){props.load(in);}
            recruitmentFee=Math.max(0,Math.min(10000,Integer.parseInt(props.getProperty("employment.additionalWorkerFee","5"))));
            if(!props.containsKey("employment.additionalWorkerFee")){
                props.setProperty("employment.additionalWorkerFee","5");java.nio.file.Files.createDirectories(path.getParent());
                try(var out=java.nio.file.Files.newOutputStream(path)){props.store(out,"Village Works settings");}
            }
        }catch(IOException|RuntimeException e){recruitmentFee=5;}
    }
    void stop(){chosenCamp.clear();chosenWorker.clear();moveOffers.clear();moving.clear();dismissOffers.clear();hireOffers.clear();data=null;}
    private void requireData(){if(data==null)throw new IllegalStateException("Employment registry unavailable");}
    private void save(){
        requireData();try{store.save(data);}catch(IOException e){throw new IllegalStateException("Employment save failed",e);}
    }
    WorkerRecord worker(UUID id){return data==null?null:data.worker(id);}
    WorkerCamp campFor(UUID id){var w=worker(id);return w==null?null:data.camp(w.camp());}
    List<WorkerRecord> constructionWorkers(UUID owner,String dimension,Predicate<UUID> busy){
        if(data==null)return List.of();
        return data.workers().stream().filter(w->w.owner().equals(owner)&&!w.deceased()&&!busy.test(w.entity())&&data.journey(w.camp())==null)
            .filter(w->{var c=data.camp(w.camp());return c!=null&&c.site()!=null&&c.site().dimension().equals(dimension);}).toList();
    }
    void assignConstruction(WorkerRecord w,UUID road){if(!w.assignments().contains(road)){w.assign(road);try{save();}catch(RuntimeException e){w.unassign(road);throw e;}}}
    void detachConstruction(UUID worker,UUID road){
        var w=worker(worker);if(w!=null&&w.assignments().contains(road)){
            w.unassign(road);try{save();}catch(RuntimeException e){w.assign(road);System.err.println("Could not clear old construction assignment: "+e);}
        }
    }
    void checkpoint(){if(data!=null)save();}
    void maintainWorker(WorkerRecord w,Villager v,ServerLevel level,WorkerCamp.Site site){
        remember(w,v);WorkerProfession.employ(v,level);
        var bed=CampWorld.bed(site,w.placement());if(level.hasChunkAt(bed))claimBed(v,level,bed);
    }
    boolean autoMove(WorkerRecord w,ServerLevel level,BlockPos next,ProjectRegistry roads,Predicate<UUID> busy,int distance){
        var camp=campFor(w.entity());var old=camp==null?null:camp.site();
        if(old==null||!camp.autoRelocate()||data.journey(camp.id())!=null||
            CampWorld.fire(old).distSqr(next)<(double)distance*distance)return false;
        var members=data.atCamp(camp.id());
        if(members.stream().anyMatch(m->!m.entity().equals(w.entity())&&busy.test(m.entity())))return false;
        var blocked=reserved(roads,level);
        var slots=List.of(0);
        var target=CampWorld.find(level,next,slots,blocked,16,32).orElse(null);
        if(target==null)return false;
        var placements=new ArrayList<CampLayout.Placement>();var tents=new LinkedHashMap<UUID,CampLayout.Placement>();
        for(var member:members){
            var placement=CampWorld.findTent(level,target,placements,blocked).orElse(null);
            if(placement==null)return false;
            placements.add(placement);tents.put(member.entity(),placement);
        }
        if(!CampWorld.fits(level,target,CampLayout.layout(false,placements),blocked))return false;
        data.journey(new CampJourney(camp.id(),camp.id(),target,tents,false,true,false,new byte[0]));
        try{save();}catch(RuntimeException e){data.finishJourney(camp.id());throw e;}
        return true;
    }
    boolean employed(Villager v){return data!=null&&data.worker(v.getUUID())!=null;}
    boolean eligible(ServerPlayer p,Villager v){
        if(v.isBaby()||!v.isAlive())return false;
        var w=data==null?null:data.worker(v.getUUID());
        return w!=null? !w.deceased()&&data.journey(w.camp())==null&&w.owner().equals(p.getUUID()) : v.getVillagerData().profession().is(VillagerProfession.NONE);
    }
    int recruitment(ServerPlayer p,Villager v,RoadProject road){
        requireData();if(employed(v))return 0;
        return data.projectCamp(p.getUUID(),road.id()).filter(c->data.atCamp(c.id()).stream().anyMatch(w->!w.deceased())).isPresent()?recruitmentFee:0;
    }
    Predicate<BlockPos> campReserved(ServerLevel level){
        var cells=new HashSet<Long>();String dim=CampWorld.dimension(level);
        if(data!=null){
            for(var camp:data.camps())if(camp.site()!=null&&camp.site().dimension().equals(dim)){
                var site=camp.site();
                for(var t:CampLayout.layout(site.generatedMarker(),data.atCamp(camp.id()).stream().map(WorkerRecord::placement).toList()))
                    cells.add(key(site.x()+t.x(),site.z()+t.z()));
                for(var worker:data.atCamp(camp.id())){var entry=CampLayout.entrance(worker.placement());cells.add(key(site.x()+entry.x(),site.z()+entry.z()));}
            }
            for(var journey:data.journeys())if(journey.target().dimension().equals(dim)){
                var site=journey.target();for(var t:CampLayout.layout(false,journey.tents().values()))cells.add(key(site.x()+t.x(),site.z()+t.z()));
                for(var placement:journey.tents().values()){var entry=CampLayout.entrance(placement);cells.add(key(site.x()+entry.x(),site.z()+entry.z()));}
            }
        }
        return p->cells.contains(key(p.getX(),p.getZ()));
    }
    private Predicate<BlockPos> reserved(ProjectRegistry roads,ServerLevel level){
        var cells=new HashSet<Long>();String dim=CampWorld.dimension(level);
        for(var project:roads.all())if(project instanceof RoadProject road&&!road.markers().isEmpty()&&road.markers().getFirst().dimension().equals(dim)){
            for(var m:road.markers())cells.add(key(m.x(),m.z()));
            for(var c:road.route())cells.add(key(c.x(),c.z()));
            road.constructionPlan().ifPresent(plan->{for(var c:plan.cells())cells.add(key(c.x(),c.z()));});
        }
        return p->cells.contains(key(p.getX(),p.getZ()));
    }
    private static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    private Prepared prepare(ServerPlayer p,Villager v,RoadProject road,ProjectRegistry roads,Predicate<BlockPos> reserved){
        requireData();if(!eligible(p,v))throw new IllegalStateException("Worker unavailable");
        var existing=data.worker(v.getUUID());if(existing!=null)return null;
        var camp=data.projectCamp(p.getUUID(),road.id()).orElse(null);boolean newCamp=camp==null;
        if(newCamp)camp=new WorkerCamp(UUID.randomUUID(),p.getUUID(),road.id(),null,true);
        requireIdle(camp.id());int slot=data.freeTent(camp.id());var site=camp.site();var placement=CampLayout.legacy(0);
        if(site!=null){
            if(!site.dimension().equals(CampWorld.dimension(p.level())))throw new IllegalStateException("Camp must be in the same dimension.");
            if(p.level().hasChunkAt(CampWorld.fire(site))){
                if(!CampWorld.intact(p.level(),site))throw new IllegalStateException("Existing camp needs repair.");
                placement=CampWorld.findTent(p.level(),site,data.atCamp(camp.id()).stream().map(WorkerRecord::placement).toList(),reserved)
                    .orElseThrow(()->new IllegalStateException("No suitable tent space around the campfire. Relocate or clear space."));
            }else placement=CampLayout.legacy(slot);
        }else if(newCamp){
            var m=road.markers().getFirst();
            site=CampWorld.find(p.level(),new BlockPos(m.x(),m.y(),m.z()),List.of(slot),reserved).orElse(null);
        }
        var worker=new WorkerRecord(v.getUUID(),p.getUUID(),camp.id(),RoadworkerRole.INSTANCE.id(),slot,v.getVillagerXp(),List.of(road.id()),false);
        worker.placement(placement);remember(worker,v);return new Prepared(camp,worker,newCamp,site);
    }
    void hire(ServerPlayer p,Villager v,RoadProject road,ProjectRegistry roads,ConstructionPlan proposed){
        var blocked=reserved(roads,p.level());
        var extra=new HashSet<Long>();if(proposed!=null)for(var c:proposed.cells())extra.add(key(c.x(),c.z()));
        Predicate<BlockPos> reserved=pos->blocked.test(pos)||extra.contains(key(pos.getX(),pos.getZ()));
        var prepared=prepare(p,v,road,roads,reserved);
        if(prepared==null){var w=data.worker(v.getUUID());w.assign(road.id());save();return;}
        var camp=prepared.camp;var worker=prepared.worker;var site=prepared.site;
        if(prepared.newCamp){camp.site(site);data.addCamp(camp);}
        data.addWorker(worker);
        if(site!=null)data.journey(new CampJourney(camp.id(),camp.id(),site,Map.of(worker.entity(),worker.placement()),true,prepared.newCamp,true,new byte[0]));
        else if(prepared.newCamp){
            var first=road.markers().getFirst();
            if(!p.level().hasChunkAt(new BlockPos(first.x(),first.y(),first.z())))
                data.journey(new CampJourney(camp.id(),camp.id(),new WorkerCamp.Site(first.dimension(),first.x(),first.y(),first.z()-2,false),
                    Map.of(worker.entity(),worker.placement()),true,true,true,new byte[0],true));
        }
        try{save();}catch(RuntimeException e){
            data.finishJourney(camp.id());data.removeWorker(worker.entity());if(prepared.newCamp)data.removeCamp(camp.id());throw e;
        }
        WorkerProfession.employ(v,p.level());
        msg(p,site==null?(data.journey(camp.id())!=null?"Roadworker hired. Traveling to the road to find a campsite.":"Roadworker hired. No safe camp site found; use /vw camps to place a camp."):"Roadworker hired. Traveling to camp at "+site.x()+", "+site.y()+", "+(site.z()+2)+".");
    }
    boolean canRelocate(Villager v,RoadProject road){
        if(data==null)return false;
        var w=data.worker(v.getUUID());
        return w!=null&&!data.camp(w.camp()).homeProject().equals(road.id());
    }
    void relocateForSurvey(ServerPlayer p,Villager v,RoadProject road,ProjectRegistry roads,ConstructionPlan proposed){
        if(!eligible(p,v)||!canRelocate(v,road))throw new IllegalStateException("Worker cannot relocate.");
        var w=data.worker(v.getUUID());var source=ownCamp(p,w.camp());requireIdle(source.id());
        var dest=data.projectCamp(p.getUUID(),road.id()).orElse(null);boolean newCamp=dest==null;
        var level=p.level();var dim=CampWorld.dimension(level);
        if(source.site()!=null&&!source.site().dimension().equals(dim))throw new IllegalStateException("Camp must be in the same dimension.");
        var roadBlocked=reserved(roads,level);var footprint=new HashSet<Long>();
        for(var c:proposed.cells())footprint.add(key(c.x(),c.z()));
        Predicate<BlockPos> blocked=pos->roadBlocked.test(pos)||footprint.contains(key(pos.getX(),pos.getZ()));
        WorkerCamp.Site target;CampLayout.Placement placement;
        if(newCamp){
            var first=road.markers().getFirst();
            target=CampWorld.find(level,new BlockPos(first.x(),first.y(),first.z()),List.of(0),blocked)
                .orElseThrow(()->new IllegalStateException("No safe campsite near the new road. Clear ground or survey from the current camp."));
            dest=new WorkerCamp(UUID.randomUUID(),p.getUUID(),road.id(),null,true);placement=CampLayout.legacy(0);
        }else{
            requireIdle(dest.id());data.freeTent(dest.id());target=dest.site();
            if(target==null||!dim.equals(target.dimension())||!CampWorld.intact(level,target))
                throw new IllegalStateException("The destination camp needs to be placed, loaded and intact.");
            placement=CampWorld.findTent(level,target,data.atCamp(dest.id()).stream().map(WorkerRecord::placement).toList(),blocked)
                .orElseThrow(()->new IllegalStateException("No tent space at the destination camp."));
        }
        boolean last=data.atCamp(source.id()).size()==1;boolean noOld=source.site()==null;
        if(newCamp)data.addCamp(dest);
        boolean alreadyAssigned=w.assignments().contains(road.id());
        try{
            w.assign(road.id());remember(w,v);
            data.journey(new CampJourney(source.id(),dest.id(),target,Map.of(w.entity(),placement),noOld,last,noOld,new byte[0]));
            save();
        }catch(RuntimeException e){
            data.finishJourney(source.id());if(!alreadyAssigned)w.unassign(road.id());if(newCamp)data.removeCamp(dest.id());throw e;
        }
        msg(p,"Relocating this worker to "+road.name()+" camp before the survey.");
    }
    Map<io.github.mzuber.villageworks.road.RoadMarker,String> markerLabels(ProjectRegistry roads){
        var result=new HashMap<io.github.mzuber.villageworks.road.RoadMarker,String>();
        if(data!=null)for(var camp:data.camps())if(camp.site()!=null){
            var site=camp.site();result.put(new io.github.mzuber.villageworks.road.RoadMarker(site.dimension(),site.x(),site.y(),site.z()+2),name(roads,camp.homeProject())+" - Camp");
            result.put(new RoadMarker(site.dimension(),site.x()-2,site.y(),site.z()),"Supply chest");
            result.put(new RoadMarker(site.dimension(),site.x()+2,site.y(),site.z()),"Recovered materials chest");
        }
        return result;
    }
    void hireList(ServerPlayer p,Villager v,ProjectRegistry roads){
        if(employed(v))throw new IllegalStateException("Already employed; assign a road instead.");
        var rows=roads.ownedBy(p.getUUID()).stream().filter(r->r instanceof RoadProject road&&road.status()==ProjectStatus.READY&&
            road.constructionPlan().map(ConstructionPlan::buildable).orElse(false)&&!road.markers().isEmpty()&&
            road.markers().getFirst().dimension().equals(CampWorld.dimension(p.level())))
            .map(r->row(r.name(),"Recruitment: "+(p.isCreative()?0:recruitment(p,v,(RoadProject)r))+" emeralds","vw hireoffer "+r.id())).limit(512).toList();
        send(p,"Hire roadworker","Choose a surveyed road. Construction labor is charged when commissioned.",rows,List.of(action("Survey a road","vw surveyroads")));
    }
    void hireOffer(ServerPlayer p,Villager v,UUID roadId,ProjectRegistry roads){
        var road=roads.find(roadId).filter(r->r.owner().equals(p.getUUID())&&r instanceof RoadProject selected&&selected.status()==ProjectStatus.READY&&
            selected.constructionPlan().map(ConstructionPlan::buildable).orElse(false)&&!selected.markers().isEmpty()&&
            selected.markers().getFirst().dimension().equals(CampWorld.dimension(p.level()))).map(r->(RoadProject)r).orElseThrow(()->new IllegalStateException("Road unavailable"));
        if(employed(v)||!eligible(p,v))throw new IllegalStateException("Worker unavailable");
        hireOffers.put(p.getUUID(),new HireOffer(v,road.id(),p.isCreative()?0:recruitment(p,v,road)));
        send(p,"Confirm hire",road.name()+" | Recruitment: "+(p.isCreative()?0:recruitment(p,v,road))+" emeralds",List.of(),
            List.of(action("Hire worker","vw hireconfirm"),action("Back","vw hirelist")));
    }
    void hireConfirm(ServerPlayer p,Villager v,ProjectRegistry roads){
        var offer=hireOffers.get(p.getUUID());if(offer==null||offer.villager!=v||employed(v))throw new IllegalStateException("Choose an available worker and road.");
        var road=roads.find(offer.road).filter(r->r.owner().equals(p.getUUID())&&r instanceof RoadProject selected&&selected.status()==ProjectStatus.READY&&
            selected.constructionPlan().map(ConstructionPlan::buildable).orElse(false)&&!selected.markers().isEmpty()&&
            selected.markers().getFirst().dimension().equals(CampWorld.dimension(p.level()))).map(r->(RoadProject)r).orElseThrow(()->new IllegalStateException("Road unavailable"));
        int fee=p.isCreative()?0:recruitment(p,v,road);
        if(fee!=offer.fee)throw new IllegalStateException("Recruitment fee changed; reopen the hire offer.");
        var inv=p.getInventory();int total=0;for(int i=0;i<36;i++)if(inv.getItem(i).is(Items.EMERALD))total+=inv.getItem(i).getCount();
        if(total<fee)throw new IllegalStateException("Recruitment costs "+fee+" emeralds");
        var before=new HashMap<Integer,ItemStack>();
        for(int i=0;i<36&&fee>0;i++)if(inv.getItem(i).is(Items.EMERALD)){
            var stack=inv.getItem(i);before.put(i,stack.copy());int n=Math.min(fee,stack.getCount());stack.shrink(n);fee-=n;
        }
        try{hire(p,v,road,roads,road.constructionPlan().orElse(null));}
        catch(RuntimeException e){before.forEach(inv::setItem);inv.setChanged();throw e;}
        inv.setChanged();hireOffers.remove(p.getUUID());camps(p,roads);
    }
    private static boolean send(ServerPlayer p,String title,String subtitle,List<RoadMenuPayload.Row> rows,List<RoadMenuPayload.Row> actions){
        if(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,RoadMenuPayload.TYPE)){
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new RoadMenuPayload("employment",title,subtitle,rows,actions));return true;
        }
        var body=new StringBuilder(subtitle);var buttons=new ArrayList<net.minecraft.server.dialog.ActionButton>();
        for(var row:rows){body.append("\n").append(row.label()).append(": ").append(row.detail());if(!row.command().isEmpty())buttons.add(SurveyDialogs.button(row.label(),"/"+row.command()));}
        for(var row:actions)buttons.add(SurveyDialogs.button(row.label(),"/"+row.command()));
        SurveyDialogs.open(p,title,body.toString(),List.of(),buttons);return true;
    }
    private static RoadMenuPayload.Row row(String name,String detail,String cmd){return new RoadMenuPayload.Row(name,detail,cmd,false);}
    private static RoadMenuPayload.Row action(String name,String cmd){return row(name,"",cmd);}
    private static String name(ProjectRegistry roads,UUID id){return roads.find(id).map(AbstractProject::name).orElse("Unknown project");}
    void camps(ServerPlayer p,ProjectRegistry roads){
        requireData();var rows=data.camps().stream().filter(c->c.owner().equals(p.getUUID())).limit(512)
            .map(c->row(name(roads,c.homeProject())+" camp",data.atCamp(c.id()).size()+" workers | "+(c.site()==null?"Awaiting placement":c.site().x()+", "+c.site().y()+", "+(c.site().z()+2)),"vw camp "+c.id())).toList();
        send(p,"Worker camps","Select a camp to manage workers and supplies.",rows,List.of(action("Road projects","vw list")));
    }
    private WorkerCamp ownCamp(ServerPlayer p,UUID id){
        requireData();var c=data.camp(id);if(c==null||!c.owner().equals(p.getUUID()))throw new IllegalStateException("Camp not found");return c;
    }
    private WorkerRecord ownWorker(ServerPlayer p,UUID id){
        requireData();var w=data.worker(id);if(w==null||!w.owner().equals(p.getUUID()))throw new IllegalStateException("Worker not found");return w;
    }
    Optional<WorkerCamp> atMarker(ServerLevel level,BlockPos pos){
        if(data==null)return Optional.empty();
        return data.camps().stream().filter(c->c.site()!=null&&c.site().dimension().equals(CampWorld.dimension(level))&&CampWorld.fire(c.site()).equals(pos)).findFirst();
    }
    boolean markerAction(ServerPlayer p,BlockPos pos,ProjectRegistry roads){
        if(!moving.contains(p.getUUID()))return false;
        var camp=ownCamp(p,chosenCamp.get(p.getUUID()));
        if(data.journeys().stream().anyMatch(j->j.target().dimension().equals(CampWorld.dimension(p.level()))&&CampWorld.fire(j.target()).equals(pos))||atMarker(p.level(),pos).isPresent()||reserved(roads,p.level()).test(pos))throw new IllegalStateException("Choose an unregistered campfire away from roads.");
        var site=new WorkerCamp.Site(CampWorld.dimension(p.level()),pos.getX(),pos.getY(),pos.getZ()-2,false);
        if(camp.site()!=null&&!camp.site().dimension().equals(site.dimension()))throw new IllegalStateException("Camp relocation must remain in its dimension.");
        moveOffers.put(p.getUUID(),site);
        send(p,"Confirm camp relocation","Camp structures will move; supplies transfer free.",List.of(row("New location",site.x()+", "+site.y()+", "+(site.z()+2),"")),
            List.of(action("Relocate camp","vw campmoveconfirm"),action("Cancel","vw camp "+camp.id())));
        return true;
    }
    void campMenu(ServerPlayer p,UUID id,ProjectRegistry roads,Predicate<UUID> surveying){
        var camp=ownCamp(p,id);chosenCamp.put(p.getUUID(),id);dismissOffers.remove(p.getUUID());moving.remove(p.getUUID());moveOffers.remove(p.getUUID());
        var rows=new ArrayList<RoadMenuPayload.Row>();
        for(var w:data.atCamp(id)){
            var entity=p.level().getEntityInAnyDimension(w.entity());
            String label=entity instanceof Villager v&&v.getCustomName()!=null?v.getCustomName().getString():"Roadworker "+(w.tent()+1);
            rows.add(row(label,w.deceased()?"Deceased":travelling(w.entity())?"Traveling / setting up":surveying.test(w.entity())?"Working":w.assignments().isEmpty()?"Available":"Assigned: "+name(roads,w.assignments().getFirst()),"vw worker "+w.entity()));
        }
        var site=camp.site();
        if(site!=null){
            rows.add(row("Supply chest",(site.x()-2)+", "+site.y()+", "+site.z(),""));
            rows.add(row("Recovered materials chest",(site.x()+2)+", "+site.y()+", "+site.z(),""));
            if(site.dimension().equals(CampWorld.dimension(p.level()))&&CampWorld.intact(p.level(),site)){
                try{
                    var supplied=new HashMap<String,Integer>();
                    for(boolean recovery:new boolean[]{false,true})for(var stack:CampWorld.contents(p.level(),site,recovery))if(!stack.isEmpty())
                        supplied.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
                    var required=new TreeMap<String,Integer>();
                    var projects=new LinkedHashSet<UUID>();for(var w:data.atCamp(camp.id()))if(!w.deceased())projects.addAll(w.assignments());
                    for(var id2:projects)roads.find(id2).filter(r->r instanceof RoadProject).map(r->(RoadProject)r).ifPresent(road->{
                        if(road.status()==ProjectStatus.COMPLETED||road.status()==ProjectStatus.CANCELLED)return;
                        road.constructionPlan().ifPresent(plan->{
                            var work=road.work().orElse(null);
                            if(work==null)plan.materials().forEach((material,n)->required.merge(material,n,Integer::sum));
                            else{
                                for(int i=0;i<plan.cells().size();i++){var tasks=plan.cells().get(i).tasks();for(int t=work.done(i);t<tasks.size();t++)if(!tasks.get(t).supply().isEmpty())required.merge(tasks.get(t).supply(),1,Integer::sum);}
                                for(var member:work.members()){
                                    var builder=data.worker(member.worker());
                                    if(builder!=null&&builder.camp().equals(camp.id())){member.supplies().forEach((material,n)->supplied.merge(material,n,Integer::sum));member.recovered().forEach((material,n)->supplied.merge(material,n,Integer::sum));}
                                }
                            }
                        });
                    });
                    required.forEach((material,n)->rows.add(row(material.replace("minecraft:","").replace('_',' '),
                        "Supplied "+supplied.getOrDefault(material,0)+" / "+n,"")));
                }catch(RuntimeException ignored){rows.add(row("Supply status","Chest unavailable",""));}
            }
        }
        var journey=data.journey(camp.id());
        String detail=journey!=null?(journey.packed()?"Traveling / waiting for clear destination":"Gathering at old camp"):site==null?"Awaiting camp placement":(site.dimension().equals(CampWorld.dimension(p.level()))&&CampWorld.intact(p.level(),site)?"Camp ready":"Camp unavailable or damaged")+" | "+site.x()+", "+site.y()+", "+(site.z()+2);
        send(p,name(roads,camp.homeProject())+" camp",detail,rows,List.of(action(site==null?"Place camp":"Relocate camp","vw campmove"),
            action(camp.autoRelocate()?"Auto relocation: on":"Auto relocation: off","vw campauto"),action("All camps","vw camps")));
    }
    void workerMenu(ServerPlayer p,UUID id,ProjectRegistry roads,Predicate<UUID> surveying){
        var w=ownWorker(p,id);chosenWorker.put(p.getUUID(),id);chosenCamp.put(p.getUUID(),w.camp());dismissOffers.remove(p.getUUID());moving.remove(p.getUUID());moveOffers.remove(p.getUUID());
        var rows=w.assignments().stream().map(job->row(name(roads,job),"Queued construction assignment","vw unassign "+job)).toList();
        var buttons=new ArrayList<RoadMenuPayload.Row>();
        if(!w.deceased()&&!surveying.test(id)&&data.journey(w.camp())==null){buttons.add(action("Transfer to another camp","vw transferlist"));buttons.add(action("Assign a road","vw assignlist"));buttons.add(action("Survey a road","vw workersurvey "+w.entity()));}
        if(!surveying.test(id)&&data.journey(w.camp())==null)buttons.add(action("Dismiss worker","vw dismissworker"));
        buttons.add(action("Camp","vw camp "+w.camp()));
        send(p,"Roadworker "+(w.tent()+1),w.deceased()?"Deceased":travelling(id)?"Camp journey in progress":surveying.test(id)?"Work in progress":"Click a queued road to remove it. Commission construction from the road menu.",rows,buttons);
    }
    Villager surveyWorker(ServerPlayer p,UUID id){
        var w=ownWorker(p,id);var e=p.level().getEntityInAnyDimension(w.entity());
        if(w.deceased()||travelling(id)||!(e instanceof Villager v)||v.level()!=p.level()||p.distanceToSqr(v)>36)throw new IllegalStateException("Talk to the nearby worker.");
        return v;
    }
    void assignList(ServerPlayer p,ProjectRegistry roads){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));if(w.deceased())throw new IllegalStateException("Worker is deceased");
        var rows=roads.ownedBy(p.getUUID()).stream().filter(r->r instanceof RoadProject road&&road.status()==ProjectStatus.READY&&road.constructionPlan().map(ConstructionPlan::buildable).orElse(false))
            .map(r->row(r.name(),"Queue construction | Commission from road menu","vw assignroad "+r.id())).limit(512).toList();
        send(p,"Assign construction road","Choose a surveyed, buildable road.",rows,List.of(action("Back","vw worker "+w.entity())));
    }
    void assign(ServerPlayer p,UUID roadId,ProjectRegistry roads,Predicate<UUID> surveying){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));requireIdle(w.camp());if(w.deceased()||surveying.test(w.entity()))throw new IllegalStateException("Worker unavailable");
        var r=roads.find(roadId).filter(x->x.owner().equals(p.getUUID())&&x instanceof RoadProject road&&road.status()==ProjectStatus.READY&&road.constructionPlan().map(ConstructionPlan::buildable).orElse(false)).orElseThrow(()->new IllegalStateException("Road not buildable"));
        w.assign(r.id());save();workerMenu(p,w.entity(),roads,surveying);
    }
    void unassign(ServerPlayer p,UUID roadId,ProjectRegistry roads,Predicate<UUID> surveying){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));if(surveying.test(w.entity()))throw new IllegalStateException("Worker surveying");
        w.unassign(roadId);save();workerMenu(p,w.entity(),roads,surveying);
    }
    void move(ServerPlayer p,Predicate<UUID> surveying){
        var camp=ownCamp(p,chosenCamp.get(p.getUUID()));requireIdle(camp.id());if(data.atCamp(camp.id()).stream().anyMatch(w->surveying.test(w.entity())))throw new IllegalStateException("Wait for the camp's surveys to finish.");
        moving.add(p.getUUID());moveOffers.remove(p.getUUID());msg(p,"Place an unregistered campfire at the new campsite and right-click it. Relocation is free.");
    }
    void confirmMove(ServerPlayer p,ProjectRegistry roads,Predicate<UUID> surveying){
        var camp=ownCamp(p,chosenCamp.get(p.getUUID()));requireIdle(camp.id());var site=moveOffers.get(p.getUUID());
        if(!moving.contains(p.getUUID())||site==null||!site.dimension().equals(CampWorld.dimension(p.level()))||
            p.distanceToSqr(site.x()+.5,site.y()+.5,site.z()+2.5)>36||!(p.level().getBlockState(CampWorld.fire(site)).getBlock() instanceof CampfireBlock))
            throw new IllegalStateException("Right-click the new campfire again.");
        if(data.atCamp(camp.id()).stream().anyMatch(w->surveying.test(w.entity())))throw new IllegalStateException("Wait for surveys");
        if(atMarker(p.level(),CampWorld.fire(site)).isPresent()||reserved(roads,p.level()).test(CampWorld.fire(site)))
            throw new IllegalStateException("That campfire is now reserved. Select another site.");
        var workers=data.atCamp(camp.id());var oldPlacements=workers.stream().map(WorkerRecord::placement).toList();var old=camp.site();
        var placements=new ArrayList<CampLayout.Placement>();
        var blocked=reserved(roads,p.level());
        for(var worker:workers)placements.add(CampWorld.findTent(p.level(),site,placements,blocked)
            .orElseThrow(()->new IllegalStateException("No room for all tents at the new camp.")));
        var tiles=CampLayout.layout(false,placements).stream().filter(t->t.material()!=CampLayout.Material.CAMPFIRE).toList();
        if(!CampWorld.fits(p.level(),site,tiles,blocked))throw new IllegalStateException("New camp needs clear ground.");
        var members=new LinkedHashMap<UUID,CampLayout.Placement>();
        for(int i=0;i<workers.size();i++)members.put(workers.get(i).entity(),placements.get(i));
        if(workers.stream().noneMatch(w->!w.deceased()))throw new IllegalStateException("Camp needs a living worker.");
        data.journey(new CampJourney(camp.id(),camp.id(),site,members,old==null,true,old==null,new byte[0]));
        save();moving.remove(p.getUUID());moveOffers.remove(p.getUUID());
        msg(p,"Camp move ordered. Workers will gather, pack, travel, and set up.");
        campMenu(p,camp.id(),roads,surveying);
    }
    void transferList(ServerPlayer p,ProjectRegistry roads,Predicate<UUID> surveying){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));requireIdle(w.camp());if(w.deceased()||surveying.test(w.entity()))throw new IllegalStateException("Worker unavailable.");
        var source=data.camp(w.camp());
        var rows=data.camps().stream().filter(c->c.owner().equals(p.getUUID())&&!c.id().equals(w.camp())&&c.site()!=null&&data.journey(c.id())==null&&data.atCamp(c.id()).size()<8
            &&(source.site()==null||source.site().dimension().equals(c.site().dimension())))
            .map(c->row(name(roads,c.homeProject())+" camp","Move this worker and their tent","vw transfercamp "+c.id())).limit(512).toList();
        send(p,"Transfer worker","Choose a destination camp. Other workers and their supplies stay behind.",rows,List.of(action("Back","vw worker "+w.entity())));
    }
    void transfer(ServerPlayer p,UUID id,ProjectRegistry roads,Predicate<UUID> surveying){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));var source=ownCamp(p,w.camp());var dest=ownCamp(p,id);
        requireIdle(source.id());requireIdle(dest.id());
        if(w.deceased()||surveying.test(w.entity())||source.id().equals(id)||dest.site()==null||!dest.site().dimension().equals(CampWorld.dimension(p.level())))
            throw new IllegalStateException("Worker or destination camp unavailable.");
        data.freeTent(id);
        if(source.site()!=null&&!source.site().dimension().equals(dest.site().dimension()))throw new IllegalStateException("Camps must be in the same dimension.");
        var placement=CampLayout.legacy(data.freeTent(id));
        if(p.level().hasChunkAt(CampWorld.fire(dest.site()))){
            if(!CampWorld.intact(p.level(),dest.site()))throw new IllegalStateException("Destination camp needs repair.");
            placement=CampWorld.findTent(p.level(),dest.site(),data.atCamp(id).stream().map(WorkerRecord::placement).toList(),reserved(roads,p.level()))
                .orElseThrow(()->new IllegalStateException("No tent space at destination."));
        }
        boolean last=data.atCamp(source.id()).size()==1;
        data.journey(new CampJourney(source.id(),id,dest.site(),Map.of(w.entity(),placement),source.site()==null,last,source.site()==null,new byte[0]));save();
        msg(p,"Transfer ordered. Worker will pack their tent and walk to the destination.");
        workerMenu(p,w.entity(),roads,surveying);
    }
    private static void remember(WorkerRecord w,Villager v){
        if(v.level() instanceof ServerLevel level){var p=v.blockPosition();w.lastLocation(new WorkerCamp.Site(CampWorld.dimension(level),p.getX(),p.getY(),p.getZ(),false));}
    }
    private static boolean near(Villager v,BlockPos pos){return WorkerBoats.ridden(v)==null&&!v.isInWater()&&v.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=16;}
    private static byte[] cargo(ServerLevel level,List<ItemStack> supplies,List<ItemStack> recovered){
        try{
            var ops=net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE,level.registryAccess());
            var tag=new net.minecraft.nbt.CompoundTag();
            var codec=ItemStack.OPTIONAL_CODEC.listOf();
            tag.put("supplies",codec.encodeStart(ops,supplies).getOrThrow());
            tag.put("recovered",codec.encodeStart(ops,recovered).getOrThrow());
            var out=new java.io.ByteArrayOutputStream();net.minecraft.nbt.NbtIo.writeCompressed(tag,out);return out.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private static List<List<ItemStack>> unpack(ServerLevel level,byte[] contents){
        if(contents.length==0)return List.of();
        try{
            var tag=net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(contents),net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var codec=ItemStack.OPTIONAL_CODEC.listOf();
            var ops=net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE,level.registryAccess());
            return List.of(codec.parse(ops,tag.get("supplies")).getOrThrow(),codec.parse(ops,tag.get("recovered")).getOrThrow());
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private static List<ItemStack> merge(List<ItemStack> existing,List<ItemStack> cargo){
        var result=new ArrayList<>(existing.stream().map(ItemStack::copy).toList());
        for(var stack:cargo)if(!stack.isEmpty()){
            var rest=stack.copy();
            for(var slot:result)if(ItemStack.isSameItemSameComponents(slot,rest)){
                int n=Math.min(rest.getCount(),Math.max(0,slot.getMaxStackSize()-slot.getCount()));slot.grow(n);rest.shrink(n);if(rest.isEmpty())break;
            }
            if(!rest.isEmpty())for(int i=0;i<result.size();i++)if(result.get(i).isEmpty()){result.set(i,rest);rest=ItemStack.EMPTY;break;}
            if(!rest.isEmpty())throw new IllegalStateException("Destination chest needs more free space.");
        }
        return result;
    }
    private List<CampLayout.Tile> destinationTiles(ServerLevel level,CampJourney j){
        var tiles=new ArrayList<CampLayout.Tile>();
        if(j.buildsShared(data.camp(j.destination()).site()==null)){
            tiles.addAll(CampLayout.shared(false));
            if(level.hasChunkAt(CampWorld.fire(j.target()))&&level.getBlockState(CampWorld.fire(j.target())).getBlock() instanceof CampfireBlock)
                tiles.removeIf(t->t.material()==CampLayout.Material.CAMPFIRE);
        }
        for(var placement:j.tents().values())tiles.addAll(CampLayout.tent(placement));
        return tiles;
    }
    private void advanceJourney(MinecraftServer server,ProjectRegistry roads,CampJourney j){
        var source=data.camp(j.source());var dest=data.camp(j.destination());
        if(source==null||dest==null)return;
        var old=source.site();var target=j.target();
        var level=java.util.stream.StreamSupport.stream(server.getAllLevels().spliterator(),false).filter(l->CampWorld.dimension(l).equals(target.dimension())).findFirst().orElse(null);
        if(level==null)return;
        var goal=CampWorld.fire(j.packed()?target:old);
        var live=new ArrayList<Villager>();
        for(var id:j.tents().keySet()){
            var w=data.worker(id);if(w==null||w.deceased())continue;
            if(!(level.getEntityInAnyDimension(id) instanceof Villager v)||v.level()!=level||!v.isAlive()){
                var last=w.lastLocation();
                if(last!=null&&last.dimension().equals(target.dimension()))WorkerTravel.hold(level,CampWorld.origin(last));
                return;
            }
            remember(w,v);WorkerTravel.hold(level,v.blockPosition());live.add(v);
        }
        if(live.isEmpty())return;
        boolean arrived=true;
        for(var v:live)if(!near(v,goal)){WorkerTravel.walk(v,goal,.65f,2);arrived=false;}
        if(!arrived)return;
        var blocked=reserved(roads,level);
        if(j.searchSite()){
            var site=CampWorld.find(level,goal,List.of(0),blocked).orElse(null);
            if(site==null){
                data.finishJourney(j.source());save();var owner=server.getPlayerList().getPlayer(source.owner());
                if(owner!=null)msg(owner,"Worker reached the road, but no safe campsite was found. Use /vw camps to place one.");
                return;
            }
            source.site(site);
            data.journey(new CampJourney(j.source(),j.destination(),site,j.tents(),true,true,true,new byte[0]));
            save();return;
        }
        if(j.packed()&&!j.buildsShared(dest.site()==null)&&(!j.source().equals(j.destination())||j.setup()&&!j.shared())){
            if(!CampWorld.intact(level,target))return;
            var members=j.tents();var occupied=data.atCamp(dest.id()).stream().filter(w->!members.containsKey(w.entity())).map(WorkerRecord::placement).toList();
            var id=j.tents().keySet().iterator().next();
            var placement=CampWorld.findTent(level,target,occupied,blocked).orElse(null);
            if(placement==null)return;
            j=new CampJourney(j.source(),j.destination(),target,Map.of(id,placement),j.setup(),j.shared(),true,j.cargo());
        }
        if(!j.packed()&&j.shared()&&!j.buildsShared(dest.site()==null))WorkerTravel.hold(level,CampWorld.fire(target));
        var tiles=j.packed()?destinationTiles(level,j):List.<CampLayout.Tile>of();
        if(j.packed()&&!CampWorld.fits(level,target,tiles,blocked))return;
        if(!j.packed()){
            var oldTiles=new ArrayList<CampLayout.Tile>();
            for(var id:j.tents().keySet())oldTiles.addAll(CampLayout.tent(data.worker(id).placement()));
            if(j.shared())oldTiles.addAll(CampLayout.shared(old.generatedMarker()));
            CampWorld.requireLoaded(level,old,oldTiles);
            byte[] contents=new byte[0];
            List<ItemStack> supplies=null,recovered=null;
            if(j.shared()){
                supplies=CampWorld.contents(level,old,false);recovered=CampWorld.contents(level,old,true);
                if(!j.buildsShared(dest.site()==null)){
                    merge(CampWorld.contents(level,target,false),supplies);merge(CampWorld.contents(level,target,true),recovered);
                }
                contents=cargo(level,supplies,recovered);
            }
            for(var v:live){
                WorkerTravel.stop(v);
                if(v.isSleeping())v.stopSleeping();
                v.releasePoi(MemoryModuleType.HOME);v.getBrain().eraseMemory(MemoryModuleType.HOME);
            }
            // Keep the packed inventory in the persistent order before removing world blocks.
            data.journey(j.packed(contents));
            try{save();}catch(RuntimeException e){data.journey(j);throw e;}
            if(j.shared()){CampWorld.putContents(level,old,false,empty(supplies.size()));CampWorld.putContents(level,old,true,empty(recovered.size()));}
            CampWorld.remove(level,old,oldTiles);
            return;
        }
        boolean newShared=j.buildsShared(dest.site()==null);
        var contents=unpack(level,j.cargo());
        List<ItemStack> supplies=null,recovered=null;
        if(!contents.isEmpty()){
            supplies=newShared?contents.get(0):merge(CampWorld.contents(level,target,false),contents.get(0));
            recovered=newShared?contents.get(1):merge(CampWorld.contents(level,target,true),contents.get(1));
        }
        CampWorld.place(level,target,tiles,blocked);
        try{
            if(newShared){CampWorld.contents(level,target,false);CampWorld.contents(level,target,true);}
            if(supplies!=null){CampWorld.putContents(level,target,false,supplies);CampWorld.putContents(level,target,true,recovered);}
        }catch(RuntimeException e){CampWorld.remove(level,target,tiles);throw e;}
        for(var entry:j.tents().entrySet()){
            var w=data.worker(entry.getKey());
            if(j.source().equals(j.destination()))w.placement(entry.getValue());
            else w.transfer(dest.id(),data.freeTent(dest.id()),entry.getValue());
        }
        if(j.source().equals(j.destination()))source.site(target);
        else{if(newShared)dest.site(target);if(data.atCamp(source.id()).isEmpty())data.removeCamp(source.id());}
        data.finishJourney(j.source());save();
        for(var v:live){WorkerTravel.stop(v);v.getNavigation().stop();v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);}
        var owner=server.getPlayerList().getPlayer(dest.owner());if(owner!=null)msg(owner,"Worker camp setup complete.");
    }
    private static List<ItemStack> empty(int n){return java.util.Collections.nCopies(n,ItemStack.EMPTY);}
    void toggleAuto(ServerPlayer p,ProjectRegistry roads,Predicate<UUID> surveying){
        var camp=ownCamp(p,chosenCamp.get(p.getUUID()));camp.autoRelocate(!camp.autoRelocate());save();campMenu(p,camp.id(),roads,surveying);
    }
    void dismissOffer(ServerPlayer p,Predicate<UUID> surveying){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));requireIdle(w.camp());if(surveying.test(w.entity()))throw new IllegalStateException("Wait for survey");
        dismissOffers.put(p.getUUID(),w.entity());
        send(p,"Dismiss roadworker","Removes their tent; the final worker's camp supplies are returned.",List.of(),List.of(action("Confirm dismissal","vw dismissconfirm"),action("Cancel","vw worker "+w.entity())));
    }
    void dismiss(ServerPlayer p,ProjectRegistry roads,Predicate<UUID> surveying){
        var w=ownWorker(p,chosenWorker.get(p.getUUID()));requireIdle(w.camp());if(surveying.test(w.entity()))throw new IllegalStateException("Wait for survey");
        if(!w.entity().equals(dismissOffers.remove(p.getUUID())))throw new IllegalStateException("Open the dismissal confirmation first.");
        var camp=ownCamp(p,w.camp());var site=camp.site();var entity=p.level().getEntityInAnyDimension(w.entity());
        if(!w.deceased()&&!(entity instanceof Villager))throw new IllegalStateException("Load the worker before dismissing.");
        boolean last=data.atCamp(camp.id()).size()==1;
        if(site!=null){
            var tiles=last?CampLayout.layout(site.generatedMarker(),List.of(w.placement())):CampLayout.tent(w.placement());
            CampWorld.requireLoaded(p.level(),site,tiles);
            if(last){
                var supplies=CampWorld.contents(p.level(),site,false);var recovered=CampWorld.contents(p.level(),site,true);
                CampWorld.putContents(p.level(),site,false,empty(supplies.size()));CampWorld.putContents(p.level(),site,true,empty(recovered.size()));
                CampWorld.remove(p.level(),site,tiles);
                for(var stack:supplies)if(!stack.isEmpty())p.getInventory().placeItemBackInInventory(stack);
                for(var stack:recovered)if(!stack.isEmpty())p.getInventory().placeItemBackInInventory(stack);
            }else CampWorld.remove(p.level(),site,tiles);
        }
        if(entity instanceof Villager v&&v.level() instanceof ServerLevel level){
            if(v.isSleeping())v.stopSleeping();
            if(site!=null&&v.getBrain().getMemory(MemoryModuleType.HOME).map(home->home.pos().equals(CampWorld.bed(site,w.placement()))).orElse(false)){
                v.releasePoi(MemoryModuleType.HOME);v.getBrain().eraseMemory(MemoryModuleType.HOME);
            }
            WorkerTravel.stop(v);WorkerBoats.recover(v);ConstructionService.clearTool(v);WorkerProfession.dismiss(v,level,w.originalXp());
        }
        data.removeWorker(w.entity());if(last)data.removeCamp(camp.id());save();
        msg(p,"Worker dismissed.");camps(p,roads);
    }
    void death(Entity entity){
        if(data==null)return;var w=data.worker(entity.getUUID());if(w!=null&&!w.deceased()){w.markDeceased();try{save();}catch(RuntimeException e){System.err.println(e);}}
    }
    private static void claimBed(Villager v,ServerLevel level,BlockPos bed){
        var desired=GlobalPos.of(level.dimension(),bed);
        var brain=v.getBrain();
        if(brain.getMemory(MemoryModuleType.HOME).filter(desired::equals).isPresent())return;
        // Only reserve the worker's own bed, never steal an occupied POI.
        if(level.getPoiManager().take(h->h.is(PoiTypes.HOME),(h,pos)->pos.equals(bed),bed,1).isPresent()){
            v.releasePoi(MemoryModuleType.HOME);brain.eraseMemory(MemoryModuleType.HOME);
            brain.setMemory(MemoryModuleType.HOME,desired);
        }
    }
    void tick(MinecraftServer server,ProjectRegistry roads,Predicate<UUID> surveying){
        if(data==null)return;
        chosenCamp.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        chosenWorker.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        moveOffers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        moving.removeIf(id->server.getPlayerList().getPlayer(id)==null);
        hireOffers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        dismissOffers.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        for(var camp:data.camps()){
            var site=camp.site();if(site==null||!site.generatedMarker())continue;
            for(var level:server.getAllLevels())if(CampWorld.dimension(level).equals(site.dimension())&&level.hasChunkAt(CampWorld.origin(site))&&CampWorld.intact(level,site)){
                CampWorld.removeLegacyRod(level,site);camp.site(new WorkerCamp.Site(site.dimension(),site.x(),site.y(),site.z(),false));try{save();}catch(RuntimeException e){System.err.println(e);}break;
            }
        }
        if(!data.journeys().isEmpty()&&++journalTicks%10==0)try{save();}catch(RuntimeException e){System.err.println(e);}
        for(var journey:data.journeys())try{advanceJourney(server,roads,journey);}catch(RuntimeException e){
            // A blocked/unloaded destination leaves the durable order and cargo intact.
        }
        for(var w:data.workers()){
            if(w.deceased()||surveying.test(w.entity())||travelling(w.entity()))continue;
            var camp=data.camp(w.camp());if(camp==null||camp.site()==null)continue;
            var site=camp.site();
            for(var level:server.getAllLevels())if(CampWorld.dimension(level).equals(site.dimension())){
                var entity=level.getEntityInAnyDimension(w.entity());
                if(entity instanceof Villager v&&v.isAlive()&&v.level()==level){
                    remember(w,v);WorkerProfession.employ(v,level);ConstructionService.clearTool(v);
                    if((!CampWorld.intact(level,site)&&WorkerBoats.ridden(v)==null)||v.isSleeping()||v.isOnFire()||v.getLastHurtByMob()!=null)break;
                    var bed=CampWorld.bed(site,w.placement());
                    if(level.hasChunkAt(bed))claimBed(v,level,bed);
                    if(WorkerBoats.ridden(v)!=null||v.distanceToSqr(bed.getX()+.5,bed.getY(),bed.getZ()+.5)>25){
                        WorkerTravel.walk(v,bed,.55f,2);
                    }
                }
                break;
            }
        }
    }
}
