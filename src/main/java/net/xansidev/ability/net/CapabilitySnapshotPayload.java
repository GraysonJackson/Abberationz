package net.xansidev.ability.net;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record CapabilitySnapshotPayload(
        int protocolVersion,
        int permissionMask,
        boolean configValid,
        int ordersCooldownTicks,
        int shriekCooldownTicks,
        int fireballCooldownTicks,
        int burstCooldownTicks
) implements CustomPayload {
    public static final CustomPayload.Id<CapabilitySnapshotPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("ability_capabilities"));

    public static final PacketCodec<RegistryByteBuf, CapabilitySnapshotPayload> CODEC =
            CustomPayload.codecOf(CapabilitySnapshotPayload::write, CapabilitySnapshotPayload::read);

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        PacketCodecs.VAR_INT.encode(buf, permissionMask);
        PacketCodecs.BOOL.encode(buf, configValid);
        PacketCodecs.VAR_INT.encode(buf, ordersCooldownTicks);
        PacketCodecs.VAR_INT.encode(buf, shriekCooldownTicks);
        PacketCodecs.VAR_INT.encode(buf, fireballCooldownTicks);
        PacketCodecs.VAR_INT.encode(buf, burstCooldownTicks);
    }

    private static CapabilitySnapshotPayload read(RegistryByteBuf buf) {
        return new CapabilitySnapshotPayload(
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
