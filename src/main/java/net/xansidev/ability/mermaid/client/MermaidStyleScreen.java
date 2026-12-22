package net.xansidev.ability.mermaid.client;

import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.client.AbilityClientNetworking;
import net.xansidev.ability.client.ClientAbilityState;
import net.xansidev.ability.mermaid.MermaidStyleConfig;
import net.xansidev.ability.mermaid.MermaidStylePreference;
import net.xansidev.ability.mermaid.MermaidStyleRequestPayload;
import net.xansidev.ability.mermaid.MermaidStyleResultPayload;
import net.xansidev.ability.mermaid.MermaidStyleStatus;
import org.lwjgl.glfw.GLFW;

public class MermaidStyleScreen extends Screen {
    private static final int PANEL_W = 310;
    private static final int PANEL_H = 172;

    private static final int PAD_X = 8;
    private static final int TAIL_ROW_Y = 19;
    private static final int TAIL_BTN_H = 16;
    private static final int TAIL_BTN_GAP = 4;

    private static final int LEFT_X_OFFSET = PAD_X;
    private static final int LEFT_W = 196;
    private static final int TAB_Y = 40;
    private static final int TAB_H = 14;
    private static final int SLIDER_H = 13;
    private static final int HUE_Y = 58;
    private static final int SAT_Y = 74;
    private static final int BRI_Y = 90;
    private static final int HEX_Y = 109;
    private static final int HEX_H = 16;

    private static final int PREVIEW_X_OFFSET = LEFT_X_OFFSET + LEFT_W + 8;
    private static final int PREVIEW_Y = 40;
    private static final int PREVIEW_W = PANEL_W - PREVIEW_X_OFFSET - PAD_X;
    private static final int PREVIEW_H = 85;

    private static final int STATUS_Y = 131;
    private static final int FOOTER_Y = 146;
    private static final int FOOTER_H = 18;

    private static final int COLOR_PANEL_BG = 0xE6101B24;
    private static final int COLOR_PANEL_BORDER = 0xFF4CA8B8;
    private static final int COLOR_SUBPANEL_BG = 0xCC0B131A;
    private static final int COLOR_SUBPANEL_BORDER = 0xFF335666;
    private static final int COLOR_BTN_BG = 0xFF1B2B38;
    private static final int COLOR_BTN_HOVER = 0xFF284152;
    private static final int COLOR_BTN_BORDER = 0xFF517284;
    private static final int COLOR_BTN_SELECTED_BG = 0xFF1C4F5C;
    private static final int COLOR_BTN_SELECTED_BORDER = 0xFF5EF0E0;
    private static final int COLOR_BTN_DISABLED_BG = 0xFF141B21;
    private static final int COLOR_BTN_DISABLED_BORDER = 0xFF2D3942;
    private static final int COLOR_APPLY_BG = 0xFF1B4D3E;
    private static final int COLOR_APPLY_HOVER = 0xFF256B56;
    private static final int COLOR_APPLY_BORDER = 0xFF5CE0B3;
    private static final int COLOR_RESET_BG = 0xFF3B2828;
    private static final int COLOR_RESET_HOVER = 0xFF543636;
    private static final int COLOR_RESET_BORDER = 0xFFC47A7A;
    private static final int COLOR_TITLE = 0xFFE6FAFC;
    private static final int COLOR_TEXT = 0xFFF0F6FA;
    private static final int COLOR_MUTED = 0xFF9EB4C2;
    private static final int COLOR_DISABLED_TEXT = 0xFF647582;
    private static final int COLOR_PENDING = 0xFFEED37F;
    private static final int COLOR_OK = 0xFF7FF0B4;
    private static final int COLOR_ERROR = 0xFFFF8080;

    private static final String[] TAIL_KEYS = {"", "ariel", "h2o", "siren"};
    private static final Text[] TAIL_LABELS = {
            Text.translatable("screen.abberationz.mermaid.tail.default"),
            Text.translatable("screen.abberationz.mermaid.tail.ariel"),
            Text.translatable("screen.abberationz.mermaid.tail.h2o"),
            Text.translatable("screen.abberationz.mermaid.tail.siren")
    };

    private static final AtomicInteger NEXT_REQUEST_ID = new AtomicInteger(1);

    private final Consumer<MermaidStyleResultPayload> resultListener = this::handleResult;

