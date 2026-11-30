package io.github.mzuber.villageworks;

import io.github.mzuber.villageworks.employment.*;
import java.util.*;
import java.nio.file.*;

public final class EmploymentTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        UUID owner=UUID.randomUUID(),project=UUID.randomUUID(),campId=UUID.randomUUID();
        var registry=new EmploymentRegistry();
        var camp=new WorkerCamp(campId,owner,project,new WorkerCamp.Site("minecraft:overworld",12,65,34,true),true);
        registry.addCamp(camp);
        var a=new WorkerRecord(UUID.randomUUID(),owner,campId,"roadworker",registry.freeTent(campId),0,List.of(project),false);
        registry.addWorker(a);
        var b=new WorkerRecord(UUID.randomUUID(),owner,campId,"roadworker",registry.freeTent(campId),0,List.of(project),false);
        registry.addWorker(b);
        check(a.tent()==0&&b.tent()==1&&registry.atCamp(campId).size()==2);
        var job=UUID.randomUUID();a.assign(job);a.assign(job);check(a.assignments().size()==2);
        var tiles=CampLayout.all(true,List.of(a.tent(),b.tent()));
        check(tiles.size()==tiles.stream().map(t->t.x()+":"+t.y()+":"+t.z()).distinct().count());
        check(tiles.stream().filter(t->t.material()==CampLayout.Material.BED_HEAD).count()==2);
        check(tiles.stream().filter(t->t.material()==CampLayout.Material.ROD).count()==1);
        check(CampLayout.all(false,List.of(0)).stream().noneMatch(t->t.material()==CampLayout.Material.ROD));
        try{registry.addWorker(new WorkerRecord(UUID.randomUUID(),UUID.randomUUID(),campId,"roadworker",2,0,List.of(),false));throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        try{registry.removeCamp(campId);throw new AssertionError();}catch(IllegalStateException expected){}
        var perpendicular=new CampLayout.Placement(2,1,2,1);
        b.placement(perpendicular);
        var rotated=CampLayout.tent(perpendicular);
        check(rotated.stream().anyMatch(t->t.material()==CampLayout.Material.BED_HEAD&&t.x()==5&&t.y()==1&&t.z()==2&&t.rotation()==1));
        check(!CampLayout.overlaps(CampLayout.footprint(a.placement()),CampLayout.footprint(perpendicular)));
        check(CampLayout.candidates().contains(perpendicular));
        camp.autoRelocate(false);b.markDeceased();
        var dir=Files.createTempDirectory("vw-employment");var file=dir.resolve("employment.dat");
        try{
            var store=new EmploymentStore(file);
            var target=new WorkerCamp.Site("minecraft:overworld",80,66,90,false);
            UUID dest=UUID.randomUUID();registry.addCamp(new WorkerCamp(dest,owner,UUID.randomUUID(),target,true));
            a.lastLocation(new WorkerCamp.Site("minecraft:overworld",20,65,24,false));
            registry.journey(new CampJourney(campId,dest,target,Map.of(a.entity(),perpendicular),false,false,false,new byte[0]).packed(new byte[]{1,2,3}));
            store.save(registry);
            var loaded=store.load();var restored=loaded.camp(campId);
            check(restored.site().equals(camp.site())&&!restored.autoRelocate());
            check(loaded.worker(b.entity()).placement().equals(perpendicular));
            check(loaded.worker(a.entity()).lastLocation().equals(a.lastLocation()));
            var journey=loaded.journey(dest);check(journey.buildsShared(true)&&!journey.buildsShared(false));check(journey.packed()&&!journey.shared()&&journey.tents().size()==1&&Arrays.equals(journey.cargo(),new byte[]{1,2,3}));
            loaded.worker(a.entity()).transfer(dest,loaded.freeTent(dest),perpendicular);
            check(loaded.atCamp(campId).size()==1&&loaded.atCamp(dest).size()==1);
            check(loaded.worker(a.entity()).assignments().equals(a.assignments())&&loaded.worker(b.entity()).deceased());
            loaded.finishJourney(campId);loaded.removeWorker(a.entity());loaded.removeCamp(dest);
            loaded.removeWorker(a.entity());check(loaded.freeTent(campId)==0);
            loaded.removeWorker(b.entity());loaded.removeCamp(campId);store.save(loaded);check(store.load().camps().isEmpty());
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("Village Works employment checks passed");
    }
}
