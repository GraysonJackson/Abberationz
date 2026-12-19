package net.xansidev.util;

import net.minecraft.entity.player.PlayerEntity;

// helper class that basically just makes K0so idenifiable for making them unable to be attacked by zombies unless provoked.
// eg they will not actively seek him out. 
// also see; ZombieNeutralMixin.java

public class K0soHelper {
    public static boolean isK0so(PlayerEntity player) {
        return player != null && "K0so".equalsIgnoreCase(player.getGameProfile().getName());
    }
}
