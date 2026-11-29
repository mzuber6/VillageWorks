package io.github.mzuber.villageworks;

import java.nio.file.*;
import java.io.*;
import java.util.Properties;
import java.util.EnumMap;
import java.util.Map;
import io.github.mzuber.villageworks.road.ConstructionPlan;
import net.fabricmc.loader.api.FabricLoader;

record PlanningCosts(int base,int unitsPerEmerald,Map<ConstructionPlan.Kind,Integer> weights) {
    PlanningCosts(int base,int unitsPerEmerald){this(base,unitsPerEmerald,Map.of());}
    int labor(ConstructionPlan plan){return plan.labor(k->weights.getOrDefault(k,k.units));}
    int fee(ConstructionPlan plan){return base+(labor(plan)+unitsPerEmerald-1)/unitsPerEmerald;}
    static PlanningCosts load(){
        Path path=FabricLoader.getInstance().getConfigDir().resolve("village-works.properties");
        var props=new Properties();
        try {
            if(Files.exists(path)){try(var in=Files.newInputStream(path)){props.load(in);}}
            else {
                props.setProperty("labor.baseEmeralds","3");props.setProperty("labor.unitsPerEmerald","40");
                for(var kind:ConstructionPlan.Kind.values())props.setProperty("labor."+kind.name().toLowerCase(java.util.Locale.ROOT),Integer.toString(kind.units));
                Files.createDirectories(path.getParent());
                try(var out=Files.newOutputStream(path)){props.store(out,"Village Works construction estimate");}
            }
            int base=Integer.parseInt(props.getProperty("labor.baseEmeralds","3"));
            int units=Integer.parseInt(props.getProperty("labor.unitsPerEmerald","40"));
            if(base<0||base>10000||units<1||units>10000)throw new IllegalArgumentException("Labor config out of range");
            var weights=new EnumMap<ConstructionPlan.Kind,Integer>(ConstructionPlan.Kind.class);
            for(var kind:ConstructionPlan.Kind.values()){
                int weight=Integer.parseInt(props.getProperty("labor."+kind.name().toLowerCase(java.util.Locale.ROOT),Integer.toString(kind.units)));
                if(weight<0||weight>100)throw new IllegalArgumentException("Operation labor weight out of range");
                weights.put(kind,weight);
            }
            return new PlanningCosts(base,units,Map.copyOf(weights));
        }catch(IOException|RuntimeException e){System.err.println("Village Works labor config: "+e);return new PlanningCosts(3,40);}
    }
}
