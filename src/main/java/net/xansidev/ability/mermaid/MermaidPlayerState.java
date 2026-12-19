package net.xansidev.ability.mermaid;

import java.util.Objects;

public record MermaidPlayerState(
    boolean entitled,
    boolean wet,
    int dryTicksRemaining,
    MermaidStyleConfig style
) {
    public static final MermaidPlayerState INACTIVE = new MermaidPlayerState(
        false,
        false,
        0,
        MermaidStyleConfig.DEFAULT
    );

    public MermaidPlayerState {
        if (dryTicksRemaining < 0) {
            throw new IllegalArgumentException("dryTicksRemaining must be >= 0: " + dryTicksRemaining);
        }
        style = Objects.requireNonNull(style, "style");
    }

    public boolean isVisuallyTransformed() {
        return entitled && (wet || style.permanent());
    }
}
