package net.xansidev.ability.mermaid;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityProtocol;

public record MermaidStatePayload(
        int protocolVersion,
        int entityId,
        boolean entitled,
        boolean active,
        String tailKey,
        int model,
        int tailColor,
        boolean hasBra,
        int braColor,
        boolean hasGradient,
        int gradientColor,
        boolean glint,
        boolean permanent
) implements CustomPayload {
    public static final int MAX_TAIL_KEY_LENGTH = 32;

    public static final CustomPayload.Id<MermaidStatePayload> ID =
            new CustomPayload.Id<>(Abberationz.id("mermaid_state"));

    public static final PacketCodec<RegistryByteBuf, MermaidStatePayload> CODEC =
            CustomPayload.codecOf(MermaidStatePayload::write, MermaidStatePayload::read);

    public static MermaidStatePayload fromState(int entityId, MermaidPlayerState state) {
        MermaidPlayerState resolved = state == null ? MermaidPlayerState.INACTIVE : state;
        MermaidStyleConfig style = resolved.style();
        boolean entitled = resolved.entitled();
        return new MermaidStatePayload(
                AbilityProtocol.PROTOCOL_VERSION,
                entityId,
                entitled,
                entitled && resolved.wet(),
                style.tail(),
                style.model(),
                style.tailColor(),
                style.hasBra(),
                style.braColor(),
                style.hasGradient(),
                style.gradientColor(),
                style.glint(),
                style.permanent()
        );
    }

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        PacketCodecs.VAR_INT.encode(buf, entityId);
        PacketCodecs.BOOL.encode(buf, entitled);
        PacketCodecs.BOOL.encode(buf, active);
        PacketCodecs.string(MAX_TAIL_KEY_LENGTH).encode(buf, tailKey == null ? "" : tailKey);
        PacketCodecs.VAR_INT.encode(buf, model);
        PacketCodecs.VAR_INT.encode(buf, tailColor);
        PacketCodecs.BOOL.encode(buf, hasBra);
        PacketCodecs.VAR_INT.encode(buf, braColor);
        PacketCodecs.BOOL.encode(buf, hasGradient);
        PacketCodecs.VAR_INT.encode(buf, gradientColor);
        PacketCodecs.BOOL.encode(buf, glint);
        PacketCodecs.BOOL.encode(buf, permanent);
    }

    private static MermaidStatePayload read(RegistryByteBuf buf) {
        return new MermaidStatePayload(
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.string(MAX_TAIL_KEY_LENGTH).decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.BOOL.decode(buf)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
