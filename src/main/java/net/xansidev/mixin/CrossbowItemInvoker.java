package net.xansidev.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(CrossbowItem.class)
public interface CrossbowItemInvoker {
    @Invoker("loadProjectiles")
    static boolean abberationz$loadProjectiles(LivingEntity shooter, ItemStack crossbow) {
        throw new AssertionError();
    }
}
