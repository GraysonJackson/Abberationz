package net.xansidev.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.util.Identifier;
import net.xansidev.Abberationz;
import net.xansidev.util.K0soHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Set;

// client side drawing for koso only so that he can get his awesomesauce hearts.
// made by yours truly :3

@Mixin(InGameHud.class)
public abstract class K0soHeartMixin {

    private static final Set<String> CUSTOM_HEART_SPRITES = Set.of(
            "hud/heart/container",
            "hud/heart/container_blinking",
            "hud/heart/full",
            "hud/heart/full_blinking",
            "hud/heart/half",
            "hud/heart/half_blinking"
    );

    @WrapOperation(
            method = "drawHeart",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lnet/minecraft/util/Identifier;IIII)V"
            )
    )
    private void abberationz$useCustomHeartsForK0so(
            DrawContext context,
            Identifier texture,
            int x,
            int y,
            int width,
            int height,
            Operation<Void> original
    ) {
        // swaps vanilla heart and container sprites for custom black heart textures.
        MinecraftClient client = MinecraftClient.getInstance();
        if (K0soHelper.isK0so(client.player)) {
            String path = texture.getPath();
            if (CUSTOM_HEART_SPRITES.contains(path)) {
                texture = Abberationz.id(path);
            }
        }
        original.call(context, texture, x, y, width, height);
    }
}
