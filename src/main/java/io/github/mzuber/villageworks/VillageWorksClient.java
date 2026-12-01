package io.github.mzuber.villageworks;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class VillageWorksClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(WaypointPayload.TYPE,(payload,context)->
            context.client().execute(()->context.client().setScreenAndShow(new WaypointScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(RoadMenuPayload.TYPE,(payload,context)->
            context.client().execute(()->{
                var current=context.client().gui.screen();
                context.client().setScreenAndShow(current instanceof RoadMenuScreen menu
                    ?menu.preservePaletteScroll(payload):new RoadMenuScreen(payload));
            }));
        ClientPlayNetworking.registerGlobalReceiver(PlanningPayload.TYPE,(payload,context)->
            context.client().execute(()->{
                int tab=context.client().gui.screen() instanceof PlanningScreen screen?screen.tab():0;
                context.client().setScreenAndShow(new PlanningScreen(payload,tab));
            }));
    }
}
