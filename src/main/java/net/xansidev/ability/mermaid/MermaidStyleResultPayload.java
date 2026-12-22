package net.xansidev.ability.mermaid;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record MermaidStyleResultPayload(
        int protocolVersion,
        int requestId,
        boolean accepted,
        int statusCode,
        String tailKey,
        int model,
        int tailColor,
        boolean hasGradient,
        int gradientColor,
        boolean hasCustomPreference
) implements CustomPayload {
    public static final int MAX_TAIL_KEY_LENGTH = 32;

    public static final CustomPayload.Id<MermaidStyleResultPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("mermaid_style_result"));

    public static final PacketCodec<RegistryByteBuf, MermaidStyleResultPayload> CODEC =
            CustomPayload.codecOf(MermaidStyleResultPayload::write, MermaidStyleResultPayload::read);

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        PacketCodecs.VAR_INT.encode(buf, requestId);
        PacketCodecs.BOOL.encode(buf, accepted);
        PacketCodecs.VAR_INT.encode(buf, statusCode);
        PacketCodecs.string(MAX_TAIL_KEY_LENGTH).encode(buf, tailKey == null ? "" : tailKey);
        PacketCodecs.VAR_INT.encode(buf, model);
        PacketCodecs.VAR_INT.encode(buf, tailColor);
        PacketCodecs.BOOL.encode(buf, hasGradient);
        PacketCodecs.VAR_INT.encode(buf, gradientColor);
        PacketCodecs.BOOL.encode(buf, hasCustomPreference);
    }

    private static MermaidStyleResultPayload read(RegistryByteBuf buf) {
        return new MermaidStyleResultPayload(
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.string(MAX_TAIL_KEY_LENGTH).decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
