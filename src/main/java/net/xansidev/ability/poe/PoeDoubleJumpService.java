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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.xansidev.Abberationz;
import net.xansidev.AnimalCharmerHelper;
import net.xansidev.ability.AbilityProtocol;

public final class PoeDoubleJumpService {
    public static final float MAX_BOOST_CREDIT_BLOCKS = 3.0f;
    public static final long MAX_TRACKING_TICKS = 200L;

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

        ServerPlayNetworking.registerGlobalReceiver(PoeDoubleJumpPayload.ID, (payload, context) -> {
            MinecraftServer server = context.server();
            ServerPlayerEntity player = context.player();
            server.execute(() -> handleBoostRequest(server, player, payload));
        });

        ServerTickEvents.END_SERVER_TICK.register(PoeDoubleJumpService::tickServer);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUuid();
            server.execute(() -> ACTIVE_BOOSTS.remove(uuid));
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                ACTIVE_BOOSTS.remove(newPlayer.getUuid()));

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                ACTIVE_BOOSTS.remove(player.getUuid()));

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ACTIVE_BOOSTS.clear());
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
        if (server == null || server.getTicks() > state.expiresAtTick()) {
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
            Abberationz.LOGGER.info(
                    "Abberationz Poe double-jump rejected (ineligible_state): player={}, onGround={}, y={}, alive={}",
                    player.getGameProfile().getName(), player.isOnGround(), player.getY(), player.isAlive());
            return;
        }

        long serverTick = server.getTicks();
        UUID uuid = player.getUuid();
        DoubleJumpState existing = ACTIVE_BOOSTS.get(uuid);
        if (existing != null && serverTick <= existing.expiresAtTick()) {
            Abberationz.LOGGER.info(
                    "Abberationz Poe double-jump rejected (already_active): player={}, boostY={}, peakY={}",
                    player.getGameProfile().getName(), existing.boostY(), existing.peakY());
            return;
        }

        double y = player.getY();
        if (!Double.isFinite(y)) {
            return;
        }

        ACTIVE_BOOSTS.put(uuid, new DoubleJumpState(y, y, serverTick, serverTick + MAX_TRACKING_TICKS, 0));
        Abberationz.LOGGER.info(
                "Abberationz Poe double-jump accepted: player={}, boostY={}, onGround={}, tick={}",
                player.getGameProfile().getName(), y, player.isOnGround(), serverTick);
    }

    private static void tickServer(MinecraftServer server) {
        if (ACTIVE_BOOSTS.isEmpty()) {
            return;
        }

        long serverTick = server.getTicks();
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
        // Do not reject on player.isOnGround(): client/server ground state can lag 1 tick on boost arrival,
        // and computeBoostCredit strictly grants 0.0f credit unless server observes peakY > boostY.
        return isEligibleAirborneState(player);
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
}
