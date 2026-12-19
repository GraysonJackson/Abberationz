package net.xansidev.ability.net;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record AbilityPresentationPayload(
        int protocolVersion,
        int stateKindWireId,
        int subjectEntityId,
        boolean active,
        int remainingTicks
) implements CustomPayload {
    public static final CustomPayload.Id<AbilityPresentationPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("ability_presentation"));

    public static final PacketCodec<RegistryByteBuf, AbilityPresentationPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, AbilityPresentationPayload::protocolVersion,
            PacketCodecs.VAR_INT, AbilityPresentationPayload::stateKindWireId,
            PacketCodecs.VAR_INT, AbilityPresentationPayload::subjectEntityId,
            PacketCodecs.BOOL, AbilityPresentationPayload::active,
            PacketCodecs.VAR_INT, AbilityPresentationPayload::remainingTicks,
            AbilityPresentationPayload::new
    );

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
