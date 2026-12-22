package net.xansidev.ability.mermaid;

import java.util.Optional;

public enum MermaidStyleStatus {
    APPLIED(0, "screen.abberationz.mermaid.status.applied"),
    RESET(1, "screen.abberationz.mermaid.status.reset"),
    PROTOCOL_MISMATCH(2, "abberationz.ability.result.protocol_mismatch"),
    CONFIG_INVALID(3, "abberationz.ability.result.config_invalid"),
    MISSING_PERMISSION(4, "screen.abberationz.mermaid.error.no_role"),
    INVALID_REQUEST(5, "screen.abberationz.mermaid.error.invalid"),
    RATE_LIMITED(6, "screen.abberationz.mermaid.error.rate_limited"),
    SAVE_FAILED(7, "screen.abberationz.mermaid.error.save_failed"),
    UNAVAILABLE(8, "screen.abberationz.mermaid.error.unavailable");

    private final int wireId;
    private final String translationKey;

    MermaidStyleStatus(int wireId, String translationKey) {
        this.wireId = wireId;
        this.translationKey = translationKey;
    }

    public int wireId() {
        return wireId;
    }

    public String translationKey() {
        return translationKey;
    }

    public static Optional<MermaidStyleStatus> fromWireId(int wireId) {
        for (MermaidStyleStatus value : values()) {
            if (value.wireId == wireId) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
