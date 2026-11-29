package io.github.mzuber.villageworks;

import java.util.*;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.*;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.*;
import net.minecraft.server.dialog.body.*;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;

/** Vanilla dialogs keep UI server-driven and require no custom client networking. */
final class SurveyDialogs {
    static ActionButton button(String label, String command) {
        return action(label, new StaticAction(new ClickEvent.RunCommand(command)));
    }
    static ActionButton template(String label, String command) {
        return action(label,new CommandTemplate(ParsedTemplate.CODEC.parse(JsonOps.INSTANCE,new JsonPrimitive(command)).getOrThrow()));
    }
    private static ActionButton action(String label, Action action) {
        return new ActionButton(new CommonButtonData(Component.literal(label),150),Optional.of(action));
    }
    static Input text(String key, String label, String initial, int length) {
        return new Input(key,new TextInput(240,Component.literal(label),true,initial,length,Optional.empty()));
    }
    static void open(ServerPlayer p, String title, String description, List<Input> inputs, List<ActionButton> buttons) {
        p.openDialog(Holder.direct(build(title,description,inputs,buttons)));
    }
    static MultiActionDialog build(String title, String description, List<Input> inputs, List<ActionButton> buttons) {
        var common = new CommonDialogData(Component.literal(title),Optional.empty(),true,false,
            DialogAction.CLOSE,List.of(new PlainMessage(Component.literal(description),300)),inputs);
        if(buttons.isEmpty()) buttons=List.of(new ActionButton(new CommonButtonData(Component.literal("OK"),150),Optional.empty()));
        return new MultiActionDialog(common,buttons,
            Optional.of(new ActionButton(new CommonButtonData(Component.literal("Close"),150),Optional.empty())),2);
    }
}
