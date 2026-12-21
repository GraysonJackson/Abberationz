package net.xansidev.ability.orders;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Pure-Java registry tracking active Ghosty orders, per-caster retaliation exceptions,
 * and recent combat events for PROTECT_ME threat resolution.
 */
public final class OrderRegistry {
    public static final long DEFAULT_PROTECT_EVENT_MAX_AGE_TICKS = 200L;

    public record CombatEvent(UUID otherUuid, boolean incomingToCaster, long tick) {
        public CombatEvent {
            Objects.requireNonNull(otherUuid, "otherUuid");
        }
    }

    public enum RejectReason {
        TARGET_OWNED_BY_OTHER
    }

    public record InstallResult(
        boolean installed,
        OrderRecord installedOrder,
        List<OrderRecord> cancelledOrders,
        RejectReason rejectReason
    ) {
        public InstallResult {
            cancelledOrders = cancelledOrders == null ? List.of() : List.copyOf(cancelledOrders);
        }

        public static InstallResult accepted(OrderRecord installedOrder, List<OrderRecord> cancelledOrders) {
            return new InstallResult(true, Objects.requireNonNull(installedOrder, "installedOrder"), cancelledOrders, null);
        }

        public static InstallResult rejected(RejectReason rejectReason) {
            return new InstallResult(false, null, List.of(), Objects.requireNonNull(rejectReason, "rejectReason"));
        }
    }

    private final Map<UUID, List<OrderRecord>> ordersByCaster = new HashMap<>();
    private final Map<UUID, OrderRecord> ordersByTarget = new HashMap<>();
    private final Map<UUID, Set<UUID>> retaliationAllowed = new HashMap<>();
    private final Map<UUID, List<CombatEvent>> combatEventsByCaster = new HashMap<>();
    private long nextRevision = 1L;

    /**
     * Checks whether the caster has at least one non-expired order at {@code currentTick}.
     * Does not remove expired orders so {@link #collectExpired(long)} still returns them
     * for server-side AI cleanup.
     */
    public synchronized boolean hasActiveOrder(UUID casterUuid, long currentTick) {
        if (casterUuid == null) {
            return false;
        }
        List<OrderRecord> orders = ordersByCaster.get(casterUuid);
        if (orders == null || orders.isEmpty()) {
            return false;
        }
        for (OrderRecord order : orders) {
            if (!order.isExpired(currentTick)) {
                return true;
            }
        }
        return false;
    }

