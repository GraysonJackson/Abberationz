package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.TargetPredicate;
import net.minecraft.entity.ai.goal.TemptGoal;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.AnimalCharmerHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TemptGoal.class)
public abstract class TemptGoalMixin {
    @Shadow @Final protected PathAwareEntity mob;
    @Shadow @Final @Mutable private TargetPredicate predicate;
    @Shadow protected abstract boolean isTemptedBy(LivingEntity entity);

    // Vanilla temptation range is abouuttt 10 blocks according to DuckDuckGo.
    @Inject(method = "<init>", at = @At("TAIL"))
    private void abberationz$charmerPredicate(CallbackInfo ci) {
        this.predicate = TargetPredicate.createNonAttackable()
                .setBaseMaxDistance(AnimalCharmerHelper.RANGE)
                .ignoreVisibility()
                .setPredicate(entity -> {
                    if (entity instanceof PlayerEntity p
                        && this.mob instanceof AnimalEntity
                        && AnimalCharmerHelper.isAnimalCharmer(p)) {

                        return true; // animals will act like poe is holding their favorite food regardless or anything else.
                    }
                        return this.isTemptedBy(entity)
                                    && this.mob.squaredDistanceTo(entity) <= 10.0 * 10.0;
                });
    }
}
