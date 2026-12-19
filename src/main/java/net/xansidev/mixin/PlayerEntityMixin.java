package net.xansidev.mixin;

import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.xansidev.ModItemTags;
import net.xansidev.RawEaterHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// this mixin adds 2 sat and 2 hunger bars when you eat an "allowed food." injected at head because i don't care to return correctly :3

@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {

    @Inject(method = "eatFood", at = @At("HEAD"))
    private void abberationz$bonusRawNutrition(World world, ItemStack stack, FoodComponent foodComponent, CallbackInfoReturnable<ItemStack> cir) {
        PlayerEntity player = (PlayerEntity) (Object) this;

        if (!world.isClient && RawEaterHelper.isRawEater(player) && stack.isIn(ModItemTags.ALLOWED_RAW_FOODS)) {
            player.getHungerManager().add(4, 4.0f);
        }
    }
}