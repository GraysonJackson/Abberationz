package net.xansidev.ability.client;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.world.ClientWorld;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.compulsion.PlayerCompulsionPayload;
import net.xansidev.ability.compulsion.client.ClientCompulsionState;
import net.xansidev.ability.fire.FireBurstEffectPayload;
import net.xansidev.ability.fire.client.BaaashiFireClientHandler;
import net.xansidev.ability.mermaid.MermaidStatePayload;
import net.xansidev.ability.mermaid.client.ClientMermaidState;
import net.xansidev.ability.net.AbilityPresentationPayload;
import net.xansidev.ability.net.AbilityResultPayload;
import net.xansidev.ability.net.CapabilitySnapshotPayload;
import net.xansidev.ability.orders.GhostyOrderStatusPayload;
import net.xansidev.ability.orders.client.ClientGhostyOrderState;
import net.xansidev.ability.shriek.ShriekBeamPayload;
import net.xansidev.ability.shriek.client.ShriekClientHandler;

public final class AbilityClientNetworking {
    private static final AtomicReference<Consumer<AbilityResultPayload>> RESULT_LISTENER = new AtomicReference<>();
    private static final AtomicReference<ClientWorld> LAST_WORLD = new AtomicReference<>();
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
                context.client().execute(() -> {
                    ClientAbilityState.setLastResult(new ClientAbilityState.LastResult(
                            payload.protocolVersion(),
                            payload.actionWireId(),
                            payload.resultWireId(),
                            payload.requestId(),
                            payload.accepted(),
                            payload.cooldownRemainingTicks()
                    ));
                    ShriekClientHandler.handleResult(payload);
                    BaaashiFireClientHandler.handleResult(payload);
                    Consumer<AbilityResultPayload> listener = RESULT_LISTENER.get();
                    if (listener != null) {
                        listener.accept(payload);
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(AbilityPresentationPayload.ID, (payload, context) -> {
            // Phase 1 presentation stub (no-op).
        });

        ClientPlayNetworking.registerGlobalReceiver(MermaidStatePayload.ID, (payload, context) ->
                context.client().execute(() -> ClientMermaidState.apply(payload)));

        ClientPlayNetworking.registerGlobalReceiver(GhostyOrderStatusPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientGhostyOrderState.update(payload)));

        ClientPlayNetworking.registerGlobalReceiver(PlayerCompulsionPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientCompulsionState.update(payload)));

        ClientPlayNetworking.registerGlobalReceiver(ShriekBeamPayload.ID, ShriekClientHandler::handleBeam);

        ClientPlayNetworking.registerGlobalReceiver(FireBurstEffectPayload.ID, BaaashiFireClientHandler::handleBurstEffect);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientWorld currentWorld = client.world;
            ClientWorld previousWorld = LAST_WORLD.getAndSet(currentWorld);
            if (currentWorld != previousWorld) {
                ClientCompulsionState.clear();
                return;
            }
            if (client.player == null || !client.player.isAlive()) {
                ClientCompulsionState.clear();
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            RESULT_LISTENER.set(null);
            LAST_WORLD.set(null);
            ClientAbilityState.clear();
            ClientMermaidState.clear();
            ClientGhostyOrderState.clear();
            ClientCompulsionState.clear();
        });
    }

    public static void setResultListener(Consumer<AbilityResultPayload> listener) {
        RESULT_LISTENER.set(listener);
    }

    public static void clearResultListener(Consumer<AbilityResultPayload> expected) {
        RESULT_LISTENER.compareAndSet(expected, null);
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
