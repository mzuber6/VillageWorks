package io.github.mzuber.villageworks;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

public final class VillageWorks implements ModInitializer {
    @Override public void onInitialize() {
        WorkerProfession.register();
        WorkerTravel.register();
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(WaypointPayload.TYPE,WaypointPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(PlanningPayload.TYPE,PlanningPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(RoadMenuPayload.TYPE,RoadMenuPayload.CODEC);
        var surveys = new SurveyService();
        ServerLifecycleEvents.SERVER_STARTED.register(surveys::load);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity,level)->WorkerBoats.loaded(entity));
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity,source)->surveys.workerDeath(entity));
        ServerLifecycleEvents.SERVER_STOPPING.register(surveys::stop);
        ServerTickEvents.END_SERVER_TICK.register(surveys::tick);
        UseBlockCallback.EVENT.register(surveys::useBlock);
        UseEntityCallback.EVENT.register(surveys::useEntity);
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> surveys.commands(dispatcher));
    }
}
