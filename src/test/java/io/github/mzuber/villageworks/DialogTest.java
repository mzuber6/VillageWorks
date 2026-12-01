package io.github.mzuber.villageworks;

import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.Dialog;

public final class DialogTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var create = SurveyDialogs.build("Register marker","Choose your road",
            List.of(SurveyDialogs.text("name","Road name","Harbor Road",80)),
            List.of(SurveyDialogs.template("Create road","/vw create $(name)"),
                SurveyDialogs.button("Existing roads","/vw list")));
        var json = Dialog.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE,create).getOrThrow();
        Dialog.DIRECT_CODEC.parse(JsonOps.INSTANCE,json).getOrThrow();
        var empty = SurveyDialogs.build("Village Works","No projects",List.of(),List.of());
        Dialog.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE,empty).getOrThrow();
        var payload=new RoadMenuPayload("survey","Choose road","Select a road",
            List.of(new RoadMenuPayload.Row("Harbor Road","Survey: 3 emeralds","vw offersurvey test",false)),
            List.of(new RoadMenuPayload.Row("Back","","vw list",false)));
        var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY);
        try {
            RoadMenuPayload.CODEC.encode(buffer,payload);
            if(!RoadMenuPayload.CODEC.decode(buffer).equals(payload))throw new AssertionError("Road menu packet round trip");
        } finally {buffer.release();}
        var planning=new PlanningPayload("Harbor Road","COUNTRY_TRAIL","MINIMAL",true,true,false,true,true,false,List.of("Roadside lights: 2"),List.of("birch fence: 2"),List.of("Gold: lights"));
        var planBuffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY);
        try{
            PlanningPayload.CODEC.encode(planBuffer,planning);
            if(!PlanningPayload.CODEC.decode(planBuffer).equals(planning))throw new AssertionError("Planning lighting packet round trip");
        }finally{planBuffer.release();}
        System.out.println("Village Works dialog and road-menu codec checks passed");
    }
}
