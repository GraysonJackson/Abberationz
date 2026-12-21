package net.xansidev.ability.compulsion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.orders.OrderKind;
import net.xansidev.ability.orders.OrderRecord;
import net.xansidev.ability.orders.OrderRegistry;
import net.xansidev.ability.orders.OrderRegistry.InstallResult;
import net.xansidev.ability.orders.OrderTargetSelector;
import net.xansidev.ability.orders.OrderTargetSelector.VictimCandidate;

/**
 * Dedicated-server-safe player compulsion executor integrated with {@link OrderRegistry}.
 * Sends rolling movement/aim intent via {@link PlayerCompulsionPayload} without per-tick
 * forced teleports, slot switching, or arbitrary client commands.
 */
public final class PlayerCompulsionManager {
    private static final double FOLLOW_STOP_DISTANCE = 3.0;
    private static final double FOLLOW_CATCHUP_DISTANCE_SQ = 16.0 * 16.0;
    private static final double MIN_PROGRESS_BLOCKS = 0.5;
    private static final double MIN_PROGRESS_SQ = MIN_PROGRESS_BLOCKS * MIN_PROGRESS_BLOCKS;
    private static final long FOLLOW_STUCK_TICKS = 40L;
    private static final long TELEPORT_BACKOFF_TICKS = 60L;
    private static final double RETREAT_LOOKAHEAD_BLOCKS = 6.0;
    private static final int SHOOTING_SEARCH_RADIUS = 8;
    private static final long SHOOTING_REPATH_TICKS = 10L;
    private static final int[] SHOOTING_STEP_HEIGHTS = {0, 1, -1};
    private static final long SYNC_INTERVAL_TICKS = 4L;
    private static final long MELEE_MIN_INTERVAL_TICKS = 10L;
    private static final long CROSSBOW_MIN_INTERVAL_TICKS = 20L;
    private static final long BOW_FULL_DRAW_TICKS = 20L;
    private static final long NO_AMMO_FEEDBACK_INTERVAL_TICKS = 60L;
    private static final double RANGED_STOP_DISTANCE_SQ = 10.0 * 10.0;
    private static final double WAYPOINT_CHANGE_SQ = 0.25 * 0.25;
    private static final float AIM_CHANGE_DEGREES = 2.0f;

    private static final int[][] CATCHUP_OFFSETS = buildCatchUpOffsets();

    private static final Map<UUID, PlayerOrderState> ACTIVE_STATES = new HashMap<>();
    private static final ThreadLocal<ShotContext> SHOT_CONTEXT = new ThreadLocal<>();

    private record ShotContext(UUID caster, UUID actor) {}

    /** The projectile owner is marked only while vanilla fires an automated shot. */
    public static UUID compelledShotCaster(Entity owner) {
        ShotContext shot = SHOT_CONTEXT.get();
        return shot != null && owner != null && owner.getUuid().equals(shot.actor()) ? shot.caster() : null;
    }

    public record InstallOutcome(
            AbilityResultCode code,
            OrderRecord installedOrder,
            List<OrderRecord> cancelledOrders
    ) {
        public static InstallOutcome reject(AbilityResultCode code) {
            return new InstallOutcome(code, null, List.of());
        }
    }

    private static final class PlayerOrderState {
        final long revision;
        final UUID targetUuid;
        final UUID casterUuid;
        final String casterName;
        final OrderKind kind;
        long lastRemainingTicks;

        ItemStack rangedStartStack;
        int rangedStartSlot = -1;
        long lastMeleeAttackTick = -1L;
        long lastCrossbowShotTick = -1L;
        long lastNoAmmoFeedbackTick = -1L;

        Vec3d lastProgressPos;
        long lastProgressTick;
        Vec3d shootingWaypoint;
        UUID shootingVictim;
        long lastShootingSearchTick = -1L;
        long lastSyncTick = -1L;

        boolean lastPaused;
        MotionIntent lastIntent = MotionIntent.NONE;
        boolean lastAutomatedRangedUse;

        PlayerOrderState(OrderRecord order, String casterName, Vec3d initialPos, long tick) {
            this.revision = order.revision();
            this.targetUuid = order.targetUuid();
            this.casterUuid = order.casterUuid();
            this.casterName = casterName == null ? "" : casterName;
            this.kind = order.kind();
            this.lastRemainingTicks = Math.max(0L, order.expiresAtTick() - tick);
            this.lastProgressPos = initialPos;
            this.lastProgressTick = tick;
        }

        void clearRangedState() {
            this.rangedStartStack = null;
            this.rangedStartSlot = -1;
        }

        boolean hasAutomatedRangedUse() {
            return rangedStartStack != null;
        }

        boolean isRangedUseCurrent(ServerPlayerEntity player) {
            return hasAutomatedRangedUse() && player.isUsingItem()
                    && player.getActiveHand() == Hand.MAIN_HAND
                    && player.getInventory().selectedSlot == rangedStartSlot
                    && player.getMainHandStack() == rangedStartStack
                    && player.getActiveItem() == rangedStartStack;
        }

        boolean ownsActiveRangedUse(ServerPlayerEntity player) {
            return hasAutomatedRangedUse() && player.isUsingItem()
                    && player.getActiveHand() == Hand.MAIN_HAND
                    && player.getActiveItem().getItem() == rangedStartStack.getItem();
        }
    }

    private record MotionIntent(
            boolean hasWaypoint,
            double waypointX,
            double waypointY,
            double waypointZ,
            boolean allowJump,
            boolean hasCombatAim,
            float combatYaw,
            float combatPitch
    ) {
        static final MotionIntent NONE = new MotionIntent(false, 0.0, 0.0, 0.0, false, false, 0.0f, 0.0f);
    }

