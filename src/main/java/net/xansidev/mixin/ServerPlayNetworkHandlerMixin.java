package net.xansidev.mixin;

import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.xansidev.ability.compulsion.PlayerCompulsionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerPlayNetworkHandler.class)
public abstract class ServerPlayNetworkHandlerMixin {

    @Redirect(
            method = "onPlayerAction",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/network/ServerPlayerEntity;stopUsingItem()V"
            )
    )
    private void abberationz$suppressIdleRangedRelease(ServerPlayerEntity player) {
        if (PlayerCompulsionManager.suppressAutomatedRangedRelease(player)) {
            return;
        }
        player.stopUsingItem();
    }
}
