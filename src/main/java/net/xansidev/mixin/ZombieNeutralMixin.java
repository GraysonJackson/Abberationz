package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.util.K0soHelper;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEntity.class)
public abstract class ZombieNeutralMixin {

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void abberationz$ignoreK0soUnlessProvoked(@Nullable LivingEntity target, CallbackInfo ci) {
        // Applies to ZombieEntity and all subclasses (Husk, Drowned, Zombified Piglin, Zombie Villager)
        if ((Object) this instanceof ZombieEntity zombie && target instanceof PlayerEntity player) {
            if (K0soHelper.isK0so(player) && zombie.getAttacker() != player) {
                ci.cancel();
            }
        }
    }
}
