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
            int version=in.readInt(); if(version!=1&&version!=2&&version!=3)throw new IOException("Unsupported road data version");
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
                var road=RoadProject.restore(id,owner,name,markers,status,retry,route);
                if(version>=2) {
                    var style=RoadStyle.valueOf(in.readUTF());var grading=GradingMode.valueOf(in.readUTF());
                    var plan=in.readBoolean()?readPlan(in):null;
                    road.restorePlanning(style,grading,status==ProjectStatus.PLANNING?null:plan);
                }
                registry.register(road);
            }
        }
        return registry;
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
                out.writeInt(3); out.writeInt(registry.all().size());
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
                    out.writeUTF(road.style().name());out.writeUTF(road.grading().name());
                    out.writeBoolean(road.constructionPlan().isPresent());
                    if(road.constructionPlan().isPresent())writePlan(out,road.constructionPlan().get());
                }
            }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(tmp); }
    }
}