    private MermaidStylePreference savedSnapshot;
    private String draftTail;
    private int draftTailColor;
    private boolean draftHasGradient;
    private int draftGradientColor;

    private boolean editingFin;
    private float hue = 175.0f;
    private float saturation = 0.78f;
    private float brightness = 0.83f;
    private boolean hexInvalid;
    private boolean updatingHexField;

    private int activeSlider = -1; // 0=hue, 1=sat, 2=bri
    private int focusedSlider = -1;
    private final MermaidPendingRequest pendingRequest = new MermaidPendingRequest();
    private Text statusMessage;
    private int statusColor = COLOR_MUTED;
    private TextFieldWidget hexField;
    private String lastHexText = "";

    public MermaidStyleScreen() {
        super(Text.translatable("screen.abberationz.mermaid.title"));
        MinecraftClient mc = MinecraftClient.getInstance();
        MermaidStyleConfig current = mc.player != null
                ? ClientMermaidState.stateFor(mc.player).style()
                : MermaidStyleConfig.DEFAULT;
        this.savedSnapshot = MermaidStylePreference.fromEffectiveStyle(current);
        this.draftTail = savedSnapshot.tail();
        this.draftTailColor = savedSnapshot.tailColor();
        this.draftHasGradient = savedSnapshot.hasGradient();
        this.draftGradientColor = savedSnapshot.gradientColor();
        this.editingFin = false;
        syncHsvFromActiveColor();
        this.statusMessage = Text.translatable("screen.abberationz.mermaid.status.ready");
    }

    public static void openIfAllowed(MinecraftClient client) {
        if (client == null || client.player == null) {
            return;
        }
        if (!ClientPlayNetworking.canSend(MermaidStyleRequestPayload.ID)) {
            client.player.sendMessage(Text.translatable("screen.abberationz.mermaid.error.unavailable"), true);
            return;
        }
        boolean configValid = ClientAbilityState.snapshot()
                .map(ClientAbilityState.Snapshot::configValid)
                .orElse(false);
        if (!configValid) {
            client.player.sendMessage(Text.translatable("abberationz.ability.result.config_invalid"), true);
            return;
        }
        if (!ClientAbilityState.hasPermission(AbilityPermission.MERMAID)) {
            client.player.sendMessage(Text.translatable("screen.abberationz.mermaid.error.no_role"), true);
            return;
        }
        client.setScreen(new MermaidStyleScreen());
    }

    private static int nextRequestId() {
        return NEXT_REQUEST_ID.getAndUpdate(prev -> prev == Integer.MAX_VALUE ? 1 : prev + 1);
    }

    private int px() {
        return (width - PANEL_W) / 2;
    }

    private int py() {
        return (height - PANEL_H) / 2;
    }

    private int activeColor() {
        return editingFin ? draftGradientColor : draftTailColor;
    }

    private void setActiveColor(int color) {
        if (editingFin) {
            draftGradientColor = color;
        } else {
            draftTailColor = color;
        }
    }

    private boolean isDirty() {
        if (hexInvalid) {
            return true;
        }
        return !draftTail.equals(savedSnapshot.tail())
                || draftTailColor != savedSnapshot.tailColor()
                || draftHasGradient != savedSnapshot.hasGradient()
                || (draftHasGradient && draftGradientColor != savedSnapshot.gradientColor());
    }

    private boolean canApply() {
        return !pendingRequest.isPending() && !hexInvalid;
    }

    private boolean canMutate() {
        return !pendingRequest.isPending();
    }

    private MermaidStylePreference currentDraft() {
        return new MermaidStylePreference(
                draftTail,
                draftTailColor,
                draftHasGradient,
                draftHasGradient ? draftGradientColor : MermaidStyleConfig.NO_COLOR
        );
    }

    private boolean expirePendingIfTimedOut() {
        if (pendingRequest.expireIfTimedOut(System.nanoTime())) {
            syncHexEditable();
            statusMessage = Text.translatable("screen.abberationz.mermaid.status.timeout");
            statusColor = COLOR_PENDING;
            return true;
        }
        return false;
    }

    private void syncHexEditable() {
        if (hexField != null) {
            boolean editable = canMutate();
            hexField.setEditable(editable);
            if (!editable && hexField.isFocused()) {
                hexField.setFocused(false);
            }
            hexField.setEditableColor(hexInvalid ? COLOR_ERROR : (editable ? COLOR_TEXT : COLOR_DISABLED_TEXT));
        }
    }

