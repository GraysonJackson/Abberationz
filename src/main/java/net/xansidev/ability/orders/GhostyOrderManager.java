package net.xansidev.ability.orders;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.compulsion.PlayerCompulsionManager;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.orders.MobOrderSupport.SupportResult;
import net.xansidev.ability.orders.OrderRegistry.InstallResult;
import net.xansidev.ability.orders.OrderTargetSelector.VictimCandidate;
import net.xansidev.ability.server.AbilityServerService;

/**
 * Server-side Ghosty mob order execution, 6-block hostile targeting suppression,
 * retaliation tracking, and status synchronization.
 */
public final class GhostyOrderManager {
    private static final OrderRegistry REGISTRY = new OrderRegistry();
    private static final Map<UUID, Integer> ACTIVE_CASTER_TARGET_IDS = new HashMap<>();
    private static final Map<UUID, Integer> LAST_SUPPRESSED_COUNTS = new HashMap<>();
    private static final Map<UUID, Set<UUID>> TRACKED_RETALIATION = new HashMap<>();
    private static final long STATUS_SYNC_INTERVAL_TICKS = 10L;

    private static boolean initialized;

    private GhostyOrderManager() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerLifecycleEvents.SERVER_STARTING.register(server -> clearAllState());

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (UUID casterUuid : new ArrayList<>(ACTIVE_CASTER_TARGET_IDS.keySet())) {
                List<OrderRecord> removed = REGISTRY.releaseAllForCaster(casterUuid);
                cleanupOrders(server, removed, "server_stop", true);
            }
            PlayerCompulsionManager.sendInactiveOnServerStop(server);
            clearAllState();
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                syncStatus(handler.getPlayer(), server.getTicks()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerUuid = handler.getPlayer().getUuid();
            MinecraftServer disconnectServer = server;
            disconnectServer.execute(() -> {
                releaseForCasterInternal(disconnectServer, playerUuid, "disconnect", false, null);
                releaseForTargetInternal(disconnectServer, playerUuid, "target_disconnect", false, null);
            });
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            releaseForCasterInternal(newPlayer.getServer(), newPlayer.getUuid(), "respawn", true, newPlayer);
            releaseForTargetInternal(newPlayer.getServer(), newPlayer.getUuid(), "target_respawn", true, newPlayer);
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            releaseForCasterInternal(player.getServer(), player.getUuid(), "world_change", true, player);
            releaseForTargetInternal(player.getServer(), player.getUuid(), "target_world_change", true, player);
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
            MinecraftServer server = entity.getServer();
            if (server == null) {
                return;
            }
            long tick = server.getTicks();
            Entity attacker = source.getAttacker();

            if (entity instanceof ServerPlayerEntity caster
                    && attacker instanceof LivingEntity livingAttacker
                    && REGISTRY.hasActiveOrder(caster.getUuid(), tick)) {
                REGISTRY.recordIncomingHitOnCaster(caster.getUuid(), livingAttacker.getUuid(), tick);
            }

            if (attacker instanceof ServerPlayerEntity playerAttacker
                    && entity instanceof LivingEntity livingVictim
                    && REGISTRY.hasActiveOrder(playerAttacker.getUuid(), tick)) {
                boolean wasAlreadyAllowed = REGISTRY.isRetaliationAllowed(playerAttacker.getUuid(), livingVictim.getUuid());
                REGISTRY.recordDirectHitByCaster(playerAttacker.getUuid(), livingVictim.getUuid(), tick);
                if (livingVictim instanceof MobEntity && !wasAlreadyAllowed) {
                    TRACKED_RETALIATION
                            .computeIfAbsent(playerAttacker.getUuid(), ignored -> new HashSet<>())
                            .add(livingVictim.getUuid());
                    Abberationz.LOGGER.info(
                            "Abberationz retaliation exception added: caster={}, mob={} ({})",
                            playerAttacker.getGameProfile().getName(),
                            livingVictim.getName().getString(),
                            livingVictim.getUuid()
                    );
                }
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(GhostyOrderManager::tickServer);
    }

    public static boolean hasAnyActiveOrder() {
        return !ACTIVE_CASTER_TARGET_IDS.isEmpty();
    }

    public static boolean shouldSuppressHostileTargeting(MobEntity mob, PlayerEntity target) {
        if (ACTIVE_CASTER_TARGET_IDS.isEmpty() || mob == null || target == null || mob.getWorld().isClient()) {
            return false;
        }
        MinecraftServer server = mob.getServer();
        if (server == null) {
            return false;
        }
        AbberationzConfig config = AbilityServerService.configHolder().get();
        if (!config.enabled()) {
            return false;
        }
        long tick = server.getTicks();
        double protectionRadius = config.orders().protectionRadiusBlocks();
        boolean isCharmedByTarget = REGISTRY.orderByTarget(mob.getUuid())
                .map(order -> order.casterUuid().equals(target.getUuid()) && !order.isExpired(tick))
                .orElse(false);
        if (!isCharmedByTarget && !MobOrderSupport.isHostileCandidate(mob)) {
            return false;
        }
        return REGISTRY.shouldSuppressHostileTargeting(
                mob.getUuid(),
                target.getUuid(),
                mob.squaredDistanceTo(target),
                protectionRadius,
                tick
        );
    }

    /**
     * Clears suppressed player targeting ({@code target}, {@code ATTACK_TARGET}, {@code ANGRY_AT},
     * navigation, and attacking flag) immediately after a mob's AI tick completes.
     */
    public static void clearTargetingIfSuppressed(MobEntity mob) {
        if (ACTIVE_CASTER_TARGET_IDS.isEmpty() || mob == null || mob.getWorld().isClient()) {
            return;
        }
        MinecraftServer server = mob.getServer();
        if (server == null) {
            return;
        }
        if (!AbilityServerService.configHolder().get().enabled()) {
            return;
        }
        boolean isCharmed = REGISTRY.orderByTarget(mob.getUuid()).isPresent();
        if (!isCharmed && !MobOrderSupport.isHostileCandidate(mob)) {
            return;
        }

        boolean clearedAttackTarget = false;
        boolean clearedAny = false;

        LivingEntity directTarget = mob.getTarget();
        if (directTarget instanceof PlayerEntity targetPlayer
                && shouldSuppressHostileTargeting(mob, targetPlayer)) {
            mob.setTarget(null);
            clearedAttackTarget = true;
            clearedAny = true;
        }

        Brain<?> brain = mob.getBrain();
        boolean hasRemainingAttackTarget = false;
        if (brain != null) {
            Optional<LivingEntity> attackTarget = MobOrderSupport.getIfRegistered(brain, MemoryModuleType.ATTACK_TARGET);
            if (attackTarget.isPresent()) {
                if (attackTarget.get() instanceof PlayerEntity brainTargetPlayer
                        && shouldSuppressHostileTargeting(mob, brainTargetPlayer)) {
                    MobOrderSupport.forgetIfRegistered(brain, MemoryModuleType.ATTACK_TARGET);
                    clearedAttackTarget = true;
                    clearedAny = true;
                } else {
                    hasRemainingAttackTarget = true;
                }
            }

            Optional<UUID> angryAt = MobOrderSupport.getIfRegistered(brain, MemoryModuleType.ANGRY_AT);
            if (angryAt.isPresent()) {
                PlayerEntity angryPlayer = mob.getWorld().getPlayerByUuid(angryAt.get());
                if (angryPlayer != null && shouldSuppressHostileTargeting(mob, angryPlayer)) {
                    MobOrderSupport.forgetIfRegistered(brain, MemoryModuleType.ANGRY_AT);
                    clearedAny = true;
                }
            }
        }

        if (clearedAny && !hasRemainingAttackTarget) {
            EntityNavigation nav = mob.getNavigation();
            if (nav != null) {
                nav.stop();
            }
        }
        if (clearedAttackTarget && !hasRemainingAttackTarget) {
            mob.setAttacking(false);
        }
    }

    public static AbilityResultCode validateAndInstallOrder(
            ServerPlayerEntity caster,
            AbilityAction action,
            Entity target,
            AbberationzConfig config,
            long serverTick
    ) {
        if (target instanceof ServerPlayerEntity targetPlayer) {
            PlayerCompulsionManager.InstallOutcome outcome = PlayerCompulsionManager.validateAndInstallOrder(
                    REGISTRY,
                    caster,
                    action,
                    targetPlayer,
                    config,
                    serverTick
            );
            if (!outcome.code().accepted()) {
                return outcome.code();
            }
            cleanupOrders(caster.getServer(), outcome.cancelledOrders(), "replaced", true);
            ACTIVE_CASTER_TARGET_IDS.put(caster.getUuid(), targetPlayer.getId());
            syncStatus(caster, serverTick);
            return AbilityResultCode.ACCEPTED;
        }
        if (target instanceof PlayerEntity) {
            return AbilityResultCode.TARGET_UNAVAILABLE;
        }

        Optional<OrderKind> maybeKind = OrderKind.fromAction(action);
        if (maybeKind.isEmpty()) {
            return AbilityResultCode.UNKNOWN_ACTION;
        }
        OrderKind kind = maybeKind.get();

        SupportResult support = MobOrderSupport.checkTargetSupport(target);
        if (!support.supported()) {
            Abberationz.LOGGER.info(
                    "Abberationz order rejected for {}: action={}, target={}, reason={}",
                    caster.getGameProfile().getName(),
                    action.id(),
                    target == null ? "null" : target.getType().getTranslationKey(),
                    support.reason()
            );
            return AbilityResultCode.TARGET_UNAVAILABLE;
        }
        MobEntity mob = (MobEntity) target;

        if (REGISTRY.isOwnedByOtherCaster(mob.getUuid(), caster.getUuid())) {
            return AbilityResultCode.TARGET_FORBIDDEN;
        }

        AbberationzConfig.OrdersConfig ordersConfig = config.orders();
        ServerWorld world = caster.getServerWorld();
        String worldId = world.getRegistryKey().getValue().toString();

        UUID capturedVictimUuid = null;
        if (kind == OrderKind.ATTACK) {
            Optional<UUID> selectedVictim = selectNearestAttackVictim(
                    world,
                    caster,
                    mob,
                    ordersConfig.attackVictimRadiusBlocks()
            );
            if (selectedVictim.isEmpty()) {
                return AbilityResultCode.MISSING_TARGET;
            }
            capturedVictimUuid = selectedVictim.get();
        }

        long durationTicks = switch (kind) {
            case MOVE_AWAY -> ordersConfig.moveAwayTimeoutTicks();
            case FOLLOW_ME -> ordersConfig.followDurationTicks();
            case PROTECT_ME -> ordersConfig.protectDurationTicks();
            case ATTACK -> ordersConfig.attackTimeoutTicks();
        };
        double retreatRadius = kind == OrderKind.MOVE_AWAY
                ? OrderTargetSelector.chooseRetreatRadius(mob.getRandom().nextDouble())
                : 0.0;

        InstallResult install = REGISTRY.installReplacing(
                caster.getUuid(),
                mob.getUuid(),
                worldId,
                kind,
                serverTick,
                durationTicks,
                retreatRadius,
                capturedVictimUuid,
                ordersConfig.maxActiveOrdersPerCaster()
        );
        if (!install.installed()) {
            return AbilityResultCode.TARGET_FORBIDDEN;
        }

        MinecraftServer server = caster.getServer();
        cleanupOrders(server, install.cancelledOrders());
        clearTargetingOnCaster(mob, caster);

        ACTIVE_CASTER_TARGET_IDS.put(caster.getUuid(), mob.getId());
        String verb = install.cancelledOrders().isEmpty() ? "started" : "replaced";
        Abberationz.LOGGER.info(
                "Abberationz order {}: caster={}, kind={}, mob={} ({}), victim={}, durationTicks={}",
                verb,
                caster.getGameProfile().getName(),
                kind.name(),
                mob.getName().getString(),
                mob.getUuid(),
                capturedVictimUuid == null ? "none" : capturedVictimUuid,
                durationTicks
        );

        syncStatus(caster, serverTick);
        return AbilityResultCode.ACCEPTED;
    }

    public static AbilityResultCode releaseForCaster(ServerPlayerEntity caster) {
        if (caster == null) {
            return AbilityResultCode.ACCEPTED;
        }
        releaseForCasterInternal(caster.getServer(), caster.getUuid(), "manual_release", true, caster);
        return AbilityResultCode.ACCEPTED;
    }

    /**
     * Operator release: cancels orders cast BY or targeting {@code target}.
     */
    public static int forceReleasePlayer(ServerPlayerEntity target) {
        if (target == null) {
            return 0;
        }
        MinecraftServer server = target.getServer();
        UUID uuid = target.getUuid();
        int count = 0;

        List<OrderRecord> asCaster = REGISTRY.releaseAllForCaster(uuid);
        ACTIVE_CASTER_TARGET_IDS.remove(uuid);
        LAST_SUPPRESSED_COUNTS.remove(uuid);
        TRACKED_RETALIATION.remove(uuid);
        if (!asCaster.isEmpty()) {
            cleanupOrders(server, asCaster, "op_release", true);
            count += asCaster.size();
        }
        if (server != null) {
            syncStatus(target, server.getTicks());
        }

        List<OrderRecord> asTarget = REGISTRY.removeOrdersForTarget(uuid);
        if (!asTarget.isEmpty()) {
            for (OrderRecord order : asTarget) {
                PlayerCompulsionManager.cleanupOrder(server, order, target, true, "op_release");
                if (server != null && !REGISTRY.hasActiveOrder(order.casterUuid(), server.getTicks())) {
                    ACTIVE_CASTER_TARGET_IDS.remove(order.casterUuid());
                    LAST_SUPPRESSED_COUNTS.remove(order.casterUuid());
                    TRACKED_RETALIATION.remove(order.casterUuid());
                    ServerPlayerEntity caster = server.getPlayerManager().getPlayer(order.casterUuid());
                    if (caster != null) {
                        syncStatus(caster, server.getTicks());
                    }
                }
            }
            count += asTarget.size();
        }

        Abberationz.LOGGER.info(
                "Abberationz operator release: player={}, clearedOrders={}",
                target.getGameProfile().getName(),
                count
        );
        return count;
    }

    public static String statusSummary(UUID casterUuid, long tick) {
        Optional<OrderRecord> maybeOrder = REGISTRY.primaryOrderFor(casterUuid);
        if (maybeOrder.isEmpty()) {
            return "none";
        }
        OrderRecord order = maybeOrder.get();
        long remaining = Math.max(0L, order.expiresAtTick() - tick);
        int suppressed = LAST_SUPPRESSED_COUNTS.getOrDefault(casterUuid, 0);
        StringBuilder sb = new StringBuilder();
        sb.append("kind=").append(order.kind().name())
                .append(", target=").append(order.targetUuid())
                .append(", remainingTicks=").append(remaining);
        if (order.kind() == OrderKind.ATTACK && order.capturedVictimUuid() != null) {
            sb.append(", victim=").append(order.capturedVictimUuid());
        } else if (order.kind() == OrderKind.PROTECT_ME && order.activeProtectThreatUuid() != null) {
            sb.append(", threat=").append(order.activeProtectThreatUuid());
        }
        int retaliationCount = countRetaliationExceptions(casterUuid);
        sb.append(", retaliationExceptions=").append(retaliationCount);
        sb.append(", suppressedHostiles=").append(suppressed);
        return sb.toString();
    }

    private static int countRetaliationExceptions(UUID casterUuid) {
        Set<UUID> tracked = TRACKED_RETALIATION.get(casterUuid);
        if (tracked == null || tracked.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (UUID mobUuid : tracked) {
            if (REGISTRY.isRetaliationAllowed(casterUuid, mobUuid)) {
                count++;
            }
        }
        return count;
    }

    public static int activeOrderCount() {
        return ACTIVE_CASTER_TARGET_IDS.size();
    }

    private static void tickServer(MinecraftServer server) {
        long tick = server.getTicks();
        AbberationzConfig config = AbilityServerService.configHolder().get();

        List<OrderRecord> expired = REGISTRY.collectExpired(tick);
        if (!expired.isEmpty()) {
            cleanupOrders(server, expired, "expired", true);
            Set<UUID> touchedCasters = new HashSet<>();
            for (OrderRecord order : expired) {
                touchedCasters.add(order.casterUuid());
            }
            for (UUID casterUuid : touchedCasters) {
                if (!REGISTRY.hasActiveOrder(casterUuid, tick)) {
                    ACTIVE_CASTER_TARGET_IDS.remove(casterUuid);
                    LAST_SUPPRESSED_COUNTS.remove(casterUuid);
                    TRACKED_RETALIATION.remove(casterUuid);
                    ServerPlayerEntity caster = server.getPlayerManager().getPlayer(casterUuid);
                    if (caster != null) {
                        syncStatus(caster, tick);
                    }
                }
            }
        }

        if (ACTIVE_CASTER_TARGET_IDS.isEmpty()) {
            return;
        }

        double protectionRadius = config.orders().protectionRadiusBlocks();
        List<UUID> casterIds = new ArrayList<>(ACTIVE_CASTER_TARGET_IDS.keySet());

        for (UUID casterUuid : casterIds) {
            ServerPlayerEntity caster = server.getPlayerManager().getPlayer(casterUuid);
            if (caster == null || !caster.isAlive() || caster.isSpectator()) {
                releaseForCasterInternal(server, casterUuid, "caster_unavailable", false, null);
                continue;
            }
            if (!config.enabled() || !config.permissionsFor(casterUuid).contains(AbilityPermission.GHOSTY_ORDERS)) {
                releaseForCasterInternal(server, casterUuid, "permission_revoked", true, caster);
                continue;
            }

            List<OrderRecord> orders = REGISTRY.activeOrdersFor(casterUuid);
            if (orders.isEmpty()) {
                ACTIVE_CASTER_TARGET_IDS.remove(casterUuid);
                LAST_SUPPRESSED_COUNTS.remove(casterUuid);
                TRACKED_RETALIATION.remove(casterUuid);
                syncStatus(caster, tick);
                continue;
            }

            ServerWorld casterWorld = caster.getServerWorld();
            String casterWorldId = casterWorld.getRegistryKey().getValue().toString();
            boolean changed = false;

            for (OrderRecord order : orders) {
                if (!order.worldId().equals(casterWorldId)) {
                    removeSingleOrder(server, order, "world_mismatch");
                    changed = true;
                    continue;
                }

                if (PlayerCompulsionManager.isCompelledRevision(order.targetUuid(), order.revision())) {
                    Entity entity = casterWorld.getEntity(order.targetUuid());
                    if (!(entity instanceof ServerPlayerEntity targetPlayer)
                            || !targetPlayer.isAlive()
                            || targetPlayer.isRemoved()
                            || targetPlayer.isSpectator()
                            || targetPlayer.networkHandler == null) {
                        removeSingleOrder(server, order, "target_player_unavailable");
                        changed = true;
                        continue;
                    }

                    ACTIVE_CASTER_TARGET_IDS.put(casterUuid, targetPlayer.getId());
                    boolean completed = PlayerCompulsionManager.tickPlayerOrder(
                            REGISTRY,
                            casterWorld,
                            caster,
                            targetPlayer,
                            order,
                            config.orders().attackNoProgressGraceTicks(),
                            tick
                    );
                    if (completed) {
                        removeSingleOrder(server, order, "completed");
                        changed = true;
                    }
                    continue;
                }

                Entity entity = casterWorld.getEntity(order.targetUuid());
                if (!(entity instanceof MobEntity mob) || !mob.isAlive() || mob.isRemoved()) {
                    REGISTRY.removeOrder(order.revision());
                    MobOrderSupport.cleanupMob(null, order);
                    Abberationz.LOGGER.info(
                            "Abberationz order ended (mob_unavailable): caster={}, kind={}, target={}",
                            caster.getGameProfile().getName(),
                            order.kind().name(),
                            order.targetUuid()
                    );
                    changed = true;
                    continue;
                }

                ACTIVE_CASTER_TARGET_IDS.put(casterUuid, mob.getId());
                clearTargetingOnCaster(mob, caster);

                boolean completed = stepOrder(casterWorld, caster, mob, order, config.orders().attackNoProgressGraceTicks(), tick);
                if (completed) {
                    removeSingleOrder(server, order, "completed");
                    changed = true;
                }
            }

            if (REGISTRY.hasActiveOrder(casterUuid, tick)) {
                int suppressedCount = suppressNearbyHostiles(casterWorld, caster, protectionRadius, tick);
                LAST_SUPPRESSED_COUNTS.put(casterUuid, suppressedCount);
                if (changed || tick % STATUS_SYNC_INTERVAL_TICKS == 0L) {
                    syncStatus(caster, tick);
                }
            } else {
                ACTIVE_CASTER_TARGET_IDS.remove(casterUuid);
                LAST_SUPPRESSED_COUNTS.remove(casterUuid);
                TRACKED_RETALIATION.remove(casterUuid);
                syncStatus(caster, tick);
            }
        }
    }

    private static boolean stepOrder(
            ServerWorld world,
            ServerPlayerEntity caster,
            MobEntity mob,
            OrderRecord order,
            int attackGraceTicks,
            long tick
    ) {
        return switch (order.kind()) {
            case MOVE_AWAY -> MobOrderSupport.stepMoveAway(world, mob, caster, order, tick);
            case FOLLOW_ME -> {
                MobOrderSupport.stepFollow(world, mob, caster, order, tick);
                yield false;
            }
            case PROTECT_ME -> {
                stepProtect(world, caster, mob, order, tick);
                yield false;
            }
            case ATTACK -> stepAttack(world, caster, mob, order, attackGraceTicks, tick);
        };
    }

    private static void stepProtect(
            ServerWorld world,
            ServerPlayerEntity caster,
            MobEntity mob,
            OrderRecord order,
            long tick
    ) {
        Optional<UUID> threatId = REGISTRY.resolveProtectThreat(
                caster.getUuid(),
                tick,
                OrderRegistry.DEFAULT_PROTECT_EVENT_MAX_AGE_TICKS,
                uuid -> world.getEntity(uuid) instanceof LivingEntity living
                        && MobOrderSupport.isEligibleCombatVictim(caster, mob, living)
        );
        LivingEntity threat = (LivingEntity) threatId.map(world::getEntity).orElse(null);

        UUID previousThreat = order.activeProtectThreatUuid();
        if (previousThreat != null && !previousThreat.equals(threatId.orElse(null))) {
            if (mob.getTarget() != null && mob.getTarget().getUuid().equals(previousThreat)) {
                mob.setTarget(null);
            }
            MobOrderSupport.clearOwnedBrainMemories(mob, order);
            order.setLastRepathTick(-1L);
        }
        order.setActiveProtectThreatUuid(threatId.orElse(null));

        if (threat == null) {
            MobOrderSupport.stepFollow(world, mob, caster, order, tick, 4.0);
            return;
        }

        MobOrderSupport.tryAttackTarget(world, mob, threat, order, tick);
    }

    private static boolean stepAttack(
            ServerWorld world,
            ServerPlayerEntity caster,
            MobEntity mob,
            OrderRecord order,
            int attackGraceTicks,
            long tick
    ) {
        UUID victimUuid = order.capturedVictimUuid();
        if (victimUuid == null) {
            return true;
        }
        Entity entity = world.getEntity(victimUuid);
        if (!(entity instanceof LivingEntity victim) || !MobOrderSupport.isEligibleCombatVictim(caster, mob, victim)) {
            return true;
        }
        boolean progressed = MobOrderSupport.tryAttackTarget(world, mob, victim, order, tick);
        boolean expired = order.attackApproachExpired(progressed, tick, attackGraceTicks);
        if (expired) {
            Abberationz.LOGGER.info("Abberationz ATTACK no valid approach: caster={}, target={}, victim={}, graceTicks={}",
                    caster.getGameProfile().getName(), mob.getUuid(), victimUuid, attackGraceTicks);
        }
        return expired;
    }

    private static int suppressNearbyHostiles(
            ServerWorld world,
            ServerPlayerEntity caster,
            double protectionRadius,
            long tick
    ) {
        if (protectionRadius <= 0.0) {
            return 0;
        }
        Box box = caster.getBoundingBox().expand(protectionRadius);
        UUID casterUuid = caster.getUuid();
        List<MobEntity> candidates = world.getEntitiesByClass(
                MobEntity.class,
                box,
                mob -> mob.isAlive() && !mob.isRemoved() && MobOrderSupport.isHostileCandidate(mob)
        );
        int suppressed = 0;
        for (MobEntity mob : candidates) {
            if (!REGISTRY.shouldSuppressHostileTargeting(
                    mob.getUuid(),
                    casterUuid,
                    mob.squaredDistanceTo(caster),
                    protectionRadius,
                    tick
            )) {
                continue;
            }
            clearTargetingOnCaster(mob, caster);
            suppressed++;
        }
        return suppressed;
    }

    private static void clearTargetingOnCaster(MobEntity mob, ServerPlayerEntity caster) {
        boolean clearedAttackTarget = false;
        if (mob.getTarget() == caster) {
            mob.setTarget(null);
            clearedAttackTarget = true;
        }
        Brain<?> brain = mob.getBrain();
        if (brain != null) {
            Optional<LivingEntity> attackTarget = MobOrderSupport.getIfRegistered(brain, MemoryModuleType.ATTACK_TARGET);
            if (attackTarget.isPresent() && attackTarget.get() == caster) {
                MobOrderSupport.forgetIfRegistered(brain, MemoryModuleType.ATTACK_TARGET);
                clearedAttackTarget = true;
            }
            Optional<UUID> angryAt = MobOrderSupport.getIfRegistered(brain, MemoryModuleType.ANGRY_AT);
            if (angryAt.isPresent() && angryAt.get().equals(caster.getUuid())) {
                MobOrderSupport.forgetIfRegistered(brain, MemoryModuleType.ANGRY_AT);
            }
        }
        if (clearedAttackTarget) {
            EntityNavigation nav = mob.getNavigation();
            if (nav != null) {
                nav.stop();
            }
            mob.setAttacking(false);
        }
    }

    private static Optional<UUID> selectNearestAttackVictim(
            ServerWorld world,
            ServerPlayerEntity caster,
            MobEntity commandedMob,
            double radiusBlocks
    ) {
        Box box = caster.getBoundingBox().expand(radiusBlocks);
        List<LivingEntity> entities = world.getEntitiesByClass(
                LivingEntity.class,
                box,
                entity -> MobOrderSupport.isEligibleCombatVictim(caster, commandedMob, entity)
        );
        List<VictimCandidate> candidates = new ArrayList<>(entities.size());
        for (LivingEntity entity : entities) {
            candidates.add(new VictimCandidate(
                    entity.getUuid(),
                    caster.squaredDistanceTo(entity),
                    true
            ));
        }
        return OrderTargetSelector.selectNearestVictim(candidates, radiusBlocks);
    }

    private static void releaseForCasterInternal(
            MinecraftServer server,
            UUID casterUuid,
            String reason,
            boolean sendSync,
            ServerPlayerEntity syncTarget
    ) {
        List<OrderRecord> removed = REGISTRY.releaseAllForCaster(casterUuid);
        ACTIVE_CASTER_TARGET_IDS.remove(casterUuid);
        LAST_SUPPRESSED_COUNTS.remove(casterUuid);
        TRACKED_RETALIATION.remove(casterUuid);
        if (!removed.isEmpty()) {
            cleanupOrders(server, removed, reason, true);
            Abberationz.LOGGER.info(
                    "Abberationz orders released ({}): caster={}, count={}",
                    reason,
                    casterUuid,
                    removed.size()
            );
        }
        if (sendSync && syncTarget != null && server != null) {
            syncStatus(syncTarget, server.getTicks());
        }
    }

    private static void releaseForTargetInternal(
            MinecraftServer server,
            UUID targetUuid,
            String reason,
            boolean sendInactivePayload,
            ServerPlayerEntity knownTarget
    ) {
        List<OrderRecord> removed = REGISTRY.removeOrdersForTarget(targetUuid);
        if (removed.isEmpty()) {
            return;
        }
        for (OrderRecord order : removed) {
            boolean wasPlayer = PlayerCompulsionManager.cleanupOrder(server, order, knownTarget, sendInactivePayload, reason);
            if (!wasPlayer) {
                MobEntity mob = findMobAcrossWorlds(server, order.targetUuid());
                MobOrderSupport.cleanupMob(mob, order);
            }
            if (server != null && !REGISTRY.hasActiveOrder(order.casterUuid(), server.getTicks())) {
                ACTIVE_CASTER_TARGET_IDS.remove(order.casterUuid());
                LAST_SUPPRESSED_COUNTS.remove(order.casterUuid());
                TRACKED_RETALIATION.remove(order.casterUuid());
                ServerPlayerEntity caster = server.getPlayerManager().getPlayer(order.casterUuid());
                if (caster != null) {
                    syncStatus(caster, server.getTicks());
                }
            }
        }
    }

    private static void removeSingleOrder(MinecraftServer server, OrderRecord order, String reason) {
        Optional<OrderRecord> removed = REGISTRY.removeOrder(order.revision());
        if (removed.isPresent()) {
            cleanupOrders(server, List.of(removed.get()), reason, true);
            Abberationz.LOGGER.info(
                    "Abberationz order ended ({}): caster={}, kind={}, target={}",
                    reason,
                    order.casterUuid(),
                    order.kind().name(),
                    order.targetUuid()
            );
        }
    }

    private static void cleanupOrders(MinecraftServer server, List<OrderRecord> orders) {
        cleanupOrders(server, orders, "cleanup", true);
    }

    private static void cleanupOrders(
            MinecraftServer server,
            List<OrderRecord> orders,
            String reason,
            boolean sendInactivePayload
    ) {
        if (orders == null || orders.isEmpty()) {
            return;
        }
        for (OrderRecord order : orders) {
            boolean wasPlayer = PlayerCompulsionManager.cleanupOrder(server, order, null, sendInactivePayload, reason);
            if (!wasPlayer) {
                MobEntity mob = findMobAcrossWorlds(server, order.targetUuid());
                MobOrderSupport.cleanupMob(mob, order);
            }
        }
    }

    private static MobEntity findMobAcrossWorlds(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        for (ServerWorld world : server.getWorlds()) {
            Entity entity = world.getEntity(uuid);
            if (entity instanceof MobEntity mob) {
                return mob;
            }
        }
        return null;
    }

    private static void syncStatus(ServerPlayerEntity player, long tick) {
        if (player == null || !ServerPlayNetworking.canSend(player, GhostyOrderStatusPayload.ID)) {
            return;
        }
        Optional<OrderRecord> maybeOrder = REGISTRY.primaryOrderFor(player.getUuid());
        if (maybeOrder.isEmpty()) {
            ServerPlayNetworking.send(player, GhostyOrderStatusPayload.inactive());
            return;
        }
        OrderRecord order = maybeOrder.get();
        if (order.isExpired(tick)) {
            ServerPlayNetworking.send(player, GhostyOrderStatusPayload.inactive());
            return;
        }
        int targetEntityId = ACTIVE_CASTER_TARGET_IDS.getOrDefault(player.getUuid(), AbilityProtocol.NO_ENTITY_ID);
        long remaining = Math.max(0L, order.expiresAtTick() - tick);
        int clampedRemaining = remaining > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) remaining;
        ServerPlayNetworking.send(
                player,
                GhostyOrderStatusPayload.active(targetEntityId, order.kind().toAction().wireId(), clampedRemaining)
        );
    }

    private static void clearAllState() {
        REGISTRY.clearAll();
        ACTIVE_CASTER_TARGET_IDS.clear();
        LAST_SUPPRESSED_COUNTS.clear();
        TRACKED_RETALIATION.clear();
        MobOrderSupport.clearCaches();
        PlayerCompulsionManager.clearAll();
    }
}
