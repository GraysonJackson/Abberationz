package net.xansidev.ability.client;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;

public final class ClientAbilityState {
    private static final AtomicReference<Snapshot> SNAPSHOT = new AtomicReference<>();
    private static final AtomicReference<LastResult> LAST_RESULT = new AtomicReference<>();

    private ClientAbilityState() {
    }

    public record Snapshot(
            int protocolVersion,
            int permissionMask,
            boolean configValid,
            int ordersCooldownTicks,
            int shriekCooldownTicks,
            int fireballCooldownTicks,
            int burstCooldownTicks,
            double ordersRangeBlocks,
            Set<AbilityPermission> permissions
    ) {
        public Snapshot {
            permissions = permissions == null || permissions.isEmpty()
                    ? Set.of()
                    : Collections.unmodifiableSet(EnumSet.copyOf(permissions));
        }

        public static Snapshot fromWire(
                int protocolVersion,
                int permissionMask,
                boolean configValid,
                int ordersCooldownTicks,
                int shriekCooldownTicks,
                int fireballCooldownTicks,
                int burstCooldownTicks,
                double ordersRangeBlocks
        ) {
            return new Snapshot(
                    protocolVersion,
                    permissionMask,
                    configValid,
                    ordersCooldownTicks,
                    shriekCooldownTicks,
                    fireballCooldownTicks,
                    burstCooldownTicks,
                    ordersRangeBlocks,
                    AbilityPermission.fromMask(permissionMask)
            );
        }
    }

    public record LastResult(
            int protocolVersion,
            int actionWireId,
            int resultWireId,
            int requestId,
            boolean accepted,
            int cooldownRemainingTicks
    ) {
    }

    public static void setSnapshot(Snapshot snapshot) {
        SNAPSHOT.set(snapshot);
    }

    public static Optional<Snapshot> snapshot() {
        return Optional.ofNullable(SNAPSHOT.get());
    }

    public static void setLastResult(LastResult lastResult) {
        LAST_RESULT.set(lastResult);
    }

    public static Optional<LastResult> lastResult() {
        return Optional.ofNullable(LAST_RESULT.get());
    }

    public static boolean hasPermission(AbilityPermission permission) {
        if (permission == null) {
            return false;
        }
        Snapshot current = SNAPSHOT.get();
        return current != null && current.protocolVersion() == AbilityProtocol.PROTOCOL_VERSION
                && current.configValid() && current.permissions().contains(permission);
    }

    public static void clear() {
        SNAPSHOT.set(null);
        LAST_RESULT.set(null);
    }
}
