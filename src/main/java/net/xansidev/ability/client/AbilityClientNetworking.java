package net.xansidev.ability.client;

import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.mermaid.MermaidStatePayload;
import net.xansidev.ability.mermaid.client.ClientMermaidState;
import net.xansidev.ability.net.AbilityPresentationPayload;
import net.xansidev.ability.net.AbilityResultPayload;
import net.xansidev.ability.net.CapabilitySnapshotPayload;

public final class AbilityClientNetworking {
    private static boolean initialized;

    private AbilityClientNetworking() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        ClientMermaidState.init();

        ClientPlayNetworking.registerGlobalReceiver(CapabilitySnapshotPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    ClientAbilityState.Snapshot snapshot = ClientAbilityState.Snapshot.fromWire(
                            payload.protocolVersion(),
                            payload.permissionMask(),
                            payload.configValid(),
                            payload.ordersCooldownTicks(),
                            payload.shriekCooldownTicks(),
                            payload.fireballCooldownTicks(),
                            payload.burstCooldownTicks()
                    );
                    ClientAbilityState.setSnapshot(snapshot);
                    Abberationz.LOGGER.info(
                            "Received Abberationz Phase 1 capabilities: protocol={}, configValid={}, permissions=[{}]",
                            snapshot.protocolVersion(),
                            snapshot.configValid(),
                            formatPermissions(snapshot.permissions())
                    );
                }));

        ClientPlayNetworking.registerGlobalReceiver(AbilityResultPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientAbilityState.setLastResult(new ClientAbilityState.LastResult(
                        payload.protocolVersion(),
                        payload.actionWireId(),
                        payload.resultWireId(),
                        payload.requestId(),
                        payload.accepted(),
                        payload.cooldownRemainingTicks()
                ))));

        ClientPlayNetworking.registerGlobalReceiver(AbilityPresentationPayload.ID, (payload, context) -> {
            // Phase 1 presentation stub (no-op).
        });

        ClientPlayNetworking.registerGlobalReceiver(MermaidStatePayload.ID, (payload, context) ->
                context.client().execute(() -> ClientMermaidState.apply(payload)));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientAbilityState.clear();
            ClientMermaidState.clear();
        });
    }

    private static String formatPermissions(Set<AbilityPermission> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return "none";
        }
        return permissions.stream()
                .map(AbilityPermission::id)
                .collect(Collectors.joining(", "));
    }
}
