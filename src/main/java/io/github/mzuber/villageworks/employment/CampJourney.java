package io.github.mzuber.villageworks.employment;

import java.util.*;

/** Persistent travel order. Cargo is a registry-aware NBT snapshot, opaque to the domain. */
public record CampJourney(UUID source, UUID destination, WorkerCamp.Site target,
                          Map<UUID,CampLayout.Placement> tents, boolean setup,
                          boolean shared, boolean packed, byte[] cargo, boolean searchSite) {
    public CampJourney(UUID source,UUID destination,WorkerCamp.Site target,Map<UUID,CampLayout.Placement> tents,boolean setup,boolean shared,boolean packed,byte[] cargo){
        this(source,destination,target,tents,setup,shared,packed,cargo,false);
    }
    public CampJourney {
        Objects.requireNonNull(source);Objects.requireNonNull(destination);Objects.requireNonNull(target);
        tents=Collections.unmodifiableMap(new LinkedHashMap<>(tents));cargo=cargo.clone();
        if(tents.isEmpty()||tents.size()>8)throw new IllegalArgumentException("Invalid journey members");
    }
    public CampJourney packed(byte[] contents){return new CampJourney(source,destination,target,tents,setup,shared,true,contents,searchSite);}
    public boolean buildsShared(boolean destinationUnplaced){return destinationUnplaced||source.equals(destination)&&shared;}
    public boolean involves(UUID camp){return source.equals(camp)||destination.equals(camp);}
}
