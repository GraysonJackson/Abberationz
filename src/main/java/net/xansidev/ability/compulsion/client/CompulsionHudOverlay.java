package net.xansidev.ability.compulsion.client;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.xansidev.ability.AbilityAction;

public final class CompulsionHudOverlay {
    private static final int COLOR_BG = 0xA8101218;
    private static final int COLOR_TOP_ACCENT = 0xFFE6C267;
    private static final int COLOR_BORDER = 0x806B7285;
    private static final int COLOR_TEXT = 0xFFFFE8A3;
    private static final int COLOR_TEXT_PAUSED = 0xFFD0D5E0;

    private static final int PAD_X = 8;
    private static final int PAD_Y = 4;
    private static final int TOP_Y = 12;

    private static boolean initialized;

    private CompulsionHudOverlay() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        HudRenderCallback.EVENT.register(CompulsionHudOverlay::render);
    }

    private static void render(DrawContext context, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.hudHidden || client.player == null || !client.player.isAlive() || client.player.isSpectator()) {
            return;
        }

        ClientCompulsionState.State state = ClientCompulsionState.get();
        if (!state.active()) {
            return;
        }

        Text orderLabel = AbilityAction.fromWireId(state.orderActionWireId())
                .map(action -> Text.translatable(action.translationKey()))
                .orElseGet(() -> Text.literal("Order"));
        String source = state.sourceName().isEmpty() ? "?" : state.sourceName();
        int seconds = ClientCompulsionState.remainingSeconds();

        boolean paused = client.currentScreen != null
                || client.player.hasVehicle()
                || client.player.isSwimming()
                || client.player.isFallFlying()
                || client.player.isSleeping()
                || !state.hasWaypoint();

        Text banner = Text.translatable("hud.abberationz.compelled.label", orderLabel, source, seconds);
        if (paused) {
            banner = banner.copy().append(Text.translatable("hud.abberationz.compelled.paused"));
        }

        TextRenderer textRenderer = client.textRenderer;
        int textWidth = textRenderer.getWidth(banner);
        int boxWidth = textWidth + PAD_X * 2;
        int boxHeight = textRenderer.fontHeight + PAD_Y * 2;
        int screenWidth = client.getWindow().getScaledWidth();
        int x = (screenWidth - boxWidth) / 2;
        int y = TOP_Y;

        context.fill(x, y, x + boxWidth, y + boxHeight, COLOR_BG);
        context.fill(x, y, x + boxWidth, y + 1, COLOR_TOP_ACCENT);
        context.fill(x, y + boxHeight - 1, x + boxWidth, y + boxHeight, COLOR_BORDER);
        context.fill(x, y, x + 1, y + boxHeight, COLOR_BORDER);
        context.fill(x + boxWidth - 1, y, x + boxWidth, y + boxHeight, COLOR_BORDER);

        int textColor = paused ? COLOR_TEXT_PAUSED : COLOR_TEXT;
        context.drawTextWithShadow(textRenderer, banner, x + PAD_X, y + PAD_Y, textColor);
    }
}
