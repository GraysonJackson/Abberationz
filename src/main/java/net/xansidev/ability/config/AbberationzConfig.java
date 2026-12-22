package net.xansidev.ability.config;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.mermaid.MermaidStyleConfig;

public record AbberationzConfig(
    int configVersion,
    boolean enabled,
    RoleBindings roles,
    MermaidConfig mermaid,
    OrdersConfig orders,
    ShriekConfig shriek,
    FireballConfig fireball,
    IgnitionBurstConfig ignitionBurst
) {
    public static final int CURRENT_CONFIG_VERSION = 1;

    public AbberationzConfig {
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(mermaid, "mermaid");
        Objects.requireNonNull(orders, "orders");
        Objects.requireNonNull(shriek, "shriek");
        Objects.requireNonNull(fireball, "fireball");
        Objects.requireNonNull(ignitionBurst, "ignitionBurst");
    }

    public Set<AbilityPermission> permissionsFor(UUID playerUuid) {
        if (!enabled || playerUuid == null) {
            return Set.of();
        }
        return roles.permissionsFor(playerUuid);
    }

    public int cooldownTicksFor(AbilityAction action) {
        Objects.requireNonNull(action, "action");
        return switch (action) {
            case ORDER_MOVE_AWAY, ORDER_FOLLOW_ME, ORDER_PROTECT_ME, ORDER_ATTACK -> orders.cooldownTicks();
            case ORDER_RELEASE -> 0;
            case GHOSTY_SHRIEK -> shriek.cooldownTicks();
            case BAAASHI_FIREBALL -> fireball.cooldownTicks();
            case BAAASHI_IGNITION_BURST -> ignitionBurst.cooldownTicks();
        };
    }

    public static AbberationzConfig defaults() {
        return new AbberationzConfig(
            CURRENT_CONFIG_VERSION,
            true,
            RoleBindings.empty(),
            MermaidConfig.defaults(),
            OrdersConfig.defaults(),
            ShriekConfig.defaults(),
            FireballConfig.defaults(),
            IgnitionBurstConfig.defaults()
        );
    }

    public static AbberationzConfig disabled() {
        return new AbberationzConfig(
            CURRENT_CONFIG_VERSION,
            false,
            RoleBindings.empty(),
            MermaidConfig.defaults(),
            OrdersConfig.defaults(),
            ShriekConfig.defaults(),
            FireballConfig.defaults(),
            IgnitionBurstConfig.defaults()
        );
    }

    public record RoleBindings(Set<UUID> tado, Set<UUID> ghosty, Set<UUID> baaashi) {
        public RoleBindings {
            tado = copyImmutable(tado, "tado");
            ghosty = copyImmutable(ghosty, "ghosty");
            baaashi = copyImmutable(baaashi, "baaashi");
        }

        private static Set<UUID> copyImmutable(Set<UUID> source, String name) {
            Objects.requireNonNull(source, name);
            if (source.isEmpty()) {
                return Set.of();
            }
            LinkedHashSet<UUID> copy = new LinkedHashSet<>(source.size());
            for (UUID uuid : source) {
                copy.add(Objects.requireNonNull(uuid, name + " element"));
            }
            return Collections.unmodifiableSet(copy);
        }

        public static RoleBindings empty() {
            return new RoleBindings(Set.of(), Set.of(), Set.of());
        }

        public Set<UUID> members(String role) {
            return switch (role) {
                case "tado" -> tado;
                case "ghosty" -> ghosty;
                case "baaashi" -> baaashi;
                default -> throw new IllegalArgumentException("Unknown role " + role);
            };
        }

        public Set<AbilityPermission> permissionsFor(UUID playerUuid) {
            if (playerUuid == null) {
                return Set.of();
            }
            EnumSet<AbilityPermission> permissions = EnumSet.noneOf(AbilityPermission.class);
            if (tado.contains(playerUuid)) {
                permissions.add(AbilityPermission.MERMAID);
            }
            if (ghosty.contains(playerUuid)) {
                permissions.add(AbilityPermission.MERMAID);
                permissions.add(AbilityPermission.GHOSTY_ORDERS);
                permissions.add(AbilityPermission.GHOSTY_SHRIEK);
            }
            if (baaashi.contains(playerUuid)) {
                permissions.add(AbilityPermission.BAAASHI_FIRE);
            }
            return permissions.isEmpty() ? Set.of() : Collections.unmodifiableSet(permissions);
        }
    }

    public record MermaidConfig(
        boolean allowRainActivation,
        int dryOutTicks,
        Map<UUID, MermaidStyleConfig> styles,
        boolean waterSpeedBoost
    ) {
        public MermaidConfig {
            if (dryOutTicks < 0) {
                throw new IllegalArgumentException("dryOutTicks must be >= 0: " + dryOutTicks);
            }
            styles = copyStylesImmutable(styles);
        }

        public MermaidConfig(boolean allowRainActivation, int dryOutTicks, Map<UUID, MermaidStyleConfig> styles) {
            this(allowRainActivation, dryOutTicks, styles, true);
        }

        public MermaidConfig(boolean allowRainActivation) {
            this(allowRainActivation, 0, Map.of(), true);
        }

        public static MermaidConfig defaults() {
            return new MermaidConfig(false, 0, Map.of(), true);
        }

        public MermaidStyleConfig styleFor(UUID playerUuid) {
            if (playerUuid == null) {
                return MermaidStyleConfig.DEFAULT;
            }
            return styles.getOrDefault(playerUuid, MermaidStyleConfig.DEFAULT);
        }

        private static Map<UUID, MermaidStyleConfig> copyStylesImmutable(Map<UUID, MermaidStyleConfig> source) {
            Objects.requireNonNull(source, "styles");
            if (source.isEmpty()) {
                return Map.of();
            }
            LinkedHashMap<UUID, MermaidStyleConfig> copy = new LinkedHashMap<>(source.size());
            for (Map.Entry<UUID, MermaidStyleConfig> entry : source.entrySet()) {
                UUID uuid = Objects.requireNonNull(entry.getKey(), "styles key");
                MermaidStyleConfig style = Objects.requireNonNull(entry.getValue(), "styles value");
                copy.put(uuid, style);
            }
            return Collections.unmodifiableMap(copy);
        }
    }

    public record OrdersConfig(
        int cooldownTicks,
        double rangeBlocks,
        int moveAwayTimeoutTicks,
        int followDurationTicks,
        int protectDurationTicks,
        int attackTimeoutTicks,
        int attackNoProgressGraceTicks,
        double attackVictimRadiusBlocks,
        double protectionRadiusBlocks,
        int maxActiveOrdersPerCaster
    ) {
        public static OrdersConfig defaults() {
            return new OrdersConfig(40, 6.0, 400, 1200, 1200, 1200, 100, 5.0, 6.0, 1);
        }
    }

    public record ShriekConfig(int cooldownTicks, double rangeBlocks, double damage) {
        public static ShriekConfig defaults() {
            return new ShriekConfig(160, 10.0, 8.0);
        }
    }

    public record FireballConfig(int cooldownTicks, double damage, int burnTicks, int lifetimeTicks) {
        public static FireballConfig defaults() {
            return new FireballConfig(160, 4.0, 80, 100);
        }
    }

    public record IgnitionBurstConfig(int cooldownTicks, double radiusBlocks, int burnTicks, double damage) {
        public static IgnitionBurstConfig defaults() {
            return new IgnitionBurstConfig(200, 4.0, 80, 0.0);
        }
    }
}
