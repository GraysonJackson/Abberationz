package net.xansidev.ability.shriek.client;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.client.ClientAbilityState;
import net.xansidev.ability.net.AbilityResultPayload;
import net.xansidev.ability.net.PerformAbilityPayload;
import net.xansidev.ability.shriek.ShriekBeamPayload;
import org.lwjgl.glfw.GLFW;

public final class ShriekClientHandler {
    private static final int MAX_BEAM_PARTICLES = 128;
    private static final AtomicInteger NEXT_REQUEST_ID = new AtomicInteger(100_000);

    private static KeyBinding shriekKey;
    private static boolean initialized;

    private ShriekClientHandler() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        shriekKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.abberationz.shriek",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_J,
                "key.categories.abberationz"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (shriekKey.wasPressed()) {
                if (client.player == null
                        || client.currentScreen != null
                        || !ClientAbilityState.hasPermission(AbilityPermission.GHOSTY_SHRIEK)) {
                    continue;
                }
                ClientPlayNetworking.send(new PerformAbilityPayload(
                        AbilityProtocol.PROTOCOL_VERSION,
                        AbilityAction.GHOSTY_SHRIEK.wireId(),
                        nextRequestId(),
                        false,
                        AbilityProtocol.NO_ENTITY_ID,
                        AbilityProtocol.ZERO_UUID
                ));
            }
        });
    }

    public static void handleBeam(ShriekBeamPayload payload, ClientPlayNetworking.Context context) {
        if (payload == null) {
            return;
        }
        context.client().execute(() -> {
            if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
                Abberationz.LOGGER.warn(
                        "Ignored shriek beam payload: protocol mismatch (got {}, expected {})",
                        payload.protocolVersion(),
                        AbilityProtocol.PROTOCOL_VERSION
                );
                return;
            }
            ClientWorld world = context.client().world;
            if (world == null) {
                return;
            }
            double startX = payload.startX();
            double startY = payload.startY();
            double startZ = payload.startZ();
            double endX = payload.endX();
            double endY = payload.endY();
            double endZ = payload.endZ();
            if (!Double.isFinite(startX) || !Double.isFinite(startY) || !Double.isFinite(startZ)
                    || !Double.isFinite(endX) || !Double.isFinite(endY) || !Double.isFinite(endZ)) {
                return;
            }

            double dx = endX - startX;
            double dy = endY - startY;
            double dz = endZ - startZ;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (!Double.isFinite(distance) || distance <= 1.0e-6) {
                world.addParticle(ParticleTypes.SONIC_BOOM, startX, startY, startZ, 0.0, 0.0, 0.0);
                return;
            }

            int steps = Math.max(1, Math.min(MAX_BEAM_PARTICLES, (int) Math.round(distance)));
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                world.addParticle(
                        ParticleTypes.SONIC_BOOM,
                        startX + dx * t,
                        startY + dy * t,
                        startZ + dz * t,
                        0.0,
                        0.0,
                        0.0
                );
            }
        });
    }

    public static void handleResult(AbilityResultPayload payload) {
        if (payload == null
                || payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION
                || payload.actionWireId() != AbilityAction.GHOSTY_SHRIEK.wireId()
                || payload.accepted()) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) {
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

    private static int nextRequestId() {
        return NEXT_REQUEST_ID.getAndUpdate(prev -> prev >= Integer.MAX_VALUE ? 100_000 : prev + 1);
    }
}
