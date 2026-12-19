package net.xansidev;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public final class HauntsCharmManager {
    // Order must match the buttons: 1 = Move away, 2 = Follow me, 3 = Protect me
    public enum Action { FLEE, FOLLOW, PROTECT }

    private static final class Charm {
        final AnimalEntity animal;
        final UUID owner;
        final Action action;
        final long endTick;
        final int fleeDistance;

        Charm(AnimalEntity animal, UUID owner, Action action, long endTick, int fleeDistance) {
            this.animal = animal;
            this.owner = owner;
            this.action = action;
            this.endTick = endTick;
            this.fleeDistance = fleeDistance;
        }
    }

    private static final Map<UUID, Charm> ACTIVE = new HashMap<>(); // keyed by animal

    public static void start(ServerPlayerEntity player, AnimalEntity animal, Action action, long nowTick) {
        int seconds = switch (action) {
            case FLEE -> 20;
            case FOLLOW, PROTECT -> 60;
        };
        int fleeDistance = 15 + animal.getRandom().nextInt(6); // 15 to 20 blocks
        ACTIVE.put(animal.getUuid(), new Charm(animal, player.getUuid(), action,
                nowTick + seconds * 20L, fleeDistance));
    }

    public static void tick(MinecraftServer server) {
        long now = server.getTicks();
        if (now % 10 != 0) return; // twice a second is plenty for move orders any mor and the server lags (or my pc, *cries in i5-4570*)

        Iterator<Charm> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Charm c = it.next();
            AnimalEntity a = c.animal;
            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(c.owner);

            if (owner == null || a.isRemoved() || !a.isAlive() || now >= c.endTick
                    || owner.getWorld() != a.getWorld()) {
                if (a.isAlive()) a.getNavigation().stop();
                it.remove();
                continue;
            }

            switch (c.action) {
                case FLEE -> {
                    if (a.squaredDistanceTo(owner) >= (double) c.fleeDistance * c.fleeDistance) {
                        a.getNavigation().stop();
                        it.remove();
                    } else {
                        flee(a, owner);
                    }
                }
                case FOLLOW -> follow(a, owner, 3);
                case PROTECT -> protect(a, owner, now);
            }
        }
    }

    private static void flee(AnimalEntity a, ServerPlayerEntity owner) {
        Vec3d away = a.getPos().subtract(owner.getPos());
        away = new Vec3d(away.x, 0, away.z);
        away = away.lengthSquared() < 1.0E-4 ? new Vec3d(1, 0, 0) : away.normalize();
        Vec3d dest = a.getPos().add(away.multiply(12));
        a.getNavigation().startMovingTo(dest.x, dest.y, dest.z, 1.4);
    }

    private static void follow(AnimalEntity a, ServerPlayerEntity owner, double stopDistance) {
        if (a.squaredDistanceTo(owner) > stopDistance * stopDistance) {
            a.getNavigation().startMovingTo(owner, 1.2);
        } else {
            a.getNavigation().stop();
        }
    }

    // Wolf style fight whoever hit the owner (or whoever the owner hit) in the last 10 seconds.
    private static void protect(AnimalEntity a, ServerPlayerEntity owner, long now) {
        LivingEntity target = null;
        LivingEntity hitOwner = owner.getAttacker();
        LivingEntity ownerHit = owner.getAttacking();

        if (hitOwner != null && hitOwner.isAlive() && owner.age - owner.getLastAttackedTime() < 200) {
            target = hitOwner;
        } else if (ownerHit != null && ownerHit.isAlive() && owner.age - owner.getLastAttackTime() < 200) {
            target = ownerHit;
        }

        if (target == null || target == a || target == owner) {
            follow(a, owner, 4);
            return;
        }

        a.getNavigation().startMovingTo(target, 1.5);
        if (now % 20 == 0 && a.squaredDistanceTo(target) < 2.5 * 2.5) {
            // Cows and sheep have no attack stat, so deal the damage directly.
            EntityAttributeInstance atk = a.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
            float dmg = atk != null ? (float) atk.getValue() : 3.0f;
            target.damage(a.getDamageSources().mobAttack(a), dmg);
        }
    }
}