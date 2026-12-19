package net.xansidev.ability;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public enum AbilityAction {
    ORDER_MOVE_AWAY("order_move_away", 1, AbilityPermission.GHOSTY_ORDERS, true, false, "orders"),
    ORDER_FOLLOW_ME("order_follow_me", 2, AbilityPermission.GHOSTY_ORDERS, true, false, "orders"),
    ORDER_PROTECT_ME("order_protect_me", 3, AbilityPermission.GHOSTY_ORDERS, true, false, "orders"),
    ORDER_ATTACK("order_attack", 4, AbilityPermission.GHOSTY_ORDERS, true, false, "orders"),
    ORDER_RELEASE("order_release", 5, AbilityPermission.GHOSTY_ORDERS, false, true, "orders"),
    GHOSTY_SHRIEK("ghosty_shriek", 10, AbilityPermission.GHOSTY_SHRIEK, false, false, "shriek"),
    BAAASHI_FIREBALL("baaashi_fireball", 20, AbilityPermission.BAAASHI_FIRE, false, false, "fireball"),
    BAAASHI_IGNITION_BURST("baaashi_ignition_burst", 21, AbilityPermission.BAAASHI_FIRE, false, false, "ignition_burst");

    private static final Map<Integer, AbilityAction> BY_WIRE_ID;
    private static final Map<String, AbilityAction> BY_ID;

    static {
        Map<Integer, AbilityAction> byWireId = new HashMap<>();
        Map<String, AbilityAction> byId = new HashMap<>();
        for (AbilityAction action : values()) {
            if (byWireId.put(action.wireId, action) != null) {
                throw new IllegalStateException("Duplicate AbilityAction wireId: " + action.wireId);
            }
            if (byId.put(action.id, action) != null) {
                throw new IllegalStateException("Duplicate AbilityAction id: " + action.id);
            }
        }
        BY_WIRE_ID = Collections.unmodifiableMap(byWireId);
        BY_ID = Collections.unmodifiableMap(byId);
    }

    private final String id;
    private final int wireId;
    private final AbilityPermission requiredPermission;
    private final boolean requiresTarget;
    private final boolean ignoresCooldown;
    private final String cooldownBucket;
    private final String translationKey;

    AbilityAction(
        String id,
        int wireId,
        AbilityPermission requiredPermission,
        boolean requiresTarget,
        boolean ignoresCooldown,
        String cooldownBucket
    ) {
        this.id = id;
        this.wireId = wireId;
        this.requiredPermission = requiredPermission;
        this.requiresTarget = requiresTarget;
        this.ignoresCooldown = ignoresCooldown;
        this.cooldownBucket = cooldownBucket;
        this.translationKey = "abberationz.ability.action." + id;
    }

    public String id() {
        return id;
    }

    public int wireId() {
        return wireId;
    }

    public AbilityPermission requiredPermission() {
        return requiredPermission;
    }

    public boolean requiresTarget() {
        return requiresTarget;
    }

    public boolean ignoresCooldown() {
        return ignoresCooldown;
    }

    public String cooldownBucket() {
        return cooldownBucket;
    }

    public String translationKey() {
        return translationKey;
    }

    public static Optional<AbilityAction> fromWireId(int wireId) {
        return Optional.ofNullable(BY_WIRE_ID.get(wireId));
    }

    public static Optional<AbilityAction> fromId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(id));
    }
}
