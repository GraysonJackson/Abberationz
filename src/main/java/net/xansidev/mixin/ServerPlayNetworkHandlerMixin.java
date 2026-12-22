package net.xansidev.mixin;

import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.xansidev.ability.compulsion.PlayerCompulsionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayNetworkHandler.class)
public abstract class ServerPlayNetworkHandlerMixin {
    @Shadow public ServerPlayerEntity player;

    @Inject(
            method = "onPlayerAction",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/network/ServerPlayerEntity;updateLastActionTime()V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void abberationz$suppressIdleRangedRelease(PlayerActionC2SPacket packet, CallbackInfo ci) {
        // Ignore only release packets for server-controlled draws, leaving Carpet's release hook intact.
        if (packet.getAction() == PlayerActionC2SPacket.Action.RELEASE_USE_ITEM
                && PlayerCompulsionManager.suppressAutomatedRangedRelease(player)) {
            ci.cancel();
        }
    }
}
