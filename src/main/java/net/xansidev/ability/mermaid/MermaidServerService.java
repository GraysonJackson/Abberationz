package net.xansidev.ability.mermaid;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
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
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.server.AbilityServerService;

public final class MermaidServerService {
    public static final int STYLE_RATE_LIMIT_TICKS = 20;

    private static final ConcurrentHashMap<UUID, MermaidPlayerState> STATES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Integer> LAST_STYLE_MUTATION_TICK = new ConcurrentHashMap<>();
    private static final MermaidStylePreferenceStore PREFERENCE_STORE = new MermaidStylePreferenceStore();
    private static boolean initialized;

    private MermaidServerService() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            PREFERENCE_STORE.load(preferencesPath(), Abberationz.LOGGER::info, Abberationz.LOGGER::warn);
            LAST_STYLE_MUTATION_TICK.clear();
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            STATES.clear();
            LAST_STYLE_MUTATION_TICK.clear();
            MermaidMermodBridge.clearCache();
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            AbberationzConfig config = AbilityServerService.configHolder().get();
            UUID uuid = player.getUuid();
            boolean waterOrBubble = isWaterOrBubbleContact(player);
            MermaidPlayerState state = computeStep(player, MermaidPlayerState.INACTIVE, config, waterOrBubble);
            STATES.put(uuid, state);
            if (state.entitled() && state.wet()) {
                MermaidMermodBridge.applyAquaticEffects(player);
            }
            MermaidMermodBridge.applyWaterSpeedBoost(
                    player, state.entitled(), config.mermaid().waterSpeedBoost(), waterOrBubble);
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
            boolean waterOrBubble = isWaterOrBubbleContact(player);
            MermaidPlayerState next = computeStep(player, prev, config, waterOrBubble);
            STATES.put(uuid, next);
            if (next.entitled() && next.wet()) {
                MermaidMermodBridge.applyAquaticEffects(player);
            }
            MermaidMermodBridge.applyWaterSpeedBoost(
                    player, next.entitled(), config.mermaid().waterSpeedBoost(), waterOrBubble);
            if (hasVisibleChange(prev, next)) {
                logTransition(player, next, config.mermaid().allowRainActivation());
            }
            syncToSelfAndTracking(player, next);
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            AbberationzConfig config = AbilityServerService.configHolder().get();
            UUID uuid = newPlayer.getUuid();
            boolean entitled = isPlayerEntitled(config, uuid);
            MermaidStyleConfig style = effectiveStyleFor(config, uuid);
            MermaidPlayerState next = MermaidStateLogic.resetDry(entitled, style);
            STATES.put(uuid, next);
            logTransition(newPlayer, next, config.mermaid().allowRainActivation());
            syncToSelfAndTracking(newPlayer, next);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUuid();
            STATES.remove(uuid);
            LAST_STYLE_MUTATION_TICK.remove(uuid);
        });

        ServerPlayNetworking.registerGlobalReceiver(MermaidStyleRequestPayload.ID, (payload, context) -> {
            MinecraftServer server = context.server();
            UUID playerUuid = context.player().getUuid();
            server.execute(() -> handleStyleRequest(server, playerUuid, payload));
        });

        ServerTickEvents.END_SERVER_TICK.register(MermaidServerService::tickServer);
    }

    static Path preferencesPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(MermaidStylePreferenceStore.DEFAULT_FILE_NAME);
    }

    public static MermaidStyleConfig effectiveStyleFor(AbberationzConfig config, UUID uuid) {
        MermaidStyleConfig adminBase = config == null ? MermaidStyleConfig.DEFAULT : config.mermaid().styleFor(uuid);
        return MermaidStylePreference.resolveEffective(adminBase, PREFERENCE_STORE.preferenceFor(uuid).orElse(null));
    }

    public static boolean hasCustomPreference(UUID uuid) {
        return PREFERENCE_STORE.preferenceFor(uuid).isPresent();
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

    private static void refreshStylePreserveTiming(ServerPlayerEntity player, AbberationzConfig config) {
        UUID uuid = player.getUuid();
        MermaidPlayerState prev = stateFor(uuid);
        MermaidStyleConfig style = effectiveStyleFor(config, uuid);
        boolean entitled = isPlayerEntitled(config, uuid);
        MermaidPlayerState next = entitled
                ? new MermaidPlayerState(true, prev.entitled() && prev.wet(), prev.entitled() ? prev.dryTicksRemaining() : 0, style)
                : MermaidPlayerState.INACTIVE;
        STATES.put(uuid, next);
        logTransition(player, next, config.mermaid().allowRainActivation());
        syncToSelfAndTracking(player, next);
    }

    private static void handleStyleRequest(
            MinecraftServer server,
            UUID playerUuid,
            MermaidStyleRequestPayload payload
    ) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerUuid);
        if (player == null || payload == null) {
            return;
        }
        AbberationzConfig config = AbilityServerService.configHolder().get();
        MermaidStyleConfig currentEffective = effectiveStyleFor(config, playerUuid);
        boolean hasCustom = PREFERENCE_STORE.preferenceFor(playerUuid).isPresent();

        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.PROTOCOL_MISMATCH, currentEffective, hasCustom);
            return;
        }
        if (!config.enabled()) {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.CONFIG_INVALID, currentEffective, hasCustom);
            return;
        }
        if (!isPlayerEntitled(config, playerUuid)) {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.MISSING_PERMISSION, currentEffective, hasCustom);
            return;
        }
        if (!PREFERENCE_STORE.isLoadedValid()) {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.SAVE_FAILED, currentEffective, hasCustom);
            return;
        }
        if (payload.requestId() <= 0) {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.INVALID_REQUEST, currentEffective, hasCustom);
            return;
        }

        int op = payload.operation();
        if (op == MermaidStyleRequestPayload.OP_RESET) {
            handleReset(server, player, playerUuid, payload.requestId(), config);
        } else if (op == MermaidStyleRequestPayload.OP_APPLY) {
            handleApply(server, player, playerUuid, payload, config);
        } else {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.INVALID_REQUEST, currentEffective, hasCustom);
        }
    }

    private static void handleApply(
            MinecraftServer server,
            ServerPlayerEntity player,
            UUID playerUuid,
            MermaidStyleRequestPayload payload,
            AbberationzConfig config
    ) {
        MermaidStyleConfig currentEffective = effectiveStyleFor(config, playerUuid);
        Optional<MermaidStylePreference> existing = PREFERENCE_STORE.preferenceFor(playerUuid);

        if (!MermaidStylePreference.isValidRawTail(payload.tailKey())
                || !MermaidStyleConfig.isValidColor(payload.tailColor())
                || !MermaidStyleConfig.isValidColor(payload.gradientColor())) {
            Abberationz.LOGGER.warn(
                    "Rejected invalid Mermaid style request from {}: tail='{}', tailColor={}, hasGradient={}, gradientColor={}",
                    player.getGameProfile().getName(),
                    payload.tailKey(),
                    payload.tailColor(),
                    payload.hasGradient(),
                    payload.gradientColor()
            );
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.INVALID_REQUEST,
                    currentEffective, existing.isPresent());
            return;
        }

        MermaidStylePreference incoming = new MermaidStylePreference(
                payload.tailKey(),
                payload.tailColor(),
                payload.hasGradient(),
                payload.gradientColor()
        );
        if (existing.isPresent() && MermaidStylePreference.isEquivalentApply(existing.get(), incoming)) {
            refreshStylePreserveTiming(player, config);
            sendStyleResult(player, payload.requestId(), true, MermaidStyleStatus.APPLIED,
                    effectiveStyleFor(config, playerUuid), true);
            return;
        }

        int serverTick = server.getTicks();
        if (isRateLimited(playerUuid, serverTick)) {
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.RATE_LIMITED,
                    currentEffective, existing.isPresent());
            return;
        }

        try {
            PREFERENCE_STORE.setPreference(playerUuid, incoming);
        } catch (IOException e) {
            Abberationz.LOGGER.warn("Failed to save Mermaid style preference for {}: {}",
                    player.getGameProfile().getName(), e.getMessage());
            sendStyleResult(player, payload.requestId(), false, MermaidStyleStatus.SAVE_FAILED,
                    currentEffective, existing.isPresent());
            return;
        }

        LAST_STYLE_MUTATION_TICK.put(playerUuid, serverTick);
        refreshStylePreserveTiming(player, config);
        MermaidStyleConfig updated = effectiveStyleFor(config, playerUuid);
        sendStyleResult(player, payload.requestId(), true, MermaidStyleStatus.APPLIED, updated, true);
    }

    private static void handleReset(
            MinecraftServer server,
            ServerPlayerEntity player,
            UUID playerUuid,
            int requestId,
            AbberationzConfig config
    ) {
        MermaidStyleConfig currentEffective = effectiveStyleFor(config, playerUuid);
        Optional<MermaidStylePreference> existing = PREFERENCE_STORE.preferenceFor(playerUuid);
        if (existing.isEmpty()) {
            refreshStylePreserveTiming(player, config);
            sendStyleResult(player, requestId, true, MermaidStyleStatus.RESET,
                    effectiveStyleFor(config, playerUuid), false);
            return;
        }

        int serverTick = server.getTicks();
        if (isRateLimited(playerUuid, serverTick)) {
            sendStyleResult(player, requestId, false, MermaidStyleStatus.RATE_LIMITED, currentEffective, true);
            return;
        }

        try {
            PREFERENCE_STORE.removePreference(playerUuid);
        } catch (IOException e) {
            Abberationz.LOGGER.warn("Failed to reset Mermaid style preference for {}: {}",
                    player.getGameProfile().getName(), e.getMessage());
            sendStyleResult(player, requestId, false, MermaidStyleStatus.SAVE_FAILED, currentEffective, true);
            return;
        }

        LAST_STYLE_MUTATION_TICK.put(playerUuid, serverTick);
        refreshStylePreserveTiming(player, config);
        MermaidStyleConfig updated = effectiveStyleFor(config, playerUuid);
        sendStyleResult(player, requestId, true, MermaidStyleStatus.RESET, updated, false);
    }

    private static boolean isRateLimited(UUID playerUuid, int serverTick) {
        Integer lastTick = LAST_STYLE_MUTATION_TICK.get(playerUuid);
        return lastTick != null && serverTick - lastTick < STYLE_RATE_LIMIT_TICKS && serverTick >= lastTick;
    }

    private static void updateState(ServerPlayerEntity player, AbberationzConfig config) {
        UUID uuid = player.getUuid();
        boolean waterOrBubble = isWaterOrBubbleContact(player);
        MermaidPlayerState prev = stateFor(uuid);
        MermaidPlayerState next = computeStep(player, prev, config, waterOrBubble);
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
        MermaidMermodBridge.applyWaterSpeedBoost(
                player, next.entitled(), config.mermaid().waterSpeedBoost(), waterOrBubble);
    }

    private static MermaidPlayerState computeStep(
            ServerPlayerEntity player,
            MermaidPlayerState current,
            AbberationzConfig config,
            boolean waterOrBubble
    ) {
        UUID uuid = player.getUuid();
        boolean entitled = isPlayerEntitled(config, uuid);
        MermaidStyleConfig style = effectiveStyleFor(config, uuid);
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

    private static void sendStyleResult(
            ServerPlayerEntity player,
            int requestId,
            boolean accepted,
            MermaidStyleStatus status,
            MermaidStyleConfig effective,
            boolean hasCustomPreference
    ) {
        if (!ServerPlayNetworking.canSend(player, MermaidStyleResultPayload.ID)) {
            return;
        }
        MermaidStyleConfig resolved = effective == null ? MermaidStyleConfig.DEFAULT : effective;
        ServerPlayNetworking.send(player, new MermaidStyleResultPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                requestId,
                accepted,
                status.wireId(),
                resolved.tail(),
                resolved.model(),
                resolved.tailColor(),
                resolved.hasGradient(),
                resolved.gradientColor(),
                hasCustomPreference
        ));
    }

    private static String formatColor(int color) {
        return color == MermaidStyleConfig.NO_COLOR ? "stock" : String.format(Locale.ROOT, "#%06X", color);
    }

    private static void logTransition(ServerPlayerEntity player, MermaidPlayerState state, boolean allowRain) {
        MermaidStyleConfig style = state.style();
        String tail = style.tail().isEmpty() ? "default" : style.tail();
        Abberationz.LOGGER.info(
                "Abberationz mermaid state [{}]: entitled={}, active={}, rain={}, tail={}, model={}, tailColor={}, gradient={}, gradientColor={}, custom={}",
                player.getGameProfile().getName(),
                state.entitled(),
                state.wet(),
                allowRain,
                tail,
                style.model(),
                formatColor(style.tailColor()),
                style.hasGradient(),
                formatColor(style.gradientColor()),
                hasCustomPreference(player.getUuid())
        );
    }
}
