package net.xansidev;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.client.AbilityClientNetworking;
import net.xansidev.ability.client.ClientAbilityState;
import net.xansidev.ability.compulsion.client.CompulsionHudOverlay;
import net.xansidev.ability.fire.client.BaaashiFireClientHandler;
import net.xansidev.ability.orders.client.ClientGhostyOrderState;
import net.xansidev.ability.orders.client.GhostyOrderScreen;
import net.xansidev.ability.shriek.client.ShriekClientHandler;
import net.xansidev.client.CharmScreen;
import net.xansidev.client.FairyWingsModel;
import org.lwjgl.glfw.GLFW;

// register the fairy wings model, and the Haunts animal charm key

public class AbberationzClient implements ClientModInitializer {
    private static KeyBinding charmKey;

    @Override
    public void onInitializeClient() {
        AbilityClientNetworking.init();
        ShriekClientHandler.init();
        BaaashiFireClientHandler.init();
        CompulsionHudOverlay.init();

        // fairy wings model
        EntityModelLayerRegistry.registerModelLayer(FairyWingsModel.LAYER, FairyWingsModel::getLayerDefinition);

        // charm key: default G, rebindable in Options > Controls
        charmKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.abberationz.charm_wheel",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                "key.categories.abberationz"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (charmKey.wasPressed()) {
                if (client.player == null || client.currentScreen != null) continue;

                if (ClientAbilityState.hasPermission(AbilityPermission.GHOSTY_ORDERS)) {
                    LivingEntity target = findLookedAtGhostyTarget(client);
                    if (target != null) {
                        client.setScreen(new GhostyOrderScreen(
                                target.getId(),
                                target.getUuid(),
                                target.getDisplayName(),
                                false
                        ));
                    } else if (ClientGhostyOrderState.hasActiveOrder()) {
                        client.setScreen(new GhostyOrderScreen(
                                AbilityProtocol.NO_ENTITY_ID,
                                AbilityProtocol.ZERO_UUID,
                                null,
                                true
                        ));
                    } else {
                        client.player.sendMessage(Text.translatable("screen.abberationz.ghosty.no_target"), true);
                    }
                } else if (HauntsHelper.isHaunts(client.player)) {
                    AnimalEntity animal = findLookedAtAnimal(client);
                    if (animal != null) {
                        client.setScreen(new CharmScreen(animal.getId(), animal.getDisplayName()));
                    }
                }
            }
        });
    }

    private static LivingEntity findLookedAtGhostyTarget(MinecraftClient client) {
        Entity cam = client.getCameraEntity();
        if (cam == null || client.world == null || client.player == null) return null;

        double range = 6.0;
        Vec3d start = cam.getCameraPosVec(1.0f);
        Vec3d look = cam.getRotationVec(1.0f);
        Vec3d end = start.add(look.multiply(range));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                cam
        ));
        Vec3d entityEnd = end;
        double maxDistSq = range * range;
        if (blockHit.getType() != HitResult.Type.MISS) {
            entityEnd = blockHit.getPos();
            maxDistSq = start.squaredDistanceTo(entityEnd);
        }

        Box box = cam.getBoundingBox().stretch(entityEnd.subtract(start)).expand(1.0);
        EntityHitResult hit = ProjectileUtil.raycast(
                cam,
                start,
                entityEnd,
                box,
                e -> e instanceof LivingEntity living
                        && !living.isSpectator()
                        && living.isAlive()
                        && !(living instanceof ArmorStandEntity)
                        && living != client.player
                        && living != cam,
                maxDistSq
        );

        return hit != null ? (LivingEntity) hit.getEntity() : null;
    }

    // Finds the animal under the crosshair, up to 20 blocks away. Only AnimalEntity counts.
    private static AnimalEntity findLookedAtAnimal(MinecraftClient client) {
        Entity cam = client.getCameraEntity();
        if (cam == null) return null;

        double range = 20;
        Vec3d start = cam.getCameraPosVec(1.0f);
        Vec3d look = cam.getRotationVec(1.0f);
        Vec3d end = start.add(look.multiply(range));
        Box box = cam.getBoundingBox().stretch(look.multiply(range)).expand(1.0);

        EntityHitResult hit = ProjectileUtil.raycast(cam, start, end, box,
                e -> !e.isSpectator() && e instanceof AnimalEntity, range * range);

        return hit != null ? (AnimalEntity) hit.getEntity() : null;
    }
}