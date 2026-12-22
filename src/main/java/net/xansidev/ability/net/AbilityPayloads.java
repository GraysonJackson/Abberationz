package net.xansidev.ability.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.xansidev.ability.compulsion.PlayerCompulsionPayload;
import net.xansidev.ability.fire.FireBurstEffectPayload;
import net.xansidev.ability.mermaid.MermaidStatePayload;
import net.xansidev.ability.mermaid.MermaidStyleRequestPayload;
import net.xansidev.ability.mermaid.MermaidStyleResultPayload;
import net.xansidev.ability.orders.GhostyOrderStatusPayload;
import net.xansidev.ability.poe.PoeDoubleJumpPayload;
import net.xansidev.ability.shriek.ShriekBeamPayload;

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
        PayloadTypeRegistry.playS2C().register(MermaidStyleResultPayload.ID, MermaidStyleResultPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(GhostyOrderStatusPayload.ID, GhostyOrderStatusPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PlayerCompulsionPayload.ID, PlayerCompulsionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ShriekBeamPayload.ID, ShriekBeamPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(FireBurstEffectPayload.ID, FireBurstEffectPayload.CODEC);

        PayloadTypeRegistry.playC2S().register(SelectTargetPayload.ID, SelectTargetPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PerformAbilityPayload.ID, PerformAbilityPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PoeDoubleJumpPayload.ID, PoeDoubleJumpPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(MermaidStyleRequestPayload.ID, MermaidStyleRequestPayload.CODEC);
        registered = true;
    }
}
