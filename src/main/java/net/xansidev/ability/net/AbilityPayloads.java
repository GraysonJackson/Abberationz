package net.xansidev.ability.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.xansidev.ability.mermaid.MermaidStatePayload;
import net.xansidev.ability.orders.GhostyOrderStatusPayload;

public final class AbilityPayloads {
    private static boolean registered;

    private AbilityPayloads() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        PayloadTypeRegistry.playS2C().register(CapabilitySnapshotPayload.ID, CapabilitySnapshotPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(AbilityResultPayload.ID, AbilityResultPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(AbilityPresentationPayload.ID, AbilityPresentationPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(MermaidStatePayload.ID, MermaidStatePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(GhostyOrderStatusPayload.ID, GhostyOrderStatusPayload.CODEC);

        PayloadTypeRegistry.playC2S().register(SelectTargetPayload.ID, SelectTargetPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PerformAbilityPayload.ID, PerformAbilityPayload.CODEC);
        registered = true;
    }
}
