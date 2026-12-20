package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.orders.GhostyOrderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class PiglinBruteTargetingMixin {
    // The brute's player sensor and attack-target tasks use this predicate before remembering a target.
    @Inject(method = "canTarget(Lnet/minecraft/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void abberationz$suppressBruteBrainTarget(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof PiglinBruteEntity brute
                && target instanceof PlayerEntity player
                && GhostyOrderManager.shouldSuppressHostileTargeting(brute, player)) {
            cir.setReturnValue(false);
        }
    }
}
