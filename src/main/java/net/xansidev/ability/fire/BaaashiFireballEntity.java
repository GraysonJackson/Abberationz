package net.xansidev.ability.fire;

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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Non-griefing, non-deflectable fireball projectile for Baaashi's fire ability.
 * Travels at constant velocity in a straight line and discards safely on hit, timeout, or reload.
 */
public class BaaashiFireballEntity extends AbstractFireballEntity {
    private static final int DEFAULT_MAX_LIFETIME_TICKS = 100;
    private static final float DEFAULT_IMPACT_DAMAGE = 4.0f;
    private static final int DEFAULT_BURN_TICKS = 80;

    private UUID ownerUuid;
    private int ageTicks;
    private int maxLifetimeTicks = DEFAULT_MAX_LIFETIME_TICKS;
    private float impactDamage = DEFAULT_IMPACT_DAMAGE;
    private int burnTicks = DEFAULT_BURN_TICKS;
    private boolean resolved;

    public BaaashiFireballEntity(EntityType<? extends BaaashiFireballEntity> type, World world) {
        super(type, world);
        this.setItem(new ItemStack(Items.FIRE_CHARGE));
        this.setNoGravity(true);
        this.accelerationPower = 0.0;
    }

    public BaaashiFireballEntity(
            World world,
            LivingEntity owner,
            Vec3d velocity,
            int maxLifetimeTicks,
            float impactDamage,
            int burnTicks
    ) {
        super(BaaashiFireEntities.FIREBALL, owner, velocity, world);
        this.ownerUuid = owner != null ? owner.getUuid() : null;
        this.maxLifetimeTicks = Math.max(1, maxLifetimeTicks);
        this.impactDamage = Float.isFinite(impactDamage) && impactDamage > 0.0f ? impactDamage : 0.0f;
        this.burnTicks = Math.max(0, burnTicks);
        this.setItem(new ItemStack(Items.FIRE_CHARGE));
        this.setNoGravity(true);
        this.accelerationPower = 0.0;
        this.setVelocity(velocity);
    }

    public void markResolvedAndDiscard() {
        this.resolved = true;
        this.maxLifetimeTicks = 0;
        if (!this.isRemoved()) {
            this.discard();
        }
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
        if (this.resolved || this.ageTicks >= this.maxLifetimeTicks
                || !world.shouldTickEntity(BlockPos.ofFloored(nextPosition))
                || !(resolveOwner(world) instanceof ServerPlayerEntity owner) || !owner.isAlive()) {
            markResolvedAndDiscard();
            return;
        }

        this.ageTicks++;

        HitResult hitResult = ProjectileUtil.getCollision(this, this::canHit);
        if (hitResult.getType() == HitResult.Type.BLOCK) {
            this.onBlockHit((BlockHitResult) hitResult);
            return;
        }
        if (hitResult.getType() == HitResult.Type.ENTITY) {
            this.onEntityHit((EntityHitResult) hitResult);
            return;
        }

        Vec3d velocity = this.getVelocity();
        this.setPosition(this.getX() + velocity.x, this.getY() + velocity.y, this.getZ() + velocity.z);
        ProjectileUtil.setRotationFromVelocity(this, 0.2f);
    }

    @Override
    protected boolean canHit(Entity entity) {
        if (this.resolved || entity == null || !entity.isAlive() || entity.isSpectator()) {
            return false;
        }
        if (entity instanceof ArmorStandEntity) {
            return false;
        }
        if (this.ownerUuid != null && this.ownerUuid.equals(entity.getUuid())) {
            return false;
        }
        return entity instanceof LivingEntity;
    }

    @Override
    protected void onBlockHit(BlockHitResult blockHitResult) {
        if (this.resolved) {
            return;
        }
        this.resolved = true;
        if (this.getWorld() instanceof ServerWorld serverWorld) {
            BaaashiFireService.spawnImpactEffects(serverWorld, blockHitResult.getPos());
            this.discard();
        }
    }

    @Override
    protected void onEntityHit(EntityHitResult entityHitResult) {
        if (this.resolved) {
            return;
        }
        this.resolved = true;
        if (!(this.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }

        BaaashiFireService.spawnImpactEffects(serverWorld, entityHitResult.getPos());
        this.discard();

        Entity target = entityHitResult.getEntity();
        if (!(target instanceof LivingEntity living)) {
            return;
        }
        if (this.ownerUuid != null && this.ownerUuid.equals(living.getUuid())) {
            return;
        }
        if (!living.isAlive() || living.isRemoved() || living.isSpectator() || living instanceof ArmorStandEntity) {
            return;
        }
        if (living.isInvulnerable() || !living.canTakeDamage()) {
            return;
        }

        Entity resolvedOwner = resolveOwner(serverWorld);
        if (!BaaashiFireService.canAffectTarget(serverWorld, resolvedOwner, this.ownerUuid, living)) {
            return;
        }

        if (this.impactDamage > 0.0f && FireBurnPolicy.isValidDamage(this.impactDamage)) {
            Vec3d previousVelocity = living.getVelocity();
            boolean previousVelocityModified = living.velocityModified;
            boolean damaged = living.damage(serverWorld.getDamageSources().fireball(this, resolvedOwner), this.impactDamage);
            living.setVelocity(previousVelocity);
            living.velocityModified = previousVelocityModified;
            // A rejected damage event must not be bypassed by ignition.
            if (!damaged) {
                return;
            }
        }

        BaaashiFireService.ignite(living, this.burnTicks);
    }

    private Entity resolveOwner(ServerWorld world) {
        Entity owner = this.getOwner();
        if (owner != null && owner.getWorld() == world && !owner.isRemoved()) {
            return owner;
        }
        if (this.ownerUuid == null) {
            return null;
        }
        MinecraftServer server = world.getServer();
        if (server != null) {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(this.ownerUuid);
            if (player != null && player.getWorld() == world && !player.isRemoved()) {
                return player;
            }
        }
        Entity worldEntity = world.getEntity(this.ownerUuid);
        return worldEntity != null && !worldEntity.isRemoved() ? worldEntity : null;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.getWorld().isClient()) {
            BaaashiFireService.untrackFireball(this.getUuid());
        }
        super.remove(reason);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        // Never allow stale ability fireballs to survive a server restart or chunk reload.
        this.resolved = true;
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
