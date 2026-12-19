package net.xansidev.ability.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.xansidev.ability.AbilityAction;

public final class AbilitySessionState {
    private final Map<UUID, SelectedTarget> selections = new HashMap<>();
    private final Map<UUID, Map<String, Long>> cooldownDeadlines = new HashMap<>();
    private final Map<UUID, Integer> lastRequestIds = new HashMap<>();

    public record SelectedTarget(int entityId, UUID uuid, long expiresAtTick) {
        public SelectedTarget {
            Objects.requireNonNull(uuid, "uuid");
        }
    }

    public synchronized void setSelection(
        UUID casterUuid,
        int entityId,
        UUID targetUuid,
        long serverTick,
        int ttlTicks
    ) {
        Objects.requireNonNull(casterUuid, "casterUuid");
        Objects.requireNonNull(targetUuid, "targetUuid");
        if (ttlTicks <= 0) {
            selections.remove(casterUuid);
            return;
        }
        selections.put(casterUuid, new SelectedTarget(entityId, targetUuid, serverTick + ttlTicks));
    }

    public synchronized Optional<SelectedTarget> getSelection(UUID casterUuid, long serverTick) {
        if (casterUuid == null) {
            return Optional.empty();
        }
        SelectedTarget selected = selections.get(casterUuid);
        if (selected == null) {
            return Optional.empty();
        }
        if (serverTick >= selected.expiresAtTick()) {
            selections.remove(casterUuid);
            return Optional.empty();
        }
        return Optional.of(selected);
    }

    public synchronized void clearSelection(UUID casterUuid) {
        if (casterUuid != null) {
            selections.remove(casterUuid);
        }
    }

    public synchronized long remainingCooldownTicks(UUID casterUuid, AbilityAction action, long serverTick) {
        if (casterUuid == null || action == null || action.ignoresCooldown()) {
            return 0L;
        }
        Map<String, Long> buckets = cooldownDeadlines.get(casterUuid);
        if (buckets == null) {
            return 0L;
        }
        String bucket = action.cooldownBucket();
        Long deadline = buckets.get(bucket);
        if (deadline == null) {
            return 0L;
        }
        if (deadline <= serverTick) {
            buckets.remove(bucket);
            if (buckets.isEmpty()) {
                cooldownDeadlines.remove(casterUuid);
            }
            return 0L;
        }
        return deadline - serverTick;
    }

    public synchronized void startCooldown(
        UUID casterUuid,
        AbilityAction action,
        long serverTick,
        int cooldownTicks
    ) {
        Objects.requireNonNull(casterUuid, "casterUuid");
        Objects.requireNonNull(action, "action");
        if (action.ignoresCooldown() || cooldownTicks <= 0) {
            return;
        }
        cooldownDeadlines
            .computeIfAbsent(casterUuid, ignored -> new HashMap<>())
            .put(action.cooldownBucket(), serverTick + cooldownTicks);
    }

    public synchronized boolean isDuplicateRequest(UUID casterUuid, int requestId) {
        if (casterUuid == null || requestId <= 0) {
            return false;
        }
        Integer lastId = lastRequestIds.get(casterUuid);
        return lastId != null && lastId == requestId;
    }

    public synchronized void recordRequest(UUID casterUuid, int requestId) {
        Objects.requireNonNull(casterUuid, "casterUuid");
        if (requestId > 0) {
            lastRequestIds.put(casterUuid, requestId);
        }
    }

    public synchronized void clearTransient(UUID casterUuid) {
        if (casterUuid == null) {
            return;
        }
        selections.remove(casterUuid);
        lastRequestIds.remove(casterUuid);
    }

    public synchronized void clearPlayer(UUID casterUuid) {
        clearTransient(casterUuid);
    }

    public synchronized void clearPlayerOnDisconnect(UUID casterUuid) {
        clearTransient(casterUuid);
    }

    public synchronized void pruneExpiredCooldowns(long serverTick) {
        Iterator<Map.Entry<UUID, Map<String, Long>>> playerIt = cooldownDeadlines.entrySet().iterator();
        while (playerIt.hasNext()) {
            Map<String, Long> buckets = playerIt.next().getValue();
            buckets.values().removeIf(deadline -> deadline <= serverTick);
            if (buckets.isEmpty()) {
                playerIt.remove();
            }
        }
    }

    public synchronized void clearAll() {
        selections.clear();
        cooldownDeadlines.clear();
        lastRequestIds.clear();
    }
}
