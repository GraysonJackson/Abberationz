package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.orders.GhostyOrderManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEntity.class)
public abstract class GhostyAggroMixin {
    @Shadow
    @Nullable
    private LivingEntity target;

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void abberationz$suppressGhostyAggro(@Nullable LivingEntity target, CallbackInfo ci) {
        if (target instanceof PlayerEntity player
                && GhostyOrderManager.shouldSuppressHostileTargeting((MobEntity) (Object) this, player)) {
            ci.cancel();
        }
    }

    @Inject(method = "getTarget", at = @At("RETURN"), cancellable = true)
    private void abberationz$suppressGhostyGetTarget(CallbackInfoReturnable<LivingEntity> cir) {
        if (cir.getReturnValue() instanceof PlayerEntity player
                && GhostyOrderManager.shouldSuppressHostileTargeting((MobEntity) (Object) this, player)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "mobTick", at = @At("TAIL"))
    private void abberationz$clearSuppressedTargeting(CallbackInfo ci) {
        if (!GhostyOrderManager.hasAnyActiveOrder()) {
            return;
        }
        MobEntity self = (MobEntity) (Object) this;
        if (self.getWorld().isClient()) {
            return;
        }
        boolean clearedDirectTarget = false;
        if (this.target instanceof PlayerEntity player
                && GhostyOrderManager.shouldSuppressHostileTargeting(self, player)) {
            self.setTarget(null);
            clearedDirectTarget = true;
        }
        GhostyOrderManager.clearTargetingIfSuppressed(self);
        if (clearedDirectTarget && self.getTarget() == null) {
            EntityNavigation nav = self.getNavigation();
            if (nav != null) {
                nav.stop();
            }
            self.setAttacking(false);
        }
    }
}
