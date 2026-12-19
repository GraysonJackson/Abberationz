package net.xansidev;

import net.minecraft.item.Item;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;

// a mod tag registry. Kaupenjoe explained these to me.

public class ModItemTags {
    public static final TagKey<Item> ALLOWED_RAW_FOODS = TagKey.of(
            RegistryKeys.ITEM,
            Abberationz.id("allowed_raw_foods")
    );
}