    public synchronized List<OrderRecord> activeOrdersFor(UUID casterUuid) {
        if (casterUuid == null) {
            return List.of();
        }
        List<OrderRecord> orders = ordersByCaster.get(casterUuid);
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }
        return List.copyOf(orders);
    }

    public synchronized Optional<OrderRecord> primaryOrderFor(UUID casterUuid) {
        if (casterUuid == null) {
            return Optional.empty();
        }
        List<OrderRecord> orders = ordersByCaster.get(casterUuid);
        if (orders == null || orders.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(orders.get(0));
    }

    public synchronized Optional<OrderRecord> orderByTarget(UUID targetUuid) {
        if (targetUuid == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(ordersByTarget.get(targetUuid));
    }

    public synchronized boolean isOwnedByOtherCaster(UUID targetUuid, UUID casterUuid) {
        if (targetUuid == null) {
            return false;
        }
        OrderRecord existing = ordersByTarget.get(targetUuid);
        return existing != null && !existing.casterUuid().equals(casterUuid);
    }

    public synchronized InstallResult installReplacing(
        UUID casterUuid,
        UUID targetUuid,
        String worldId,
        OrderKind kind,
        long startTick,
        long durationTicks,
        double retreatRadiusBlocks,
        UUID capturedVictimUuid,
        int maxActiveOrdersPerCaster
    ) {
        Objects.requireNonNull(casterUuid, "casterUuid");
        Objects.requireNonNull(targetUuid, "targetUuid");
        Objects.requireNonNull(worldId, "worldId");
        Objects.requireNonNull(kind, "kind");
        if (durationTicks <= 0L) {
            throw new IllegalArgumentException("durationTicks must be > 0: " + durationTicks);
        }
        if (maxActiveOrdersPerCaster < 1) {
            throw new IllegalArgumentException("maxActiveOrdersPerCaster must be >= 1: " + maxActiveOrdersPerCaster);
        }

        // Validate the new order before mutating any registry state.
        long candidateRevision = nextRevision;
        OrderRecord newOrder = new OrderRecord(
            candidateRevision,
            casterUuid,
            targetUuid,
            worldId,
            kind,
            startTick,
            startTick + durationTicks,
            retreatRadiusBlocks,
            capturedVictimUuid
        );

        if (isOwnedByOtherCaster(targetUuid, casterUuid)) {
            return InstallResult.rejected(RejectReason.TARGET_OWNED_BY_OTHER);
        }

        nextRevision = candidateRevision + 1L;

        List<OrderRecord> cancelled = new ArrayList<>();
        List<OrderRecord> casterOrders = ordersByCaster.computeIfAbsent(casterUuid, ignored -> new ArrayList<>());

        // Collect already-expired orders and any existing order on the same target first.
        Iterator<OrderRecord> it = casterOrders.iterator();
        while (it.hasNext()) {
            OrderRecord existing = it.next();
            if (existing.isExpired(startTick) || existing.targetUuid().equals(targetUuid)) {
                it.remove();
                removeFromTargetIndexIfSame(existing);
                cancelled.add(existing);
            }
        }

        // Enforce per-caster cap atomically by evicting oldest active orders.
        while (casterOrders.size() >= maxActiveOrdersPerCaster) {
            OrderRecord oldest = casterOrders.remove(0);
            removeFromTargetIndexIfSame(oldest);
            cancelled.add(oldest);
        }

        casterOrders.add(newOrder);
        ordersByTarget.put(targetUuid, newOrder);

        return InstallResult.accepted(newOrder, cancelled);
    }

    public synchronized List<OrderRecord> releaseAllForCaster(UUID casterUuid) {
        if (casterUuid == null) {
            return List.of();
        }
        List<OrderRecord> removed = ordersByCaster.remove(casterUuid);
        clearCasterTransientState(casterUuid);
        if (removed == null || removed.isEmpty()) {
            return List.of();
        }
        for (OrderRecord order : removed) {
            removeFromTargetIndexIfSame(order);
        }
        return List.copyOf(removed);
    }

    public synchronized Optional<OrderRecord> removeOrder(long revision) {
        if (revision <= 0L) {
            return Optional.empty();
        }
        Iterator<Map.Entry<UUID, OrderRecord>> it = ordersByTarget.entrySet().iterator();
        while (it.hasNext()) {
            OrderRecord order = it.next().getValue();
            if (order.revision() == revision) {
                it.remove();
                removeFromCasterList(order);
                return Optional.of(order);
            }
        }
        return Optional.empty();
    }

    public synchronized boolean isCurrentRevision(UUID targetUuid, long revision) {
        if (targetUuid == null || revision <= 0L) {
            return false;
        }
        OrderRecord current = ordersByTarget.get(targetUuid);
        return current != null && current.revision() == revision;
    }

    public synchronized List<OrderRecord> removeOrdersForTarget(UUID targetUuid) {
        if (targetUuid == null) {
            return List.of();
        }
        removeMobFromRetaliationSets(targetUuid);
        OrderRecord removed = ordersByTarget.remove(targetUuid);
        if (removed == null) {
            return List.of();
        }
        removeFromCasterList(removed);
        return List.of(removed);
    }

    public synchronized List<OrderRecord> collectExpired(long currentTick) {
        List<OrderRecord> expired = new ArrayList<>();
        List<UUID> emptiedCasters = new ArrayList<>();

        Iterator<Map.Entry<UUID, List<OrderRecord>>> casterIt = ordersByCaster.entrySet().iterator();
        while (casterIt.hasNext()) {
            Map.Entry<UUID, List<OrderRecord>> entry = casterIt.next();
            List<OrderRecord> orders = entry.getValue();
            Iterator<OrderRecord> orderIt = orders.iterator();
            while (orderIt.hasNext()) {
                OrderRecord order = orderIt.next();
                if (order.isExpired(currentTick)) {
                    orderIt.remove();
                    removeFromTargetIndexIfSame(order);
                    expired.add(order);
                }
            }
            if (orders.isEmpty()) {
                casterIt.remove();
                emptiedCasters.add(entry.getKey());
            }
        }

        for (UUID casterUuid : emptiedCasters) {
            clearCasterTransientState(casterUuid);
        }

        return expired.isEmpty() ? List.of() : List.copyOf(expired);
    }

    public synchronized void recordDirectHitByCaster(UUID casterUuid, UUID victimUuid, long tick) {
        if (casterUuid == null || victimUuid == null || casterUuid.equals(victimUuid)) {
            return;
        }
        recordCombatEvent(casterUuid, new CombatEvent(victimUuid, false, tick));
        if (hasStoredOrder(casterUuid)) {
            retaliationAllowed.computeIfAbsent(casterUuid, ignored -> new HashSet<>()).add(victimUuid);
        }
    }

    public synchronized void recordIncomingHitOnCaster(UUID casterUuid, UUID attackerUuid, long tick) {
        if (casterUuid == null || attackerUuid == null || casterUuid.equals(attackerUuid)) {
            return;
        }
        recordCombatEvent(casterUuid, new CombatEvent(attackerUuid, true, tick));
    }

    public synchronized Optional<UUID> resolveProtectThreat(UUID casterUuid, long currentTick, long maxAgeTicks) {
        return resolveProtectThreat(casterUuid, currentTick, maxAgeTicks, ignored -> true);
    }

    public synchronized Optional<UUID> resolveProtectThreat(
            UUID casterUuid, long currentTick, long maxAgeTicks, Predicate<UUID> isEligible
    ) {
        List<CombatEvent> events = combatEventsByCaster.get(casterUuid);
        if (events == null || maxAgeTicks < 0L) {
            return Optional.empty();
        }
        events.removeIf(event -> currentTick - event.tick() > maxAgeTicks);
        if (events.isEmpty()) {
            combatEventsByCaster.remove(casterUuid);
        }

        // The newest eligible incoming attacker takes precedence over outgoing hits.
        UUID outgoing = null;
        for (CombatEvent event : events) {
            if (event.tick() > currentTick || !isEligible.test(event.otherUuid())) {
                continue;
            }
            if (event.incomingToCaster()) {
                return Optional.of(event.otherUuid());
            }
            if (outgoing == null) {
                outgoing = event.otherUuid();
            }
        }
        return Optional.ofNullable(outgoing);
    }

    public synchronized boolean isRetaliationAllowed(UUID casterUuid, UUID mobUuid) {
        if (casterUuid == null || mobUuid == null || !hasStoredOrder(casterUuid)) {
            return false;
        }
        Set<UUID> allowed = retaliationAllowed.get(casterUuid);
        return allowed != null && allowed.contains(mobUuid);
    }

    public synchronized boolean shouldSuppressHostileTargeting(
        UUID mobUuid,
        UUID casterUuid,
        double distanceSq,
        double protectionRadiusBlocks,
        long currentTick
    ) {
        if (mobUuid == null || casterUuid == null) {
            return false;
        }
        OrderRecord mobOrder = ordersByTarget.get(mobUuid);
        if (mobOrder != null && mobOrder.casterUuid().equals(casterUuid) && !mobOrder.isExpired(currentTick)) {
            return true;
        }
        return hasActiveOrder(casterUuid, currentTick)
            && OrderTargetSelector.isWithinRadius(distanceSq, protectionRadiusBlocks)
            && !isRetaliationAllowed(casterUuid, mobUuid);
    }

    public synchronized void clearAll() {
        ordersByCaster.clear();
        ordersByTarget.clear();
        retaliationAllowed.clear();
        combatEventsByCaster.clear();
    }

    private boolean hasStoredOrder(UUID casterUuid) {
        List<OrderRecord> orders = ordersByCaster.get(casterUuid);
        return orders != null && !orders.isEmpty();
    }

    private void removeFromTargetIndexIfSame(OrderRecord order) {
        OrderRecord indexed = ordersByTarget.get(order.targetUuid());
        if (indexed == order) {
            ordersByTarget.remove(order.targetUuid());
        }
    }

    private void removeFromCasterList(OrderRecord order) {
        UUID casterUuid = order.casterUuid();
        List<OrderRecord> orders = ordersByCaster.get(casterUuid);
        if (orders == null) {
            return;
        }
        orders.remove(order);
        if (orders.isEmpty()) {
            ordersByCaster.remove(casterUuid);
            clearCasterTransientState(casterUuid);
        }
    }

    private void clearCasterTransientState(UUID casterUuid) {
        retaliationAllowed.remove(casterUuid);
        combatEventsByCaster.remove(casterUuid);
    }

    private void removeMobFromRetaliationSets(UUID mobUuid) {
        Iterator<Map.Entry<UUID, Set<UUID>>> it = retaliationAllowed.entrySet().iterator();
        while (it.hasNext()) {
            Set<UUID> allowed = it.next().getValue();
            allowed.remove(mobUuid);
            if (allowed.isEmpty()) {
                it.remove();
            }
        }
    }

    private void recordCombatEvent(UUID casterUuid, CombatEvent event) {
        List<CombatEvent> events = combatEventsByCaster.computeIfAbsent(casterUuid, ignored -> new ArrayList<>());
        events.removeIf(previous -> event.tick() - previous.tick() > DEFAULT_PROTECT_EVENT_MAX_AGE_TICKS
                || (previous.incomingToCaster() == event.incomingToCaster()
                && previous.otherUuid().equals(event.otherUuid())));
        events.add(0, event);
    }
}
