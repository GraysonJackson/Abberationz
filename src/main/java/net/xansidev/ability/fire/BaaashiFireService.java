package net.xansidev.ability.fire;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.config.AbberationzConfig.FireballConfig;
import net.xansidev.ability.config.AbberationzConfig.IgnitionBurstConfig;

/**
 * Dedicated-server-safe execution and lifecycle tracking for Baaashi's fireball
 * and proximity ignition burst abilities.
 */
public final class BaaashiFireService {
    private static final double FIREBALL_SPAWN_OFFSET = 0.25;
    private static final double FIREBALL_SPEED_BLOCKS_PER_TICK = 1.4; // 28 blocks/s

    private static final Map<UUID, WeakReference<BaaashiFireballEntity>> ACTIVE_FIREBALLS = new HashMap<>();
    private static boolean initialized;

    private BaaashiFireService() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> discardAllActive());
        ServerTickEvents.END_SERVER_TICK.register(server -> discardInactive());
    }

    public static void trackFireball(BaaashiFireballEntity fireball) {
        if (fireball == null) {
            return;
        }
        synchronized (ACTIVE_FIREBALLS) {
            ACTIVE_FIREBALLS.put(fireball.getUuid(), new WeakReference<>(fireball));
        }
    }

    public static void untrackFireball(UUID fireballUuid) {
        if (fireballUuid == null) {
            return;
        }
        synchronized (ACTIVE_FIREBALLS) {
            ACTIVE_FIREBALLS.remove(fireballUuid);
        }
    }

    private static void discardAllActive() {
        List<BaaashiFireballEntity> snapshot;
        synchronized (ACTIVE_FIREBALLS) {
            snapshot = new ArrayList<>(ACTIVE_FIREBALLS.size());
            for (WeakReference<BaaashiFireballEntity> ref : ACTIVE_FIREBALLS.values()) {
                BaaashiFireballEntity entity = ref.get();
                if (entity != null) {
                    snapshot.add(entity);
                }
            }
            ACTIVE_FIREBALLS.clear();
        }
        for (BaaashiFireballEntity fireball : snapshot) {
            fireball.markResolvedAndDiscard();
        }
    }

    private static void discardInactive() {
        List<BaaashiFireballEntity> inactive = new ArrayList<>();
        synchronized (ACTIVE_FIREBALLS) {
            ACTIVE_FIREBALLS.values().removeIf(ref -> {
                BaaashiFireballEntity fireball = ref.get();
                return fireball == null || fireball.isRemoved();
            });
            for (WeakReference<BaaashiFireballEntity> ref : ACTIVE_FIREBALLS.values()) {
                BaaashiFireballEntity fireball = ref.get();
                if (fireball != null && fireball.getWorld() instanceof ServerWorld world
                        && !world.shouldTickEntity(fireball.getBlockPos())) {
                    inactive.add(fireball);
                }
            }
        }
        for (BaaashiFireballEntity fireball : inactive) {
            fireball.markResolvedAndDiscard();
        }
    }

    public static AbilityResultCode performFireball(
            ServerPlayerEntity caster,
            AbberationzConfig config,
            long tick
    ) {
        if (caster == null || config == null || !caster.isAlive() || caster.isSpectator()) {
            return AbilityResultCode.CASTER_UNAVAILABLE;
        }

        FireballConfig fireballConfig = config.fireball();
        int lifetimeTicks = fireballConfig.lifetimeTicks();
        double damage = fireballConfig.damage();
        int burnTicks = fireballConfig.burnTicks();
        if (lifetimeTicks <= 0 || !FireBurnPolicy.isValidDamage(damage) || burnTicks < 0) {
            return AbilityResultCode.CONFIG_INVALID;
        }

        Vec3d look = caster.getRotationVec(1.0f);
        double lookLen = look.length();
        if (lookLen == 0.0 || !Double.isFinite(lookLen)) {
            return AbilityResultCode.CASTER_UNAVAILABLE;
        }
        Vec3d dir = look.multiply(1.0 / lookLen);

        ServerWorld world = caster.getServerWorld();
        Vec3d eyePos = caster.getEyePos();
        Vec3d spawnPos = eyePos.add(dir.multiply(FIREBALL_SPAWN_OFFSET));

        BlockHitResult occlusion = world.raycast(new RaycastContext(
                eyePos,
                spawnPos,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                caster
        ));
        if (occlusion.getType() != HitResult.Type.MISS) {
            Vec3d hitPos = occlusion.getPos();
            spawnImpactEffects(world, hitPos);
            Abberationz.LOGGER.info(
                    "Abberationz fireball cast: caster={}, pos=({}, {}, {}), obstructed=true",
                    caster.getGameProfile().getName(),
                    formatCoord(hitPos.x),
                    formatCoord(hitPos.y),
                    formatCoord(hitPos.z)
            );
            return AbilityResultCode.ACCEPTED;
        }

        Vec3d velocity = dir.multiply(FIREBALL_SPEED_BLOCKS_PER_TICK);
        BaaashiFireballEntity fireball = new BaaashiFireballEntity(
                world,
                caster,
                velocity,
                lifetimeTicks,
                (float) damage,
                burnTicks
        );
        fireball.refreshPositionAndAngles(spawnPos.x, spawnPos.y, spawnPos.z, caster.getYaw(), caster.getPitch());
        fireball.setVelocity(velocity);
        if (!world.spawnEntity(fireball)) {
            return AbilityResultCode.CASTER_UNAVAILABLE;
        }
        trackFireball(fireball);

        world.playSound(
                null,
                eyePos.x,
                eyePos.y,
                eyePos.z,
                SoundEvents.ENTITY_GHAST_SHOOT,
                SoundCategory.PLAYERS,
                1.5f,
                1.0f
        );

        Abberationz.LOGGER.info(
                "Abberationz fireball cast: caster={}, pos=({}, {}, {})",
                caster.getGameProfile().getName(),
                formatCoord(spawnPos.x),
                formatCoord(spawnPos.y),
                formatCoord(spawnPos.z)
        );
        return AbilityResultCode.ACCEPTED;
    }

    public static AbilityResultCode performIgnitionBurst(
            ServerPlayerEntity caster,
            AbberationzConfig config,
            long tick
    ) {
        if (caster == null || config == null || !caster.isAlive() || caster.isSpectator()) {
            return AbilityResultCode.CASTER_UNAVAILABLE;
        }

        IgnitionBurstConfig burstConfig = config.ignitionBurst();
        double radius = burstConfig.radiusBlocks();
        int burnTicks = burstConfig.burnTicks();
        double damage = burstConfig.damage();
        if (!Double.isFinite(radius) || radius <= 0.0 || burnTicks < 0 || !FireBurnPolicy.isValidDamage(damage)) {
            return AbilityResultCode.CONFIG_INVALID;
        }

        ServerWorld world = caster.getServerWorld();
        Vec3d eyePos = caster.getEyePos();
        Vec3d burstCenter = caster.getPos().add(0.0, 1.0, 0.0);

        List<LivingEntity> candidates = world.getEntitiesByClass(
                LivingEntity.class,
                caster.getBoundingBox().expand(radius),
                entity -> entity != null && entity != caster
        );

        int ignited = 0;
        int skipped = 0;
        float floatDamage = (float) damage;
        for (LivingEntity target : candidates) {
            if (!FireBurnPolicy.isWithinBurstRadius(caster.squaredDistanceTo(target), radius)) {
                continue;
            }
            if (!target.isAlive() || target.isRemoved() || target.isSpectator() || target instanceof ArmorStandEntity) {
                skipped++;
                continue;
            }
            if (target.isInvulnerable() || !target.canTakeDamage()) {
                skipped++;
                continue;
            }
            if (!canAffectTarget(world, caster, caster.getUuid(), target)) {
                skipped++;
                continue;
            }

            BlockHitResult losHit = world.raycast(new RaycastContext(
                    eyePos,
                    target.getBoundingBox().getCenter(),
                    RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE,
                    caster
            ));
            if (losHit.getType() != HitResult.Type.MISS) {
                skipped++;
                continue;
            }

            boolean damaged = false;
            if (floatDamage > 0.0f) {
                Vec3d previousVelocity = target.getVelocity();
                boolean previousVelocityModified = target.velocityModified;
                DamageSource source = new DamageSource(world.getDamageSources().onFire().getTypeRegistryEntry(), caster);
                damaged = target.damage(source, floatDamage);
                target.setVelocity(previousVelocity);
                target.velocityModified = previousVelocityModified;
                if (!damaged) {
                    skipped++;
                    continue;
                }
            }

            boolean burned = ignite(target, burnTicks);

            if (burned || damaged) {
                ignited++;
            } else {
                skipped++;
            }
        }

        world.playSound(
                null,
                burstCenter.x,
                burstCenter.y,
                burstCenter.z,
                SoundEvents.ENTITY_BLAZE_SHOOT,
                SoundCategory.PLAYERS,
                1.2f,
                1.0f
        );
        world.playSound(
                null,
                burstCenter.x,
                burstCenter.y,
                burstCenter.z,
                SoundEvents.ITEM_FLINTANDSTEEL_USE,
                SoundCategory.PLAYERS,
                1.0f,
                0.9f
        );

        world.spawnParticles(
                ParticleTypes.FLAME,
                burstCenter.x,
                burstCenter.y,
                burstCenter.z,
                28,
                radius * 0.4,
                0.35,
                radius * 0.4,
                0.08
        );
        world.spawnParticles(
                ParticleTypes.LARGE_SMOKE,
                burstCenter.x,
                burstCenter.y,
                burstCenter.z,
                14,
                radius * 0.35,
                0.35,
                radius * 0.35,
                0.04
        );

        broadcastBurstPayload(caster, new FireBurstEffectPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                burstCenter.x,
                burstCenter.y,
                burstCenter.z,
                radius,
                ignited
        ));

        Abberationz.LOGGER.info(
                "Abberationz ignition burst cast: caster={}, radius={}, ignited={}, skipped={}",
                caster.getGameProfile().getName(),
                formatCoord(radius),
                ignited,
                skipped
        );
        return AbilityResultCode.ACCEPTED;
    }

    static boolean canAffectTarget(
            ServerWorld world,
            Entity resolvedOwner,
            UUID ownerUuid,
            LivingEntity target
    ) {
        if (target == null || !(resolvedOwner instanceof ServerPlayerEntity ownerPlayer)
                || !ownerPlayer.isAlive() || ownerPlayer.isSpectator() || ownerPlayer.getWorld() != world) {
            return false;
        }
        if (ownerUuid != null && ownerUuid.equals(target.getUuid())) {
            return false;
        }
        if (target instanceof PlayerEntity victimPlayer) {
            MinecraftServer server = world.getServer();
            if (server == null || !server.isPvpEnabled()) {
                return false;
            }
            if (!ownerPlayer.shouldDamagePlayer(victimPlayer)) {
                return false;
            }
            if (ownerPlayer.isTeammate(victimPlayer)) {
                AbstractTeam team = ownerPlayer.getScoreboardTeam();
                if (team == null || !team.isFriendlyFireAllowed()) {
                    return false;
                }
            }
            return true;
        }
        if (resolvedOwner != null && resolvedOwner.isTeammate(target)) {
            AbstractTeam team = resolvedOwner.getScoreboardTeam();
            if (team == null || !team.isFriendlyFireAllowed()) {
                return false;
            }
        }
        return true;
    }

    static boolean ignite(LivingEntity target, int burnTicks) {
        if (!target.isAlive() || target.isFireImmune() || target.isWet()
                || target.isInvulnerableTo(target.getDamageSources().onFire())
                || !FireBurnPolicy.shouldApplyBurn(target.getFireTicks(), burnTicks)) {
            return false;
        }
        target.setOnFireForTicks(burnTicks);
        return true;
    }

    static void spawnImpactEffects(ServerWorld world, Vec3d pos) {
        world.spawnParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 10, 0.18, 0.18, 0.18, 0.04);
        world.spawnParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y, pos.z, 6, 0.15, 0.15, 0.15, 0.02);
        world.playSound(
                null,
                pos.x,
                pos.y,
                pos.z,
                SoundEvents.ITEM_FIRECHARGE_USE,
                SoundCategory.PLAYERS,
                1.0f,
                1.0f
        );
    }

    private static void broadcastBurstPayload(ServerPlayerEntity caster, FireBurstEffectPayload payload) {
        if (ServerPlayNetworking.canSend(caster, FireBurstEffectPayload.ID)) {
            ServerPlayNetworking.send(caster, payload);
        }
        for (ServerPlayerEntity watcher : PlayerLookup.tracking(caster)) {
            if (watcher != caster && ServerPlayNetworking.canSend(watcher, FireBurstEffectPayload.ID)) {
                ServerPlayNetworking.send(watcher, payload);
            }
        }
    }

    private static String formatCoord(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
