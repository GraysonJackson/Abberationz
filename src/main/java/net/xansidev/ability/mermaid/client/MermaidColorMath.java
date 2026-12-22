package net.xansidev.ability.mermaid.client;

import java.util.Locale;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import net.xansidev.ability.mermaid.MermaidStyleConfig;

public final class MermaidColorMath {
    public static final int DEFAULT_GRADIENT_BASE_RGB = 0x2DD4BF;
    public static final int DEFAULT_GRADIENT_FIN_RGB = 0x1D4ED8;
    private static final Pattern HEX_PATTERN = Pattern.compile("^#?[0-9a-fA-F]{6}$");

    private MermaidColorMath() {
    }

    public static float[] rgbToHsv(int rgb) {
        int clamped = rgb & 0xFFFFFF;
        float r = ((clamped >> 16) & 0xFF) / 255.0f;
        float g = ((clamped >> 8) & 0xFF) / 255.0f;
        float b = (clamped & 0xFF) / 255.0f;

        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;

        float h;
        if (delta == 0.0f) {
            h = 0.0f;
        } else if (max == r) {
            h = 60.0f * (((g - b) / delta) % 6.0f);
        } else if (max == g) {
            h = 60.0f * (((b - r) / delta) + 2.0f);
        } else {
            h = 60.0f * (((r - g) / delta) + 4.0f);
        }
        if (h < 0.0f) {
            h += 360.0f;
        }

        float s = max == 0.0f ? 0.0f : delta / max;
        return new float[]{h, s, max};
    }

    public static int hsvToRgb(float hDeg, float s, float v) {
        float h = ((hDeg % 360.0f) + 360.0f) % 360.0f;
        float sat = clamp01(s);
        float val = clamp01(v);

        float c = val * sat;
        float x = c * (1.0f - Math.abs(((h / 60.0f) % 2.0f) - 1.0f));
        float m = val - c;

        float r;
        float g;
        float b;
        if (h < 60.0f) {
            r = c; g = x; b = 0.0f;
        } else if (h < 120.0f) {
            r = x; g = c; b = 0.0f;
        } else if (h < 180.0f) {
            r = 0.0f; g = c; b = x;
        } else if (h < 240.0f) {
            r = 0.0f; g = x; b = c;
        } else if (h < 300.0f) {
            r = x; g = 0.0f; b = c;
        } else {
            r = c; g = 0.0f; b = x;
        }

        int ri = clampByte(Math.round((r + m) * 255.0f));
        int gi = clampByte(Math.round((g + m) * 255.0f));
        int bi = clampByte(Math.round((b + m) * 255.0f));
        return (ri << 16) | (gi << 8) | bi;
    }

    public static OptionalInt parseHex(String input) {
        if (input == null) {
            return OptionalInt.empty();
        }
        String trimmed = input.trim();
        if (!HEX_PATTERN.matcher(trimmed).matches()) {
            return OptionalInt.empty();
        }
        String digits = trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
        return OptionalInt.of(Integer.parseInt(digits, 16));
    }

    public static String formatHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    public static int lerpRgb(float t, int startRgb, int endRgb) {
        float clamped = clamp01(t);
        int sr = (startRgb >> 16) & 0xFF;
        int sg = (startRgb >> 8) & 0xFF;
        int sb = startRgb & 0xFF;
        int er = (endRgb >> 16) & 0xFF;
        int eg = (endRgb >> 8) & 0xFF;
        int eb = endRgb & 0xFF;
        int r = clampByte(Math.round(sr + (er - sr) * clamped));
        int g = clampByte(Math.round(sg + (eg - sg) * clamped));
        int b = clampByte(Math.round(sb + (eb - sb) * clamped));
        return (r << 16) | (g << 8) | b;
    }

    public static int defaultGradientFinFor(int baseColor) {
        if (baseColor == MermaidStyleConfig.NO_COLOR) {
            return DEFAULT_GRADIENT_FIN_RGB;
        }
        float[] hsv = rgbToHsv(baseColor);
        float finHue = (hsv[0] + 55.0f) % 360.0f;
        float finSat = Math.max(0.55f, hsv[1]);
        float finVal = hsv[2] > 0.5f ? Math.max(0.35f, hsv[2] - 0.25f) : Math.min(0.95f, hsv[2] + 0.35f);
        return hsvToRgb(finHue, finSat, finVal);
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || value < 0.0f) {
            return 0.0f;
        }
        return Math.min(1.0f, value);
    }

    private static int clampByte(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
