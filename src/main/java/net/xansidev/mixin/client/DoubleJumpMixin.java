package net.xansidev.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;
import net.xansidev.AnimalCharmerHelper;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.poe.PoeDoubleJumpPayload;

// I bound animal charmer helper to poe so ill just use that for double jump aswell.

@Mixin(ClientPlayerEntity.class)
public abstract class DoubleJumpMixin {
    @Shadow public Input input;

    @Unique private static final int MAX_AIR_JUMPS = 1; // set higher than 1 for triple jump and beyond lol
    @Unique private static final double AIR_JUMP_VELOCITY = 0.65; // vanilla jump is 0.42 according to DuckDuckGo.
    @Unique private static final double HORIZONTAL_BOOST = 1.08;  // set 1.0 to disable

    @Unique private boolean abberationz$wasJumping;
    @Unique private boolean abberationz$releasedInAir; // has space been let go since leaving the ground?
    @Unique private int abberationz$airJumpsUsed;

    @Inject(method = "tickMovement", at = @At("HEAD"))
    private void abberationz$doubleJump(CallbackInfo ci) {
        ClientPlayerEntity self = (ClientPlayerEntity) (Object) this;
        if (!AnimalCharmerHelper.isAnimalCharmer(self)) return;

        boolean jumping = this.input.jumping;
        boolean freshPress = jumping && !abberationz$wasJumping;
        abberationz$wasJumping = jumping;

        // landing, swimming, climbing js reset everything
        if (self.isOnGround() || self.isTouchingWater() || self.isInLava() || self.isClimbing()) {
            abberationz$airJumpsUsed = 0;
            abberationz$releasedInAir = false;
            return;
        }

        // do NOT interfere with flying, elytra, or riding
        if (self.getAbilities().flying || self.isFallFlying() || self.hasVehicle()) return;

        // must let go of space while airborne before another press counts :3
        if (!jumping) {
            abberationz$releasedInAir = true;
        }

        if (freshPress && abberationz$releasedInAir && abberationz$airJumpsUsed < MAX_AIR_JUMPS) {
            Vec3d v = self.getVelocity();
            double newY = Math.max(v.y, AIR_JUMP_VELOCITY);
            self.setVelocity(v.x * HORIZONTAL_BOOST, newY, v.z * HORIZONTAL_BOOST);
            abberationz$airJumpsUsed++;
            if (ClientPlayNetworking.canSend(PoeDoubleJumpPayload.ID)) {
                ClientPlayNetworking.send(new PoeDoubleJumpPayload(AbilityProtocol.PROTOCOL_VERSION));
            }
        }
    }
}