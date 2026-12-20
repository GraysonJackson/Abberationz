package net.xansidev.ability.poe;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record PoeDoubleJumpPayload(int protocolVersion) implements CustomPayload {
    public static final CustomPayload.Id<PoeDoubleJumpPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("poe_double_jump"));

    public static final PacketCodec<RegistryByteBuf, PoeDoubleJumpPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, PoeDoubleJumpPayload::protocolVersion,
            PoeDoubleJumpPayload::new
    );

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
