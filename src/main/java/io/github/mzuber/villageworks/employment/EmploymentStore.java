package io.github.mzuber.villageworks.employment;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Per-world atomic employment registry. Real chest contents are saved by Minecraft. */
public final class EmploymentStore {
    private final Path file;
    public EmploymentStore(Path file){this.file=file;}
    private static UUID uuid(DataInputStream in)throws IOException{return UUID.fromString(in.readUTF());}
    private static void uuid(DataOutputStream out,UUID id)throws IOException{out.writeUTF(id.toString());}
    private static int count(DataInputStream in,int max)throws IOException{int n=in.readInt();if(n<0||n>max)throw new IOException("Invalid employment count");return n;}
    public EmploymentRegistry load()throws IOException{
        var registry=new EmploymentRegistry();if(!Files.exists(file))return registry;
        try(var in=new DataInputStream(Files.newInputStream(file))){
            int version=in.readInt();if(version!=1&&version!=2&&version!=3)throw new IOException("Unknown employment format");
            for(int n=count(in,10000);n>0;n--){
                var id=uuid(in);var owner=uuid(in);var project=uuid(in);boolean auto=in.readBoolean();
                WorkerCamp.Site site=in.readBoolean()?new WorkerCamp.Site(in.readUTF(),in.readInt(),in.readInt(),in.readInt(),in.readBoolean()):null;
                registry.addCamp(new WorkerCamp(id,owner,project,site,auto));
            }
            for(int n=count(in,80000);n>0;n--){
                var id=uuid(in);var owner=uuid(in);var camp=uuid(in);String role=in.readUTF();int tent=in.readInt(),xp=in.readInt();boolean dead=in.readBoolean();
                var jobs=new ArrayList<UUID>();for(int j=count(in,32);j>0;j--)jobs.add(uuid(in));
                var worker=new WorkerRecord(id,owner,camp,role,tent,xp,jobs,dead);
                if(version>=2)worker.placement(new CampLayout.Placement(in.readInt(),in.readInt(),in.readInt(),in.readInt()));
                if(version>=3&&in.readBoolean())worker.lastLocation(new WorkerCamp.Site(in.readUTF(),in.readInt(),in.readInt(),in.readInt(),false));
                registry.addWorker(worker);
            }
            if(version>=3)for(int n=count(in,10000);n>0;n--){
                var source=uuid(in);var destination=uuid(in);
                var target=new WorkerCamp.Site(in.readUTF(),in.readInt(),in.readInt(),in.readInt(),in.readBoolean());
                boolean setup=in.readBoolean(),shared=in.readBoolean(),packed=in.readBoolean();
                var tents=new LinkedHashMap<UUID,CampLayout.Placement>();
                for(int i=count(in,8);i>0;i--)tents.put(uuid(in),new CampLayout.Placement(in.readInt(),in.readInt(),in.readInt(),in.readInt()));
                int size=count(in,32*1024*1024);byte[] cargo=in.readNBytes(size);if(cargo.length!=size)throw new EOFException();
                registry.journey(new CampJourney(source,destination,target,tents,setup,shared,packed,cargo,in.readBoolean()));
            }
        }
        return registry;
    }
    public void save(EmploymentRegistry registry)throws IOException{
        Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),"employment-",".tmp");
        try{
            try(var out=new DataOutputStream(Files.newOutputStream(tmp))){
                out.writeInt(3);out.writeInt(registry.camps().size());
                for(var camp:registry.camps()){
                    uuid(out,camp.id());uuid(out,camp.owner());uuid(out,camp.homeProject());out.writeBoolean(camp.autoRelocate());
                    var site=camp.site();out.writeBoolean(site!=null);
                    if(site!=null){out.writeUTF(site.dimension());out.writeInt(site.x());out.writeInt(site.y());out.writeInt(site.z());out.writeBoolean(site.generatedMarker());}
                }
                out.writeInt(registry.workers().size());
                for(var worker:registry.workers()){
                    uuid(out,worker.entity());uuid(out,worker.owner());uuid(out,worker.camp());out.writeUTF(worker.role());out.writeInt(worker.tent());out.writeInt(worker.originalXp());out.writeBoolean(worker.deceased());
                    out.writeInt(worker.assignments().size());for(var job:worker.assignments())uuid(out,job);
                    var placement=worker.placement();out.writeInt(placement.x());out.writeInt(placement.y());out.writeInt(placement.z());out.writeInt(placement.rotation());
                    var location=worker.lastLocation();out.writeBoolean(location!=null);if(location!=null){out.writeUTF(location.dimension());out.writeInt(location.x());out.writeInt(location.y());out.writeInt(location.z());}
                }
                out.writeInt(registry.journeys().size());
                for(var journey:registry.journeys()){
                    uuid(out,journey.source());uuid(out,journey.destination());
                    var target=journey.target();out.writeUTF(target.dimension());out.writeInt(target.x());out.writeInt(target.y());out.writeInt(target.z());out.writeBoolean(target.generatedMarker());
                    out.writeBoolean(journey.setup());out.writeBoolean(journey.shared());out.writeBoolean(journey.packed());out.writeInt(journey.tents().size());
                    for(var entry:journey.tents().entrySet()){
                        uuid(out,entry.getKey());var placement=entry.getValue();out.writeInt(placement.x());out.writeInt(placement.y());out.writeInt(placement.z());out.writeInt(placement.rotation());
                    }
                    out.writeInt(journey.cargo().length);out.write(journey.cargo());out.writeBoolean(journey.searchSite());
                }
            }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
    }
}
