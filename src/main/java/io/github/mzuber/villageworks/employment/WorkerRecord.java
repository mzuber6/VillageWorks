package io.github.mzuber.villageworks.employment;

import java.util.*;

public final class WorkerRecord {
    private final UUID entity,owner;
    private UUID camp;
    private final String role;
    private final int originalXp;
    private int tent;
    private final List<UUID> assignments=new ArrayList<>();
    private boolean deceased;
    private CampLayout.Placement placement;
    private WorkerCamp.Site lastLocation;
    public WorkerRecord(UUID entity,UUID owner,UUID camp,String role,int tent,int originalXp,List<UUID> assignments,boolean deceased){
        this.entity=Objects.requireNonNull(entity);this.owner=Objects.requireNonNull(owner);this.camp=Objects.requireNonNull(camp);
        this.role=Objects.requireNonNull(role);this.tent=tent;this.originalXp=originalXp;this.assignments.addAll(assignments);this.deceased=deceased;this.placement=CampLayout.legacy(tent);
    }
    public UUID entity(){return entity;} public UUID owner(){return owner;} public UUID camp(){return camp;}
    public void transfer(UUID camp,int slot,CampLayout.Placement placement){this.camp=Objects.requireNonNull(camp);this.tent=slot;this.placement=placement;}
    public String role(){return role;} public int tent(){return tent;} public int originalXp(){return originalXp;}
    public List<UUID> assignments(){return List.copyOf(assignments);}
    public void assign(UUID project){if(!assignments.contains(project)){if(assignments.size()>=32)throw new IllegalStateException("Worker queue full");assignments.add(project);}}
    public void unassign(UUID project){assignments.remove(project);}
    public CampLayout.Placement placement(){return placement;} public void placement(CampLayout.Placement p){placement=Objects.requireNonNull(p);}
    public WorkerCamp.Site lastLocation(){return lastLocation;} public void lastLocation(WorkerCamp.Site site){lastLocation=site;}
    public boolean deceased(){return deceased;} public void markDeceased(){deceased=true;}
}
