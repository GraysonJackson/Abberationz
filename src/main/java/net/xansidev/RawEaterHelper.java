package net.xansidev;

import net.minecraft.entity.player.PlayerEntity;

public class RawEaterHelper {
    private static final String TARGET_USERNAME = "K0so"; // change back to k0so or koso whatever it is, I am swapping it out for testing.

    public static boolean isRawEater(PlayerEntity player) {
        return player.getGameProfile().getName().equalsIgnoreCase(TARGET_USERNAME);
    }
}

// hi ace, lol.