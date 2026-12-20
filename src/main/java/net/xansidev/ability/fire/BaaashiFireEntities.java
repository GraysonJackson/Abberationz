package net.xansidev.ability.fire;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.xansidev.Abberationz;

public final class BaaashiFireEntities {
    public static final EntityType<BaaashiFireballEntity> FIREBALL = Registry.register(
            Registries.ENTITY_TYPE,
            Abberationz.id("baaashi_fireball"),
            EntityType.Builder.<BaaashiFireballEntity>create(BaaashiFireballEntity::new, SpawnGroup.MISC)
                    .dimensions(0.3125f, 0.3125f)
                    .maxTrackingRange(4)
                    .trackingTickInterval(2)
                    .disableSaving()
                    .build("baaashi_fireball")
    );

    private static boolean initialized;

    private BaaashiFireEntities() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        // Static initializer registers FIREBALL.
    }
}
