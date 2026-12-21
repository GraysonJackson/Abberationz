package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.xansidev.ability.compulsion.CompelledProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FireworkRocketEntity.class)
public abstract class CompelledProjectileDamageMixin {
    // Crossbows can also shoot fireworks, whose splash damage bypasses projectile collision filtering.
    @Redirect(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;damage(Lnet/minecraft/entity/damage/DamageSource;F)Z"))
    private boolean abberationz$filterSplash(LivingEntity candidate, DamageSource source, float amount) {
        return ((CompelledProjectile) this).abberationz$canHitLiving(candidate) && candidate.damage(source, amount);
    }
}
