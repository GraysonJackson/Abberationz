package net.xansidev.ability.orders.client;

import java.util.concurrent.atomic.AtomicReference;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.orders.GhostyOrderStatusPayload;

public final class ClientGhostyOrderState {
    private static final AtomicReference<Status> STATUS = new AtomicReference<>(Status.NONE);

    private ClientGhostyOrderState() {
    }

    public record Status(
            boolean hasActiveOrder,
            int targetEntityId,
            int orderActionWireId,
            int remainingTicks
    ) {
        public static final Status NONE = new Status(false, AbilityProtocol.NO_ENTITY_ID, 0, 0);
    }

    public static void update(GhostyOrderStatusPayload payload) {
        if (payload == null) {
            return;
        }
        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            Abberationz.LOGGER.warn(
                    "Ignored Ghosty order status payload: protocol mismatch (got {}, expected {})",
                    payload.protocolVersion(),
                    AbilityProtocol.PROTOCOL_VERSION
            );
            return;
        }
        if (!payload.hasActiveOrder()) {
            STATUS.set(Status.NONE);
            return;
        }
        STATUS.set(new Status(
                true,
                payload.targetEntityId(),
                payload.orderActionWireId(),
                Math.max(0, payload.remainingTicks())
        ));
    }

    public static Status get() {
        return STATUS.get();
    }

    public static boolean hasActiveOrder() {
        return STATUS.get().hasActiveOrder();
    }

    public static void clear() {
        STATUS.set(Status.NONE);
    }
}
