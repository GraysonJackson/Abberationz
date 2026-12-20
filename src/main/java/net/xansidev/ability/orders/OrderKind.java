package net.xansidev.ability.orders;

import java.util.Optional;
import net.xansidev.ability.AbilityAction;

public enum OrderKind {
    MOVE_AWAY(AbilityAction.ORDER_MOVE_AWAY),
    FOLLOW_ME(AbilityAction.ORDER_FOLLOW_ME),
    PROTECT_ME(AbilityAction.ORDER_PROTECT_ME),
    ATTACK(AbilityAction.ORDER_ATTACK);

    private final AbilityAction action;

    OrderKind(AbilityAction action) {
        this.action = action;
    }

    public AbilityAction toAction() {
        return action;
    }

    public static Optional<OrderKind> fromAction(AbilityAction action) {
        if (action == null) {
            return Optional.empty();
        }
        return switch (action) {
            case ORDER_MOVE_AWAY -> Optional.of(MOVE_AWAY);
            case ORDER_FOLLOW_ME -> Optional.of(FOLLOW_ME);
            case ORDER_PROTECT_ME -> Optional.of(PROTECT_ME);
            case ORDER_ATTACK -> Optional.of(ATTACK);
            default -> Optional.empty();
        };
    }
}
