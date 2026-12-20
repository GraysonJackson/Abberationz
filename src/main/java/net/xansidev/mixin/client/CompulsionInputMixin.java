package net.xansidev.mixin.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import net.xansidev.ability.compulsion.PlayerMoveIntent;
import net.xansidev.ability.compulsion.client.ClientCompulsionState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class CompulsionInputMixin extends Input {

    @Inject(method = "tick", at = @At("TAIL"))
    private void abberationz$applyCompulsion(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
        ClientCompulsionState.State state = ClientCompulsionState.get();
        if (!state.active()) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || !client.player.isAlive() || client.player.isSpectator()) {
            ClientCompulsionState.clear();
            if (client.player == null || !client.player.isAlive()) {
                this.pressingForward = false;
                this.pressingBack = false;
                this.pressingLeft = false;
                this.pressingRight = false;
                this.movementForward = 0.0f;
                this.movementSideways = 0.0f;
                this.jumping = false;
            }
            return;
        }

        if (client.currentScreen != null) {
            return;
        }

        if (client.player.hasVehicle()
                || client.player.isSwimming()
                || client.player.isFallFlying()
                || client.player.isSleeping()
                || !state.hasWaypoint()) {
            return;
        }

        PlayerMoveIntent.InputState intent = PlayerMoveIntent.compute(
                client.player.getX(),
                client.player.getZ(),
                client.player.getYaw(),
                state.waypointX(),
                state.waypointZ(),
                0.25,
                state.allowJump(),
                false
        );

        this.pressingForward = intent.pressingForward();
        this.pressingBack = intent.pressingBack();
        this.pressingLeft = intent.pressingLeft();
        this.pressingRight = intent.pressingRight();

        float forward = intent.forward();
        float sideways = intent.sideways();
        if (slowDown) {
            forward *= slowDownFactor;
            sideways *= slowDownFactor;
        }
        this.movementForward = forward;
        this.movementSideways = sideways;
        this.jumping = intent.jump();
    }
}
