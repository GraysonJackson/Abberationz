package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.orders.GhostyOrderManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEntity.class)
public abstract class GhostyAggroMixin {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void abberationz$suppressGhostyAggro(@Nullable LivingEntity target, CallbackInfo ci) {
        if (target instanceof PlayerEntity player
                && GhostyOrderManager.shouldSuppressHostileTargeting((MobEntity) (Object) this, player)) {
            ci.cancel();
        }
    }
}
