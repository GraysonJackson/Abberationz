package net.xansidev.ability.fire.client;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.Vec3d;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.client.ClientAbilityState;
import net.xansidev.ability.fire.BaaashiFireEntities;
import net.xansidev.ability.fire.FireBurstEffectPayload;
import net.xansidev.ability.net.PerformAbilityPayload;
import org.lwjgl.glfw.GLFW;

public final class BaaashiFireClientHandler {
    private static final int REQUEST_ID_BASE = 200_000;
    private static final int REQUEST_ID_LIMIT = 299_999;
    private static final int OUTER_FLAME_POINTS = 24;
    private static final int INNER_FLAME_POINTS = 16;
    private static final int SMOKE_POINTS = 16;
    private static final double MIN_RENDER_RADIUS = 0.5;
    private static final double MAX_RENDER_RADIUS = 16.0;
    private static final AtomicInteger NEXT_REQUEST_ID = new AtomicInteger(REQUEST_ID_BASE);

    private static KeyBinding fireballKey;
    private static KeyBinding burstKey;
    private static boolean initialized;

    private BaaashiFireClientHandler() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        fireballKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.abberationz.fireball",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "key.categories.abberationz"
        ));

        burstKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.abberationz.ignition_burst",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_B,
                "key.categories.abberationz"
        ));

        EntityRendererRegistry.register(
                BaaashiFireEntities.FIREBALL,
                ctx -> new FlyingItemEntityRenderer<>(ctx, 1.5f, true)
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (fireballKey.wasPressed()) {
                sendFireAbility(client, AbilityAction.BAAASHI_FIREBALL);
            }
            while (burstKey.wasPressed()) {
                sendFireAbility(client, AbilityAction.BAAASHI_IGNITION_BURST);
            }
        });
    }

    public static void handleBurstEffect(FireBurstEffectPayload payload, ClientPlayNetworking.Context context) {
        if (payload == null) {
            return;
        }
        context.client().execute(() -> {
            if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
                Abberationz.LOGGER.warn(
                        "Ignored fire burst effect payload: protocol mismatch (got {}, expected {})",
                        payload.protocolVersion(),
                        AbilityProtocol.PROTOCOL_VERSION
                );
                return;
            }
            double x = payload.x();
            double y = payload.y();
            double z = payload.z();
            double radius = payload.radius();
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || !Double.isFinite(radius) || radius < 0.0) {
                return;
            }
            ClientWorld world = context.client().world;
            if (world == null) {
                return;
            }

            double renderRadius = Math.max(MIN_RENDER_RADIUS, Math.min(MAX_RENDER_RADIUS, radius));
            // Two flame rings and one smoke ring, 56 particles total.
            spawnRing(world, ParticleTypes.FLAME, new Vec3d(x, y + 0.15, z),
                    renderRadius, OUTER_FLAME_POINTS, 0.0, 0.04, 0.03);
            spawnRing(world, ParticleTypes.FLAME, new Vec3d(x, y + 0.75, z),
                    renderRadius * 0.65, INNER_FLAME_POINTS, Math.PI / INNER_FLAME_POINTS, 0.02, 0.05);
            spawnRing(world, ParticleTypes.LARGE_SMOKE, new Vec3d(x, y + 0.4, z),
                    renderRadius * 0.85, SMOKE_POINTS, 0.0, 0.03, 0.06);

            Abberationz.LOGGER.info(
                    "Abberationz client fire burst effect: radius={}, hitCount={}",
                    String.format(Locale.ROOT, "%.2f", radius),
                    payload.hitCount()
            );
        });
    }

    private static void spawnRing(ClientWorld world, ParticleEffect particle, Vec3d center,
                                  double radius, int points, double angleOffset, double speed, double upSpeed) {
        for (int i = 0; i < points; i++) {
            double angle = (2.0 * Math.PI * i) / points + angleOffset;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            world.addParticle(particle, center.x + cos * radius, center.y, center.z + sin * radius,
                    cos * speed, upSpeed, sin * speed);
        }
    }

    private static void sendFireAbility(MinecraftClient client, AbilityAction action) {
        if (client.player == null
                || client.currentScreen != null
                || !ClientAbilityState.hasPermission(AbilityPermission.BAAASHI_FIRE)) {
            return;
        }
        ClientPlayNetworking.send(new PerformAbilityPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                action.wireId(),
                nextRequestId(),
                false,
                AbilityProtocol.NO_ENTITY_ID,
                AbilityProtocol.ZERO_UUID
        ));
    }

    private static int nextRequestId() {
        return NEXT_REQUEST_ID.getAndUpdate(prev -> prev >= REQUEST_ID_LIMIT ? REQUEST_ID_BASE : prev + 1);
    }
}
