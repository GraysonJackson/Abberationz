package net.xansidev;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagProvider;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryWrapper;

import java.util.concurrent.CompletableFuture;

public class AbberationzDataGenerator implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator fabricDataGenerator) {
        FabricDataGenerator.Pack pack = fabricDataGenerator.createPack();
        pack.addProvider(ModItemTagProvider::new);
    }

    private static class ModItemTagProvider extends FabricTagProvider.ItemTagProvider {
        public ModItemTagProvider(FabricDataOutput output, CompletableFuture<RegistryWrapper.WrapperLookup> completableFuture) {
            super(output, completableFuture);
        }
        // a simple data generator for allowed foods.
        @Override
        protected void configure(RegistryWrapper.WrapperLookup wrapperLookup) {
            getOrCreateTagBuilder(ModItemTags.ALLOWED_RAW_FOODS)
                    .add(Items.BEEF)
                    .add(Items.PORKCHOP)
                    .add(Items.CHICKEN)
                    .add(Items.MUTTON)
                    .add(Items.RABBIT)
                    .add(Items.COD)
                    .add(Items.SALMON)
                    .add(Items.TROPICAL_FISH)
                    .add(Items.PUFFERFISH)
                    .add(Items.ROTTEN_FLESH)
                    .add(Items.SPIDER_EYE)
                    .add(Items.CARROT)
                    .add(Items.GOLDEN_CARROT)
                    .add(Items.POTATO)
                    .add(Items.BEETROOT)
                    .add(Items.APPLE)
                    .add(Items.GOLDEN_APPLE)
                    .add(Items.ENCHANTED_GOLDEN_APPLE)
                    .add(Items.MELON_SLICE)
                    .add(Items.SWEET_BERRIES)
                    .add(Items.GLOW_BERRIES)
                    .add(Items.CHORUS_FRUIT);
        }
    }
}
