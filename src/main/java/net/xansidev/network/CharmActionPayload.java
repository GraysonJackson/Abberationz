package net.xansidev.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record CharmActionPayload(int entityId, int action) implements CustomPayload {
    public static final CustomPayload.Id<CharmActionPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("charm_action"));

    public static final PacketCodec<RegistryByteBuf, CharmActionPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, CharmActionPayload::entityId,
            PacketCodecs.VAR_INT, CharmActionPayload::action,
            CharmActionPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}