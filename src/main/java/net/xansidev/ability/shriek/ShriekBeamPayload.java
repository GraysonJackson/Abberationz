package net.xansidev.ability.shriek;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record ShriekBeamPayload(
        int protocolVersion,
        double startX,
        double startY,
        double startZ,
        double endX,
        double endY,
        double endZ,
        boolean hit
) implements CustomPayload {
    public static final CustomPayload.Id<ShriekBeamPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("shriek_beam"));

    public static final PacketCodec<RegistryByteBuf, ShriekBeamPayload> CODEC =
            CustomPayload.codecOf(ShriekBeamPayload::write, ShriekBeamPayload::read);

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        buf.writeDouble(startX);
        buf.writeDouble(startY);
        buf.writeDouble(startZ);
        buf.writeDouble(endX);
        buf.writeDouble(endY);
        buf.writeDouble(endZ);
        PacketCodecs.BOOL.encode(buf, hit);
    }

    private static ShriekBeamPayload read(RegistryByteBuf buf) {
        return new ShriekBeamPayload(
                PacketCodecs.VAR_INT.decode(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                PacketCodecs.BOOL.decode(buf)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
