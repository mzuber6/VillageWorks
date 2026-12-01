package io.github.mzuber.villageworks.road;

public enum RoadMaterial {
    DIRT_PATH("Dirt path","minecraft:dirt_path"),
    COARSE_DIRT("Coarse dirt","minecraft:coarse_dirt"),
    PACKED_MUD("Packed mud","minecraft:packed_mud"),
    MUD_BRICKS("Mud bricks","minecraft:mud_bricks"),
    STONE("Stone","minecraft:stone"),
    COBBLESTONE("Cobblestone","minecraft:cobblestone"),
    STONE_BRICKS("Stone bricks","minecraft:stone_bricks"),
    BRICKS("Bricks","minecraft:bricks"),
    ROAD_LIGHT("Roadside light","minecraft:birch_fence"), RETAINING_WALL("Retaining face","minecraft:stone_bricks"), TREE_WORK("Tree work","minecraft:air");
    public final String label,id;
    RoadMaterial(String label,String id){this.label=label;this.id=id;}
}
