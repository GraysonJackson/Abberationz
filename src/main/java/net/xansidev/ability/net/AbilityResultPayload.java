package net.xansidev.ability.net;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record AbilityResultPayload(
        int protocolVersion,
        int actionWireId,
        int resultWireId,
        int requestId,
        boolean accepted,
        int cooldownRemainingTicks
) implements CustomPayload {
    public static final CustomPayload.Id<AbilityResultPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("ability_result"));

    public static final PacketCodec<RegistryByteBuf, AbilityResultPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, AbilityResultPayload::protocolVersion,
            PacketCodecs.VAR_INT, AbilityResultPayload::actionWireId,
            PacketCodecs.VAR_INT, AbilityResultPayload::resultWireId,
            PacketCodecs.VAR_INT, AbilityResultPayload::requestId,
            PacketCodecs.BOOL, AbilityResultPayload::accepted,
            PacketCodecs.VAR_INT, AbilityResultPayload::cooldownRemainingTicks,
            AbilityResultPayload::new
    );

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
