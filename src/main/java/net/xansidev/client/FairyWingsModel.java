package net.xansidev.client;

import dev.cammiescorner.icarus.client.models.WingEntityModel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import net.xansidev.Abberationz;

@Environment(EnvType.CLIENT)
public class FairyWingsModel<T extends LivingEntity> extends WingEntityModel<T> {
    public static final EntityModelLayer LAYER =
            new EntityModelLayer(Abberationz.id("fairy_wings"), "main");

    // Tweak these if the wings sit wrong in-game don't touch if you don't know what the fuck you are doing!!!!
    private static final float HINGE_X = 1.5f;     // distance of each hinge from the spine
    private static final float HINGE_Y = 5.0f;     // height of hinge below the shoulder line
    private static final float BACK_PUSH = 4.5f;   // pushes wings further behind the body

    public FairyWingsModel(ModelPart root) {
        super(root);
    }

    public static TexturedModelData getLayerDefinition() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();

        // RIGHT wing (hinge at x = -1)
        ModelPartData right = root.addChild("rightWing", ModelPartBuilder.create(),
                ModelTransform.pivot(-HINGE_X, HINGE_Y, BACK_PUSH));
        ModelPartData rightUpper = right.addChild("rightUpper", ModelPartBuilder.create(),
                ModelTransform.pivot(2.0F, 18.0F, -3.0F));
        rightUpper.addChild("cube", ModelPartBuilder.create()
                        .uv(0, 0).cuboid(-25.1574F, -38.0F, -1.0F, 25.0F, 33.0F, 0.0F, new Dilation(0.0F)),
                ModelTransform.NONE);

        // LEFT wing (hinge at x = +1)
        ModelPartData left = root.addChild("leftWing", ModelPartBuilder.create(),
                ModelTransform.pivot(HINGE_X, HINGE_Y, BACK_PUSH));
        ModelPartData leftUpper = left.addChild("leftUpper", ModelPartBuilder.create(),
                ModelTransform.pivot(-2.0F, 18.0F, -3.0F));
        leftUpper.addChild("cube", ModelPartBuilder.create()
                        .uv(0, 33).cuboid(0.1574F, -38.0F, -1.0F, 25.0F, 33.0F, 0.0F, new Dilation(0.0F)),
                ModelTransform.NONE);

        return TexturedModelData.of(data, 128, 128);
    }

    // NOT an override. Called from the mixin right after the base animation,
    // and replaces the base class's hinge position and rotation with ours.
        public void animate(T entity, float ageInTicks) {
        float sweep;  // how far the wings swing back around the vertical axis (open/close)

        if (this.state == WingEntityModel.State.FLYING) {
            // Open and close rapidly while flying
            sweep = 0.8f + MathHelper.sin(ageInTicks * 0.6f) * 0.4f; 
        } else if (this.state == WingEntityModel.State.CROUCHING) {
            // Folded slightly tighter when crouching
            sweep = 0.3f + MathHelper.sin(ageInTicks * 0.1f) * 0.05f; 
        } else {
            // Gentle open/close breathing motion when idle
            sweep = 0.2f + MathHelper.sin(ageInTicks * 0.15f) * 0.1f; 
        }

        // Lock the pivots in place (No more hingeY += or hingeZ +=)
        this.leftWing.pivotX = HINGE_X;
        this.leftWing.pivotY = HINGE_Y;
        this.leftWing.pivotZ = BACK_PUSH;
        
        // Open and close motion only
        this.leftWing.yaw = -sweep;
        this.leftWing.pitch = 0.0f; // Keep flat to the back
        this.leftWing.roll = 0.0f;  // No wobbling

        this.rightWing.pivotX = -HINGE_X;
        this.rightWing.pivotY = HINGE_Y;
        this.rightWing.pivotZ = BACK_PUSH;
        
        this.rightWing.yaw = sweep;
        this.rightWing.pitch = 0.0f;
        this.rightWing.roll = 0.0f;
    }
}