package net.xansidev.ability.mermaid;

import java.util.Locale;

public record MermaidStyleConfig(
    String tail,
    int model,
    int tailColor,
    boolean hasBra,
    int braColor,
    boolean hasGradient,
    int gradientColor,
    boolean glint,
    boolean permanent
) {
    public static final int NO_COLOR = -1;
    public static final int MIN_MODEL = 0;
    public static final int MAX_MODEL = 2;
    public static final int MIN_RGB = 0x000000;
    public static final int MAX_RGB = 0xFFFFFF;

    public static final MermaidStyleConfig DEFAULT = new MermaidStyleConfig(
        "",
        0,
        NO_COLOR,
        false,
        NO_COLOR,
        false,
        NO_COLOR,
        false,
        false
    );

    public MermaidStyleConfig {
        if (tail == null) {
            throw new IllegalArgumentException("tail must not be null");
        }
        tail = normalizeTail(tail);
        if (!isValidStockTail(tail)) {
            throw new IllegalArgumentException("Invalid stock tail: '" + tail + "'");
        }
        if (model < MIN_MODEL || model > MAX_MODEL) {
            throw new IllegalArgumentException("model out of range [" + MIN_MODEL + ", " + MAX_MODEL + "]: " + model);
        }
        validateColor(tailColor, "tailColor");
        validateColor(braColor, "braColor");
        validateColor(gradientColor, "gradientColor");
    }

    public String mermodTexturePath() {
        return tail.isEmpty() ? "" : "mermod:textures/tail/" + tail + ".png";
    }

    public static String normalizeTail(String rawTail) {
        if (rawTail == null) {
            return "";
        }
        String lower = rawTail.trim().toLowerCase(Locale.ROOT);
        return "default".equals(lower) ? "" : lower;
    }

    public static boolean isValidStockTail(String rawTail) {
        if (rawTail == null) {
            return false;
        }
        String normalized = normalizeTail(rawTail);
        return normalized.isEmpty()
            || "ariel".equals(normalized)
            || "h2o".equals(normalized)
            || "siren".equals(normalized);
    }

    public static int defaultModelForTail(String rawTail) {
        return switch (normalizeTail(rawTail)) {
            case "h2o" -> 1;
            case "siren" -> 2;
            default -> 0;
        };
    }

    public static boolean isValidColor(int color) {
        return color == NO_COLOR || (color >= MIN_RGB && color <= MAX_RGB);
    }

    private static void validateColor(int color, String fieldName) {
        if (!isValidColor(color)) {
            throw new IllegalArgumentException(
                fieldName + " must be " + NO_COLOR + " or in range [0x000000, 0xFFFFFF]: " + color
            );
        }
    }
}
