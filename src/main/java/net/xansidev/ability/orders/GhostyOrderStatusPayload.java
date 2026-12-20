package net.xansidev.ability.orders;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;

public record GhostyOrderStatusPayload(
        int protocolVersion,
        boolean hasActiveOrder,
        int targetEntityId,
        int orderActionWireId,
        int remainingTicks
) implements CustomPayload {
    public static final CustomPayload.Id<GhostyOrderStatusPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("ghosty_order_status"));

    public static final PacketCodec<RegistryByteBuf, GhostyOrderStatusPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, GhostyOrderStatusPayload::protocolVersion,
            PacketCodecs.BOOL, GhostyOrderStatusPayload::hasActiveOrder,
            PacketCodecs.VAR_INT, GhostyOrderStatusPayload::targetEntityId,
            PacketCodecs.VAR_INT, GhostyOrderStatusPayload::orderActionWireId,
            PacketCodecs.VAR_INT, GhostyOrderStatusPayload::remainingTicks,
            GhostyOrderStatusPayload::new
    );

    public static GhostyOrderStatusPayload inactive() {
        return new GhostyOrderStatusPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                false,
                AbilityProtocol.NO_ENTITY_ID,
                0,
                0
        );
    }

    public static GhostyOrderStatusPayload active(int targetEntityId, int orderActionWireId, int remainingTicks) {
        return new GhostyOrderStatusPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                true,
                targetEntityId,
                orderActionWireId,
                Math.max(0, remainingTicks)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
