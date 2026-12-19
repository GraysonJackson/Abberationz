package net.xansidev.ability.mermaid;

public final class MermaidStateLogic {
    private MermaidStateLogic() {
    }

    public static MermaidPlayerState step(
        MermaidPlayerState current,
        boolean entitled,
        boolean waterOrBubbleContact,
        boolean rainContact,
        boolean allowRainActivation,
        int dryOutTicks,
        MermaidStyleConfig style
    ) {
        if (!entitled) {
            return MermaidPlayerState.INACTIVE;
        }
        MermaidStyleConfig resolvedStyle = style == null ? MermaidStyleConfig.DEFAULT : style;
        int clampedDryOutTicks = Math.max(0, dryOutTicks);
        boolean rainTrigger = allowRainActivation && rainContact;
        if (waterOrBubbleContact || rainTrigger) {
            return new MermaidPlayerState(true, true, clampedDryOutTicks, resolvedStyle);
        }
        if (current != null && current.entitled() && current.dryTicksRemaining() > 0) {
            return new MermaidPlayerState(true, true, current.dryTicksRemaining() - 1, resolvedStyle);
        }
        return new MermaidPlayerState(true, false, 0, resolvedStyle);
    }

    public static MermaidPlayerState resetDry(boolean entitled, MermaidStyleConfig style) {
        if (!entitled) {
            return MermaidPlayerState.INACTIVE;
        }
        MermaidStyleConfig resolvedStyle = style == null ? MermaidStyleConfig.DEFAULT : style;
        return new MermaidPlayerState(true, false, 0, resolvedStyle);
    }
}
