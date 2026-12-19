package net.xansidev.mixin.mermod;

import io.github.thatpreston.mermod.Mermod;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.xansidev.ability.mermaid.MermaidMermodBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Mermod.class, remap = false)
public class MermodCoreMixin {
    @Inject(method = "getNecklace", at = @At("HEAD"), cancellable = true, remap = false)
    private static void abberationz$resolveNecklace(
            PlayerEntity player,
            CallbackInfoReturnable<ItemStack> cir
    ) {
        cir.setReturnValue(MermaidMermodBridge.resolveNecklace(player));
    }

    @Inject(method = "addEffects", at = @At("HEAD"), cancellable = true, remap = false)
    private static void abberationz$gateEffects(LivingEntity entity, CallbackInfo ci) {
        if (entity instanceof PlayerEntity player && !MermaidMermodBridge.isEntitled(player)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "addEffects",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/entity/LivingEntity;isTouchingWater()Z",
                    remap = true
            )
    )
    private static boolean abberationz$isEffectivelyWet(LivingEntity entity) {
        return MermaidMermodBridge.isEffectivelyWet(entity);
    }
}
