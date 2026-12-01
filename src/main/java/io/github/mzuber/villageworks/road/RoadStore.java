package io.github.mzuber.villageworks.road;

import io.github.mzuber.villageworks.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Versioned per-world storage; replace snapshots atomically. */
public final class RoadStore {
    private final Path file;
    public RoadStore(Path file) { this.file = file; }
    public ProjectRegistry load() throws IOException {
        var registry = new ProjectRegistry();
        if (!Files.exists(file)) return registry;
        try (var in = new DataInputStream(Files.newInputStream(file))) {
            int version=in.readInt(); if(version!=1&&version!=2&&version!=3&&version!=4&&version!=5&&version!=6&&version!=7&&version!=8&&version!=9&&version!=10&&version!=11)throw new IOException("Unsupported road data version");
            for (int n = count(in, 10000); n > 0; n--) {
                UUID id = UUID.fromString(in.readUTF()), owner = UUID.fromString(in.readUTF());
                String name = in.readUTF();
                var status = ProjectStatus.valueOf(in.readUTF());
                boolean savedFlag = in.readBoolean();
                // v1/v2 marked every previously surveyed project paid forever.
                // Only an actually active legacy survey unambiguously deserves a retry.
                boolean retry = version>=3?savedFlag:savedFlag&&status==ProjectStatus.SURVEYING;
                var markers = new ArrayList<RoadMarker>();
                for (int m = count(in, 256); m > 0; m--)
                    markers.add(new RoadMarker(in.readUTF(),in.readInt(),in.readInt(),in.readInt()));
                var route = new ArrayList<RoadPlanner.Point>();
                for (int r = count(in,8192); r > 0; r--)
                    route.add(new RoadPlanner.Point(in.readInt(),in.readInt(),in.readInt()));
                // Interrupted survey can be retried free; route was not approved yet.
                if (status == ProjectStatus.SURVEYING) { status = ProjectStatus.PLANNING; route.clear(); }
                var road=RoadProject.restore(id,owner,name,markers,status,retry,route);road.restoreLighting(false);road.restoreGradeFeatures(false,false);
                if(version>=2) {
                    var style=RoadStyle.valueOf(in.readUTF());var grading=GradingMode.valueOf(in.readUTF());
                    if(version>=6)road.restoreLighting(in.readBoolean());
                    if(version>=7)road.restoreGradeFeatures(in.readBoolean(),in.readBoolean());
                    if(version>=8)road.restoreTreeClearing(in.readBoolean());
                    if(version>=9)road.restorePalette(new RoadPalette(readWeights(in),readWeights(in)));
                    var plan=in.readBoolean()?readPlan(in):null;
                    road.restorePlanning(style,grading,status==ProjectStatus.PLANNING?null:plan);
                }
                if(version>=11&&in.readBoolean())road.restoreParent(UUID.fromString(in.readUTF()));
                if(version>=10&&in.readBoolean())road.restoreMaintenance(readPlan(in));
                if(version>=4&&in.readBoolean()){
                    var plan=road.constructionPlan().orElseThrow(()->new IOException("Work has no plan"));
                    if(version==4){
                        UUID worker=UUID.fromString(in.readUTF());int fee=in.readInt();
                        var work=readProgress(in,plan,worker,fee);
                        var member=work.member(worker);readCargo(in,member.supplies());readCargo(in,member.recovered());
                        member.depot(in.readBoolean());member.relocationChecked(in.readInt());work.note(in.readUTF());member.note(work.note());road.restoreWork(work);
                    }else{
                        int fee=in.readInt(),members=count(in,RoadConstruction.MAX_CREW);
                        if(members<1)throw new IOException("Empty construction crew");
                        UUID first=UUID.fromString(in.readUTF());
                        var work=readProgress(in,plan,first,fee);
                        readMember(in,work,work.member(first),plan);
                        for(int m=1;m<members;m++){
                            UUID worker=UUID.fromString(in.readUTF());
                            if(work.hasWorker(worker))throw new IOException("Duplicate construction worker");
                            readMember(in,work,work.add(worker),plan);
                        }
                        work.note(in.readUTF());road.restoreWork(work);
                    }
                }
                registry.register(road);
            }
        }
        return registry;
    }
    private static RoadConstruction readProgress(DataInputStream in,ConstructionPlan plan,UUID first,int fee)throws IOException{
        var work=new RoadConstruction(first,fee,plan.cells().size());
        int cells=count(in,100000);if(cells!=work.cells()||fee<0)throw new IOException("Invalid work snapshot");
        for(int i=0;i<cells;i++){int done=count(in,4096);if(done>plan.cells().get(i).tasks().size())throw new IOException("Invalid task progress");work.restoreDone(i,done);}
        return work;
    }
    private static void readMember(DataInputStream in,RoadConstruction work,RoadConstruction.Member member,ConstructionPlan plan)throws IOException{
        readCargo(in,member.supplies());readCargo(in,member.recovered());
        member.depot(in.readBoolean());member.relocationChecked(in.readInt());int claim=in.readInt();member.note(in.readUTF());if(claim< -1)throw new IOException("Invalid construction claim");
        if(claim>=0){
            if(claim>=work.cells()||work.claimedByOther(member,claim))throw new IOException("Invalid/duplicate construction claim");
            if(work.done(claim)<plan.cells().get(claim).tasks().size())work.claim(member,claim);
        }
    }
    private static void writeMember(DataOutputStream out,RoadConstruction.Member m)throws IOException{
        writeCargo(out,m.supplies());writeCargo(out,m.recovered());out.writeBoolean(m.depot());out.writeInt(m.relocationChecked());out.writeInt(m.claim());out.writeUTF(m.note());
    }
    private static void readCargo(DataInputStream in,Map<String,Integer> cargo)throws IOException{
        for(int n=count(in,4096);n>0;n--){String key=in.readUTF();int amount=count(in,1000000);if(amount>0)cargo.put(key,amount);}
    }
    private static void writeCargo(DataOutputStream out,Map<String,Integer> cargo)throws IOException{
        out.writeInt(cargo.size());for(var e:cargo.entrySet()){out.writeUTF(e.getKey());out.writeInt(e.getValue());}
    }
    private static Map<RoadMaterial,Integer> readWeights(DataInputStream in)throws IOException{
        var weights=new EnumMap<RoadMaterial,Integer>(RoadMaterial.class);
        for(int n=count(in,RoadPalette.MATERIALS.size());n>0;n--){
            var material=RoadMaterial.valueOf(in.readUTF());int weight=in.readInt();
            if(!RoadPalette.MATERIALS.contains(material)||weight<1||weight>100||weights.putIfAbsent(material,weight)!=null)
                throw new IOException("Invalid saved road palette");
        }
        return weights;
    }
    private static void writeWeights(DataOutputStream out,Map<RoadMaterial,Integer> weights)throws IOException{
        out.writeInt(weights.size());
        for(var entry:weights.entrySet()){
            out.writeUTF(entry.getKey().name());out.writeInt(entry.getValue());
        }
    }
    private static ConstructionPlan readPlan(DataInputStream in)throws IOException {
        var cells=new ArrayList<ConstructionPlan.Cell>();
        for(int n=count(in,100000);n>0;n--){
            int x=in.readInt(),y=in.readInt(),z=in.readInt();
            var material=RoadMaterial.valueOf(in.readUTF());
            var status=ConstructionPlan.Status.valueOf(in.readUTF());String reason=in.readUTF();
            var tasks=new ArrayList<ConstructionPlan.Task>();
            for(int t=count(in,4096);t>0;t--){
                var kind=ConstructionPlan.Kind.valueOf(in.readUTF());
                tasks.add(new ConstructionPlan.Task(kind,x,in.readInt(),z,in.readUTF(),in.readUTF(),in.readUTF()));
            }
            cells.add(new ConstructionPlan.Cell(x,y,z,material,status,reason,tasks));
        }
        return new ConstructionPlan(cells);
    }
    private static void writePlan(DataOutputStream out,ConstructionPlan plan)throws IOException{
        out.writeInt(plan.cells().size());
        for(var c:plan.cells()){
            out.writeInt(c.x());out.writeInt(c.y());out.writeInt(c.z());out.writeUTF(c.material().name());
            out.writeUTF(c.status().name());out.writeUTF(c.reason());out.writeInt(c.tasks().size());
            for(var t:c.tasks()){
                out.writeUTF(t.kind().name());out.writeInt(t.y());out.writeUTF(t.expected());out.writeUTF(t.result());out.writeUTF(t.supply());
            }
        }
    }
    private static int count(DataInputStream in, int max) throws IOException {
        int n = in.readInt(); if (n < 0 || n > max) throw new IOException("Invalid count"); return n;
    }
    public void save(ProjectRegistry registry) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(),"roads-", ".tmp");
        try {
            try (var out = new DataOutputStream(Files.newOutputStream(tmp))) {
                out.writeInt(11); out.writeInt(registry.all().size());
                for (var project : registry.all()) {
                    var road = (RoadProject)project;
                    out.writeUTF(road.id().toString()); out.writeUTF(road.owner().toString());
                    out.writeUTF(road.name()); out.writeUTF(road.status().name()); out.writeBoolean(road.hasSurveyRetry());
                    out.writeInt(road.markers().size());
                    for (var m : road.markers()) {
                        out.writeUTF(m.dimension()); out.writeInt(m.x()); out.writeInt(m.y()); out.writeInt(m.z());
                    }
                    out.writeInt(road.route().size());
                    for (var p : road.route()) { out.writeInt(p.x()); out.writeInt(p.y()); out.writeInt(p.z()); }
                    out.writeUTF(road.style().name());out.writeUTF(road.grading().name());out.writeBoolean(road.lighting());out.writeBoolean(road.slabs());out.writeBoolean(road.walls());out.writeBoolean(road.treeClearing());
                    writeWeights(out,road.palette().surface());writeWeights(out,road.palette().edge());
                    out.writeBoolean(road.constructionPlan().isPresent());
                    if(road.constructionPlan().isPresent())writePlan(out,road.constructionPlan().get());
                    out.writeBoolean(road.parentRoad().isPresent());
                    if(road.parentRoad().isPresent())out.writeUTF(road.parentRoad().orElseThrow().toString());
                    out.writeBoolean(road.maintaining());
                    if(road.maintaining())writePlan(out,road.maintenanceBaseline().orElseThrow());
                    out.writeBoolean(road.work().isPresent());
                    if(road.work().isPresent()){
                        var work=road.work().get();out.writeInt(work.fee());out.writeInt(work.size());
                        var members=work.members().iterator();var first=members.next();out.writeUTF(first.worker().toString());
                        out.writeInt(work.cells());for(int i=0;i<work.cells();i++)out.writeInt(work.done(i));
                        writeMember(out,first);while(members.hasNext()){var m=members.next();out.writeUTF(m.worker().toString());writeMember(out,m);}
                        out.writeUTF(work.note());
                    }
                }
            }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(tmp); }
    }
}
