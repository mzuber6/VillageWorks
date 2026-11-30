package io.github.mzuber.villageworks.employment;

import java.util.*;

public final class CampLayout {
    public enum Material { ROD, SUPPLIES, RECOVERED, CAMPFIRE, FENCE, WOOL, BED_FOOT, BED_HEAD }
    public record Tile(int x,int y,int z,Material material,int rotation){
        public Tile(int x,int y,int z,Material material){this(x,y,z,material,0);}
    }
    public record Placement(int x,int y,int z,int rotation){
        public Placement {if(rotation<0||rotation>3||Math.abs(x)>16||Math.abs(z)>16||Math.abs(y)>3)throw new IllegalArgumentException("Invalid tent placement");}
        public Tile transform(Tile t){
            int a=t.x(),b=t.z();
            return new Tile(x+switch(rotation){case 1->-b;case 2->-a;case 3->b;default->a;},y+t.y(),z+switch(rotation){case 1->a;case 2->-b;case 3->-a;default->b;},t.material(),rotation);
        }
    }
    public static Placement legacy(int slot){return new Placement(tentX(slot),0,0,0);}
    public static List<Tile> tent(Placement placement){return tent(0).stream().map(placement::transform).toList();}
    public static List<Placement> candidates(){
        var result=new ArrayList<Placement>();result.add(legacy(0));
        // Prefer cardinal sites looking toward the fire before trying less regular offsets.
        for(int distance=4;distance<=8;distance++)for(int dy:new int[]{0,1,-1,2,-2,3,-3}){
            result.add(new Placement(distance-3,dy,2,1));
            result.add(new Placement(3-distance,dy,2,3));
            result.add(new Placement(0,dy,distance-1,2));
            result.add(new Placement(0,dy,5-distance,0));
        }
        // Rotate the tent around the fire, then consider nearby offsets and elevations.
        for(int radius=4;radius<=10;radius++)
            for(int dy:new int[]{0,1,-1,2,-2,3,-3})
                for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
                    if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
                    int facing=Math.abs(dx)>Math.abs(dz)?(dx>0?1:3):(dz>0?2:0);
                    for(int i=0;i<4;i++){
                        int r=(facing+i)%4;
                        // Anchor is the entrance, two blocks toward the fire from tent center.
                        int ax=dx+switch(r){case 1->-3;case 3->3;default->0;};
                        int az=dz+2+switch(r){case 0->3;case 2->-3;default->0;};
                        if(Math.abs(ax)<=16&&Math.abs(az)<=16)result.add(new Placement(ax,dy,az,r));
                    }
                }
        return List.copyOf(result);
    }
    public static Tile entrance(Placement p){return p.transform(new Tile(0,0,-1,Material.BED_FOOT));}
    public static List<Tile> footprint(Placement p){
        var tiles=new ArrayList<>(tent(p));tiles.add(entrance(p));return tiles;
    }
    public static boolean overlaps(Collection<Tile> a,Collection<Tile> b){
        return a.stream().anyMatch(t->b.stream().anyMatch(u->t.x()==u.x()&&t.z()==u.z()));
    }
    public static List<Tile> layout(boolean marker,Collection<Placement> placements){
        var result=new ArrayList<>(shared(marker));for(var p:placements)result.addAll(tent(p));return List.copyOf(result);
    }
    public static List<Tile> shared(boolean generatedMarker){
        var result=new ArrayList<Tile>();
        if(generatedMarker)result.add(new Tile(0,0,0,Material.ROD));
        result.add(new Tile(-2,0,0,Material.SUPPLIES));result.add(new Tile(2,0,0,Material.RECOVERED));
        result.add(new Tile(0,0,2,Material.CAMPFIRE));return List.copyOf(result);
    }
    public static int tentX(int slot){
        if(slot==0)return 0;
        return ((slot+1)/2)*4*(slot%2==1?1:-1);
    }
    public static List<Tile> tent(int slot){
        int cx=tentX(slot);var result=new ArrayList<Tile>();
        for(int z=-4;z<=-2;z++){
            for(int side:new int[]{-1,1}){result.add(new Tile(cx+side,0,z,Material.FENCE));result.add(new Tile(cx+side,1,z,Material.WOOL));}
            result.add(new Tile(cx,2,z,Material.WOOL));
        }
        result.add(new Tile(cx,0,-2,Material.BED_FOOT));result.add(new Tile(cx,0,-3,Material.BED_HEAD));
        return List.copyOf(result);
    }
    public static List<Tile> all(boolean marker,Collection<Integer> slots){
        var result=new ArrayList<>(shared(marker));for(int slot:slots)result.addAll(tent(slot));return List.copyOf(result);
    }
}
