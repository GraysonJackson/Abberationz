package net.xansidev.ability.orders;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.Flutterer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.brain.Brain;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.BreezeEntity;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Dedicated-server-safe mob compatibility, habitat detection, movement,
 * catch-up teleport, combat fallback, and AI cleanup helpers for Ghosty orders.
 */
public final class MobOrderSupport {
    private static final long REPATH_INTERVAL_TICKS = 10L;
    private static final long PROGRESS_WINDOW_TICKS = 15L;
    private static final double MIN_PROGRESS_BLOCKS = 0.5;
    private static final double MIN_PROGRESS_SQ = MIN_PROGRESS_BLOCKS * MIN_PROGRESS_BLOCKS;
    private static final double CASTER_MOVE_REPATH_SQ = 4.0; // 2.0 blocks
    private static final double FOLLOW_STOP_DISTANCE = 3.0;
    private static final double FOLLOW_CATCHUP_DISTANCE_SQ = 16.0 * 16.0;
    private static final long FOLLOW_STUCK_TICKS = 40L;
    private static final long TELEPORT_BACKOFF_TICKS = 60L;
    private static final double RETREAT_LOOKAHEAD_BLOCKS = 6.0;
    private static final double RETREAT_LEDGE_STEP_SPEED = 0.24;
    private static final long ATTACK_INTERVAL_TICKS = 20L;
    private static final float FALLBACK_ATTACK_DAMAGE = 3.0f;

    private static final int[][] CATCHUP_OFFSETS = buildCatchUpOffsets();

    private static final Map<Long, Vec3d> LAST_MOB_POS = new HashMap<>();
    private static final Map<Long, Vec3d> LAST_CASTER_POS = new HashMap<>();
    private static final Map<Long, Vec3d> LAST_VICTIM_POS = new HashMap<>();

    public record SupportResult(boolean supported, String reason) {
        public static SupportResult ok() {
            return new SupportResult(true, "");
        }

        public static SupportResult reject(String reason) {
            return new SupportResult(false, reason);
        }
    }

    private MobOrderSupport() {
    }

    public static void clearCaches() {
        LAST_MOB_POS.clear();
        LAST_CASTER_POS.clear();
        LAST_VICTIM_POS.clear();
    }

    public static SupportResult checkTargetSupport(Entity target) {
        if (target == null) {
            return SupportResult.reject("null entity");
        }
        if (target instanceof PlayerEntity) {
            return SupportResult.reject("player targets are out of Phase 3 scope");
        }
        if (target instanceof ArmorStandEntity) {
            return SupportResult.reject("armor stands are not orderable");
        }
        if (target instanceof ShulkerEntity) {
            return SupportResult.reject("shulkers are stationary");
        }
        if (target instanceof EnderDragonEntity) {
            return SupportResult.reject("ender dragon multipart boss is unsupported");
        }
        if (!(target instanceof MobEntity mob)) {
            return SupportResult.reject("entity is not a mob");
        }
        if (!mob.isAlive() || mob.isRemoved()) {
            return SupportResult.reject("mob is dead or removed");
        }
        if (mob.isInvulnerable()) {
            return SupportResult.reject("mob is invulnerable");
        }
        if (mob.getNavigation() == null && mob.getMoveControl() == null) {
            return SupportResult.reject("mob lacks navigation and move control");
        }
        return SupportResult.ok();
    }

    public static boolean isAquaticMob(MobEntity mob) {
        if (mob instanceof WaterCreatureEntity || mob instanceof AxolotlEntity || mob instanceof GuardianEntity) {
            return true;
        }
        return mob instanceof TurtleEntity && mob.isTouchingWater();
    }

    public static boolean isFlyingMob(MobEntity mob) {
        return mob instanceof FlyingEntity
                || mob instanceof Flutterer
                || mob instanceof BatEntity
                || mob instanceof AllayEntity
                || mob instanceof VexEntity
                || mob instanceof BlazeEntity
                || mob instanceof ParrotEntity;
    }

    public static boolean isHostileCandidate(MobEntity mob) {
        return mob instanceof Monster
                || mob instanceof HostileEntity
                || mob instanceof SlimeEntity
                || mob instanceof PhantomEntity
                || mob instanceof GhastEntity
                || mob instanceof HoglinEntity
                || mob instanceof PiglinEntity
                || mob instanceof PiglinBruteEntity
                || mob instanceof WardenEntity
                || mob instanceof BreezeEntity;
    }

