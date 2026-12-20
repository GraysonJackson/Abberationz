package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.AbstractPiglinEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.orders.GhostyOrderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractPiglinEntity.class)
public abstract class AbstractPiglinTargetMixin {
    @Inject(method = "getTarget", at = @At("RETURN"), cancellable = true)
    private void abberationz$suppressPiglinGetTarget(CallbackInfoReturnable<LivingEntity> cir) {
        if (cir.getReturnValue() instanceof PlayerEntity player
                && GhostyOrderManager.shouldSuppressHostileTargeting((AbstractPiglinEntity) (Object) this, player)) {
            cir.setReturnValue(null);
        }
    }
}
