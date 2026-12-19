package net.xansidev;

import net.minecraft.entity.player.PlayerEntity;

// Poe's class because she is the only one who can "Charm" animals, so this is also her double jump identifier.

public class AnimalCharmerHelper {
    private static final String TARGET_USERNAME = "PoeBeauPng";
    public static final double RANGE = 15.0; // the range that animals can see her.

    public static boolean isAnimalCharmer(PlayerEntity player) {
        return player.getGameProfile().getName().equalsIgnoreCase(TARGET_USERNAME);
    }
}

// quick note this is quite literally a copy of the RawEaterHelper class.