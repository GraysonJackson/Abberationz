package net.xansidev.mixin.mermod;

import io.github.thatpreston.mermod.client.render.model.TailModel;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.mermaid.MermaidMermodBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TailModel.class, remap = false)
public class MermodTailModelMixin {
    @Redirect(
            method = "setupAnim(Lnet/minecraft/class_1657;FFFFFF)V",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/entity/player/PlayerEntity;isTouchingWater()Z",
                    remap = true
            )
    )
    private boolean abberationz$setupAnimWet(PlayerEntity player) {
        return MermaidMermodBridge.isEffectivelyWet(player);
    }
}