    public static boolean isEligibleCombatVictim(ServerPlayerEntity caster, MobEntity commandedMob, LivingEntity candidate) {
        if (candidate == null || candidate == caster || candidate == commandedMob) {
            return false;
        }
        if (!candidate.isAlive() || candidate.isRemoved() || candidate.isSpectator() || candidate.isInvulnerable()) {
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
        if (caster.isTeammate(candidate)) {
            AbstractTeam team = caster.getScoreboardTeam();
            if (team == null || !team.isFriendlyFireAllowed()) {
                return false;
            }
        }
        if (candidate instanceof PlayerEntity) {
            MinecraftServer server = caster.getServer();
            if (server == null || !server.isPvpEnabled()) {
                return false;
            }
        }
        return candidate.getWorld() == caster.getWorld();
    }

    public static boolean trySafeCatchUp(ServerWorld world, MobEntity mob, ServerPlayerEntity caster) {
        if (world == null || mob == null || caster == null || mob.getWorld() != world || caster.getWorld() != world) {
            return false;
        }

        boolean aquatic = isAquaticMob(mob);
        boolean flying = !aquatic && isFlyingMob(mob);
        BlockPos base = caster.getBlockPos();

        for (int[] offset : CATCHUP_OFFSETS) {
            int x = base.getX() + offset[0];
            int y = base.getY() + offset[1];
            int z = base.getZ() + offset[2];
            BlockPos pos = new BlockPos(x, y, z);

            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            if (!world.isInBuildLimit(pos)) {
                continue;
            }

            double cx = x + 0.5;
            double cy = y;
            double cz = z + 0.5;
            Box candidateBox = getCandidateBox(mob, cx, cy, cz);

            boolean valid;
            if (aquatic) {
                valid = isValidAquaticSpot(world, mob, pos, candidateBox);
            } else if (flying) {
                valid = world.isSpaceEmpty(mob, candidateBox)
                        && !world.getFluidState(pos).isIn(FluidTags.LAVA);
            } else {
                valid = isValidGroundSpot(world, mob, pos, candidateBox);
            }

            if (valid) {
                EntityNavigation nav = mob.getNavigation();
                if (nav != null) {
                    nav.stop();
                }
                mob.setVelocity(Vec3d.ZERO);
                mob.refreshPositionAndAngles(cx, cy, cz, mob.getYaw(), mob.getPitch());
                mob.velocityDirty = true;
                return true;
            }
        }
        return false;
    }

    /**
     * Advances a MOVE_AWAY order. Returns true if the mob reached the retreat radius and the order is complete.
     */
    public static boolean stepMoveAway(
            ServerWorld world,
            MobEntity mob,
            ServerPlayerEntity caster,
            OrderRecord order,
            long tick
    ) {
        double distSq = mob.squaredDistanceTo(caster);
        double retreatRadius = order.retreatRadiusBlocks();
        if (distSq >= retreatRadius * retreatRadius) {
            EntityNavigation nav = mob.getNavigation();
            if (nav != null) {
                nav.stop();
            }
            return true;
        }

        Vec3d mobPos = mob.getPos();
        Vec3d away = mobPos.subtract(caster.getPos());
        away = new Vec3d(away.x, 0.0, away.z);
        away = away.lengthSquared() < 1.0E-4 ? new Vec3d(1.0, 0.0, 0.0) : away.normalize();

        double dist = Math.sqrt(distSq);
        double remaining = Math.max(2.0, retreatRadius - dist);
        double aimDistance = Math.min(RETREAT_LOOKAHEAD_BLOCKS, remaining);
        double destX = mobPos.x + away.x * aimDistance;
        double destZ = mobPos.z + away.z * aimDistance;

        boolean progressed = updateProgress(mobPos, order, tick);

        if (isAquaticMob(mob)) {
            MoveControl move = mob.getMoveControl();
            if (move != null) {
                move.moveTo(destX, mobPos.y, destZ, 1.3);
            }
            EntityNavigation nav = mob.getNavigation();
            if (nav != null && shouldRepath(order, tick)) {
                nav.startMovingTo(destX, mobPos.y, destZ, 1.3);
                order.setLastRepathTick(tick);
            }
            order.setLastDistanceSq(distSq);
            return false;
        }

        if (isFlyingMob(mob)) {
            double destY = mobPos.y;
            BlockPos below = BlockPos.ofFloored(mobPos.x, mobPos.y - 1.0, mobPos.z);
            if (world.isChunkLoaded(below.getX() >> 4, below.getZ() >> 4)
                    && !world.getBlockState(below).getCollisionShape(world, below).isEmpty()) {
                destY += 1.0;
            }
            MoveControl move = mob.getMoveControl();
            if (move != null) {
                move.moveTo(destX, destY, destZ, 1.3);
            }
            EntityNavigation nav = mob.getNavigation();
            if (nav != null && shouldRepath(order, tick)) {
                nav.startMovingTo(destX, destY, destZ, 1.3);
                order.setLastRepathTick(tick);
            }
            order.setLastDistanceSq(distSq);
            return false;
        }

        // Ground mob retreat with ledge-capable horizontal steering.
        EntityNavigation nav = mob.getNavigation();
        if (nav != null && shouldRepath(order, tick)) {
            nav.startMovingTo(destX, mobPos.y, destZ, 1.4);
            order.setLastRepathTick(tick);
        }

        boolean stuck = !progressed && (tick - order.lastProgressTick() >= PROGRESS_WINDOW_TICKS);
        boolean navStalled = nav == null || nav.isIdle() || nav.getCurrentPath() == null;
        boolean ledgeAhead = hasDropAhead(world, mobPos, away);

        if (stuck || navStalled || ledgeAhead) {
            double stepX = mobPos.x + away.x * 2.0;
            double stepZ = mobPos.z + away.z * 2.0;
            MoveControl move = mob.getMoveControl();
            if (move != null) {
                move.moveTo(stepX, mobPos.y, stepZ, 1.4);
            }
            // If MoveControl refuses to step off a ledge, apply a collision-aware horizontal step
            // capped to normal walk speed. Never teleport downward: vanilla gravity and fall damage apply.
            if (stuck || ledgeAhead) {
                Vec3d horizontalStep = new Vec3d(away.x * RETREAT_LEDGE_STEP_SPEED, 0.0, away.z * RETREAT_LEDGE_STEP_SPEED);
                mob.move(MovementType.SELF, horizontalStep);
            }
        }

        order.setLastDistanceSq(distSq);
        return false;
    }

    public static void stepFollow(
            ServerWorld world,
            MobEntity mob,
            ServerPlayerEntity caster,
            OrderRecord order,
            long tick
    ) {
        stepFollow(world, mob, caster, order, tick, FOLLOW_STOP_DISTANCE);
    }

    public static void stepFollow(
            ServerWorld world,
            MobEntity mob,
            ServerPlayerEntity caster,
            OrderRecord order,
            long tick,
            double stopDistance
    ) {
        double distSq = mob.squaredDistanceTo(caster);
        EntityNavigation nav = mob.getNavigation();
        MoveControl move = mob.getMoveControl();

        if (distSq <= stopDistance * stopDistance) {
            if (nav != null) {
                nav.stop();
            }
            order.setStuckSinceTick(-1L);
            order.setLastDistanceSq(distSq);
            return;
        }

        Vec3d mobPos = mob.getPos();
        Vec3d casterPos = caster.getPos();
        Vec3d lastCaster = LAST_CASTER_POS.get(order.revision());
        boolean casterMoved = lastCaster == null || lastCaster.squaredDistanceTo(casterPos) >= CASTER_MOVE_REPATH_SQ;
        boolean shouldRepath = shouldRepath(order, tick) || casterMoved;

        if (shouldRepath) {
            if (isAquaticMob(mob) || isFlyingMob(mob)) {
                if (move != null) {
                    move.moveTo(casterPos.x, casterPos.y, casterPos.z, 1.25);
                }
            }
            if (nav != null) {
                nav.startMovingTo(caster, 1.2);
            } else if (move != null) {
                move.moveTo(casterPos.x, casterPos.y, casterPos.z, 1.2);
            }
            LAST_CASTER_POS.put(order.revision(), casterPos);
            order.setLastRepathTick(tick);
        }

        boolean progressed = updateProgress(mobPos, order, tick);
        boolean navFailed = nav == null || nav.isIdle() || nav.getCurrentPath() == null;

        if (distSq > FOLLOW_CATCHUP_DISTANCE_SQ && (navFailed || (!progressed && tick - order.lastProgressTick() >= PROGRESS_WINDOW_TICKS))) {
            if (order.stuckSinceTick() < 0L) {
                order.setStuckSinceTick(tick);
            }
            boolean stuckLongEnough = tick - order.stuckSinceTick() >= FOLLOW_STUCK_TICKS;
            boolean backoffElapsed = order.lastTeleportTick() < 0L || tick - order.lastTeleportTick() >= TELEPORT_BACKOFF_TICKS;
            if (stuckLongEnough && backoffElapsed) {
                boolean teleported = trySafeCatchUp(world, mob, caster);
                order.setLastTeleportTick(tick);
                if (teleported) {
                    order.setStuckSinceTick(-1L);
                    LAST_MOB_POS.remove(order.revision());
                    LAST_CASTER_POS.put(order.revision(), casterPos);
                }
            }
        } else if (distSq <= FOLLOW_CATCHUP_DISTANCE_SQ || progressed) {
            order.setStuckSinceTick(-1L);
        }

        order.setLastDistanceSq(distSq);
    }

    public static boolean tryAttackTarget(
            ServerWorld world,
            MobEntity mob,
            LivingEntity victim,
            OrderRecord order,
            long tick
    ) {
        if (victim == null || !victim.isAlive() || victim.isRemoved() || victim.isInvulnerable()) {
            return false;
        }

        if (mob.getTarget() != victim) {
            mob.setTarget(victim);
        }

        double distSq = mob.squaredDistanceTo(victim);
        EntityNavigation nav = mob.getNavigation();
        MoveControl move = mob.getMoveControl();

        if (shouldRepath(order, tick)) {
            if (isAquaticMob(mob) || isFlyingMob(mob)) {
                if (move != null) {
                    move.moveTo(victim.getX(), victim.getY(), victim.getZ(), 1.35);
                }
            }
            if (nav != null) {
                nav.startMovingTo(victim, 1.35);
            } else if (move != null) {
                move.moveTo(victim.getX(), victim.getY(), victim.getZ(), 1.35);
            }
            order.setLastRepathTick(tick);
        }

        double reach = Math.max(2.5, mob.getWidth() + victim.getWidth() + 0.8);
        boolean inReach = distSq <= reach * reach && mob.canSee(victim);
        boolean cooldownReady = order.lastAttackTick() < 0L || tick - order.lastAttackTick() >= ATTACK_INTERVAL_TICKS;
        if (cooldownReady && inReach) {
            EntityAttributeInstance attackAttr = mob.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
            float damage = attackAttr != null ? (float) attackAttr.getValue() : FALLBACK_ATTACK_DAMAGE;
            if (damage <= 0.0f) {
                damage = FALLBACK_ATTACK_DAMAGE;
            }
            victim.damage(world.getDamageSources().mobAttack(mob), damage);
            order.setLastAttackTick(tick);
        }

        Vec3d mobPos = mob.getPos();
        Vec3d victimPos = victim.getPos();
        Vec3d previousVictimPos = LAST_VICTIM_POS.get(order.revision());
        if (previousVictimPos == null || previousVictimPos.squaredDistanceTo(victimPos) >= MIN_PROGRESS_SQ) {
            // Measure approach against the current victim position, even after the victim moves away.
            Vec3d previousMobPos = LAST_MOB_POS.getOrDefault(order.revision(), mobPos);
            order.setLastDistanceSq(previousMobPos.squaredDistanceTo(victimPos));
            LAST_VICTIM_POS.put(order.revision(), victimPos);
        }
        boolean moved = updateProgress(mobPos, order, tick);
        Path path = nav == null ? null : nav.getCurrentPath();
        boolean pathProgress = moved && path != null && path.reachesTarget();
        boolean approached = Math.sqrt(distSq) + MIN_PROGRESS_BLOCKS <= Math.sqrt(order.lastDistanceSq());
        if (approached) {
            order.setLastDistanceSq(distSq);
        }
        // Native attacks (including ranged mobs) count as combat progress too.
        boolean hit = victim.getAttacker() == mob && victim.age - victim.getLastAttackedTime() <= 1;
        return inReach || pathProgress || approached || hit;
    }

    public static void cleanupMob(MobEntity mob, OrderRecord order) {
        if (order != null) {
            LAST_MOB_POS.remove(order.revision());
            LAST_CASTER_POS.remove(order.revision());
            LAST_VICTIM_POS.remove(order.revision());
        }
        if (mob == null) {
            return;
        }
        EntityNavigation nav = mob.getNavigation();
        if (nav != null) {
            nav.stop();
        }
        if (order != null) {
            LivingEntity currentTarget = mob.getTarget();
            if (currentTarget != null) {
                UUID targetUuid = currentTarget.getUuid();
                if (targetUuid.equals(order.capturedVictimUuid())
                        || targetUuid.equals(order.activeProtectThreatUuid())
                        || targetUuid.equals(order.casterUuid())) {
                    mob.setTarget(null);
                }
            }
            clearOwnedBrainMemories(mob, order);
        }
    }

    public static void clearOwnedBrainMemories(MobEntity mob, OrderRecord order) {
        Brain<?> brain = mob.getBrain();
        if (brain == null) {
            return;
        }
        Optional<LivingEntity> attackTarget = getIfRegistered(brain, MemoryModuleType.ATTACK_TARGET);
        if (attackTarget.isPresent()) {
            UUID targetUuid = attackTarget.get().getUuid();
            if (targetUuid.equals(order.capturedVictimUuid())
                    || targetUuid.equals(order.activeProtectThreatUuid())
                    || targetUuid.equals(order.casterUuid())) {
                forgetIfRegistered(brain, MemoryModuleType.ATTACK_TARGET);
            }
        }
        Optional<UUID> angryAt = getIfRegistered(brain, MemoryModuleType.ANGRY_AT);
        if (angryAt.isPresent() && angryAt.get().equals(order.casterUuid())) {
            forgetIfRegistered(brain, MemoryModuleType.ANGRY_AT);
        }
        if (getIfRegistered(brain, MemoryModuleType.WALK_TARGET).isPresent()) {
            forgetIfRegistered(brain, MemoryModuleType.WALK_TARGET);
        }
    }

    static <T> Optional<T> getIfRegistered(Brain<?> brain, MemoryModuleType<T> type) {
        if (brain == null || type == null || !brain.hasMemoryModule(type)) {
            return Optional.empty();
        }
        return brain.getOptionalRegisteredMemory(type);
    }

    static void forgetIfRegistered(Brain<?> brain, MemoryModuleType<?> type) {
        if (brain != null && type != null && brain.hasMemoryModule(type)) {
            brain.forget(type);
        }
    }

    private static boolean shouldRepath(OrderRecord order, long tick) {
        return order.lastRepathTick() < 0L || tick - order.lastRepathTick() >= REPATH_INTERVAL_TICKS;
    }

    private static boolean updateProgress(Vec3d currentPos, OrderRecord order, long tick) {
        Vec3d previous = LAST_MOB_POS.get(order.revision());
        if (previous == null) {
            LAST_MOB_POS.put(order.revision(), currentPos);
            order.setLastProgressTick(tick);
            return true;
        }
        if (currentPos.squaredDistanceTo(previous) >= MIN_PROGRESS_SQ) {
            LAST_MOB_POS.put(order.revision(), currentPos);
            order.setLastProgressTick(tick);
            return true;
        }
        return false;
    }

    private static boolean hasDropAhead(ServerWorld world, Vec3d mobPos, Vec3d awayUnit) {
        BlockPos ahead = BlockPos.ofFloored(mobPos.x + awayUnit.x * 1.1, mobPos.y, mobPos.z + awayUnit.z * 1.1);
        if (!world.isChunkLoaded(ahead.getX() >> 4, ahead.getZ() >> 4)) {
            return false;
        }
        BlockPos directlyBelow = ahead.down();
        if (!world.getBlockState(directlyBelow).getCollisionShape(world, directlyBelow).isEmpty()) {
            return false;
        }
        for (int dy = 2; dy <= 6; dy++) {
            BlockPos check = ahead.down(dy);
            if (!world.getBlockState(check).getCollisionShape(world, check).isEmpty()) {
                return true;
            }
        }
        return true;
    }

    private static Box getCandidateBox(MobEntity mob, double cx, double cy, double cz) {
        double halfWidth = mob.getWidth() * 0.5;
        return new Box(cx - halfWidth, cy, cz - halfWidth, cx + halfWidth, cy + mob.getHeight(), cz + halfWidth);
    }

    private static boolean isValidAquaticSpot(ServerWorld world, MobEntity mob, BlockPos pos, Box candidateBox) {
        if (!world.getFluidState(pos).isIn(FluidTags.WATER)) {
            return false;
        }
        BlockPos topPos = BlockPos.ofFloored(candidateBox.getCenter().x, candidateBox.maxY - 0.1, candidateBox.getCenter().z);
        if (!world.getFluidState(topPos).isIn(FluidTags.WATER)) {
            return false;
        }
        return world.isSpaceEmpty(mob, candidateBox);
    }

    private static boolean isValidGroundSpot(ServerWorld world, MobEntity mob, BlockPos pos, Box candidateBox) {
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
        return world.isSpaceEmpty(mob, candidateBox);
    }

    private static int[][] buildCatchUpOffsets() {
        // Horizontal ring radius 2..4, dy in [-2, 2], prioritizing same level first.
        int[] dyOrder = {0, -1, 1, -2, 2};
        java.util.List<int[]> list = new java.util.ArrayList<>();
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
