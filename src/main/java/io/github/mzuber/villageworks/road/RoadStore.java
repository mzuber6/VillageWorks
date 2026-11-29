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
            if (in.readInt() != 1) throw new IOException("Unsupported road data version");
            for (int n = count(in, 10000); n > 0; n--) {
                UUID id = UUID.fromString(in.readUTF()), owner = UUID.fromString(in.readUTF());
                String name = in.readUTF();
                var status = ProjectStatus.valueOf(in.readUTF());
                boolean paid = in.readBoolean();
                var markers = new ArrayList<RoadMarker>();
                for (int m = count(in, 256); m > 0; m--)
                    markers.add(new RoadMarker(in.readUTF(),in.readInt(),in.readInt(),in.readInt()));
                var route = new ArrayList<RoadPlanner.Point>();
                for (int r = count(in,8192); r > 0; r--)
                    route.add(new RoadPlanner.Point(in.readInt(),in.readInt(),in.readInt()));
                // Interrupted survey can be retried free; route was not approved yet.
                if (status == ProjectStatus.SURVEYING) { status = ProjectStatus.PLANNING; route.clear(); }
                registry.register(RoadProject.restore(id,owner,name,markers,status,paid,route));
            }
        }
        return registry;
    }
    private static int count(DataInputStream in, int max) throws IOException {
        int n = in.readInt(); if (n < 0 || n > max) throw new IOException("Invalid count"); return n;
    }
    public void save(ProjectRegistry registry) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(),"roads-", ".tmp");
        try {
            try (var out = new DataOutputStream(Files.newOutputStream(tmp))) {
                out.writeInt(1); out.writeInt(registry.all().size());
                for (var project : registry.all()) {
                    var road = (RoadProject)project;
                    out.writeUTF(road.id().toString()); out.writeUTF(road.owner().toString());
                    out.writeUTF(road.name()); out.writeUTF(road.status().name()); out.writeBoolean(road.surveyPaid());
                    out.writeInt(road.markers().size());
                    for (var m : road.markers()) {
                        out.writeUTF(m.dimension()); out.writeInt(m.x()); out.writeInt(m.y()); out.writeInt(m.z());
                    }
                    out.writeInt(road.route().size());
                    for (var p : road.route()) { out.writeInt(p.x()); out.writeInt(p.y()); out.writeInt(p.z()); }
                }
            }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(tmp); }
    }
}
