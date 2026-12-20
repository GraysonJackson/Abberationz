package net.xansidev.mixin.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.ability.compulsion.client.ClientCompulsionState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientRangedMixin {

    @Redirect(
            method = "handleInputEvents",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/network/ClientPlayerInteractionManager;stopUsingItem(Lnet/minecraft/entity/player/PlayerEntity;)V"
            )
    )
    private void abberationz$suppressAutomatedRangedStop(
            ClientPlayerInteractionManager interactionManager,
            PlayerEntity player
    ) {
        if (ClientCompulsionState.isAutomatedRangedUse()) {
            return;
        }
        interactionManager.stopUsingItem(player);
    }
}
