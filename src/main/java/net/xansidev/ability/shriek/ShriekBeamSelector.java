package net.xansidev.ability.shriek;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure-Java wall-penetrating beam target selector for Shriek.
 * Selects strictly the single closest eligible target whose expanded AABB intersects
 * the beam segment {@code [origin, origin + normalize(lookDirection) * maxRangeBlocks]}.
 */
public final class ShriekBeamSelector {

    private ShriekBeamSelector() {
    }

    public record Vec3(double x, double y, double z) {
        public boolean isFinite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }

        public double lengthSquared() {
            return x * x + y * y + z * z;
        }

        public double length() {
            return Math.sqrt(lengthSquared());
        }

        public double dot(Vec3 other) {
            return x * other.x + y * other.y + z * other.z;
        }

        public Vec3 normalize() {
            double len = length();
            if (len == 0.0 || !Double.isFinite(len)) {
                return new Vec3(0.0, 0.0, 0.0);
            }
            return new Vec3(x / len, y / len, z / len);
        }
    }

    public record Aabb(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public boolean isValid() {
            return Double.isFinite(minX) && Double.isFinite(minY) && Double.isFinite(minZ)
                    && Double.isFinite(maxX) && Double.isFinite(maxY) && Double.isFinite(maxZ)
                    && minX <= maxX && minY <= maxY && minZ <= maxZ;
        }

        public Aabb expand(double margin) {
            return new Aabb(
                    minX - margin,
                    minY - margin,
                    minZ - margin,
                    maxX + margin,
                    maxY + margin,
                    maxZ + margin
            );
        }

        /**
         * Slab-method ray segment intersection test against {@code [start, end]}.
         *
         * @return hit parameter {@code t} in {@code [0.0, 1.0]}, or empty if no intersection
         */
        public Optional<Double> raycast(Vec3 start, Vec3 end) {
            if (start == null || end == null || !start.isFinite() || !end.isFinite() || !isValid()) {
                return Optional.empty();
            }

            double tMin = 0.0;
            double tMax = 1.0;

            double[] slab = updateSlab(start.x(), end.x() - start.x(), minX, maxX, tMin, tMax);
            if (slab == null) {
                return Optional.empty();
            }
            tMin = slab[0];
            tMax = slab[1];

            slab = updateSlab(start.y(), end.y() - start.y(), minY, maxY, tMin, tMax);
            if (slab == null) {
                return Optional.empty();
            }
            tMin = slab[0];
            tMax = slab[1];

            slab = updateSlab(start.z(), end.z() - start.z(), minZ, maxZ, tMin, tMax);
            if (slab == null) {
                return Optional.empty();
            }
            tMin = slab[0];

            return Optional.of(tMin);
        }

        private static double[] updateSlab(
                double start,
                double delta,
                double minBound,
                double maxBound,
                double tMin,
                double tMax
        ) {
            if (delta == 0.0) {
                if (start < minBound || start > maxBound) {
                    return null;
                }
                return new double[]{tMin, tMax};
            }

            double t1 = (minBound - start) / delta;
            double t2 = (maxBound - start) / delta;
            if (t1 > t2) {
                double tmp = t1;
                t1 = t2;
                t2 = tmp;
            }

            double nextMin = Math.max(tMin, t1);
            double nextMax = Math.min(tMax, t2);
            if (nextMin > nextMax) {
                return null;
            }
            return new double[]{nextMin, nextMax};
        }
    }

    public record BeamTarget(UUID uuid, Aabb bounds, boolean eligible) {
    }

    public record BeamHit(UUID targetUuid, double distance, Vec3 hitPoint) {
    }

    /**
     * Selects the single closest eligible target intersected by the beam, ignoring blocks completely.
     * Ties in exact hit distance are broken deterministically by {@link UUID#compareTo(UUID)}.
     */
    public static Optional<BeamHit> selectClosestHit(
            Vec3 origin,
            Vec3 lookDirection,
            double maxRangeBlocks,
            double hitWidth,
            List<BeamTarget> candidates
    ) {
        if (origin == null || lookDirection == null || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        if (!origin.isFinite() || !lookDirection.isFinite()) {
            return Optional.empty();
        }
        if (!Double.isFinite(maxRangeBlocks) || maxRangeBlocks <= 0.0) {
            return Optional.empty();
        }
        if (!Double.isFinite(hitWidth) || hitWidth < 0.0) {
            return Optional.empty();
        }

        double dirLen = lookDirection.length();
        if (dirLen == 0.0 || !Double.isFinite(dirLen)) {
            return Optional.empty();
        }

        Vec3 dir = lookDirection.normalize();
        if (!dir.isFinite()) {
            return Optional.empty();
        }

        Vec3 end = new Vec3(
                origin.x() + dir.x() * maxRangeBlocks,
                origin.y() + dir.y() * maxRangeBlocks,
                origin.z() + dir.z() * maxRangeBlocks
        );
        if (!end.isFinite()) {
            return Optional.empty();
        }

        BeamHit best = null;
        for (BeamTarget target : candidates) {
            if (target == null || !target.eligible() || target.uuid() == null || target.bounds() == null) {
                continue;
            }
            if (!target.bounds().isValid()) {
                continue;
            }

            Aabb expanded = hitWidth == 0.0 ? target.bounds() : target.bounds().expand(hitWidth);
            Optional<Double> hitT = expanded.raycast(origin, end);
            if (hitT.isEmpty()) {
                continue;
            }

            double t = hitT.get();
            double distance = t * maxRangeBlocks;
            if (!Double.isFinite(distance) || distance > maxRangeBlocks) {
                continue;
            }

            if (best == null
                    || distance < best.distance()
                    || (distance == best.distance() && target.uuid().compareTo(best.targetUuid()) < 0)) {
                Vec3 hitPoint = new Vec3(
                        origin.x() + dir.x() * distance,
                        origin.y() + dir.y() * distance,
                        origin.z() + dir.z() * distance
                );
                best = new BeamHit(target.uuid(), distance, hitPoint);
            }
        }

        return Optional.ofNullable(best);
    }
}
