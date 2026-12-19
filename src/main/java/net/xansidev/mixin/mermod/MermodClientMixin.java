package net.xansidev.mixin.mermod;

import io.github.thatpreston.mermod.MermodClient;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.mermaid.MermaidMermodBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = MermodClient.class, remap = false)
public class MermodClientMixin {
    @Redirect(
            method = "getRenderedTailStyle",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/entity/player/PlayerEntity;isTouchingWater()Z",
                    remap = true
            )
    )
    private static boolean abberationz$getRenderedTailStyleWet(PlayerEntity player) {
        return MermaidMermodBridge.isEffectivelyWet(player);
    }

    @Redirect(
            method = "shouldRenderTail",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/entity/player/PlayerEntity;isTouchingWater()Z",
                    remap = true
            )
    )
    private static boolean abberationz$shouldRenderTailWet(PlayerEntity player) {
        return MermaidMermodBridge.isEffectivelyWet(player);
    }
}
