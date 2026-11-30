package io.github.mzuber.villageworks.employment;

import java.util.*;

public final class EmploymentRegistry {
    private final Map<UUID,WorkerCamp> camps=new LinkedHashMap<>();
    private final Map<UUID,CampJourney> journeys=new LinkedHashMap<>();
    private final Map<UUID,WorkerRecord> workers=new LinkedHashMap<>();
    public Collection<CampJourney> journeys(){return List.copyOf(journeys.values());}
    public CampJourney journey(UUID camp){return journeys.values().stream().filter(j->j.involves(camp)).findFirst().orElse(null);}
    public void journey(CampJourney j){journeys.put(j.source(),j);}
    public void finishJourney(UUID source){journeys.remove(source);}
    public Collection<WorkerCamp> camps(){return List.copyOf(camps.values());}
    public Collection<WorkerRecord> workers(){return List.copyOf(workers.values());}
    public WorkerCamp camp(UUID id){return camps.get(id);}
    public WorkerRecord worker(UUID id){return workers.get(id);}
    public List<WorkerRecord> atCamp(UUID id){return workers.values().stream().filter(w->w.camp().equals(id)).toList();}
    public Optional<WorkerCamp> projectCamp(UUID owner,UUID project){return camps.values().stream().filter(c->c.owner().equals(owner)&&c.homeProject().equals(project)).findFirst();}
    public void addCamp(WorkerCamp camp){if(camps.putIfAbsent(camp.id(),camp)!=null)throw new IllegalArgumentException("Duplicate camp");}
    public void addWorker(WorkerRecord worker){
        var camp=camps.get(worker.camp());
        if(camp==null||!camp.owner().equals(worker.owner())||worker.tent()<0||worker.tent()>=8||
            atCamp(camp.id()).stream().anyMatch(w->w.tent()==worker.tent())||
            workers.putIfAbsent(worker.entity(),worker)!=null)throw new IllegalArgumentException("Invalid worker assignment");
    }
    public int freeTent(UUID camp){
        var used=new HashSet<Integer>();for(var w:atCamp(camp))used.add(w.tent());
        for(int i=0;i<8;i++)if(!used.contains(i))return i;
        throw new IllegalStateException("Camp has eight tents");
    }
    public void removeWorker(UUID id){workers.remove(id);}
    public void removeCamp(UUID id){if(!atCamp(id).isEmpty())throw new IllegalStateException("Camp still occupied");camps.remove(id);}
}
