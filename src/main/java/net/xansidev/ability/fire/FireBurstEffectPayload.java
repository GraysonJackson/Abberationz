package net.xansidev.ability.fire;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record FireBurstEffectPayload(
        int protocolVersion, double x, double y, double z, double radius, int hitCount)
        implements CustomPayload {
    public static final CustomPayload.Id<FireBurstEffectPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("fire_burst_effect"));

    public static final PacketCodec<RegistryByteBuf, FireBurstEffectPayload> CODEC =
            CustomPayload.codecOf(FireBurstEffectPayload::write, FireBurstEffectPayload::read);

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeDouble(radius);
        PacketCodecs.VAR_INT.encode(buf, hitCount);
    }

    private static FireBurstEffectPayload read(RegistryByteBuf buf) {
        return new FireBurstEffectPayload(
                PacketCodecs.VAR_INT.decode(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                PacketCodecs.VAR_INT.decode(buf)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
