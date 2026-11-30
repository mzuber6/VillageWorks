package io.github.mzuber.villageworks.employment;

import java.util.*;

/** Camp is independent of any one worker; a null site means it awaits placement. */
public final class WorkerCamp {
    public record Site(String dimension,int x,int y,int z,boolean generatedMarker) {}
    private final UUID id,owner,homeProject;
    private Site site;
    private boolean autoRelocate=true;
    public WorkerCamp(UUID id,UUID owner,UUID homeProject,Site site,boolean autoRelocate){
        this.id=Objects.requireNonNull(id);this.owner=Objects.requireNonNull(owner);this.homeProject=Objects.requireNonNull(homeProject);
        this.site=site;this.autoRelocate=autoRelocate;
    }
    public UUID id(){return id;} public UUID owner(){return owner;} public UUID homeProject(){return homeProject;}
    public Site site(){return site;} public void site(Site site){this.site=site;}
    public boolean autoRelocate(){return autoRelocate;} public void autoRelocate(boolean value){autoRelocate=value;}
}
