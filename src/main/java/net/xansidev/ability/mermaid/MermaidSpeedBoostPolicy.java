package net.xansidev.ability.mermaid;

public final class MermaidSpeedBoostPolicy {
    public static final int DURATION_TICKS = 20;
    public static final int REFRESH_THRESHOLD_TICKS = 10;
    public static final int AMPLIFIER = 0;

    private MermaidSpeedBoostPolicy() {
    }

    public static boolean shouldApply(
            boolean entitled,
            boolean waterSpeedBoostEnabled,
            boolean waterOrBubbleContact,
            boolean hasActiveEffect,
            int activeAmplifier,
            int activeDurationTicks,
            boolean activeInfinite
    ) {
        if (!entitled || !waterSpeedBoostEnabled || !waterOrBubbleContact) {
            return false;
        }
        if (!hasActiveEffect) {
            return true;
        }
        // Leave stronger or infinite effects untouched.
        if (activeAmplifier > AMPLIFIER || (activeAmplifier == AMPLIFIER && activeInfinite)) {
            return false;
        }
        // Refresh only when a same-strength (or weaker) non-infinite effect is near expiry.
        return activeAmplifier < AMPLIFIER || activeDurationTicks <= REFRESH_THRESHOLD_TICKS;
    }
}
