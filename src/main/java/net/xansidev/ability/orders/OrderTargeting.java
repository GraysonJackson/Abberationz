package net.xansidev.ability.orders;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public final class OrderTargeting {
    private static final double MENU_LOOK_MARGIN = 0.35;

    private OrderTargeting() {
    }

    public static boolean isAvailable(PlayerEntity caster, Entity target, double range) {
        return target instanceof LivingEntity living
                && living != caster
                && living.isAlive()
                && !living.isSpectator()
                && !(living instanceof ArmorStandEntity)
                && living.getWorld() == caster.getWorld()
                && caster.squaredDistanceTo(living) <= range * range;
    }

    public static LivingEntity findFirst(PlayerEntity caster, double range) {
        Vec3d start = caster.getEyePos();
        Vec3d end = visibleLookEnd(caster, start, range);
        Box search = caster.getBoundingBox().stretch(end.subtract(start)).expand(1.0);
        EntityHitResult hit = ProjectileUtil.raycast(caster, start, end, search,
                target -> isAvailable(caster, target, range), start.squaredDistanceTo(end));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    // Keep the selected identity while the menu is open, allowing small target motion.
    public static boolean isStillAimedAt(PlayerEntity caster, Entity target, double range) {
        Vec3d start = caster.getEyePos();
        Vec3d end = visibleLookEnd(caster, start, range);
        Box bounds = target.getBoundingBox().expand(MENU_LOOK_MARGIN);
        return bounds.contains(start) || bounds.raycast(start, end).isPresent();
    }

    private static Vec3d visibleLookEnd(PlayerEntity caster, Vec3d start, double range) {
        Vec3d end = start.add(caster.getRotationVec(1.0f).multiply(range));
        BlockHitResult blockHit = caster.getWorld().raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, caster));
        return blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getPos();
    }
}
