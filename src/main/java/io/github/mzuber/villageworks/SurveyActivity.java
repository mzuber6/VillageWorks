package io.github.mzuber.villageworks;

import com.google.common.collect.ImmutableList;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;

/** Temporarily suspend the adult villager's daily schedule while the survey owns navigation. */
public final class SurveyActivity {
    // Villagers have no admire-item behaviors. Use this empty activity slot and retain core behaviors.
    private static final Activity SURVEY = Activity.ADMIRE_ITEM;
    private static final Map<Brain<?>, Boolean> schedules = new WeakHashMap<>();

    private SurveyActivity() {}

    public static boolean ownsSchedule(Brain<?> brain) {
        return schedules.containsKey(brain);
    }

    static boolean claim(ServerLevel level, Villager villager) {
        var brain = villager.getBrain();
        if (villager.isOnFire() || villager.getLastHurtByMob() != null ||
            brain.isActive(Activity.PANIC) || brain.isActive(Activity.HIDE) ||
            brain.isActive(Activity.PRE_RAID) || brain.isActive(Activity.RAID)) {
            release(villager);
            return false;
        }
        if (!brain.isActive(SURVEY)) {
            if (!ownsSchedule(brain)) {
                brain.addActivity(SURVEY, ImmutableList.of(), Set.of(), Set.of());
                schedules.put(brain, true);
            }
            brain.stopAll(level, villager);
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getNavigation().stop();
            if (villager.isSleeping()) villager.stopSleeping();
            brain.setActiveActivityIfPossible(SURVEY);
        }
        return true;
    }

    static void release(Villager villager) {
        var brain = villager.getBrain();
        if (schedules.remove(brain) == null || !brain.isActive(SURVEY)) return;
        brain.useDefaultActivity();
        var level = villager.level();
        brain.updateActivityFromSchedule(level.environmentAttributes(), level.getGameTime(), villager.position());
    }
}