    @Override
    protected void init() {
        super.init();
        AbilityClientNetworking.setMermaidStyleResultListener(resultListener);
        int hexX = px() + LEFT_X_OFFSET + 26;
        int hexY = py() + HEX_Y;
        int hexW = LEFT_W - 26 - 48;
        hexField = new TextFieldWidget(textRenderer, hexX, hexY, hexW, HEX_H,
                Text.translatable("screen.abberationz.mermaid.hex"));
        hexField.setMaxLength(7);
        hexField.setChangedListener(this::onHexTextChanged);
        if (hexInvalid) {
            updatingHexField = true;
            try {
                hexField.setText(lastHexText);
                hexField.setPlaceholder(Text.empty());
            } finally {
                updatingHexField = false;
            }
        } else {
            updateHexFieldFromActive();
        }
        syncHexEditable();
        addSelectableChild(hexField);
    }

    @Override
    public void removed() {
        pendingRequest.clear();
        AbilityClientNetworking.clearMermaidStyleResultListener(resultListener);
        super.removed();
    }

    @Override
    public void tick() {
        if (client == null || client.player == null) {
            close();
            return;
        }
        if (!ClientPlayNetworking.canSend(MermaidStyleRequestPayload.ID)
                || !ClientAbilityState.hasPermission(AbilityPermission.MERMAID)) {
            close();
            return;
        }
        expirePendingIfTimedOut();
    }

    private void syncHsvFromActiveColor() {
        int color = activeColor();
        if (color == MermaidStyleConfig.NO_COLOR) {
            float[] hsv = MermaidColorMath.rgbToHsv(
                    editingFin ? MermaidColorMath.DEFAULT_GRADIENT_FIN_RGB : MermaidColorMath.DEFAULT_GRADIENT_BASE_RGB);
            hue = hsv[0];
            saturation = hsv[1];
            brightness = hsv[2];
        } else {
            float[] hsv = MermaidColorMath.rgbToHsv(color);
            hue = hsv[0];
            saturation = hsv[1];
            brightness = hsv[2];
        }
    }

    private void updateHexFieldFromActive() {
        if (hexField == null) {
            return;
        }
        updatingHexField = true;
        try {
            int color = activeColor();
            if (color == MermaidStyleConfig.NO_COLOR) {
                hexField.setText("");
                lastHexText = "";
                hexField.setPlaceholder(Text.translatable("screen.abberationz.mermaid.color.stock"));
            } else {
                String hex = MermaidColorMath.formatHex(color);
                hexField.setText(hex);
                lastHexText = hex;
                hexField.setPlaceholder(Text.empty());
            }
            hexInvalid = false;
            hexField.setEditableColor(canMutate() ? COLOR_TEXT : COLOR_DISABLED_TEXT);
        } finally {
            updatingHexField = false;
        }
    }

    private void onHexTextChanged(String text) {
        if (updatingHexField) {
            return;
        }
        expirePendingIfTimedOut();
        if (!canMutate()) {
            return;
        }
        lastHexText = text == null ? "" : text;
        String trimmed = lastHexText.trim();
        if (trimmed.isEmpty()) {
            hexInvalid = false;
            setActiveColor(MermaidStyleConfig.NO_COLOR);
            hexField.setEditableColor(COLOR_TEXT);
            markDraftStatus();
            return;
        }
        OptionalInt parsed = MermaidColorMath.parseHex(trimmed);
        if (parsed.isPresent()) {
            int rgb = parsed.getAsInt();
            hexInvalid = false;
            setActiveColor(rgb);
            float[] hsv = MermaidColorMath.rgbToHsv(rgb);
            hue = hsv[0];
            saturation = hsv[1];
            brightness = hsv[2];
            hexField.setEditableColor(COLOR_TEXT);
            markDraftStatus();
        } else {
            hexInvalid = true;
            hexField.setEditableColor(COLOR_ERROR);
            statusMessage = Text.translatable("screen.abberationz.mermaid.error.invalid_hex");
            statusColor = COLOR_ERROR;
        }
    }

    private void applySliderValue(int sliderIndex, float normalized) {
        float clamped = Math.max(0.0f, Math.min(1.0f, normalized));
        switch (sliderIndex) {
            case 0 -> hue = clamped * 360.0f;
            case 1 -> saturation = clamped;
            case 2 -> brightness = clamped;
            default -> {
                return;
            }
        }
        int rgb = MermaidColorMath.hsvToRgb(hue, saturation, brightness);
        setActiveColor(rgb);
        updateHexFieldFromActive();
        markDraftStatus();
    }

