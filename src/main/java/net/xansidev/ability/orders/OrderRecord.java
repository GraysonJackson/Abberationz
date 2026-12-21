package net.xansidev.ability.orders;

import java.util.Objects;
import java.util.UUID;

/**
 * Mutable, server-thread-confined instance of an active Ghosty order.
 * Identity fields are immutable for the lifetime of the order revision.
 */
public final class OrderRecord {
    private final long revision;
    private final UUID casterUuid;
    private final UUID targetUuid;
    private final String worldId;
    private final OrderKind kind;
    private final long startTick;
    private final long expiresAtTick;
    private final double retreatRadiusBlocks;
    private final UUID capturedVictimUuid;

    private double lastDistanceSq;
    private long lastProgressTick;
    private long lastRepathTick;
    private long stuckSinceTick;
    private long lastTeleportTick;
    private long lastAttackTick;
    private long noApproachSinceTick;
    private UUID activeProtectThreatUuid;

    public OrderRecord(
        long revision,
        UUID casterUuid,
        UUID targetUuid,
        String worldId,
        OrderKind kind,
        long startTick,
        long expiresAtTick,
        double retreatRadiusBlocks,
        UUID capturedVictimUuid
    ) {
        if (revision <= 0L) {
            throw new IllegalArgumentException("revision must be > 0: " + revision);
        }
        this.revision = revision;
        this.casterUuid = Objects.requireNonNull(casterUuid, "casterUuid");
        this.targetUuid = Objects.requireNonNull(targetUuid, "targetUuid");
        this.worldId = Objects.requireNonNull(worldId, "worldId");
        this.kind = Objects.requireNonNull(kind, "kind");
        if (expiresAtTick < startTick) {
            throw new IllegalArgumentException(
                "expiresAtTick (" + expiresAtTick + ") must be >= startTick (" + startTick + ")"
            );
        }
        this.startTick = startTick;
        this.expiresAtTick = expiresAtTick;

        if (kind == OrderKind.MOVE_AWAY) {
            if (
                !Double.isFinite(retreatRadiusBlocks)
                || retreatRadiusBlocks < OrderTargetSelector.MIN_RETREAT_RADIUS_BLOCKS
                || retreatRadiusBlocks > OrderTargetSelector.MAX_RETREAT_RADIUS_BLOCKS
            ) {
                throw new IllegalArgumentException(
                    "retreatRadiusBlocks for MOVE_AWAY must be in [15.0, 20.0]: " + retreatRadiusBlocks
                );
            }
            this.retreatRadiusBlocks = retreatRadiusBlocks;
        } else {
            this.retreatRadiusBlocks = 0.0;
        }

        if (kind == OrderKind.ATTACK) {
            this.capturedVictimUuid = Objects.requireNonNull(capturedVictimUuid, "capturedVictimUuid");
        } else {
            this.capturedVictimUuid = null;
        }

        this.lastDistanceSq = Double.POSITIVE_INFINITY;
        this.lastProgressTick = startTick;
        this.lastRepathTick = -1L;
        this.stuckSinceTick = -1L;
        this.lastTeleportTick = -1L;
        this.lastAttackTick = -1L;
        this.noApproachSinceTick = -1L;
        this.activeProtectThreatUuid = null;
    }

    public long revision() {
        return revision;
    }

    public UUID casterUuid() {
        return casterUuid;
    }

    public UUID targetUuid() {
        return targetUuid;
    }

    public String worldId() {
        return worldId;
    }

    public OrderKind kind() {
        return kind;
    }

    public long startTick() {
        return startTick;
    }

    public long expiresAtTick() {
        return expiresAtTick;
    }

    public double retreatRadiusBlocks() {
        return retreatRadiusBlocks;
    }

    public UUID capturedVictimUuid() {
        return capturedVictimUuid;
    }

    public boolean isExpired(long currentTick) {
        return currentTick >= expiresAtTick;
    }

    public double lastDistanceSq() {
        return lastDistanceSq;
    }

    public void setLastDistanceSq(double lastDistanceSq) {
        this.lastDistanceSq = lastDistanceSq;
    }

    public long lastProgressTick() {
        return lastProgressTick;
    }

    public void setLastProgressTick(long lastProgressTick) {
        this.lastProgressTick = lastProgressTick;
    }

    public long lastRepathTick() {
        return lastRepathTick;
    }

    public void setLastRepathTick(long lastRepathTick) {
        this.lastRepathTick = lastRepathTick;
    }

    public long stuckSinceTick() {
        return stuckSinceTick;
    }

    public void setStuckSinceTick(long stuckSinceTick) {
        this.stuckSinceTick = stuckSinceTick;
    }

    public long lastTeleportTick() {
        return lastTeleportTick;
    }

    public void setLastTeleportTick(long lastTeleportTick) {
        this.lastTeleportTick = lastTeleportTick;
    }

    public long lastAttackTick() {
        return lastAttackTick;
    }

    public void setLastAttackTick(long lastAttackTick) {
        this.lastAttackTick = lastAttackTick;
    }

    public long noApproachSinceTick() {
        return noApproachSinceTick;
    }

    public void setNoApproachSinceTick(long noApproachSinceTick) {
        this.noApproachSinceTick = noApproachSinceTick;
    }

    public boolean attackApproachExpired(boolean progressed, long tick, long graceTicks) {
        if (progressed) {
            noApproachSinceTick = -1L;
            return false;
        }
        if (noApproachSinceTick < 0L) {
            noApproachSinceTick = tick;
        }
        return tick - noApproachSinceTick >= graceTicks;
    }

    public UUID activeProtectThreatUuid() {
        return activeProtectThreatUuid;
    }

    public void setActiveProtectThreatUuid(UUID activeProtectThreatUuid) {
        this.activeProtectThreatUuid = activeProtectThreatUuid;
    }
}
