package net.xansidev.ability.mermaid;

import java.util.Objects;

public record MermaidStylePreference(
    String tail,
    int tailColor,
    boolean hasGradient,
    int gradientColor
) {
    public MermaidStylePreference {
        if (tail == null) {
            throw new IllegalArgumentException("tail must not be null");
        }
        tail = MermaidStyleConfig.normalizeTail(tail);
        if (!MermaidStyleConfig.isValidStockTail(tail)) {
            throw new IllegalArgumentException("Invalid stock tail: '" + tail + "'");
        }
        if (!MermaidStyleConfig.isValidColor(tailColor)) {
            throw new IllegalArgumentException("Invalid tailColor: " + tailColor);
        }
        if (!MermaidStyleConfig.isValidColor(gradientColor)) {
            throw new IllegalArgumentException("Invalid gradientColor: " + gradientColor);
        }
        if (!hasGradient) {
            gradientColor = MermaidStyleConfig.NO_COLOR;
        }
    }

    public int model() {
        return MermaidStyleConfig.defaultModelForTail(tail);
    }

    public MermaidStyleConfig applyTo(MermaidStyleConfig base) {
        MermaidStyleConfig effectiveBase = base == null ? MermaidStyleConfig.DEFAULT : base;
        return new MermaidStyleConfig(
                tail,
                model(),
                tailColor,
                effectiveBase.hasBra(),
                effectiveBase.braColor(),
                hasGradient,
                hasGradient ? gradientColor : MermaidStyleConfig.NO_COLOR,
                effectiveBase.glint(),
                effectiveBase.permanent()
        );
    }

    public static MermaidStylePreference fromEffectiveStyle(MermaidStyleConfig style) {
        MermaidStyleConfig resolved = style == null ? MermaidStyleConfig.DEFAULT : style;
        return new MermaidStylePreference(
                resolved.tail(),
                resolved.tailColor(),
                resolved.hasGradient(),
                resolved.hasGradient() ? resolved.gradientColor() : MermaidStyleConfig.NO_COLOR
        );
    }

    public static boolean isValidRawTail(String rawTail) {
        if (rawTail == null) {
            return false;
        }
        return MermaidStyleConfig.isValidStockTail(rawTail);
    }

    public static MermaidStyleConfig resolveEffective(
            MermaidStyleConfig adminBase,
            MermaidStylePreference preference
    ) {
        MermaidStyleConfig base = adminBase == null ? MermaidStyleConfig.DEFAULT : adminBase;
        return preference == null ? base : preference.applyTo(base);
    }

    public static boolean isEquivalentApply(
            MermaidStylePreference existing,
            MermaidStylePreference incoming
    ) {
        return Objects.equals(existing, incoming);
    }
}
