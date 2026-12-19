package net.xansidev.ability;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public enum AbilityPermission {
    MERMAID("mermaid", 1 << 0),
    GHOSTY_ORDERS("ghostyOrders", 1 << 1),
    GHOSTY_SHRIEK("ghostyShriek", 1 << 2),
    BAAASHI_FIRE("baaashiFire", 1 << 3);

    private static final Map<String, AbilityPermission> BY_ID;

    static {
        Map<String, AbilityPermission> byId = new HashMap<>();
        for (AbilityPermission permission : values()) {
            if (byId.put(permission.id, permission) != null) {
                throw new IllegalStateException("Duplicate AbilityPermission id: " + permission.id);
            }
        }
        BY_ID = Collections.unmodifiableMap(byId);
    }

    private final String id;
    private final int flag;
    private final String translationKey;

    AbilityPermission(String id, int flag) {
        this.id = id;
        this.flag = flag;
        this.translationKey = "abberationz.ability.permission." + id;
    }

    public String id() {
        return id;
    }

    public int flag() {
        return flag;
    }

    public String translationKey() {
        return translationKey;
    }

    public static Optional<AbilityPermission> fromId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(id));
    }

    public static int toMask(Set<AbilityPermission> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return 0;
        }
        int mask = 0;
        for (AbilityPermission permission : permissions) {
            if (permission != null) {
                mask |= permission.flag;
            }
        }
        return mask;
    }

    public static Set<AbilityPermission> fromMask(int mask) {
        if (mask == 0) {
            return Set.of();
        }
        EnumSet<AbilityPermission> result = EnumSet.noneOf(AbilityPermission.class);
        for (AbilityPermission permission : values()) {
            if ((mask & permission.flag) != 0) {
                result.add(permission);
            }
        }
        return result.isEmpty() ? Set.of() : Collections.unmodifiableSet(result);
    }
}
