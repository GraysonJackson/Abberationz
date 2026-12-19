package net.xansidev.ability.net;

import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Uuids;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;

public record SelectTargetPayload(
        int protocolVersion,
        int entityId,
        UUID targetUuid
) implements CustomPayload {
    public static final CustomPayload.Id<SelectTargetPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("ability_select_target"));

    public static final PacketCodec<RegistryByteBuf, SelectTargetPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, SelectTargetPayload::protocolVersion,
            PacketCodecs.VAR_INT, SelectTargetPayload::entityId,
            Uuids.PACKET_CODEC, SelectTargetPayload::targetUuid,
            SelectTargetPayload::new
    );

    public SelectTargetPayload {
        targetUuid = targetUuid == null ? AbilityProtocol.ZERO_UUID : targetUuid;
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
