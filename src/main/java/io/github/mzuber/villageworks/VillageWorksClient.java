package io.github.mzuber.villageworks;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class VillageWorksClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(WaypointPayload.TYPE,(payload,context)->
            context.client().execute(()->context.client().setScreenAndShow(new WaypointScreen(payload))));
    }
}
