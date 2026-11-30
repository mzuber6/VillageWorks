package io.github.mzuber.villageworks;

import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.npc.villager.*;

final class WorkerProfession {
    static final ResourceKey<VillagerProfession> KEY=ResourceKey.create(Registries.VILLAGER_PROFESSION,Identifier.fromNamespaceAndPath("village_works","roadworker"));
    static void register(){
        Registry.register(BuiltInRegistries.VILLAGER_PROFESSION,KEY,new VillagerProfession(
            Component.literal("Roadworker"),poi->false,poi->false,ImmutableSet.of(),ImmutableSet.of(),
            SoundEvents.VILLAGER_WORK_TOOLSMITH,new Int2ObjectOpenHashMap<>()));
    }
    static boolean isWorker(Villager v){return v.getVillagerData().profession().is(KEY);}
    static void employ(Villager v,net.minecraft.server.level.ServerLevel level){
        if(!isWorker(v)){
            v.releasePoi(net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE);
            v.releasePoi(net.minecraft.world.entity.ai.memory.MemoryModuleType.POTENTIAL_JOB_SITE);
            v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE);
            v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.POTENTIAL_JOB_SITE);
            v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(),KEY));
            v.setVillagerXp(Math.max(1,v.getVillagerXp()));
            v.refreshBrain(level);
        }else if(v.getVillagerXp()==0)v.setVillagerXp(1);
    }
    static void dismiss(Villager v,net.minecraft.server.level.ServerLevel level,int xp){
        v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(),VillagerProfession.NONE));
        v.setVillagerXp(xp);v.refreshBrain(level);
    }
}
