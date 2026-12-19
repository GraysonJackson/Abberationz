package net.xansidev.ability.net;

import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Uuids;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;

public record PerformAbilityPayload(
        int protocolVersion,
        int actionWireId,
        int requestId,
        boolean hasTarget,
        int targetEntityId,
        UUID targetUuid
) implements CustomPayload {
    public static final CustomPayload.Id<PerformAbilityPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("ability_perform"));

    public static final PacketCodec<RegistryByteBuf, PerformAbilityPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, PerformAbilityPayload::protocolVersion,
            PacketCodecs.VAR_INT, PerformAbilityPayload::actionWireId,
            PacketCodecs.VAR_INT, PerformAbilityPayload::requestId,
            PacketCodecs.BOOL, PerformAbilityPayload::hasTarget,
            PacketCodecs.VAR_INT, PerformAbilityPayload::targetEntityId,
            Uuids.PACKET_CODEC, PerformAbilityPayload::targetUuid,
            PerformAbilityPayload::new
    );

    public PerformAbilityPayload {
        targetUuid = targetUuid == null ? AbilityProtocol.ZERO_UUID : targetUuid;
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
