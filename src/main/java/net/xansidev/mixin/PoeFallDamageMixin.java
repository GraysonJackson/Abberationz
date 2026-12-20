package net.xansidev.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.poe.PoeDoubleJumpService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(PlayerEntity.class)
public abstract class PoeFallDamageMixin {

    @ModifyVariable(method = "handleFallDamage", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private float abberationz$adjustPoeDoubleJumpFall(float fallDistance) {
        return PoeDoubleJumpService.consumeAndAdjustFallDistance((PlayerEntity) (Object) this, fallDistance);
    }
}
