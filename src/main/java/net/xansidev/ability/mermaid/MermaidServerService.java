package net.xansidev.ability.mermaid;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.server.AbilityServerService;

public final class MermaidServerService {
    private static final ConcurrentHashMap<UUID, MermaidPlayerState> STATES = new ConcurrentHashMap<>();
    private static boolean initialized;

    private MermaidServerService() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            STATES.clear();
            MermaidMermodBridge.clearCache();
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            AbberationzConfig config = AbilityServerService.configHolder().get();
            UUID uuid = player.getUuid();
            boolean entitled = isPlayerEntitled(config, uuid);
            MermaidStyleConfig style = config.mermaid().styleFor(uuid);
            MermaidPlayerState state = MermaidStateLogic.resetDry(entitled, style);
            STATES.put(uuid, state);
            logTransition(player, state, config.mermaid().allowRainActivation());
            syncToSelfAndTracking(player, state);
        });

        EntityTrackingEvents.START_TRACKING.register((trackedEntity, player) -> {
            if (trackedEntity instanceof ServerPlayerEntity target) {
                sendState(player, target.getId(), stateFor(target.getUuid()));
            }
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            AbberationzConfig config = AbilityServerService.configHolder().get();
            UUID uuid = player.getUuid();
            MermaidPlayerState prev = STATES.getOrDefault(uuid, MermaidPlayerState.INACTIVE);
            MermaidPlayerState next = computeStep(player, prev, config);
            STATES.put(uuid, next);
            if (hasVisibleChange(prev, next)) {
                logTransition(player, next, config.mermaid().allowRainActivation());
            }
            syncToSelfAndTracking(player, next);
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            AbberationzConfig config = AbilityServerService.configHolder().get();
            UUID uuid = newPlayer.getUuid();
            boolean entitled = isPlayerEntitled(config, uuid);
            MermaidStyleConfig style = config.mermaid().styleFor(uuid);
            MermaidPlayerState next = MermaidStateLogic.resetDry(entitled, style);
            STATES.put(uuid, next);
            logTransition(newPlayer, next, config.mermaid().allowRainActivation());
            syncToSelfAndTracking(newPlayer, next);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                STATES.remove(handler.getPlayer().getUuid()));

        ServerTickEvents.END_SERVER_TICK.register(MermaidServerService::tickServer);
    }

    public static MermaidPlayerState stateFor(UUID uuid) {
        if (uuid == null) {
            return MermaidPlayerState.INACTIVE;
        }
        return STATES.getOrDefault(uuid, MermaidPlayerState.INACTIVE);
    }

    public static boolean isWaterOrBubbleContact(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.isTouchingWater()) {
            return true;
        }
        World world = entity.getWorld();
        BlockPos feetPos = entity.getBlockPos();
        if (world.getBlockState(feetPos).isOf(Blocks.BUBBLE_COLUMN)) {
            return true;
        }
        BlockPos slightlyAbove = BlockPos.ofFloored(entity.getX(), entity.getY() + 0.01, entity.getZ());
        return !slightlyAbove.equals(feetPos)
                && world.getBlockState(slightlyAbove).isOf(Blocks.BUBBLE_COLUMN);
    }

    public static boolean isRainContact(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        World world = entity.getWorld();
        BlockPos feetPos = entity.getBlockPos();
        if (world.hasRain(feetPos)) {
            return true;
        }
        BlockPos topPos = BlockPos.ofFloored(entity.getX(), entity.getBoundingBox().maxY, entity.getZ());
        return !topPos.equals(feetPos) && world.hasRain(topPos);
    }

    private static void tickServer(MinecraftServer server) {
        AbberationzConfig config = AbilityServerService.configHolder().get();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            updateState(player, config);
        }
    }

    public static void refreshRole(ServerPlayerEntity player) {
        updateState(player, AbilityServerService.configHolder().get());
    }

    private static void updateState(ServerPlayerEntity player, AbberationzConfig config) {
        UUID uuid = player.getUuid();
        MermaidPlayerState prev = stateFor(uuid);
        MermaidPlayerState next = computeStep(player, prev, config);
        if (!next.equals(prev)) {
            STATES.put(uuid, next);
            if (prev.entitled() && !next.entitled()) {
                MermaidMermodBridge.clearAquaticEffects(player);
            }
            if (hasVisibleChange(prev, next)) {
                logTransition(player, next, config.mermaid().allowRainActivation());
                syncToSelfAndTracking(player, next);
            }
        }
        if (next.entitled() && next.wet()) {
            MermaidMermodBridge.applyAquaticEffects(player);
        }
    }

    private static MermaidPlayerState computeStep(
            ServerPlayerEntity player,
            MermaidPlayerState current,
            AbberationzConfig config
    ) {
        UUID uuid = player.getUuid();
        boolean entitled = isPlayerEntitled(config, uuid);
        MermaidStyleConfig style = config.mermaid().styleFor(uuid);
        boolean waterOrBubble = isWaterOrBubbleContact(player);
        boolean rain = isRainContact(player);
        return MermaidStateLogic.step(
                current,
                entitled,
                waterOrBubble,
                rain,
                config.mermaid().allowRainActivation(),
                config.mermaid().dryOutTicks(),
                style
        );
    }

    private static boolean isPlayerEntitled(AbberationzConfig config, UUID uuid) {
        return config.permissionsFor(uuid).contains(AbilityPermission.MERMAID);
    }

    private static boolean hasVisibleChange(MermaidPlayerState prev, MermaidPlayerState next) {
        return prev.entitled() != next.entitled()
                || prev.wet() != next.wet()
                || !prev.style().equals(next.style());
    }

    private static void syncToSelfAndTracking(ServerPlayerEntity player, MermaidPlayerState state) {
        MermaidStatePayload payload = MermaidStatePayload.fromState(player.getId(), state);
        if (ServerPlayNetworking.canSend(player, MermaidStatePayload.ID)) {
            ServerPlayNetworking.send(player, payload);
        }
        UUID selfUuid = player.getUuid();
        for (ServerPlayerEntity tracker : PlayerLookup.tracking(player)) {
            if (!tracker.getUuid().equals(selfUuid)
                    && ServerPlayNetworking.canSend(tracker, MermaidStatePayload.ID)) {
                ServerPlayNetworking.send(tracker, payload);
            }
        }
    }

    private static void sendState(ServerPlayerEntity recipient, int entityId, MermaidPlayerState state) {
        if (!ServerPlayNetworking.canSend(recipient, MermaidStatePayload.ID)) {
            return;
        }
        ServerPlayNetworking.send(recipient, MermaidStatePayload.fromState(entityId, state));
    }

    private static void logTransition(ServerPlayerEntity player, MermaidPlayerState state, boolean allowRain) {
        String tail = state.style().tail().isEmpty() ? "default" : state.style().tail();
        Abberationz.LOGGER.info(
                "Abberationz mermaid state [{}]: entitled={}, active={}, rain={}, tail={}, model={}",
                player.getGameProfile().getName(),
                state.entitled(),
                state.wet(),
                allowRain,
                tail,
                state.style().model()
        );
    }
}
