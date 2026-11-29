package io.github.mzuber.villageworks.road;

public enum RoadStyle {
    FOOTPATH("Footpath",1,2),
    COUNTRY_TRAIL("Country trail",2,3),
    COUNTRY_ROAD("Country road",3,4),
    TOWN_ROAD("Town road",4,5);

    public final String label;
    public final int minWidth,maxWidth;
    RoadStyle(String label,int minWidth,int maxWidth){this.label=label;this.minWidth=minWidth;this.maxWidth=maxWidth;}

    public RoadMaterial material(boolean edge,int roll) {
        return switch(this) {
            case FOOTPATH -> edge && roll<25?RoadMaterial.COARSE_DIRT:RoadMaterial.DIRT_PATH;
            case COUNTRY_TRAIL -> edge && roll<45?RoadMaterial.COARSE_DIRT:roll<20?RoadMaterial.PACKED_MUD:RoadMaterial.DIRT_PATH;
            case COUNTRY_ROAD -> edge? (roll<50?RoadMaterial.COARSE_DIRT:RoadMaterial.MUD_BRICKS):
                roll<30?RoadMaterial.PACKED_MUD:RoadMaterial.DIRT_PATH;
            case TOWN_ROAD -> edge?(roll<20?RoadMaterial.COARSE_DIRT:RoadMaterial.MUD_BRICKS):
                roll<65?RoadMaterial.STONE:RoadMaterial.PACKED_MUD;
        };
    }
}
