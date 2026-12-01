package io.github.mzuber.villageworks.road;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Empty weights use the road style's built-in mix for that lane. */
public record RoadPalette(Map<RoadMaterial,Integer> surface,Map<RoadMaterial,Integer> edge) {
    public static final List<RoadMaterial> MATERIALS=List.of(
        RoadMaterial.DIRT_PATH,RoadMaterial.COARSE_DIRT,RoadMaterial.PACKED_MUD,RoadMaterial.MUD_BRICKS,
        RoadMaterial.STONE,RoadMaterial.COBBLESTONE,RoadMaterial.STONE_BRICKS,RoadMaterial.BRICKS);
    public static final RoadPalette DEFAULT=new RoadPalette(Map.of(),Map.of());

    public RoadPalette {
        surface=validated(surface);
        edge=validated(edge);
    }

    private static Map<RoadMaterial,Integer> validated(Map<RoadMaterial,Integer> weights){
        var ordered=new EnumMap<RoadMaterial,Integer>(RoadMaterial.class);
        weights.forEach((material,weight)->{
            if(!MATERIALS.contains(material)||weight<1||weight>100)
                throw new IllegalArgumentException("Invalid road palette material or weight.");
            ordered.put(material,weight);
        });
        return Collections.unmodifiableMap(ordered);
    }

    public Map<RoadMaterial,Integer> weights(boolean outer){return outer?edge:surface;}

    public RoadPalette withWeight(boolean outer,RoadMaterial material,int weight){
        if(!MATERIALS.contains(material)||weight<0||weight>100)
            throw new IllegalArgumentException("Choose a paving material and a weight from 0 to 100.");
        var updated=new EnumMap<RoadMaterial,Integer>(RoadMaterial.class);
        updated.putAll(weights(outer));
        if(weight==0)updated.remove(material);
        else updated.put(material,weight);
        return outer?new RoadPalette(surface,updated):new RoadPalette(updated,edge);
    }

    public RoadPalette reset(boolean outer){
        return outer?new RoadPalette(surface,Map.of()):new RoadPalette(Map.of(),edge);
    }

    RoadMaterial material(RoadStyle style,boolean outer,int hash){
        var weights=weights(outer);
        if(weights.isEmpty())return style.material(outer,Math.floorMod(hash,100));
        int total=0;
        for(int weight:weights.values())total+=weight;
        int roll=Math.floorMod(hash,total);
        for(var entry:weights.entrySet()){
            roll-=entry.getValue();
            if(roll<0)return entry.getKey();
        }
        throw new IllegalStateException("Invalid palette roll");
    }
}
