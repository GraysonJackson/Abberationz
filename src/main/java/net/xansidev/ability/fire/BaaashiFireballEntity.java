package net.xansidev.ability.fire;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.projectile.AbstractFireballEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.xansidev.ability.config.AbberationzConfig.FireballConfig;

/**
 * Non-griefing, non-deflectable fireball projectile for Baaashi's fire ability.
 * Travels at constant velocity in a straight line and discards safely on hit, timeout, or reload.
 */
public class BaaashiFireballEntity extends AbstractFireballEntity {
    private UUID ownerUuid;
    private int ageTicks;
    private int maxLifetimeTicks;
    private float impactDamage;
    private int burnTicks;

    public BaaashiFireballEntity(EntityType<? extends BaaashiFireballEntity> type, World world) {
        super(type, world);
        this.setItem(new ItemStack(Items.FIRE_CHARGE));
        this.setNoGravity(true);
        this.accelerationPower = 0.0;
    }

    public BaaashiFireballEntity(
            ServerPlayerEntity owner,
            Vec3d spawnPos,
            Vec3d velocity,
            FireballConfig config
    ) {
        this(BaaashiFireEntities.FIREBALL, owner.getServerWorld());
        this.setOwner(owner);
        this.ownerUuid = owner.getUuid();
        this.maxLifetimeTicks = config.lifetimeTicks();
        this.impactDamage = (float) config.damage();
        this.burnTicks = config.burnTicks();
        this.refreshPositionAndAngles(spawnPos.x, spawnPos.y, spawnPos.z, owner.getYaw(), owner.getPitch());
        this.setVelocity(velocity);
    }

    @Override
    public void tick() {
        this.baseTick();

        if (this.getWorld().isClient()) {
            Vec3d velocity = this.getVelocity();
            this.setPosition(this.getX() + velocity.x, this.getY() + velocity.y, this.getZ() + velocity.z);
            ProjectileUtil.setRotationFromVelocity(this, 0.2f);
            this.getWorld().addParticle(
                    ParticleTypes.SMOKE,
                    this.getX(),
                    this.getY() + 0.1,
                    this.getZ(),
                    0.0,
                    0.0,
                    0.0
            );
            return;
        }

        ServerWorld world = (ServerWorld) this.getWorld();
        Vec3d nextPosition = this.getPos().add(this.getVelocity());
        ServerPlayerEntity owner = resolveOwner(world);
        if (this.ageTicks >= this.maxLifetimeTicks
                || !world.shouldTickEntity(BlockPos.ofFloored(nextPosition))
                || owner == null || !owner.isAlive()) {
            this.discard();
            return;
        }

        this.ageTicks++;

        // Raycasts can miss an entity when the segment begins inside its hitbox.
        // Treat containment as a collision at the current position, before any forward hit.
        Vec3d position = this.getPos();
        LivingEntity overlapping = world.getEntitiesByClass(
                        LivingEntity.class, this.getBoundingBox(),
                        entity -> this.canHit(entity) && entity.getBoundingBox().contains(position))
                .stream()
                .min(Comparator.comparingInt((LivingEntity entity) ->
                                BaaashiFireService.canAffectTarget(world, owner, entity) ? 0 : 1)
                        .thenComparingDouble(entity -> entity.getBoundingBox().getCenter().squaredDistanceTo(position))
                        .thenComparingInt(Entity::getId))
                .orElse(null);
        if (overlapping != null) {
            this.onEntityHit(new EntityHitResult(overlapping, position));
            return;
        }

        HitResult hitResult = ProjectileUtil.getCollision(this, this::canHit);
        if (hitResult.getType() == HitResult.Type.BLOCK) {
            this.onBlockHit((BlockHitResult) hitResult);
            return;
        }
        if (hitResult.getType() == HitResult.Type.ENTITY) {
            this.onEntityHit((EntityHitResult) hitResult);
            return;
        }

        this.setPosition(nextPosition);
        ProjectileUtil.setRotationFromVelocity(this, 0.2f);
    }

    @Override
    protected boolean canHit(Entity entity) {
        return !isRemoved() && entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator()
                && !(entity instanceof ArmorStandEntity) && !entity.getUuid().equals(ownerUuid);
    }

    @Override
    protected void onBlockHit(BlockHitResult blockHitResult) {
        if (!this.isRemoved() && this.getWorld() instanceof ServerWorld serverWorld) {
            BaaashiFireService.spawnImpactEffects(serverWorld, blockHitResult.getPos());
            this.discard();
        }
    }

    @Override
    protected void onEntityHit(EntityHitResult entityHitResult) {
        if (this.isRemoved() || !(this.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }

        BaaashiFireService.spawnImpactEffects(serverWorld, entityHitResult.getPos());
        this.discard();

        ServerPlayerEntity owner = resolveOwner(serverWorld);
        if (!(entityHitResult.getEntity() instanceof LivingEntity living)
                || !BaaashiFireService.canAffectTarget(serverWorld, owner, living)) {
            return;
        }

        // If damage is rejected, don't bypass that decision with fire.
        if (this.impactDamage > 0.0f && !BaaashiFireService.damageWithoutKnockback(
                living, serverWorld.getDamageSources().fireball(this, owner), this.impactDamage)) {
            return;
        }

        BaaashiFireService.ignite(living, this.burnTicks);
    }

    private ServerPlayerEntity resolveOwner(ServerWorld world) {
        ServerPlayerEntity owner = ownerUuid == null ? null : world.getServer().getPlayerManager().getPlayer(ownerUuid);
        return owner != null && owner.getWorld() == world && !owner.isRemoved() ? owner : null;
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        // Never allow stale ability fireballs to survive a server restart or chunk reload.
        this.maxLifetimeTicks = 0;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected boolean isBurning() {
        return false;
    }

    @Override
    public boolean isOnFire() {
        return false;
    }

    @Override
    public boolean doesRenderOnFire() {
        return false;
    }
}
