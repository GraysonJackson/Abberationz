package net.xansidev.ability.client;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.compulsion.PlayerCompulsionPayload;
import net.xansidev.ability.compulsion.client.ClientCompulsionState;
import net.xansidev.ability.fire.FireBurstEffectPayload;
import net.xansidev.ability.fire.client.BaaashiFireClientHandler;
import net.xansidev.ability.mermaid.MermaidStatePayload;
import net.xansidev.ability.mermaid.MermaidStyleResultPayload;
import net.xansidev.ability.mermaid.client.ClientMermaidState;
import net.xansidev.ability.mermaid.client.MermaidStyleScreen;
import net.xansidev.ability.net.AbilityPresentationPayload;
import net.xansidev.ability.net.AbilityResultPayload;
import net.xansidev.ability.net.CapabilitySnapshotPayload;
import net.xansidev.ability.orders.GhostyOrderStatusPayload;
import net.xansidev.ability.orders.client.ClientGhostyOrderState;
import net.xansidev.ability.orders.client.GhostyOrderScreen;
import net.xansidev.ability.shriek.ShriekBeamPayload;
import net.xansidev.ability.shriek.client.ShriekClientHandler;

public final class AbilityClientNetworking {
    private static final AtomicReference<Consumer<AbilityResultPayload>> RESULT_LISTENER = new AtomicReference<>();
    private static final AtomicReference<Consumer<MermaidStyleResultPayload>> MERMAID_STYLE_RESULT_LISTENER = new AtomicReference<>();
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
                            payload.burstCooldownTicks(),
                            payload.ordersRangeBlocks()
                    );
                    ClientAbilityState.setSnapshot(snapshot);
                    if (!ClientAbilityState.hasPermission(AbilityPermission.GHOSTY_ORDERS)
                            && context.client().currentScreen instanceof GhostyOrderScreen screen) {
                        screen.close();
                    }
                    if (!ClientAbilityState.hasPermission(AbilityPermission.MERMAID)
                            && context.client().currentScreen instanceof MermaidStyleScreen screen) {
                        screen.close();
                    }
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
                    showCastFailure(context.client(), payload);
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

        ClientPlayNetworking.registerGlobalReceiver(MermaidStyleResultPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    Consumer<MermaidStyleResultPayload> listener = MERMAID_STYLE_RESULT_LISTENER.get();
                    if (listener != null) {
                        listener.accept(payload);
                    }
                }));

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
            MERMAID_STYLE_RESULT_LISTENER.set(null);
            LAST_WORLD.set(null);
            ClientAbilityState.clear();
            ClientMermaidState.clear();
            ClientGhostyOrderState.clear();
            ClientCompulsionState.clear();
        });
    }

    public static void setMermaidStyleResultListener(Consumer<MermaidStyleResultPayload> listener) {
        MERMAID_STYLE_RESULT_LISTENER.set(listener);
    }

    public static void clearMermaidStyleResultListener(Consumer<MermaidStyleResultPayload> expected) {
        MERMAID_STYLE_RESULT_LISTENER.compareAndSet(expected, null);
    }

    public static void setResultListener(Consumer<AbilityResultPayload> listener) {
        RESULT_LISTENER.set(listener);
    }

    public static void clearResultListener(Consumer<AbilityResultPayload> expected) {
        RESULT_LISTENER.compareAndSet(expected, null);
    }

    private static void showCastFailure(MinecraftClient client, AbilityResultPayload payload) {
        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION || payload.accepted() || client.player == null) {
            return;
        }
        AbilityAction action = AbilityAction.fromWireId(payload.actionWireId()).orElse(null);
        if (action != AbilityAction.GHOSTY_SHRIEK && action != AbilityAction.BAAASHI_FIREBALL
                && action != AbilityAction.BAAASHI_IGNITION_BURST) {
            return;
        }
        AbilityResultCode code = AbilityResultCode.fromWireId(payload.resultWireId())
                .orElse(AbilityResultCode.UNKNOWN_ACTION);
        Text message = Text.translatable(code.translationKey());
        if (code == AbilityResultCode.ON_COOLDOWN && payload.cooldownRemainingTicks() > 0) {
            double seconds = payload.cooldownRemainingTicks() / 20.0;
            message = message.copy().append(Text.literal(String.format(Locale.ROOT, " (%.1fs)", seconds)));
        }
        client.player.sendMessage(message, true);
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
