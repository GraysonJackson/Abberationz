package net.xansidev;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.xansidev.item.FairyWingsItem;

public class ModItems {
    // register the item we aren't changing logic just need a custom sprite and model to be loaded lol.
    public static  final Item FAIRY_WINGS = Registry.register(
            Registries.ITEM, Abberationz.id("fairy_wings"), new FairyWingsItem());
    
    public static void init() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS)
                .register(entries -> entries.add(FAIRY_WINGS));
    }
}
