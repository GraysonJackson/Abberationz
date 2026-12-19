package net.xansidev;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.xansidev.ability.client.AbilityClientNetworking;
import net.xansidev.client.CharmScreen;
import net.xansidev.client.FairyWingsModel;
import org.lwjgl.glfw.GLFW;

// register the fairy wings model, and the Haunts animal charm key

public class AbberationzClient implements ClientModInitializer {
    private static KeyBinding charmKey;

    @Override
    public void onInitializeClient() {
        AbilityClientNetworking.init();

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
                if (!HauntsHelper.isHaunts(client.player)) continue;

                AnimalEntity animal = findLookedAtAnimal(client);
                if (animal != null) {
                    client.setScreen(new CharmScreen(animal.getId(), animal.getDisplayName()));
                }
            }
        });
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