    private void markDraftStatus() {
        if (pendingRequest.isPending()) {
            return;
        }
        if (isDirty()) {
            statusMessage = Text.translatable("screen.abberationz.mermaid.status.unsaved");
            statusColor = COLOR_PENDING;
        } else {
            statusMessage = Text.translatable("screen.abberationz.mermaid.status.ready");
            statusColor = COLOR_MUTED;
        }
    }

    private void toggleGradient() {
        if (!canMutate()) {
            return;
        }
        draftHasGradient = !draftHasGradient;
        if (draftHasGradient) {
            if (draftTailColor == MermaidStyleConfig.NO_COLOR) {
                draftTailColor = MermaidColorMath.DEFAULT_GRADIENT_BASE_RGB;
            }
            if (draftGradientColor == MermaidStyleConfig.NO_COLOR) {
                draftGradientColor = MermaidColorMath.defaultGradientFinFor(draftTailColor);
            }
        } else {
            editingFin = false;
        }
        syncHsvFromActiveColor();
        updateHexFieldFromActive();
        markDraftStatus();
    }

    private void selectColorTab(boolean fin) {
        if (!canMutate()) {
            return;
        }
        if (fin && !draftHasGradient) {
            return;
        }
        editingFin = fin;
        syncHsvFromActiveColor();
        updateHexFieldFromActive();
    }

