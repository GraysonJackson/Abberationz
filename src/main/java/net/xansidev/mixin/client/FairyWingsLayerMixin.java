package net.xansidev.mixin.client;

import dev.cammiescorner.icarus.api.client.IcarusAPIClient;
import dev.cammiescorner.icarus.client.IcarusClient;
import dev.cammiescorner.icarus.client.renderers.WingsLayer;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.EntityModelLoader;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.xansidev.Abberationz;
import net.xansidev.client.FairyWingsModel;
import net.xansidev.item.FairyWingsItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// I barely fucking know anymore.

@Mixin(WingsLayer.class)
public abstract class FairyWingsLayerMixin<T extends LivingEntity, M extends EntityModel<T>>
        extends FeatureRenderer<T, M> {

    @Unique private static final Identifier ABBERATIONZ$FAIRY_TEXTURE =
            Abberationz.id("textures/entity/fairy_wings.png");
    @Unique private FairyWingsModel<T> abberationz$fairyWings;

    public FairyWingsLayerMixin(FeatureRendererContext<T, M> context) {
        super(context);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void abberationz$bakeFairyModel(FeatureRendererContext<T, M> context,
                                            EntityModelLoader loader, CallbackInfo ci) {
        this.abberationz$fairyWings = new FairyWingsModel<>(loader.getModelPart(FairyWingsModel.LAYER));
    }

    // medium sized ish. idk, hook into icarus's wing drawing code and i needed it so i can make a custom model this shit is not easy.
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void abberationz$renderFairyWings(MatrixStack matrices, VertexConsumerProvider vertexConsumers,
                                              int light, T entity, float limbAngle, float limbDistance,
                                              float tickDelta, float animationProgress, float headYaw,
                                              float headPitch, CallbackInfo ci) {
        ItemStack stack = IcarusAPIClient.getWingsForRendering(entity);
        if (!(stack.getItem() instanceof FairyWingsItem)) return;

        ci.cancel(); // handle it; stop Icarus from running its own switch because this is abberationz not icarus mod lol
        if (!IcarusClient.shouldRenderWings(entity) || this.abberationz$fairyWings == null) return;

        matrices.push();
        matrices.translate(0.0D, 0.0D, 0.125D);
        this.getContextModel().copyStateTo(this.abberationz$fairyWings);
        this.abberationz$fairyWings.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
        this.abberationz$fairyWings.animate(entity, animationProgress);

        VertexConsumer consumer = ItemRenderer.getArmorGlintConsumer(
                vertexConsumers, RenderLayer.getEntityTranslucent(ABBERATIONZ$FAIRY_TEXTURE), stack.hasGlint());
        this.abberationz$fairyWings.render(matrices, consumer, light, OverlayTexture.DEFAULT_UV, 0xFFFFFFFF);
        matrices.pop();
    }
}