    private PlayerCompulsionManager() {
    }

    public static void clearAll() {
        ACTIVE_STATES.clear();
    }

    public static boolean isCompelledRevision(UUID targetUuid, long revision) {
        if (targetUuid == null || revision <= 0L) {
            return false;
        }
        PlayerOrderState state = ACTIVE_STATES.get(targetUuid);
        return state != null && state.revision == revision;
    }

    public static boolean suppressAutomatedRangedRelease(ServerPlayerEntity player) {
        if (player == null) {
            return false;
        }
        PlayerOrderState state = ACTIVE_STATES.get(player.getUuid());
        if (state == null || !state.ownsActiveRangedUse(player)) {
            return false;
        }
        // A release packet could arrive before the order tick notices a changed stack.
        if (!state.isRangedUseCurrent(player)) {
            clearRangedUseIfActive(player, state);
        }
        return true;
    }

    public static InstallOutcome validateAndInstallOrder(
            OrderRegistry registry,
            ServerPlayerEntity caster,
            AbilityAction action,
            ServerPlayerEntity target,
            AbberationzConfig config,
            long serverTick
    ) {
        Optional<OrderKind> maybeKind = OrderKind.fromAction(action);
        if (maybeKind.isEmpty()) {
            return InstallOutcome.reject(AbilityResultCode.UNKNOWN_ACTION);
        }
        OrderKind kind = maybeKind.get();

        if (target == null || target.getUuid().equals(caster.getUuid())) {
            return InstallOutcome.reject(AbilityResultCode.TARGET_FORBIDDEN);
        }
        if (!target.isAlive() || target.isRemoved() || target.isSpectator() || target.networkHandler == null) {
            return InstallOutcome.reject(AbilityResultCode.TARGET_UNAVAILABLE);
        }
        if (!ServerPlayNetworking.canSend(target, PlayerCompulsionPayload.ID)) {
            return InstallOutcome.reject(AbilityResultCode.UNSUPPORTED_CLIENT);
        }
        if (registry.isOwnedByOtherCaster(target.getUuid(), caster.getUuid())) {
            return InstallOutcome.reject(AbilityResultCode.TARGET_FORBIDDEN);
        }

        AbberationzConfig.OrdersConfig ordersConfig = config.orders();
        ServerWorld world = caster.getServerWorld();
        String worldId = world.getRegistryKey().getValue().toString();

        UUID capturedVictimUuid = null;
        if (kind == OrderKind.ATTACK) {
            MinecraftServer server = caster.getServer();
            if (server == null || !server.isPvpEnabled()) {
                return InstallOutcome.reject(AbilityResultCode.TARGET_FORBIDDEN);
            }
            Optional<UUID> selectedVictim = selectNearestAttackVictim(
                    world,
                    caster,
                    target,
                    ordersConfig.attackVictimRadiusBlocks()
            );
            if (selectedVictim.isEmpty()) {
                return InstallOutcome.reject(AbilityResultCode.MISSING_TARGET);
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
                ? OrderTargetSelector.chooseRetreatRadius(target.getRandom().nextDouble())
                : 0.0;

        InstallResult install = registry.installReplacing(
                caster.getUuid(),
                target.getUuid(),
                worldId,
                kind,
                serverTick,
                durationTicks,
                retreatRadius,
                capturedVictimUuid,
                ordersConfig.maxActiveOrdersPerCaster()
        );
        if (!install.installed()) {
            return InstallOutcome.reject(AbilityResultCode.TARGET_FORBIDDEN);
        }

        OrderRecord installed = install.installedOrder();
        String casterName = caster.getGameProfile().getName();
        PlayerOrderState state = new PlayerOrderState(installed, casterName, target.getPos(), serverTick);
        // Cancel any old draw before its state is replaced, without releasing a shot.
        clearRangedUseIfActive(target, ACTIVE_STATES.get(target.getUuid()));
        ACTIVE_STATES.put(target.getUuid(), state);

        // Compute and send initial intent immediately on start.
        MotionIntent initialIntent = computeInitialIntent(world, caster, target, installed);
        sendCompulsionPayload(target, installed, state, initialIntent, false, serverTick);

        String verb = install.cancelledOrders().isEmpty() ? "started" : "replaced";
        Abberationz.LOGGER.info(
                "Abberationz player compulsion {}: caster={}, target={}, kind={}, victim={}, durationTicks={}, rev={}",
                verb,
                casterName,
                target.getGameProfile().getName(),
                kind.name(),
                capturedVictimUuid == null ? "none" : capturedVictimUuid,
                durationTicks,
                installed.revision()
        );

        return new InstallOutcome(AbilityResultCode.ACCEPTED, installed, install.cancelledOrders());
    }

    /**
     * Advances an active player compulsion order by one server tick.
     * Returns {@code true} if the order completed naturally and should be removed.
     */
    public static boolean tickPlayerOrder(
            OrderRegistry registry,
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            OrderRecord order,
            int attackNoProgressGraceTicks,
            long tick
    ) {
        PlayerOrderState state = ACTIVE_STATES.get(target.getUuid());
        if (state == null || state.revision != order.revision()) {
            return true;
        }
        state.lastRemainingTicks = Math.max(0L, order.expiresAtTick() - tick);

        boolean paused = target.hasVehicle()
                || target.isSwimming()
                || target.isFallFlying()
                || target.isSleeping()
                || !target.isAlive()
                || target.isSpectator();

        if (paused) {
            clearRangedUseIfActive(target, state);
            maybeSendUpdate(target, order, state, MotionIntent.NONE, true, tick);
            return false;
        }

        MotionIntent intent = switch (order.kind()) {
            case MOVE_AWAY -> {
                clearRangedUseIfActive(target, state);
                yield stepMoveAway(world, caster, target, order);
            }
            case FOLLOW_ME -> {
                clearRangedUseIfActive(target, state);
                yield stepFollow(world, caster, target, order, state, FOLLOW_STOP_DISTANCE, tick);
            }
            case PROTECT_ME -> stepProtect(registry, world, caster, target, order, state, tick);
            case ATTACK -> stepAttack(world, caster, target, order, state, attackNoProgressGraceTicks, tick);
        };

        if (intent == null) {
            return true;
        }
        maybeSendUpdate(target, order, state, intent, false, tick);
        return false;
    }

    /**
     * Cleans up a removed/replaced/expired player compulsion order and sends {@code active=false}
     * immediately if the target player is online.
     *
     * @return {@code true} if the order belonged to player compulsion tracking
     */
    public static boolean cleanupOrder(
            MinecraftServer server,
            OrderRecord order,
            ServerPlayerEntity knownTarget,
            boolean sendInactivePayload,
            String reason
    ) {
        if (order == null) {
            return false;
        }
        PlayerOrderState existing = ACTIVE_STATES.get(order.targetUuid());
        if (existing == null || existing.revision != order.revision()) {
            return false;
        }
        ACTIVE_STATES.remove(order.targetUuid());

        ServerPlayerEntity target = knownTarget;
        if (target == null && server != null) {
            target = server.getPlayerManager().getPlayer(order.targetUuid());
        }

        clearRangedUseIfActive(target, existing);

        if (sendInactivePayload && target != null && ServerPlayNetworking.canSend(target, PlayerCompulsionPayload.ID)) {
            ServerPlayNetworking.send(target, PlayerCompulsionPayload.inactive(order.revision()));
        }

        Abberationz.LOGGER.info(
                "Abberationz player compulsion {} ({}): caster={}, target={}, kind={}, rev={}",
                "expired".equals(reason) ? "expired" : "released",
                reason,
                existing.casterName.isEmpty() ? order.casterUuid() : existing.casterName,
                target != null ? target.getGameProfile().getName() : order.targetUuid(),
                order.kind().name(),
                order.revision()
        );
        return true;
    }

    public static void sendInactiveOnServerStop(MinecraftServer server) {
        for (PlayerOrderState state : new ArrayList<>(ACTIVE_STATES.values())) {
            ServerPlayerEntity target = server != null
                    ? server.getPlayerManager().getPlayer(state.targetUuid)
                    : null;
            clearRangedUseIfActive(target, state);
            if (target != null && ServerPlayNetworking.canSend(target, PlayerCompulsionPayload.ID)) {
                ServerPlayNetworking.send(target, PlayerCompulsionPayload.inactive(state.revision));
            }
        }
        ACTIVE_STATES.clear();
    }

    public static int forceRelease(ServerPlayerEntity target) {
        return net.xansidev.ability.orders.GhostyOrderManager.forceReleasePlayer(target);
    }

    public static String statusSummary(UUID playerUuid) {
        if (playerUuid == null) {
            return "none";
        }
        PlayerOrderState state = ACTIVE_STATES.get(playerUuid);
        if (state == null) {
            return "none";
        }
        return "kind=" + state.kind.name()
                + ", source=" + (state.casterName.isEmpty() ? state.casterUuid : state.casterName)
                + ", remainingTicks=" + state.lastRemainingTicks
                + ", paused=" + state.lastPaused
                + ", rev=" + state.revision;
    }

    private static MotionIntent computeInitialIntent(
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            OrderRecord order
    ) {
        return switch (order.kind()) {
            case MOVE_AWAY -> {
                MotionIntent intent = stepMoveAway(world, caster, target, order);
                yield intent == null ? MotionIntent.NONE : intent;
            }
            case FOLLOW_ME, PROTECT_ME -> {
                double distSq = target.squaredDistanceTo(caster);
                if (distSq <= FOLLOW_STOP_DISTANCE * FOLLOW_STOP_DISTANCE) {
                    yield MotionIntent.NONE;
                }
                Vec3d cp = caster.getPos();
                boolean jump = hasOneBlockStepAhead(world, target.getPos(), cp.x - target.getX(), cp.z - target.getZ());
                yield new MotionIntent(true, cp.x, cp.y, cp.z, jump, false, 0.0f, 0.0f);
            }
            case ATTACK -> {
                Entity victim = world.getEntity(order.capturedVictimUuid());
                if (victim instanceof LivingEntity living) {
                    Vec3d vp = living.getPos();
                    boolean jump = hasOneBlockStepAhead(world, target.getPos(), vp.x - target.getX(), vp.z - target.getZ());
                    yield new MotionIntent(true, vp.x, vp.y, vp.z, jump, false, 0.0f, 0.0f);
                }
                yield MotionIntent.NONE;
            }
        };
    }

    private static MotionIntent stepMoveAway(
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            OrderRecord order
    ) {
        double distSq = target.squaredDistanceTo(caster);
        double retreatRadius = order.retreatRadiusBlocks();
        if (distSq >= retreatRadius * retreatRadius) {
            return null; // completed
        }

        Vec3d targetPos = target.getPos();
        Vec3d away = targetPos.subtract(caster.getPos());
        away = new Vec3d(away.x, 0.0, away.z);
        away = away.lengthSquared() < 1.0E-4 ? new Vec3d(1.0, 0.0, 0.0) : away.normalize();

        double destX = targetPos.x + away.x * RETREAT_LOOKAHEAD_BLOCKS;
        double destZ = targetPos.z + away.z * RETREAT_LOOKAHEAD_BLOCKS;
        boolean allowJump = hasOneBlockStepAhead(world, targetPos, away.x, away.z);

        order.setLastDistanceSq(distSq);
        return new MotionIntent(true, destX, targetPos.y, destZ, allowJump, false, 0.0f, 0.0f);
    }

    private static MotionIntent stepFollow(
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            OrderRecord order,
            PlayerOrderState state,
            double stopDistance,
            long tick
    ) {
        double distSq = target.squaredDistanceTo(caster);
        if (distSq <= stopDistance * stopDistance) {
            order.setStuckSinceTick(-1L);
            order.setLastDistanceSq(distSq);
            state.lastProgressPos = target.getPos();
            state.lastProgressTick = tick;
            return MotionIntent.NONE;
        }

        Vec3d targetPos = target.getPos();
        Vec3d casterPos = caster.getPos();
        boolean progressed = updateProgress(targetPos, state, tick);

        if (distSq > FOLLOW_CATCHUP_DISTANCE_SQ && !progressed) {
            if (order.stuckSinceTick() < 0L) {
                order.setStuckSinceTick(tick);
            }
            boolean stuckLongEnough = (tick - state.lastProgressTick >= FOLLOW_STUCK_TICKS)
                    && (tick - order.stuckSinceTick() >= FOLLOW_STUCK_TICKS);
            boolean backoffElapsed = order.lastTeleportTick() < 0L
                    || tick - order.lastTeleportTick() >= TELEPORT_BACKOFF_TICKS;
            if (stuckLongEnough && backoffElapsed) {
                boolean teleported = trySafeCatchUpTeleport(world, target, caster);
                order.setLastTeleportTick(tick);
                if (teleported) {
                    order.setStuckSinceTick(-1L);
                    state.lastProgressPos = target.getPos();
                    state.lastProgressTick = tick;
                    order.setLastDistanceSq(target.squaredDistanceTo(caster));
                    return MotionIntent.NONE;
                }
            }
        } else {
            order.setStuckSinceTick(-1L);
        }

        boolean allowJump = hasOneBlockStepAhead(world, targetPos, casterPos.x - targetPos.x, casterPos.z - targetPos.z);
        order.setLastDistanceSq(distSq);
        return new MotionIntent(true, casterPos.x, casterPos.y, casterPos.z, allowJump, false, 0.0f, 0.0f);
    }

    private static MotionIntent stepProtect(
            OrderRegistry registry,
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            OrderRecord order,
            PlayerOrderState state,
            long tick
    ) {
        Optional<UUID> threatId = registry.resolveProtectThreat(
                caster.getUuid(),
                tick,
                OrderRegistry.DEFAULT_PROTECT_EVENT_MAX_AGE_TICKS,
                id -> world.getEntity(id) instanceof LivingEntity living
                        && isEligiblePlayerCombatVictim(caster, target, living)
        );
        LivingEntity threat = null;
        if (threatId.isPresent()) {
            Entity entity = world.getEntity(threatId.get());
            if (entity instanceof LivingEntity living && isEligiblePlayerCombatVictim(caster, target, living)) {
                threat = living;
            }
        }

        if (threat == null) {
            order.setActiveProtectThreatUuid(null);
            clearRangedUseIfActive(target, state);
            return stepFollow(world, caster, target, order, state, FOLLOW_STOP_DISTANCE, tick);
        }

        if (!threat.getUuid().equals(order.activeProtectThreatUuid())) {
            clearRangedUseIfActive(target, state);
        }
        order.setActiveProtectThreatUuid(threat.getUuid());
        return stepCombatAndApproach(world, caster, target, threat, order, state, tick);
    }

    private static MotionIntent stepAttack(
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            OrderRecord order,
            PlayerOrderState state,
            int graceTicks,
            long tick
    ) {
        UUID victimUuid = order.capturedVictimUuid();
        if (victimUuid == null) {
            clearRangedUseIfActive(target, state);
            return null;
        }
        Entity entity = world.getEntity(victimUuid);
        if (!(entity instanceof LivingEntity victim) || !isEligiblePlayerCombatVictim(caster, target, victim)) {
            clearRangedUseIfActive(target, state);
            return null;
        }

        double distSq = target.squaredDistanceTo(victim);
        boolean holdingRanged = isHoldingRangedWeapon(target);
        boolean canEngage = hasLineOfSight(world, target, victim)
                && (holdingRanged ? distSq <= RANGED_STOP_DISTANCE_SQ
                : isWithinMeleeReach(target, victim, target.getEntityInteractionRange()));
        MotionIntent intent = stepCombatAndApproach(world, caster, target, victim, order, state, tick);
        Vec3d previousPos = state.lastProgressPos;
        boolean moved = updateProgress(target.getPos(), state, tick);
        boolean closedDistance = moved && previousPos != null
                && previousPos.squaredDistanceTo(victim.getPos()) > distSq + 0.25;
        // Distance alone is not progress when a wall separates a ranged actor and victim.
        boolean approached = canEngage || order.lastAttackTick() == tick
                || (intent.hasWaypoint() && (closedDistance
                || (holdingRanged && state.shootingWaypoint != null && moved)));

        if (order.attackApproachExpired(approached, tick, graceTicks)) {
            clearRangedUseIfActive(target, state);
            Abberationz.LOGGER.info("Abberationz player Attack has no approach: target={}, victim={}",
                    target.getGameProfile().getName(), victim.getName().getString());
            return null;
        }
        order.setLastDistanceSq(distSq);

        return intent;
    }

    private static MotionIntent stepCombatAndApproach(
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            LivingEntity victim,
            OrderRecord order,
            PlayerOrderState state,
            long tick
    ) {
        // Recheck eligibility right before any combat action.
        if (!isEligiblePlayerCombatVictim(caster, target, victim)) {
            clearRangedUseIfActive(target, state);
            return MotionIntent.NONE;
        }

        Vec3d eyePos = target.getEyePos();
        Vec3d aimTarget = new Vec3d(victim.getX(), victim.getY() + victim.getHeight() * 0.6, victim.getZ());
        double dx = aimTarget.x - eyePos.x;
        double dy = aimTarget.y - eyePos.y;
        double dz = aimTarget.z - eyePos.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float aimYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float aimPitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));

        boolean hasLos = hasLineOfSight(world, target, victim);
        ItemStack mainHand = target.getMainHandStack();
        Item item = mainHand.getItem();

        if (state.hasAutomatedRangedUse() && !state.isRangedUseCurrent(target)) {
            clearRangedUseIfActive(target, state);
            Abberationz.LOGGER.info(
                    "Abberationz player compulsion ranged use cancelled: target={}, reason=slot_or_item_changed",
                    target.getGameProfile().getName()
            );
        }

        boolean holdingRanged = item instanceof CrossbowItem || item instanceof BowItem;
        boolean stopForRanged = holdingRanged && hasLos && target.squaredDistanceTo(victim) <= RANGED_STOP_DISTANCE_SQ;
        if (holdingRanged) {
            if (item instanceof CrossbowItem && CrossbowItem.isCharged(mainHand)) {
                clearRangedUseIfActive(target, state);
                if (hasLos && !target.isUsingItem() && (state.lastCrossbowShotTick < 0L
                        || tick - state.lastCrossbowShotTick >= CROSSBOW_MIN_INTERVAL_TICKS)) {
                    shootWithTemporaryAim(caster, target, aimYaw, aimPitch, () -> mainHand.use(world, target, Hand.MAIN_HAND));
                    state.lastCrossbowShotTick = tick;
                    order.setLastAttackTick(tick);
                    Abberationz.LOGGER.info(
                            "Abberationz player compulsion crossbow shot: target={}, victim={}",
                            target.getGameProfile().getName(),
                            victim.getName().getString()
                    );
                }
            } else if (target.getProjectileType(mainHand).isEmpty()) {
                clearRangedUseIfActive(target, state);
                notifyNoAmmo(caster, target, mainHand, tick, state);
            } else if (!hasLos) {
                clearRangedUseIfActive(target, state);
            } else if (!state.hasAutomatedRangedUse()) {
                if (!target.isUsingItem()) {
                    // Start through vanilla use so the crossbow resets its charging sounds.
                    mainHand.use(world, target, Hand.MAIN_HAND);
                    if (target.isUsingItem() && target.getActiveHand() == Hand.MAIN_HAND) {
                        state.rangedStartStack = mainHand;
                        state.rangedStartSlot = target.getInventory().selectedSlot;
                        Abberationz.LOGGER.info(
                                "Abberationz player compulsion ranged use started: target={}, item={}",
                                target.getGameProfile().getName(),
                                item
                        );
                    }
                }
            } else if (item instanceof CrossbowItem) {
                if (target.getItemUseTime() >= CrossbowItem.getPullTime(mainHand, target)) {
                    target.stopUsingItem();
                    state.clearRangedState();
                    if (CrossbowItem.isCharged(mainHand)) {
                        Abberationz.LOGGER.info("Abberationz player compulsion crossbow loaded: target={}, victim={}",
                                target.getGameProfile().getName(), victim.getName().getString());
                    } else {
                        notifyNoAmmo(caster, target, mainHand, tick, state);
                    }
                }
            } else if (target.getItemUseTime() >= BOW_FULL_DRAW_TICKS) {
                shootWithTemporaryAim(caster, target, aimYaw, aimPitch, target::stopUsingItem);
                state.clearRangedState();
                order.setLastAttackTick(tick);
                Abberationz.LOGGER.info(
                        "Abberationz player compulsion bow shot: target={}, victim={}",
                        target.getGameProfile().getName(),
                        victim.getName().getString()
                );
            }
        } else {
            clearRangedUseIfActive(target, state);
            double reach = target.getEntityInteractionRange();
            boolean inReach = isWithinMeleeReach(target, victim, reach);
            boolean cooldownReady = target.getAttackCooldownProgress(0.5f) >= 0.9f
                    && (state.lastMeleeAttackTick < 0L || tick - state.lastMeleeAttackTick >= MELEE_MIN_INTERVAL_TICKS);
            if (hasLos && inReach && cooldownReady) {
                target.attack(victim);
                target.swingHand(Hand.MAIN_HAND, true);
                state.lastMeleeAttackTick = tick;
                order.setLastAttackTick(tick);
                Abberationz.LOGGER.info(
                        "Abberationz player compulsion attack: target={}, victim={}, item={}",
                        target.getGameProfile().getName(),
                        victim.getName().getString(),
                        mainHand.isEmpty() ? "hand" : mainHand.getItem().toString()
                );
            }
        }

        Vec3d targetPos = target.getPos();
        Vec3d waypoint = victim.getPos();
        if (holdingRanged && !hasLos) {
            waypoint = shootingWaypoint(world, target, victim, state, tick);
        } else {
            state.shootingWaypoint = null;
            state.lastShootingSearchTick = -1L;
        }
        boolean hasWaypoint = waypoint != null && !stopForRanged
                && (holdingRanged || !isWithinMeleeReach(target, victim, Math.max(1.5, target.getEntityInteractionRange() * 0.8)));
        boolean allowJump = hasWaypoint
                && hasOneBlockStepAhead(world, targetPos, waypoint.x - targetPos.x, waypoint.z - targetPos.z);

        return new MotionIntent(
                hasWaypoint,
                hasWaypoint ? waypoint.x : 0.0,
                hasWaypoint ? waypoint.y : 0.0,
                hasWaypoint ? waypoint.z : 0.0,
                allowJump,
                hasLos,
                aimYaw,
                aimPitch
        );
    }

