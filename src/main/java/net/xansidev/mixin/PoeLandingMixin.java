package net.xansidev.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.xansidev.ability.poe.PoeDoubleJumpService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerEntity.class)
public abstract class PoeLandingMixin {
    // The fall check has already applied damage when this movement packet reports landing.
    @Inject(method = "handleFall", at = @At("TAIL"))
    private void abberationz$clearPoeLanding(double x, double y, double z, boolean onGround, CallbackInfo ci) {
        ServerPlayerEntity player = (ServerPlayerEntity) (Object) this;
        if (onGround && player.isOnGround()) {
            PoeDoubleJumpService.clearAfterLanding(player);
        } else if (!onGround) {
            PoeDoubleJumpService.observeAirMovement(player, y);
        }
    }
}
