package net.xansidev.ability.poe;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.xansidev.Abberationz;
import net.xansidev.AnimalCharmerHelper;
import net.xansidev.ability.AbilityProtocol;

public final class PoeDoubleJumpService {
    public static final double AIR_JUMP_VELOCITY = 0.65;
    public static final float MAX_BOOST_CREDIT_BLOCKS = 3.0f;
    public static final long MAX_TRACKING_TICKS = 200L;
    private static final long CONFIRMATION_TICKS = 5L;
    private static final double STEP_TOLERANCE = 0.02;

    private static final Map<UUID, AirMovement> AIR_MOVEMENTS = new HashMap<>();
    private static final Map<UUID, DoubleJumpState> ACTIVE_BOOSTS = new HashMap<>();
    private static boolean initialized;

    private PoeDoubleJumpService() {
    }

    public static float computeBoostCredit(double boostY, double peakY) {
        if (!Double.isFinite(boostY) || !Double.isFinite(peakY) || peakY <= boostY) {
            return 0.0f;
        }
        return (float) Math.min(MAX_BOOST_CREDIT_BLOCKS, peakY - boostY);
    }

    public static float adjustedFallDistance(float fallDistance, double boostY, double peakY) {
        if (!Float.isFinite(fallDistance) || fallDistance <= 0.0f) {
            return fallDistance;
        }
        return Math.max(0.0f, fallDistance - computeBoostCredit(boostY, peakY));
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerPlayNetworking.registerGlobalReceiver(PoeDoubleJumpPayload.ID, (payload, context) ->
                handleBoostRequest(context.server(), context.player(), payload));

        ServerTickEvents.END_SERVER_TICK.register(PoeDoubleJumpService::tickServer);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUuid();
            server.execute(() -> clear(uuid));
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                clear(newPlayer.getUuid()));

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                clear(player.getUuid()));

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            AIR_MOVEMENTS.clear();
            ACTIVE_BOOSTS.clear();
        });
    }

    public static float consumeAndAdjustFallDistance(PlayerEntity player, float fallDistance) {
        if (player == null
                || player.getWorld().isClient()
                || !(player instanceof ServerPlayerEntity sp)
                || !AnimalCharmerHelper.isAnimalCharmer(sp)) {
            return fallDistance;
        }

        DoubleJumpState state = ACTIVE_BOOSTS.remove(sp.getUuid());
        if (state == null) {
            return fallDistance;
        }

        MinecraftServer server = sp.getServer();
        if (server == null || server.getTicks() > state.expiresAtTick() || !isEligibleAirborneState(sp)) {
            return fallDistance;
        }

        if (!Float.isFinite(fallDistance) || fallDistance <= 0.0f) {
            return fallDistance;
        }

        double currentY = sp.getY();
        double peakY = Double.isFinite(currentY) ? Math.max(state.peakY(), currentY) : state.peakY();
        float credit = computeBoostCredit(state.boostY(), peakY);
        float adjusted = adjustedFallDistance(fallDistance, state.boostY(), peakY);

        Abberationz.LOGGER.info(
                "Abberationz Poe double-jump fall adjusted: player={}, rawFall={}, credit={}, adjustedFall={}",
                sp.getGameProfile().getName(),
                fallDistance,
                credit,
                adjusted
        );

        return adjusted;
    }

    public static void clearAfterLanding(ServerPlayerEntity player) {
        clear(player.getUuid());
    }

    private static void clear(UUID uuid) {
        AIR_MOVEMENTS.remove(uuid);
        ACTIVE_BOOSTS.remove(uuid);
    }

    static boolean matchesBoostImpulse(double previousStep, double nextStep) {
        return Double.isFinite(previousStep)
                && Math.abs(nextStep - AIR_JUMP_VELOCITY) <= STEP_TOLERANCE
                && nextStep - previousStep > 0.1;
    }

    static boolean matchesBoostContinuation(double previousStep, double nextStep, double gravity) {
        // Vanilla airborne gravity and vertical drag (0.98).
        return Math.abs(nextStep - (previousStep - gravity) * 0.98) <= STEP_TOLERANCE;
    }

    /** Observe movement only after vanilla has processed the player's movement packet. */
    public static void observeAirMovement(ServerPlayerEntity player, double verticalStep) {
        if (!AnimalCharmerHelper.isAnimalCharmer(player) || !isEligibleAirborneState(player)) {
            clear(player.getUuid());
            return;
        }
        // Look-only packets do not provide a new vertical movement sample.
        if (!Double.isFinite(verticalStep) || verticalStep == 0.0 || player.getServer() == null) {
            return;
        }
        long tick = player.getServer().getTicks();
        AirMovement movement = AIR_MOVEMENTS.computeIfAbsent(player.getUuid(), ignored -> new AirMovement());
        if (movement.pending != null) {
            PendingBoost pending = movement.pending;
            if (tick > pending.deadline()) {
                movement.pending = null;
            } else if (!pending.sawImpulse() && matchesBoostImpulse(movement.lastStep, verticalStep)) {
                movement.pending = new PendingBoost(player.getY() - verticalStep, pending.deadline(), true);
            } else if (pending.sawImpulse() && matchesBoostContinuation(
                    movement.lastStep, verticalStep, player.getAttributeValue(EntityAttributes.GENERIC_GRAVITY))) {
                movement.pending = null;
                movement.boostUsed = true;
                ACTIVE_BOOSTS.put(player.getUuid(), new DoubleJumpState(
                        pending.boostY(), player.getY(), tick, tick + MAX_TRACKING_TICKS, 0));
                Abberationz.LOGGER.info(
                        "Abberationz Poe double-jump confirmed: player={}, boostY={}, y={}, tick={}",
                        player.getGameProfile().getName(), pending.boostY(), player.getY(), tick);
            } else {
                movement.pending = null;
            }
        }
        movement.lastStep = verticalStep;
        movement.lastMoveTick = tick;
    }

    private static void handleBoostRequest(
            MinecraftServer server,
            ServerPlayerEntity player,
            PoeDoubleJumpPayload payload
    ) {
        if (payload == null || payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            return;
        }
        if (player == null || server.getPlayerManager().getPlayer(player.getUuid()) != player) {
            return;
        }
        if (!AnimalCharmerHelper.isAnimalCharmer(player)) {
            return;
        }
        if (!canTrackBoost(player)) {
            Abberationz.LOGGER.debug(
                    "Abberationz Poe double-jump rejected (ineligible_state): player={}, onGround={}, y={}, alive={}",
                    player.getGameProfile().getName(), player.isOnGround(), player.getY(), player.isAlive());
            return;
        }

        long serverTick = server.getTicks();
        UUID uuid = player.getUuid();
        AirMovement movement = AIR_MOVEMENTS.get(uuid);
        if (movement == null || movement.boostUsed
                || serverTick - movement.lastMoveTick > CONFIRMATION_TICKS
                || (movement.pending != null && serverTick <= movement.pending.deadline())) {
            return;
        }

        // A request alone carries no fall protection. Confirm a new impulse and its
        // following movement sample from vanilla's accepted movement packets first.
        movement.pending = new PendingBoost(player.getY(), serverTick + CONFIRMATION_TICKS, false);
    }

    private static void tickServer(MinecraftServer server) {
        long serverTick = server.getTicks();
        AIR_MOVEMENTS.entrySet().removeIf(entry -> {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            AirMovement movement = entry.getValue();
            if (player == null || !isEligibleAirborneState(player)
                    || !AnimalCharmerHelper.isAnimalCharmer(player)) {
                return true;
            }
            if (movement.pending != null && serverTick > movement.pending.deadline()) {
                movement.pending = null;
            }
            return false;
        });
        Iterator<Map.Entry<UUID, DoubleJumpState>> iterator = ACTIVE_BOOSTS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, DoubleJumpState> entry = iterator.next();
            DoubleJumpState state = entry.getValue();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null
                    || serverTick > state.expiresAtTick()
                    || !AnimalCharmerHelper.isAnimalCharmer(player)
                    || !isEligibleAirborneState(player)) {
                iterator.remove();
                continue;
            }

            double y = player.getY();
            double newPeakY = Double.isFinite(y) && y > state.peakY() ? y : state.peakY();

            if (player.isOnGround()) {
                int groundedTicks = state.groundedTicks() + 1;
                // Wait 5 consecutive grounded ticks so ServerPlayerEntity.handleFallDamage always runs first
                // (player.isOnGround() can flip true one tick before touchdown fall damage executes).
                if (groundedTicks >= 5 && serverTick > state.startTick() + 5L) {
                    Abberationz.LOGGER.info(
                            "Abberationz Poe double-jump cleared (landed_no_damage): player={}, boostY={}, peakY={}, y={}",
                            player.getGameProfile().getName(), state.boostY(), newPeakY, y);
                    iterator.remove();
                    AIR_MOVEMENTS.remove(player.getUuid());
                    continue;
                }
                entry.setValue(new DoubleJumpState(state.boostY(), newPeakY, state.startTick(), state.expiresAtTick(), groundedTicks));
                continue;
            }

            if (newPeakY != state.peakY() || state.groundedTicks() != 0) {
                entry.setValue(new DoubleJumpState(state.boostY(), newPeakY, state.startTick(), state.expiresAtTick(), 0));
            }
        }
    }

    private static boolean canTrackBoost(ServerPlayerEntity player) {
        return !player.isOnGround() && isEligibleAirborneState(player);
    }

    private static boolean isEligibleAirborneState(ServerPlayerEntity player) {
        return player.isAlive()
                && !player.isSpectator()
                && !player.getAbilities().flying
                && !player.isFallFlying()
                && !player.hasVehicle()
                && !player.isTouchingWater()
                && !player.isInLava()
                && !player.isClimbing();
    }

    private record DoubleJumpState(double boostY, double peakY, long startTick, long expiresAtTick, int groundedTicks) {
    }

    private record PendingBoost(double boostY, long deadline, boolean sawImpulse) {
    }

    private static final class AirMovement {
        double lastStep;
        long lastMoveTick;
        PendingBoost pending;
        boolean boostUsed;
    }
}