    private static void shootWithTemporaryAim(ServerPlayerEntity caster, ServerPlayerEntity player,
            float yaw, float pitch, Runnable action) {
        float origYaw = player.getYaw();
        float origPitch = player.getPitch();
        float origHeadYaw = player.getHeadYaw();
        ShotContext previous = SHOT_CONTEXT.get();
        try {
            SHOT_CONTEXT.set(new ShotContext(caster.getUuid(), player.getUuid()));
            player.setYaw(yaw);
            player.setPitch(pitch);
            player.setHeadYaw(yaw);
            action.run();
        } finally {
            if (previous == null) {
                SHOT_CONTEXT.remove();
            } else {
                SHOT_CONTEXT.set(previous);
            }
            player.setYaw(origYaw);
            player.setPitch(origPitch);
            player.setHeadYaw(origHeadYaw);
        }
    }

    private static boolean isHoldingRangedWeapon(ServerPlayerEntity player) {
        Item item = player.getMainHandStack().getItem();
        return item instanceof BowItem || item instanceof CrossbowItem;
    }

    private static void notifyNoAmmo(
            ServerPlayerEntity caster,
            ServerPlayerEntity target,
            ItemStack weapon,
            long tick,
            PlayerOrderState state
    ) {
        if (state.lastNoAmmoFeedbackTick >= 0L && tick - state.lastNoAmmoFeedbackTick < NO_AMMO_FEEDBACK_INTERVAL_TICKS) {
            return;
        }
        state.lastNoAmmoFeedbackTick = tick;
        String targetName = target.getGameProfile().getName();
        String weaponName = weapon.getName().getString();
        if (caster != null && caster.isAlive() && !caster.isRemoved()) {
            caster.sendMessage(
                    Text.translatable("abberationz.ability.compulsion.no_ammo", targetName, weaponName),
                    true
            );
        }
        Abberationz.LOGGER.info(
                "Abberationz player compulsion no_ammo: caster={}, target={}, item={}",
                state.casterName.isEmpty() ? state.casterUuid : state.casterName,
                targetName,
                weapon.getItem()
        );
    }

