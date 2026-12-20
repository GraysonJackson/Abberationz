package net.xansidev.ability.compulsion.client;

import java.util.concurrent.atomic.AtomicReference;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.compulsion.PlayerCompulsionPayload;

public final class ClientCompulsionState {
    private static final AtomicReference<State> STATE = new AtomicReference<>(State.NONE);

    private ClientCompulsionState() {
    }

    public record State(
            long revision,
            boolean active,
            int orderActionWireId,
            String sourceName,
            int remainingTicks,
            boolean hasWaypoint,
            double waypointX,
            double waypointY,
            double waypointZ,
            boolean allowJump,
            boolean automatedRangedUse
    ) {
        public static final State NONE = new State(0L, false, 0, "", 0, false, 0.0, 0.0, 0.0, false, false);

        public State {
            sourceName = sourceName == null ? "" : sourceName;
            remainingTicks = Math.max(0, remainingTicks);
            if (!Double.isFinite(waypointX) || !Double.isFinite(waypointY) || !Double.isFinite(waypointZ)) {
                hasWaypoint = false;
                waypointX = 0.0;
                waypointY = 0.0;
                waypointZ = 0.0;
            }
        }
    }

    public static void update(PlayerCompulsionPayload payload) {
        if (payload == null) {
            return;
        }
        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            Abberationz.LOGGER.warn(
                    "Ignored player compulsion payload: protocol mismatch (got {}, expected {})",
                    payload.protocolVersion(),
                    AbilityProtocol.PROTOCOL_VERSION
            );
            return;
        }

        State current = STATE.get();
        if (current.active() && !payload.active() && payload.revision() < current.revision()) {
            return;
        }
        if (current.active() && payload.active() && payload.revision() < current.revision()) {
            return;
        }

        if (!payload.active()) {
            STATE.set(State.NONE);
            if (current.active()) {
                Abberationz.LOGGER.info(
                        "Abberationz client compulsion: active=false, rev={}, action={}, source={}",
                        payload.revision(),
                        payload.orderActionWireId(),
                        payload.sourceName() == null ? "" : payload.sourceName()
                );
            }
            return;
        }

        State next = new State(
                payload.revision(),
                true,
                payload.orderActionWireId(),
                payload.sourceName(),
                payload.remainingTicks(),
                payload.hasWaypoint(),
                payload.waypointX(),
                payload.waypointY(),
                payload.waypointZ(),
                payload.allowJump(),
                payload.automatedRangedUse()
        );
        STATE.set(next);

        if (!current.active()
                || current.revision() != next.revision()
                || current.orderActionWireId() != next.orderActionWireId()) {
            Abberationz.LOGGER.info(
                    "Abberationz client compulsion: active=true, rev={}, action={}, source={}",
                    next.revision(),
                    next.orderActionWireId(),
                    next.sourceName()
            );
        }
    }

    public static void clear() {
        State prev = STATE.getAndSet(State.NONE);
        if (prev.active()) {
            Abberationz.LOGGER.info(
                    "Abberationz client compulsion: active=false, rev={}, action={}, source={}",
                    prev.revision(),
                    prev.orderActionWireId(),
                    prev.sourceName()
            );
        }
    }

    public static boolean isActive() {
        return STATE.get().active();
    }

    public static boolean isAutomatedRangedUse() {
        State state = STATE.get();
        return state.active() && state.automatedRangedUse();
    }

    public static State get() {
        return STATE.get();
    }

    public static int remainingSeconds() {
        return Math.max(0, (STATE.get().remainingTicks() + 19) / 20);
    }
}
