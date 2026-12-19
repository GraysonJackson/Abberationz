package net.xansidev;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;

public class HauntsHelper {
    private static final String TARGET_USERNAME = "HauntsTheRabbit";

    public static boolean isHaunts(PlayerEntity player) {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) return true;
        return player.getGameProfile().getName().equalsIgnoreCase(TARGET_USERNAME);
    }
}

// Another helper lol, will use these until i die