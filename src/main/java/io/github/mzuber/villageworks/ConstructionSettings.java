package io.github.mzuber.villageworks;

import java.nio.file.*;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

record ConstructionSettings(int carryLimit,int relocationDistance,int travelCenters,int workStart,int workEnd){
    static ConstructionSettings load(){
        var defaults=new ConstructionSettings(128,128,16,0,12000);
        try{
            Path path=FabricLoader.getInstance().getConfigDir().resolve("village-works.properties");
            var p=new Properties();if(Files.exists(path))try(var in=Files.newInputStream(path)){p.load(in);}
            int carry=read(p,"construction.carryLimit",128,16,512);
            int move=read(p,"construction.relocationDistance",128,32,4096);
            int tickets=read(p,"travel.maxCenters",16,1,64);
            int start=read(p,"construction.workStart",0,0,23998),end=read(p,"construction.workEnd",12000,1,23999);
            if(start>=end)return defaults;
            return new ConstructionSettings(carry,move,tickets,start,end);
        }catch(Exception e){return defaults;}
    }
    private static int read(Properties p,String key,int def,int min,int max){
        return Math.max(min,Math.min(max,Integer.parseInt(p.getProperty(key,Integer.toString(def)))));
    }
    boolean working(long time){long t=Math.floorMod(time,24000);return t>=workStart&&t<workEnd;}
}
