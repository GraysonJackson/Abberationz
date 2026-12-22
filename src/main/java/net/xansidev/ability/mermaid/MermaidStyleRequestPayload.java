package net.xansidev.ability.mermaid;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.xansidev.Abberationz;

public record MermaidStyleRequestPayload(
        int protocolVersion,
        int requestId,
        int operation,
        String tailKey,
        int tailColor,
        boolean hasGradient,
        int gradientColor
) implements CustomPayload {
    public static final int OP_APPLY = 0;
    public static final int OP_RESET = 1;
    public static final int MAX_TAIL_KEY_LENGTH = 32;

    public static final CustomPayload.Id<MermaidStyleRequestPayload> ID =
            new CustomPayload.Id<>(Abberationz.id("mermaid_style_request"));

    public static final PacketCodec<RegistryByteBuf, MermaidStyleRequestPayload> CODEC =
            CustomPayload.codecOf(MermaidStyleRequestPayload::write, MermaidStyleRequestPayload::read);

    private void write(RegistryByteBuf buf) {
        PacketCodecs.VAR_INT.encode(buf, protocolVersion);
        PacketCodecs.VAR_INT.encode(buf, requestId);
        PacketCodecs.VAR_INT.encode(buf, operation);
        PacketCodecs.string(MAX_TAIL_KEY_LENGTH).encode(buf, tailKey == null ? "" : tailKey);
        PacketCodecs.VAR_INT.encode(buf, tailColor);
        PacketCodecs.BOOL.encode(buf, hasGradient);
        PacketCodecs.VAR_INT.encode(buf, gradientColor);
    }

    private static MermaidStyleRequestPayload read(RegistryByteBuf buf) {
        return new MermaidStyleRequestPayload(
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.string(MAX_TAIL_KEY_LENGTH).decode(buf),
                PacketCodecs.VAR_INT.decode(buf),
                PacketCodecs.BOOL.decode(buf),
                PacketCodecs.VAR_INT.decode(buf)
        );
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