    private void sendApply() {
        expirePendingIfTimedOut();
        if (!canApply()) {
            return;
        }
        int requestId = nextRequestId();
        MermaidStylePreference draftSnapshot = currentDraft();
        pendingRequest.begin(requestId, MermaidStyleRequestPayload.OP_APPLY, draftSnapshot, System.nanoTime());
        syncHexEditable();
        statusMessage = Text.translatable("screen.abberationz.mermaid.status.sending");
        statusColor = COLOR_PENDING;

        ClientPlayNetworking.send(new MermaidStyleRequestPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                requestId,
                MermaidStyleRequestPayload.OP_APPLY,
                draftSnapshot.tail(),
                draftSnapshot.tailColor(),
                draftSnapshot.hasGradient(),
                draftSnapshot.gradientColor()
        ));
    }

    private void sendReset() {
        expirePendingIfTimedOut();
        if (!canMutate()) {
            return;
        }
        int requestId = nextRequestId();
        MermaidStylePreference draftSnapshot = currentDraft();
        pendingRequest.begin(requestId, MermaidStyleRequestPayload.OP_RESET, draftSnapshot, System.nanoTime());
        syncHexEditable();
        statusMessage = Text.translatable("screen.abberationz.mermaid.status.sending");
        statusColor = COLOR_PENDING;

        ClientPlayNetworking.send(new MermaidStyleRequestPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                requestId,
                MermaidStyleRequestPayload.OP_RESET,
                "",
                MermaidStyleConfig.NO_COLOR,
                false,
                MermaidStyleConfig.NO_COLOR
        ));
    }

    private void handleResult(MermaidStyleResultPayload payload) {
        if (payload == null) {
            return;
        }
        expirePendingIfTimedOut();
        MermaidPendingRequest.Match match = pendingRequest.consumeIfMatches(payload.requestId());
        if (match == null) {
            return;
        }
        syncHexEditable();

        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            statusMessage = Text.translatable("abberationz.ability.result.protocol_mismatch");
            statusColor = COLOR_ERROR;
            return;
        }

        MermaidStyleStatus status = MermaidStyleStatus.fromWireId(payload.statusCode())
                .orElse(MermaidStyleStatus.UNAVAILABLE);

        if (payload.accepted()) {
            MermaidStylePreference updated = new MermaidStylePreference(
                    payload.tailKey(),
                    payload.tailColor(),
                    payload.hasGradient(),
                    payload.gradientColor()
            );
            savedSnapshot = updated;
            // Only overwrite the draft if it still matches what was submitted for this request.
            if (!hexInvalid && currentDraft().equals(match.submittedDraft())) {
                draftTail = updated.tail();
                draftTailColor = updated.tailColor();
                draftHasGradient = updated.hasGradient();
                draftGradientColor = updated.gradientColor();
                if (!draftHasGradient) {
                    editingFin = false;
                }
                syncHsvFromActiveColor();
                updateHexFieldFromActive();
            }
            statusMessage = Text.translatable(status.translationKey());
            statusColor = COLOR_OK;
        } else {
            statusMessage = Text.translatable(status.translationKey());
            statusColor = COLOR_ERROR;
        }
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        expirePendingIfTimedOut();
        syncHexEditable();
        super.render(ctx, mx, my, delta);

        int x0 = px();
        int y0 = py();

        // Main panel
        ctx.fill(x0 - 1, y0 - 1, x0 + PANEL_W + 1, y0 + PANEL_H + 1, COLOR_PANEL_BORDER);
        ctx.fill(x0, y0, x0 + PANEL_W, y0 + PANEL_H, COLOR_PANEL_BG);

        // Header
        ctx.drawCenteredTextWithShadow(textRenderer, title, x0 + PANEL_W / 2, y0 + 6, COLOR_TITLE);

        // Tail selector row
        int tailTotalW = PANEL_W - PAD_X * 2;
        int tailBtnW = (tailTotalW - TAIL_BTN_GAP * 3) / 4;
        for (int i = 0; i < TAIL_KEYS.length; i++) {
            int bx = x0 + PAD_X + i * (tailBtnW + TAIL_BTN_GAP);
            int by = y0 + TAIL_ROW_Y;
            boolean selected = draftTail.equals(TAIL_KEYS[i]);
            boolean hover = inside(mx, my, bx, by, tailBtnW, TAIL_BTN_H);
            drawButton(ctx, bx, by, tailBtnW, TAIL_BTN_H, TAIL_LABELS[i],
                    canMutate(), selected, hover, false, false);
        }

        // Tabs & gradient toggle row
        int lx = x0 + LEFT_X_OFFSET;
        int tabY = y0 + TAB_Y;
        drawButton(ctx, lx, tabY, 56, TAB_H,
                Text.translatable("screen.abberationz.mermaid.tab.base"),
                canMutate(), !editingFin, inside(mx, my, lx, tabY, 56, TAB_H), false, false);

        Text gradLabel = Text.translatable(draftHasGradient
                ? "screen.abberationz.mermaid.gradient.on"
                : "screen.abberationz.mermaid.gradient.off");
        drawButton(ctx, lx + 60, tabY, 76, TAB_H, gradLabel,
                canMutate(), draftHasGradient, inside(mx, my, lx + 60, tabY, 76, TAB_H), false, false);

        drawButton(ctx, lx + 140, tabY, 56, TAB_H,
                Text.translatable("screen.abberationz.mermaid.tab.fin"),
                canMutate() && draftHasGradient, editingFin && draftHasGradient,
                inside(mx, my, lx + 140, tabY, 56, TAB_H), false, false);

        // H/S/B sliders
        drawHueSlider(ctx, lx, y0 + HUE_Y, LEFT_W, SLIDER_H);
        drawSatSlider(ctx, lx, y0 + SAT_Y, LEFT_W, SLIDER_H);
        drawBriSlider(ctx, lx, y0 + BRI_Y, LEFT_W, SLIDER_H);

        // Hex label + stock button
        ctx.drawTextWithShadow(textRenderer,
                Text.translatable("screen.abberationz.mermaid.hex_short"),
                lx, y0 + HEX_Y + 4, COLOR_MUTED);
        if (hexInvalid) {
            int hx = hexField.getX();
            int hy = hexField.getY();
            ctx.fill(hx - 1, hy - 1, hx + hexField.getWidth() + 1, hy + hexField.getHeight() + 1, COLOR_ERROR);
        }
        int stockX = lx + LEFT_W - 44;
        boolean isStock = activeColor() == MermaidStyleConfig.NO_COLOR;
        drawButton(ctx, stockX, y0 + HEX_Y, 44, HEX_H,
                Text.translatable("screen.abberationz.mermaid.color.stock"),
                canMutate(), isStock, inside(mx, my, stockX, y0 + HEX_Y, 44, HEX_H), false, false);

        // Right preview panel
        renderPreview(ctx, x0 + PREVIEW_X_OFFSET, y0 + PREVIEW_Y, PREVIEW_W, PREVIEW_H);

        // Status line
        if (statusMessage != null) {
            ctx.drawCenteredTextWithShadow(textRenderer, statusMessage, x0 + PANEL_W / 2, y0 + STATUS_Y, statusColor);
        }

        // Footer buttons
        int fy = y0 + FOOTER_Y;
        int gap = 6;
        int applyW = 86;
        int cancelW = 80;
        int resetW = PANEL_W - PAD_X * 2 - applyW - cancelW - gap * 2;

        int applyX = x0 + PAD_X;
        int cancelX = applyX + applyW + gap;
        int resetX = cancelX + cancelW + gap;

        drawButton(ctx, applyX, fy, applyW, FOOTER_H,
                Text.translatable("screen.abberationz.mermaid.apply"),
                canApply(), false, inside(mx, my, applyX, fy, applyW, FOOTER_H), true, false);
        drawButton(ctx, cancelX, fy, cancelW, FOOTER_H,
                Text.translatable("screen.abberationz.mermaid.cancel"),
                true, false, inside(mx, my, cancelX, fy, cancelW, FOOTER_H), false, false);
        drawButton(ctx, resetX, fy, resetW, FOOTER_H,
                Text.translatable("screen.abberationz.mermaid.reset"),
                canMutate(), false, inside(mx, my, resetX, fy, resetW, FOOTER_H), false, true);

        // Render TextFieldWidget on top of our border highlight
        hexField.render(ctx, mx, my, delta);
    }

    private void renderPreview(DrawContext ctx, int x, int y, int w, int h) {
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, COLOR_SUBPANEL_BORDER);
        ctx.fill(x, y, x + w, y + h, COLOR_SUBPANEL_BG);

        Text tailLabel = TAIL_LABELS[tailIndex(draftTail)];
        ctx.drawCenteredTextWithShadow(textRenderer, tailLabel, x + w / 2, y + 4, COLOR_TITLE);

        int baseRgb = draftTailColor == MermaidStyleConfig.NO_COLOR ? 0xFFFFFF : draftTailColor;
        int finRgb = draftHasGradient
                ? (draftGradientColor == MermaidStyleConfig.NO_COLOR ? 0xFFFFFF : draftGradientColor)
                : baseRgb;

        // Segmented tail silhouette matching Mermod TailModel's 0..7 interpolation + fin
        int cx = x + w / 2;
        int startY = y + 16;
        for (int seg = 0; seg < 8; seg++) {
            float t = seg / 8.0f;
            int segRgb = MermaidColorMath.lerpRgb(t, baseRgb, finRgb);
            int halfW = Math.max(4, 15 - seg);
            int sy = startY + seg * 4;
            ctx.fill(cx - halfW, sy, cx + halfW, sy + 4, 0xFF000000 | segRgb);
        }
        // Fin flare using finRgb
        int finY = startY + 32;
        int finArgb = 0xFF000000 | finRgb;
        ctx.fill(cx - 10, finY, cx + 10, finY + 4, finArgb);
        ctx.fill(cx - 18, finY + 3, cx - 2, finY + 9, finArgb);
        ctx.fill(cx + 2, finY + 3, cx + 18, finY + 9, finArgb);

        // Gradient bar swatch
        int barX = x + 6;
        int barW = w - 12;
        int barY = y + h - 22;
        ctx.fill(barX - 1, barY - 1, barX + barW + 1, barY + 8, COLOR_SUBPANEL_BORDER);
        for (int i = 0; i < barW; i++) {
            float t = barW <= 1 ? 0.0f : (float) i / (barW - 1);
            int rgb = MermaidColorMath.lerpRgb(t, baseRgb, finRgb);
            ctx.fill(barX + i, barY, barX + i + 1, barY + 7, 0xFF000000 | rgb);
        }

        String summary = draftTailColor == MermaidStyleConfig.NO_COLOR
                ? "Stock"
                : MermaidColorMath.formatHex(draftTailColor);
        if (draftHasGradient) {
            summary = draftTailColor == MermaidStyleConfig.NO_COLOR ? "Stk" : summary.substring(1, 4);
            summary += "->" + (draftGradientColor == MermaidStyleConfig.NO_COLOR
                    ? "Stk"
                    : MermaidColorMath.formatHex(draftGradientColor).substring(1, 4));
        }
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(summary), x + w / 2, y + h - 11, COLOR_MUTED);
    }

    private void drawSliderLabel(DrawContext ctx, int x, int y, int h, Text label) {
        int tw = textRenderer.getWidth(label);
        ctx.fill(x + 2, y + 1, x + tw + 6, y + h - 1, 0x99081018);
        ctx.drawTextWithShadow(textRenderer, label, x + 4, y + 3, 0xFFFFFFFF);
    }

    private void drawHueSlider(DrawContext ctx, int x, int y, int w, int h) {
        int border = focusedSlider == 0 ? COLOR_BTN_SELECTED_BORDER : COLOR_SUBPANEL_BORDER;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
        for (int i = 0; i < w; i++) {
            float hDeg = (float) i / Math.max(1, w - 1) * 360.0f;
            ctx.fill(x + i, y, x + i + 1, y + h, 0xFF000000 | MermaidColorMath.hsvToRgb(hDeg, 1.0f, 1.0f));
        }
        int knobX = x + Math.round((hue / 360.0f) * (w - 3));
        ctx.fill(knobX, y - 1, knobX + 3, y + h + 1, 0xFFFFFFFF);
        drawSliderLabel(ctx, x, y, h, Text.translatable("screen.abberationz.mermaid.hue", Math.round(hue)));
    }

    private void drawSatSlider(DrawContext ctx, int x, int y, int w, int h) {
        int border = focusedSlider == 1 ? COLOR_BTN_SELECTED_BORDER : COLOR_SUBPANEL_BORDER;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
        for (int i = 0; i < w; i++) {
            float s = (float) i / Math.max(1, w - 1);
            ctx.fill(x + i, y, x + i + 1, y + h, 0xFF000000 | MermaidColorMath.hsvToRgb(hue, s, brightness));
        }
        int knobX = x + Math.round(saturation * (w - 3));
        ctx.fill(knobX, y - 1, knobX + 3, y + h + 1, 0xFFFFFFFF);
        drawSliderLabel(ctx, x, y, h, Text.translatable("screen.abberationz.mermaid.sat", Math.round(saturation * 100.0f)));
    }

    private void drawBriSlider(DrawContext ctx, int x, int y, int w, int h) {
        int border = focusedSlider == 2 ? COLOR_BTN_SELECTED_BORDER : COLOR_SUBPANEL_BORDER;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
        for (int i = 0; i < w; i++) {
            float v = (float) i / Math.max(1, w - 1);
            ctx.fill(x + i, y, x + i + 1, y + h, 0xFF000000 | MermaidColorMath.hsvToRgb(hue, saturation, v));
        }
        int knobX = x + Math.round(brightness * (w - 3));
        ctx.fill(knobX, y - 1, knobX + 3, y + h + 1, 0xFFFFFFFF);
        drawSliderLabel(ctx, x, y, h, Text.translatable("screen.abberationz.mermaid.bri", Math.round(brightness * 100.0f)));
    }

    private void drawButton(
            DrawContext ctx,
            int x,
            int y,
            int w,
            int h,
            Text label,
            boolean enabled,
            boolean selected,
            boolean hover,
            boolean primary,
            boolean danger
    ) {
        int bg;
        int border;
        int textColor;
        if (!enabled) {
            bg = COLOR_BTN_DISABLED_BG;
            border = COLOR_BTN_DISABLED_BORDER;
            textColor = COLOR_DISABLED_TEXT;
        } else if (selected) {
            bg = COLOR_BTN_SELECTED_BG;
            border = COLOR_BTN_SELECTED_BORDER;
            textColor = COLOR_TITLE;
        } else if (primary) {
            bg = hover ? COLOR_APPLY_HOVER : COLOR_APPLY_BG;
            border = COLOR_APPLY_BORDER;
            textColor = COLOR_TEXT;
        } else if (danger) {
            bg = hover ? COLOR_RESET_HOVER : COLOR_RESET_BG;
            border = COLOR_RESET_BORDER;
            textColor = COLOR_TEXT;
        } else {
            bg = hover ? COLOR_BTN_HOVER : COLOR_BTN_BG;
            border = COLOR_BTN_BORDER;
            textColor = COLOR_TEXT;
        }
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
        ctx.fill(x, y, x + w, y + h, bg);
        int textX = x + (w - textRenderer.getWidth(label)) / 2;
        int textY = y + (h - 8) / 2;
        ctx.drawText(textRenderer, label, textX, textY, textColor, false);
    }

    private static int tailIndex(String tail) {
        for (int i = 0; i < TAIL_KEYS.length; i++) {
            if (TAIL_KEYS[i].equals(tail)) {
                return i;
            }
        }
        return 0;
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private int sliderAt(double mx, double my) {
        int lx = px() + LEFT_X_OFFSET;
        int y0 = py();
        if (inside(mx, my, lx, y0 + HUE_Y, LEFT_W, SLIDER_H)) return 0;
        if (inside(mx, my, lx, y0 + SAT_Y, LEFT_W, SLIDER_H)) return 1;
        if (inside(mx, my, lx, y0 + BRI_Y, LEFT_W, SLIDER_H)) return 2;
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        expirePendingIfTimedOut();
        if (button == 0) {
            int x0 = px();
            int y0 = py();

            // Check sliders first
            int slider = sliderAt(mx, my);
            if (slider >= 0) {
                if (canMutate()) {
                    setFocused(null);
                    activeSlider = slider;
                    focusedSlider = slider;
                    applySliderValue(slider, (float) ((mx - (x0 + LEFT_X_OFFSET)) / LEFT_W));
                }
                return true;
            }
            focusedSlider = -1;

            // Tail selector buttons
            int tailTotalW = PANEL_W - PAD_X * 2;
            int tailBtnW = (tailTotalW - TAIL_BTN_GAP * 3) / 4;
            for (int i = 0; i < TAIL_KEYS.length; i++) {
                int bx = x0 + PAD_X + i * (tailBtnW + TAIL_BTN_GAP);
                int by = y0 + TAIL_ROW_Y;
                if (inside(mx, my, bx, by, tailBtnW, TAIL_BTN_H)) {
                    if (canMutate()) {
                        setFocused(null);
                        draftTail = TAIL_KEYS[i];
                        markDraftStatus();
                    }
                    return true;
                }
            }

            // Tabs & gradient toggle
            int lx = x0 + LEFT_X_OFFSET;
            int tabY = y0 + TAB_Y;
            if (inside(mx, my, lx, tabY, 56, TAB_H)) {
                setFocused(null);
                selectColorTab(false);
                return true;
            }
            if (inside(mx, my, lx + 60, tabY, 76, TAB_H)) {
                setFocused(null);
                toggleGradient();
                return true;
            }
            if (inside(mx, my, lx + 140, tabY, 56, TAB_H)) {
                setFocused(null);
                selectColorTab(true);
                return true;
            }

            // Stock button
            int stockX = lx + LEFT_W - 44;
            if (inside(mx, my, stockX, y0 + HEX_Y, 44, HEX_H)) {
                if (canMutate()) {
                    setFocused(null);
                    setActiveColor(MermaidStyleConfig.NO_COLOR);
                    syncHsvFromActiveColor();
                    updateHexFieldFromActive();
                    markDraftStatus();
                }
                return true;
            }

            // Footer buttons
            int fy = y0 + FOOTER_Y;
            int gap = 6;
            int applyW = 86;
            int cancelW = 80;
            int resetW = PANEL_W - PAD_X * 2 - applyW - cancelW - gap * 2;
            int applyX = x0 + PAD_X;
            int cancelX = applyX + applyW + gap;
            int resetX = cancelX + cancelW + gap;

            if (inside(mx, my, applyX, fy, applyW, FOOTER_H)) {
                sendApply();
                return true;
            }
            if (inside(mx, my, cancelX, fy, cancelW, FOOTER_H)) {
                close();
                return true;
            }
            if (inside(mx, my, resetX, fy, resetW, FOOTER_H)) {
                sendReset();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double deltaX, double deltaY) {
        if (button == 0 && activeSlider >= 0 && canMutate()) {
            applySliderValue(activeSlider, (float) ((mx - (px() + LEFT_X_OFFSET)) / LEFT_W));
            return true;
        }
        return super.mouseDragged(mx, my, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && activeSlider >= 0) {
            activeSlider = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        expirePendingIfTimedOut();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (focusedSlider >= 0 && canMutate() && !hexField.isFocused()) {
            float step = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? 0.05f : 0.01f;
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                float current = focusedSlider == 0 ? hue / 360.0f : (focusedSlider == 1 ? saturation : brightness);
                applySliderValue(focusedSlider, current - step);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                float current = focusedSlider == 0 ? hue / 360.0f : (focusedSlider == 1 ? saturation : brightness);
                applySliderValue(focusedSlider, current + step);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
