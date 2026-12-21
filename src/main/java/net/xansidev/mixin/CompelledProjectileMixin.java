package net.xansidev.mixin;

import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.xansidev.ability.compulsion.CompelledProjectile;
import net.xansidev.ability.compulsion.PlayerCompulsionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ProjectileEntity.class)
public abstract class CompelledProjectileMixin implements CompelledProjectile {
    @Unique private UUID abberationz$caster;
    @Unique private UUID abberationz$actor;

    @Inject(method = "setOwner", at = @At("TAIL"))
    private void abberationz$markAutomatedShot(Entity owner, CallbackInfo ci) {
        UUID caster = PlayerCompulsionManager.compelledShotCaster(owner);
        if (caster != null) {
            abberationz$caster = caster;
            abberationz$actor = owner.getUuid();
        }
    }

    @Inject(method = "canHit(Lnet/minecraft/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private void abberationz$filterCollision(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof LivingEntity living && !abberationz$canHitLiving(living)) {
            cir.setReturnValue(false);
        }
    }

    @Override
    public boolean abberationz$canHitLiving(LivingEntity candidate) {
        ProjectileEntity projectile = (ProjectileEntity) (Object) this;
        if (abberationz$caster == null || !(projectile.getWorld() instanceof ServerWorld world)) {
            return true;
        }
        ServerPlayerEntity caster = world.getServer().getPlayerManager().getPlayer(abberationz$caster);
        ServerPlayerEntity actor = world.getServer().getPlayerManager().getPlayer(abberationz$actor);
        return caster != null && actor != null
                && PlayerCompulsionManager.isEligiblePlayerCombatVictim(caster, actor, candidate);
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void abberationz$writeShot(NbtCompound nbt, CallbackInfo ci) {
        if (abberationz$caster != null) {
            nbt.putUuid("AbberationzCompelledCaster", abberationz$caster);
            nbt.putUuid("AbberationzCompelledActor", abberationz$actor);
        }
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void abberationz$readShot(NbtCompound nbt, CallbackInfo ci) {
        abberationz$caster = nbt.containsUuid("AbberationzCompelledCaster")
                ? nbt.getUuid("AbberationzCompelledCaster") : null;
        abberationz$actor = nbt.containsUuid("AbberationzCompelledActor")
                ? nbt.getUuid("AbberationzCompelledActor") : null;
        if (abberationz$actor == null) {
            abberationz$caster = null;
        }
    }
}
