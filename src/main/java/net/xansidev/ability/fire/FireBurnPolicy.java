package net.xansidev.ability.fire;

/**
 * Pure-Java burn, radius, and damage policy helpers for Baaashi's fire abilities.
 */
public final class FireBurnPolicy {
    private FireBurnPolicy() {
    }

    /**
     * Returns {@code true} if applying {@code requestedBurnTicks} would start or extend
     * an entity's current burn duration without shortening it.
     */
    public static boolean shouldApplyBurn(int currentFireTicks, int requestedBurnTicks) {
        return requestedBurnTicks > 0 && requestedBurnTicks > currentFireTicks;
    }

    /**
     * Returns the resulting fire ticks after applying {@code requestedBurnTicks}.
     * Non-positive requests are ignored and an already longer burn is never shortened.
     */
    public static int effectiveFireTicks(int currentFireTicks, int requestedBurnTicks) {
        if (requestedBurnTicks <= 0) {
            return currentFireTicks;
        }
        return Math.max(currentFireTicks, requestedBurnTicks);
    }

    /**
     * Returns {@code true} when {@code distanceSq} lies within {@code radiusBlocks} (inclusive).
     * Rejects NaN, infinite, negative distances, and non-positive radii.
     */
    public static boolean isWithinBurstRadius(double distanceSq, double radiusBlocks) {
        if (!Double.isFinite(distanceSq) || !Double.isFinite(radiusBlocks)) {
            return false;
        }
        if (distanceSq < 0.0 || radiusBlocks <= 0.0) {
            return false;
        }
        double radiusSq = radiusBlocks * radiusBlocks;
        if (!Double.isFinite(radiusSq)) {
            return false;
        }
        return distanceSq <= radiusSq;
    }

    /**
     * Returns {@code true} if {@code damage} is finite, non-negative, and representable as a {@code float}.
     */
    public static boolean isValidDamage(double damage) {
        return Double.isFinite(damage) && damage >= 0.0 && damage <= Float.MAX_VALUE;
    }
}
