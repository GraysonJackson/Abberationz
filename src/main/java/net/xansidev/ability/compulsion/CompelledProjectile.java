package net.xansidev.ability.compulsion;

import net.minecraft.entity.LivingEntity;

/** Eligibility of an already-fired projectile, including after its order ends. */
public interface CompelledProjectile {
    boolean abberationz$canHitLiving(LivingEntity candidate);
}
