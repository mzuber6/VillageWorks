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
        System.out.println("Village Works dialog codec checks passed");
    }
}
