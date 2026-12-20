package net.xansidev.ability.orders;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure-Java targeting and radius selection helpers for Ghosty orders.
 */
public final class OrderTargetSelector {
    public static final double MIN_RETREAT_RADIUS_BLOCKS = 15.0;
    public static final double MAX_RETREAT_RADIUS_BLOCKS = 20.0;

    public record VictimCandidate(UUID uuid, double distanceSq, boolean eligible) {
        public VictimCandidate {
            Objects.requireNonNull(uuid, "uuid");
        }
    }

    private OrderTargetSelector() {
    }

    public static Optional<UUID> selectNearestVictim(List<VictimCandidate> candidates, double maxRadiusBlocks) {
        if (candidates == null || candidates.isEmpty() || !Double.isFinite(maxRadiusBlocks) || maxRadiusBlocks < 0.0) {
            return Optional.empty();
        }
        VictimCandidate best = null;
        for (VictimCandidate candidate : candidates) {
            if (candidate == null || !candidate.eligible()) {
                continue;
            }
            if (!isWithinRadius(candidate.distanceSq(), maxRadiusBlocks)) {
                continue;
            }
            if (best == null) {
                best = candidate;
                continue;
            }
            int distanceCmp = Double.compare(candidate.distanceSq(), best.distanceSq());
            if (distanceCmp < 0 || (distanceCmp == 0 && candidate.uuid().compareTo(best.uuid()) < 0)) {
                best = candidate;
            }
        }
        return Optional.ofNullable(best == null ? null : best.uuid());
    }

    public static double chooseRetreatRadius(double unitRandom01) {
        double clamped = Double.isNaN(unitRandom01) ? 0.0 : Math.max(0.0, Math.min(1.0, unitRandom01));
        return MIN_RETREAT_RADIUS_BLOCKS + (MAX_RETREAT_RADIUS_BLOCKS - MIN_RETREAT_RADIUS_BLOCKS) * clamped;
    }

    public static boolean isWithinRadius(double distanceSq, double radiusBlocks) {
        return Double.isFinite(distanceSq)
            && distanceSq >= 0.0
            && Double.isFinite(radiusBlocks)
            && radiusBlocks >= 0.0
            && distanceSq <= radiusBlocks * radiusBlocks;
    }
}
