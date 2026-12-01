package io.github.mzuber.villageworks.mixin;

import io.github.mzuber.villageworks.SurveyActivity;
import net.minecraft.world.entity.ai.Brain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Brain.class)
abstract class SurveyScheduleMixin {
    @Inject(method = "updateActivityFromSchedule", at = @At("HEAD"), cancellable = true)
    private void villageWorks$keepSurveyActivity(CallbackInfo callback) {
        if (SurveyActivity.ownsSchedule((Brain<?>) (Object) this)) callback.cancel();
    }
}