    private static boolean isWithinMeleeReach(ServerPlayerEntity player, LivingEntity victim, double reach) {
        Vec3d eye = player.getEyePos();
        Box box = victim.getBoundingBox();
        double cx = Math.max(box.minX, Math.min(eye.x, box.maxX));
        double cy = Math.max(box.minY, Math.min(eye.y, box.maxY));
        double cz = Math.max(box.minZ, Math.min(eye.z, box.maxZ));
        double dx = eye.x - cx;
        double dy = eye.y - cy;
        double dz = eye.z - cz;
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    private static boolean hasLineOfSight(ServerWorld world, ServerPlayerEntity viewer, LivingEntity target) {
        if (!viewer.canSee(target)) {
            return false;
        }
        return clearCombatRay(world, viewer, viewer.getEyePos(), target.getBoundingBox().getCenter());
    }

    private static boolean clearCombatRay(ServerWorld world, ServerPlayerEntity viewer, Vec3d from, Vec3d to) {
        BlockHitResult hit = world.raycast(new RaycastContext(
                from,
                to,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                viewer
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    private record ShootingStep(BlockPos position, BlockPos firstStep) {}

    private static Vec3d shootingWaypoint(ServerWorld world, ServerPlayerEntity actor, LivingEntity victim,
            PlayerOrderState state, long tick) {
        if (victim.getUuid().equals(state.shootingVictim) && state.lastShootingSearchTick >= 0L
                && tick - state.lastShootingSearchTick < SHOOTING_REPATH_TICKS
                && (state.shootingWaypoint == null || actor.squaredDistanceTo(state.shootingWaypoint) > 0.25 * 0.25)) {
            return state.shootingWaypoint;
        }
        state.shootingVictim = victim.getUuid();
        state.lastShootingSearchTick = tick;
        state.shootingWaypoint = findShootingWaypoint(world, actor, victim);
        return state.shootingWaypoint;
    }

    /** Search nearby walkable ground for a position with a clear shot, returning its first walking step. */
    private static Vec3d findShootingWaypoint(ServerWorld world, ServerPlayerEntity actor, LivingEntity victim) {
        BlockPos start = actor.getBlockPos();
        ArrayDeque<ShootingStep> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(new ShootingStep(start, null));
        visited.add(start);
        while (!queue.isEmpty()) {
            ShootingStep step = queue.removeFirst();
            BlockPos pos = step.position();
            Vec3d feet = Vec3d.ofBottomCenter(pos);
            Vec3d eye = feet.add(0.0, actor.getEyeY() - actor.getY(), 0.0);
            if (step.firstStep() != null && feet.squaredDistanceTo(victim.getPos()) <= RANGED_STOP_DISTANCE_SQ
                    && clearCombatRay(world, actor, eye, victim.getEyePos())
                    && clearCombatRay(world, actor, eye, victim.getBoundingBox().getCenter())) {
                return Vec3d.ofBottomCenter(step.firstStep());
            }
            for (Direction direction : Direction.Type.HORIZONTAL) {
                BlockPos adjacent = pos.offset(direction);
                for (int dy : SHOOTING_STEP_HEIGHTS) {
                    BlockPos next = adjacent.add(0, dy, 0);
                    if (Math.abs(next.getX() - start.getX()) > SHOOTING_SEARCH_RADIUS
                            || Math.abs(next.getZ() - start.getZ()) > SHOOTING_SEARCH_RADIUS
                            || Math.abs(next.getY() - start.getY()) > 2
                            || visited.contains(next) || !world.isChunkLoaded(next.getX() >> 4, next.getZ() >> 4)
                            || !world.isInBuildLimit(next)) {
                        continue;
                    }
                    Box box = actor.getBoundingBox().offset(Vec3d.ofBottomCenter(next).subtract(actor.getPos()));
                    if (!isValidGroundSpot(world, actor, next, box)) {
                        continue;
                    }
                    // A one-block rise needs headroom at takeoff; a drop needs clearance before falling.
                    Box clearance = dy > 0 ? actor.getBoundingBox().offset(feet.add(0.0, 1.0, 0.0).subtract(actor.getPos()))
                            : box.offset(0.0, 1.0, 0.0);
                    if (dy != 0 && !world.isSpaceEmpty(actor, clearance)) {
                        continue;
                    }
                    visited.add(next);
                    queue.addLast(new ShootingStep(next, step.firstStep() == null ? next : step.firstStep()));
                }
            }
        }
        return null;
    }

    private static Optional<UUID> selectNearestAttackVictim(
            ServerWorld world,
            ServerPlayerEntity caster,
            ServerPlayerEntity compelledTarget,
            double radiusBlocks
    ) {
        Box box = caster.getBoundingBox().expand(radiusBlocks);
        List<LivingEntity> entities = world.getEntitiesByClass(
                LivingEntity.class,
                box,
                entity -> isEligiblePlayerCombatVictim(caster, compelledTarget, entity)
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

    public static boolean isEligiblePlayerCombatVictim(
            ServerPlayerEntity caster,
            ServerPlayerEntity compelledTarget,
            LivingEntity candidate
    ) {
        if (candidate == null || candidate == caster || candidate == compelledTarget) {
            return false;
        }
        if (!candidate.isAlive() || candidate.isRemoved() || candidate.isSpectator()
                || candidate.isInvulnerable() || !candidate.canTakeDamage()) {
            return false;
        }
        if (candidate instanceof ArmorStandEntity) {
            return false;
        }
        if (candidate instanceof TameableEntity tameable
                && tameable.isTamed()
                && caster.getUuid().equals(tameable.getOwnerUuid())) {
            return false;
        }
        if (candidate.getWorld() != caster.getWorld() || candidate.getWorld() != compelledTarget.getWorld()) {
            return false;
        }
        if (candidate instanceof PlayerEntity victimPlayer) {
            MinecraftServer server = caster.getServer();
            if (server == null || !server.isPvpEnabled()) {
                return false;
            }
            return compelledTarget.shouldDamagePlayer(victimPlayer) && caster.shouldDamagePlayer(victimPlayer);
        }
        if (isDisallowedTeamTarget(caster, candidate) || isDisallowedTeamTarget(compelledTarget, candidate)) {
            return false;
        }
        return true;
    }

    private static boolean isDisallowedTeamTarget(ServerPlayerEntity actor, LivingEntity candidate) {
        if (!actor.isTeammate(candidate)) {
            return false;
        }
        AbstractTeam team = actor.getScoreboardTeam();
        return team == null || !team.isFriendlyFireAllowed();
    }

    private static void clearRangedUseIfActive(ServerPlayerEntity target, PlayerOrderState state) {
        if (state == null || !state.hasAutomatedRangedUse()) {
            return;
        }
        if (target != null && state.ownsActiveRangedUse(target)) {
            target.clearActiveItem();
        }
        state.clearRangedState();
    }

    private static boolean updateProgress(Vec3d currentPos, PlayerOrderState state, long tick) {
        if (state.lastProgressPos == null
                || currentPos.squaredDistanceTo(state.lastProgressPos) >= MIN_PROGRESS_SQ) {
            state.lastProgressPos = currentPos;
            state.lastProgressTick = tick;
            return true;
        }
        return false;
    }

    private static boolean hasOneBlockStepAhead(ServerWorld world, Vec3d pos, double dirX, double dirZ) {
        double lenSq = dirX * dirX + dirZ * dirZ;
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-4) {
            return false;
        }
        double invLen = 1.0 / Math.sqrt(lenSq);
        double ux = dirX * invLen;
        double uz = dirZ * invLen;
        BlockPos ahead = BlockPos.ofFloored(pos.x + ux * 1.0, pos.y, pos.z + uz * 1.0);
        if (!world.isChunkLoaded(ahead.getX() >> 4, ahead.getZ() >> 4)) {
            return false;
        }
        BlockState stepState = world.getBlockState(ahead);
        if (stepState.getCollisionShape(world, ahead).isEmpty()) {
            return false;
        }
        BlockPos aboveOne = ahead.up();
        BlockPos aboveTwo = ahead.up(2);
        return world.getBlockState(aboveOne).getCollisionShape(world, aboveOne).isEmpty()
                && world.getBlockState(aboveTwo).getCollisionShape(world, aboveTwo).isEmpty();
    }

    private static boolean trySafeCatchUpTeleport(
            ServerWorld world,
            ServerPlayerEntity target,
            ServerPlayerEntity caster
    ) {
        if (world == null || target == null || caster == null
                || target.getWorld() != world || caster.getWorld() != world) {
            return false;
        }
        BlockPos base = caster.getBlockPos();
        double halfWidth = target.getWidth() * 0.5;
        double height = target.getHeight();

        for (int[] offset : CATCHUP_OFFSETS) {
            int x = base.getX() + offset[0];
            int y = base.getY() + offset[1];
            int z = base.getZ() + offset[2];
            BlockPos pos = new BlockPos(x, y, z);

            if (!world.isChunkLoaded(x >> 4, z >> 4) || !world.isInBuildLimit(pos)) {
                continue;
            }
            double cx = x + 0.5;
            double cy = y;
            double cz = z + 0.5;
            Box candidateBox = new Box(cx - halfWidth, cy, cz - halfWidth, cx + halfWidth, cy + height, cz + halfWidth);
            if (!isValidGroundSpot(world, target, pos, candidateBox)) {
                continue;
            }

            target.setVelocity(Vec3d.ZERO);
            target.fallDistance = 0.0f;
            target.velocityModified = true;
            target.requestTeleport(cx, cy, cz);
            Abberationz.LOGGER.info(
                    "Abberationz player compulsion catch-up teleport: target={}, caster={}, dest=({},{},{})",
                    target.getGameProfile().getName(),
                    caster.getGameProfile().getName(),
                    String.format(Locale.ROOT, "%.1f", cx),
                    String.format(Locale.ROOT, "%.1f", cy),
                    String.format(Locale.ROOT, "%.1f", cz)
            );
            return true;
        }
        return false;
    }

    private static boolean isValidGroundSpot(
            ServerWorld world,
            ServerPlayerEntity target,
            BlockPos pos,
            Box candidateBox
    ) {
        if (world.getFluidState(pos).isIn(FluidTags.LAVA)) {
            return false;
        }
        BlockPos below = pos.down();
        BlockState belowState = world.getBlockState(below);
        if (belowState.isAir()
                || belowState.isOf(Blocks.MAGMA_BLOCK)
                || belowState.getFluidState().isIn(FluidTags.LAVA)
                || belowState.getFluidState().isIn(FluidTags.WATER)) {
            return false;
        }
        if (!belowState.isSideSolidFullSquare(world, below, Direction.UP)
                && belowState.getCollisionShape(world, below).isEmpty()) {
            return false;
        }
        return world.isSpaceEmpty(target, candidateBox);
    }

    private static void maybeSendUpdate(
            ServerPlayerEntity target,
            OrderRecord order,
            PlayerOrderState state,
            MotionIntent intent,
            boolean paused,
            long tick
    ) {
        boolean intervalDue = state.lastSyncTick < 0L || tick - state.lastSyncTick >= SYNC_INTERVAL_TICKS;
        MotionIntent previous = state.lastIntent;
        boolean changed = paused != state.lastPaused
                || intent.hasWaypoint() != previous.hasWaypoint()
                || intent.allowJump() != previous.allowJump()
                || intent.hasCombatAim() != previous.hasCombatAim()
                || state.hasAutomatedRangedUse() != state.lastAutomatedRangedUse;
        if (!changed && intent.hasWaypoint()) {
            double dx = intent.waypointX() - previous.waypointX();
            double dy = intent.waypointY() - previous.waypointY();
            double dz = intent.waypointZ() - previous.waypointZ();
            if (dx * dx + dy * dy + dz * dz > WAYPOINT_CHANGE_SQ) {
                changed = true;
            }
        }
        if (!changed && intent.hasCombatAim()) {
            if (Math.abs(intent.combatYaw() - previous.combatYaw()) > AIM_CHANGE_DEGREES
                    || Math.abs(intent.combatPitch() - previous.combatPitch()) > AIM_CHANGE_DEGREES) {
                changed = true;
            }
        }

        if (intervalDue || changed) {
            sendCompulsionPayload(target, order, state, intent, paused, tick);
        }
    }

    private static void sendCompulsionPayload(
            ServerPlayerEntity target,
            OrderRecord order,
            PlayerOrderState state,
            MotionIntent intent,
            boolean paused,
            long tick
    ) {
        state.lastSyncTick = tick;
        state.lastPaused = paused;
        state.lastIntent = intent;
        state.lastAutomatedRangedUse = state.hasAutomatedRangedUse();

        if (!ServerPlayNetworking.canSend(target, PlayerCompulsionPayload.ID)) {
            return;
        }
        long remaining = Math.max(0L, order.expiresAtTick() - tick);
        int clampedRemaining = remaining > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) remaining;
        ServerPlayNetworking.send(target, new PlayerCompulsionPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                order.revision(),
                true,
                order.kind().toAction().wireId(),
                state.casterName,
                clampedRemaining,
                intent.hasWaypoint(),
                intent.waypointX(),
                intent.waypointY(),
                intent.waypointZ(),
                intent.allowJump(),
                intent.hasCombatAim(),
                intent.combatYaw(),
                intent.combatPitch(),
                state.hasAutomatedRangedUse()
        ));
    }

    private static int[][] buildCatchUpOffsets() {
        int[] dyOrder = {0, -1, 1, -2, 2};
        List<int[]> list = new ArrayList<>();
        for (int dy : dyOrder) {
            for (int r = 2; r <= 4; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        int distSq = dx * dx + dz * dz;
                        if (distSq >= r * r - 1 && distSq <= r * r + 1) {
                            list.add(new int[]{dx, dy, dz});
                        }
                    }
                }
            }
        }
        return list.toArray(new int[0][]);
    }
}
