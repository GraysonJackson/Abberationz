package net.xansidev.ability.mermaid.client;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.player.PlayerEntity;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.mermaid.MermaidMermodBridge;
import net.xansidev.ability.mermaid.MermaidPlayerState;
import net.xansidev.ability.mermaid.MermaidStatePayload;
import net.xansidev.ability.mermaid.MermaidStyleConfig;

public final class ClientMermaidState {
    private static final ConcurrentHashMap<Integer, MermaidPlayerState> STATES = new ConcurrentHashMap<>();
    private static boolean initialized;

    private ClientMermaidState() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        MermaidMermodBridge.setClientStateLookup(ClientMermaidState::stateFor);
    }

    public static MermaidPlayerState stateFor(PlayerEntity player) {
        if (player == null) {
            return MermaidPlayerState.INACTIVE;
        }
        return stateFor(player.getId());
    }

    public static MermaidPlayerState stateFor(int entityId) {
        return STATES.getOrDefault(entityId, MermaidPlayerState.INACTIVE);
    }

    public static void apply(MermaidStatePayload payload) {
        if (payload == null) {
            return;
        }
        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            Abberationz.LOGGER.warn(
                    "Ignored mermaid state payload for entityId={}: protocol mismatch (got {}, expected {})",
                    payload.entityId(),
                    payload.protocolVersion(),
                    AbilityProtocol.PROTOCOL_VERSION
            );
            return;
        }
        if (!MermaidStyleConfig.isValidStockTail(payload.tailKey())) {
            Abberationz.LOGGER.warn(
                    "Ignored mermaid state payload for entityId={}: invalid tailKey='{}'",
                    payload.entityId(),
                    payload.tailKey()
            );
            return;
        }
        if (payload.model() < MermaidStyleConfig.MIN_MODEL || payload.model() > MermaidStyleConfig.MAX_MODEL) {
            Abberationz.LOGGER.warn(
                    "Ignored mermaid state payload for entityId={}: model out of range ({})",
                    payload.entityId(),
                    payload.model()
            );
            return;
        }
        if (!MermaidStyleConfig.isValidColor(payload.tailColor())
                || !MermaidStyleConfig.isValidColor(payload.braColor())
                || !MermaidStyleConfig.isValidColor(payload.gradientColor())) {
            Abberationz.LOGGER.warn(
                    "Ignored mermaid state payload for entityId={}: invalid color component",
                    payload.entityId()
            );
            return;
        }

        MermaidStyleConfig style = new MermaidStyleConfig(
                payload.tailKey(),
                payload.model(),
                payload.tailColor(),
                payload.hasBra(),
                payload.braColor(),
                payload.hasGradient(),
                payload.gradientColor(),
                payload.glint(),
                payload.permanent()
        );
        MermaidPlayerState next = new MermaidPlayerState(
                payload.entitled(),
                payload.entitled() && payload.active(),
                0,
                style
        );
        MermaidPlayerState prev = STATES.put(payload.entityId(), next);
        if (prev == null
                || prev.entitled() != next.entitled()
                || prev.wet() != next.wet()
                || !prev.style().equals(next.style())) {
            Abberationz.LOGGER.info(
                    "Abberationz client mermaid state [entityId={}]: entitled={}, active={}, tail={}, model={}, tailColor={}, gradient={}, gradientColor={}",
                    payload.entityId(),
                    next.entitled(),
                    next.wet(),
                    next.style().tail().isEmpty() ? "default" : next.style().tail(),
                    next.style().model(),
                    next.style().tailColor() == MermaidStyleConfig.NO_COLOR
                            ? "stock"
                            : String.format(java.util.Locale.ROOT, "#%06X", next.style().tailColor()),
                    next.style().hasGradient(),
                    next.style().gradientColor() == MermaidStyleConfig.NO_COLOR
                            ? "stock"
                            : String.format(java.util.Locale.ROOT, "#%06X", next.style().gradientColor())
            );
        }
    }

    public static void clear() {
        STATES.clear();
    }
}
