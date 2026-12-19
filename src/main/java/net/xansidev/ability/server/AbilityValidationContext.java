package net.xansidev.ability.server;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.xansidev.ability.AbilityPermission;

public record AbilityValidationContext(
    int protocolVersion,
    boolean configValid,
    int actionWireId,
    Set<AbilityPermission> casterPermissions,
    boolean casterAlive,
    boolean casterSpectator,
    String casterWorldId,
    long serverTick,
    int requestId,
    TargetSnapshot target,
    double maxRangeBlocks
) {
    public AbilityValidationContext {
        casterPermissions = casterPermissions == null || casterPermissions.isEmpty()
            ? Set.of()
            : Collections.unmodifiableSet(EnumSet.copyOf(casterPermissions));
    }

    public record TargetSnapshot(
        UUID expectedUuid,
        UUID actualUuid,
        int entityId,
        boolean exists,
        boolean living,
        boolean alive,
        boolean spectator,
        String worldId,
        double distanceSq,
        boolean selfTarget,
        boolean allowedByPolicy,
        boolean hasLineOfSight,
        boolean clientCompatible
    ) {
    }
}
