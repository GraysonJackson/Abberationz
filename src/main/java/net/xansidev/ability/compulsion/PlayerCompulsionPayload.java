package net.xansidev.ability.compulsion;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;

public record PlayerCompulsionPayload(
        int protocolVersion,
        long revision,
        boolean active,
        int orderActionWireId,
        String sourceName,
        int remainingTicks,
        boolean hasWaypoint,
        double waypointX,
        double waypointY,
        double waypointZ,
        boolean allowJump,
        boolean hasCombatAim,
        float combatYaw,
        float combatPitch,
        boolean automatedRangedUse
) implements CustomPayload {
    public static final int MAX_SOURCE_NAME_LENGTH = 64;

    public static final CustomPayload.Id<PlayerCompulsionPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("player_compulsion"));

    public static final PacketCodec<RegistryByteBuf, PlayerCompulsionPayload> CODEC =
            CustomPayload.codecOf(PlayerCompulsionPayload::write, PlayerCompulsionPayload::read);

    public PlayerCompulsionPayload {
        sourceName = clampSourceName(sourceName);
    }

    public static PlayerCompulsionPayload inactive(long revision) {
        return new PlayerCompulsionPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                revision,
                false,
                0,
                "",
                0,
                false,
                0.0,
                0.0,
                0.0,
                false,
                false,
                0.0f,
                0.0f,
                false
        );
    }

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        buf.writeVarLong(revision);
        PacketCodecs.BOOL.encode(buf, active);
        PacketCodecs.VAR_INT.encode(buf, orderActionWireId);
        PacketCodecs.string(MAX_SOURCE_NAME_LENGTH).encode(buf, sourceName);
        PacketCodecs.VAR_INT.encode(buf, remainingTicks);
        PacketCodecs.BOOL.encode(buf, hasWaypoint);
        buf.writeDouble(waypointX);
        buf.writeDouble(waypointY);
        buf.writeDouble(waypointZ);
        PacketCodecs.BOOL.encode(buf, allowJump);
        PacketCodecs.BOOL.encode(buf, hasCombatAim);
        buf.writeFloat(combatYaw);
        buf.writeFloat(combatPitch);
        PacketCodecs.BOOL.encode(buf, automatedRangedUse);
    }

    private static PlayerCompulsionPayload read(RegistryByteBuf buf) {
        return new PlayerCompulsionPayload(
                PacketCodecs.VAR_INT.decode(buf),
                buf.readVarLong(),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.string(MAX_SOURCE_NAME_LENGTH).decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                buf.readFloat(),
                buf.readFloat(),
                PacketCodecs.BOOL.decode(buf)
        );
    }

    private static String clampSourceName(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.length() > MAX_SOURCE_NAME_LENGTH
                ? raw.substring(0, MAX_SOURCE_NAME_LENGTH)
                : raw;
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
