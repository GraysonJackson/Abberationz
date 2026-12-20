package net.xansidev.ability.shriek;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.shriek.ShriekBeamSelector.Aabb;
import net.xansidev.ability.shriek.ShriekBeamSelector.BeamHit;
import net.xansidev.ability.shriek.ShriekBeamSelector.BeamTarget;
import net.xansidev.ability.shriek.ShriekBeamSelector.Vec3;

/**
 * Dedicated-server-safe execution of Ghosty's wall-penetrating Warden shriek.
 * Uses vanilla {@code sonic_boom} damage without adding {@code SonicBoomTask}'s manual knockback.
 */
public final class ShriekService {
    private static final double HIT_WIDTH = 0.35;
    private static final float SOUND_VOLUME = 3.0f;
    private static final float SOUND_PITCH = 1.0f;

    private ShriekService() {
    }

    public static AbilityResultCode performShriek(
            ServerPlayerEntity caster,
            AbberationzConfig config,
            long serverTick
    ) {
        if (caster == null || config == null || !caster.isAlive() || caster.isSpectator()) {
            return AbilityResultCode.CASTER_UNAVAILABLE;
        }

        double range = config.shriek().rangeBlocks();
        float damage = (float) config.shriek().damage();
        if (!Double.isFinite(range) || range <= 0.0 || !Float.isFinite(damage) || damage < 0.0f) {
            return AbilityResultCode.CONFIG_INVALID;
        }

        ServerWorld world = caster.getServerWorld();
        Vec3d eyePos = caster.getEyePos();
        Vec3d look = caster.getRotationVec(1.0f);
        double lookLen = look.length();
        if (lookLen == 0.0 || !Double.isFinite(lookLen)) {
            return AbilityResultCode.CASTER_UNAVAILABLE;
        }
        Vec3d dir = look.multiply(1.0 / lookLen);

        Box queryBox = caster.getBoundingBox().stretch(dir.multiply(range)).expand(1.0);
        List<LivingEntity> candidates = world.getEntitiesByClass(
                LivingEntity.class,
                queryBox,
                entity -> isEligibleShriekTarget(caster, entity)
        );

        List<BeamTarget> beamTargets = new ArrayList<>(candidates.size());
        for (LivingEntity candidate : candidates) {
            Box bounds = candidate.getBoundingBox();
            beamTargets.add(new BeamTarget(
                    candidate.getUuid(),
                    new Aabb(bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ),
                    true
            ));
        }

        Optional<BeamHit> maybeHit = ShriekBeamSelector.selectClosestHit(
                new Vec3(eyePos.x, eyePos.y, eyePos.z),
                new Vec3(dir.x, dir.y, dir.z),
                range,
                HIT_WIDTH,
                beamTargets
        );

        LivingEntity hitEntity = null;
        double hitDistance = range;
        Vec3d endPos = eyePos.add(dir.multiply(range));

        if (maybeHit.isPresent()) {
            BeamHit beamHit = maybeHit.get();
            Entity resolved = world.getEntity(beamHit.targetUuid());
            if (resolved instanceof LivingEntity living && isEligibleShriekTarget(caster, living)) {
                hitEntity = living;
                hitDistance = beamHit.distance();
                Vec3 hitPoint = beamHit.hitPoint();
                endPos = new Vec3d(hitPoint.x(), hitPoint.y(), hitPoint.z());
            }
        }

        boolean hit = hitEntity != null;

        world.playSound(
                null,
                eyePos.x,
                eyePos.y,
                eyePos.z,
                SoundEvents.ENTITY_WARDEN_SONIC_BOOM,
                SoundCategory.PLAYERS,
                SOUND_VOLUME,
                SOUND_PITCH
        );

        spawnSonicBoomParticles(world, eyePos, dir, hitDistance);
        broadcastBeamPayload(caster, new ShriekBeamPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                eyePos.x,
                eyePos.y,
                eyePos.z,
                endPos.x,
                endPos.y,
                endPos.z,
                hit
        ));

        float appliedDamage = 0.0f;
        String targetName = "none";
        if (hit) {
            targetName = hitEntity.getName().getString();
            // Vanilla sonic_boom bypasses armor & enchantments; no manual SonicBoomTask knockback.
            boolean damaged = hitEntity.damage(world.getDamageSources().sonicBoom(caster), damage);
            if (damaged) {
                appliedDamage = damage;
            }
        }

        Abberationz.LOGGER.info(
                "Abberationz shriek [{}]: hit={}, target={}, dist={}, damage={}",
                caster.getGameProfile().getName(),
                hit,
                targetName,
                String.format(Locale.ROOT, "%.2f", hitDistance),
                appliedDamage
        );

        return AbilityResultCode.ACCEPTED;
    }

    private static boolean isEligibleShriekTarget(ServerPlayerEntity caster, LivingEntity entity) {
        if (entity == null || entity == caster || !entity.isAlive() || entity.isRemoved() || entity.isSpectator()) {
            return false;
        }
        if (entity instanceof ArmorStandEntity) {
            return false;
        }
        if (entity.isInvulnerable() || !entity.canTakeDamage()) {
            return false;
        }
        if (entity instanceof PlayerEntity targetPlayer) {
            return caster.shouldDamagePlayer(targetPlayer);
        }
        if (caster.isTeammate(entity)) {
            AbstractTeam team = caster.getScoreboardTeam();
            if (team == null || !team.isFriendlyFireAllowed()) {
                return false;
            }
        }
        return true;
    }

    private static void spawnSonicBoomParticles(ServerWorld world, Vec3d start, Vec3d dir, double beamLength) {
        int steps = Math.max(1, (int) Math.floor(beamLength));
        for (int i = 1; i <= steps; i++) {
            double dist = Math.min(i, beamLength);
            double px = start.x + dir.x * dist;
            double py = start.y + dir.y * dist;
            double pz = start.z + dir.z * dist;
            world.spawnParticles(ParticleTypes.SONIC_BOOM, px, py, pz, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private static void broadcastBeamPayload(ServerPlayerEntity caster, ShriekBeamPayload payload) {
        if (ServerPlayNetworking.canSend(caster, ShriekBeamPayload.ID)) {
            ServerPlayNetworking.send(caster, payload);
        }
        for (ServerPlayerEntity watcher : PlayerLookup.tracking(caster)) {
            if (watcher != caster && ServerPlayNetworking.canSend(watcher, ShriekBeamPayload.ID)) {
                ServerPlayNetworking.send(watcher, payload);
            }
        }
    }
}
