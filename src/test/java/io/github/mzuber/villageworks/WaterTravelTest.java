package io.github.mzuber.villageworks;

import net.minecraft.core.BlockPos;
import java.util.List;

public final class WaterTravelTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        var start=new BlockPos(0,65,0);var goal=new BlockPos(8,65,0);
        // Separate two shores by several blocks of water with no dry detour.
        var crossing=WaterTravel.route(start,goal,(x,z)->{
            if(x<0||x>8||Math.abs(z)>1)return null;
            boolean wet=x>=2&&x<=6;
            return new WaterTravel.Cell(new BlockPos(x,wet?64:65,z),wet);
        });
        check(!crossing.isEmpty()&&!crossing.getLast().water()&&crossing.getLast().pos().distManhattan(goal)<=1);
        check(crossing.stream().anyMatch(WaterTravel.Cell::water));
        // A cliff cannot be climbed as a normal bank.
        var cliff=WaterTravel.route(start,goal,(x,z)->{
            if(x<0||x>8||z!=0)return null;
            boolean wet=x>=2&&x<=6;
            return new WaterTravel.Cell(new BlockPos(x,wet?64:x>=7?70:65,z),wet);
        });
        check(cliff.isEmpty()||cliff.getLast().pos().getX()<=6);
        var landing=WaterTravel.route(new BlockPos(7,64,0),new BlockPos(8,65,0),(x,z)->{
            if(z!=0||x<7||x>9||x==8)return null;
            return new WaterTravel.Cell(new BlockPos(x,x==7?64:65,z),x==7);
        });
        check(landing.isEmpty()); // Never jump a missing/blocked column to reach shore.
        var accessibleLanding=WaterTravel.route(new BlockPos(7,64,0),new BlockPos(8,65,0),(x,z)->{
            if(z!=0||x<7||x>8)return null;
            return new WaterTravel.Cell(new BlockPos(x,x==7?64:65,z),x==7);
        });
        check(!accessibleLanding.isEmpty()&&!accessibleLanding.getLast().water());
        var dry=WaterTravel.route(start,goal,(x,z)->new WaterTravel.Cell(new BlockPos(x,65,z),false));
        check(dry.isEmpty());
        System.out.println("Village Works water travel routing checks passed");
    }
}
