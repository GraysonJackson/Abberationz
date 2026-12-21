package net.xansidev.ability.orders.client;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.client.AbilityClientNetworking;
import net.xansidev.ability.net.AbilityResultPayload;
import net.xansidev.ability.net.PerformAbilityPayload;
import net.xansidev.ability.net.SelectTargetPayload;
import org.lwjgl.glfw.GLFW;

public class GhostyOrderScreen extends Screen {
    private static final int BTN_W = 220;
    private static final int BTN_H = 22;
    private static final int GAP = 5;
    private static final int PANEL_PAD_X = 20;
    private static final int PANEL_W = BTN_W + PANEL_PAD_X * 2;
    private static final int HEADER_H = 68;
    private static final int BOTTOM_PAD = 12;

    private static final int COLOR_PANEL_BG = 0xD814161E;
    private static final int COLOR_PANEL_BORDER = 0xFF6B7285;
    private static final int COLOR_BTN_BG = 0xFF282C3A;
    private static final int COLOR_BTN_HOVER = 0xFF394055;
    private static final int COLOR_BTN_BORDER = 0xFF8A94B0;
    private static final int COLOR_BTN_DISABLED_BG = 0xFF1C1E26;
    private static final int COLOR_BTN_DISABLED_BORDER = 0xFF3E424F;
    private static final int COLOR_RELEASE_BG = 0xFF3A2428;
    private static final int COLOR_RELEASE_HOVER = 0xFF523036;
    private static final int COLOR_RELEASE_BORDER = 0xFFB06D75;
    private static final int COLOR_TITLE = 0xFFE8ECF5;
    private static final int COLOR_HINT = 0xFFB0B7C6;
    private static final int COLOR_ACTIVE = 0xFF9EE6B8;
    private static final int COLOR_TEXT = 0xFFF2F4F8;
    private static final int COLOR_TEXT_DISABLED = 0xFF6E7382;
    private static final int COLOR_PENDING = 0xFFE6D08C;
    private static final int COLOR_AMBER = 0xFFF2B857;
    private static final int COLOR_ERROR = 0xFFFF7A7A;

    private static final AbilityAction[] ACTIONS = {
            AbilityAction.ORDER_MOVE_AWAY,
            AbilityAction.ORDER_FOLLOW_ME,
            AbilityAction.ORDER_PROTECT_ME,
            AbilityAction.ORDER_ATTACK,
            AbilityAction.ORDER_RELEASE
    };

    private static final Text[] LABELS = {
            Text.translatable("screen.abberationz.ghosty.move_away"),
            Text.translatable("screen.abberationz.ghosty.follow_me"),
            Text.translatable("screen.abberationz.ghosty.protect_me"),
            Text.translatable("screen.abberationz.ghosty.attack"),
            Text.translatable("screen.abberationz.ghosty.release")
    };

    private static final int[] KEYS = {
            GLFW.GLFW_KEY_1,
            GLFW.GLFW_KEY_2,
            GLFW.GLFW_KEY_3,
            GLFW.GLFW_KEY_4,
            GLFW.GLFW_KEY_5
    };

    private static final AtomicInteger NEXT_REQUEST_ID = new AtomicInteger(1);

    private final int targetEntityId;
    private final UUID targetUuid;
    private final Text targetName;
    private final Consumer<AbilityResultPayload> resultListener = this::handleResult;

    private boolean releaseOnly;
    private boolean selectionSent;
    private int pendingRequestId;
    private Text statusMessage;
    private int statusColor = COLOR_HINT;

    public GhostyOrderScreen(int targetEntityId, UUID targetUuid, Text targetName, boolean releaseOnly) {
        super(releaseOnly
                ? Text.translatable("screen.abberationz.ghosty.release_only")
                : Text.translatable("screen.abberationz.ghosty.title", targetName != null ? targetName : Text.literal("?")));
        this.targetEntityId = targetEntityId;
        this.targetUuid = targetUuid != null ? targetUuid : AbilityProtocol.ZERO_UUID;
        this.targetName = targetName;
        this.releaseOnly = releaseOnly;
    }

    private static int nextRequestId() {
        return NEXT_REQUEST_ID.getAndUpdate(prev -> prev == Integer.MAX_VALUE ? 1 : prev + 1);
    }

    private int buttonsHeight() {
        return ACTIONS.length * BTN_H + (ACTIONS.length - 1) * GAP;
    }

    private int panelHeight() {
        return HEADER_H + buttonsHeight() + BOTTOM_PAD;
    }

    private int panelX() {
        return (width - PANEL_W) / 2;
    }

    private int panelY() {
        return (height - panelHeight()) / 2;
    }

    private int buttonX() {
        return (width - BTN_W) / 2;
    }

    private int buttonY(int index) {
        return panelY() + HEADER_H + index * (BTN_H + GAP);
    }

    private int slotAt(double mx, double my) {
        int bx = buttonX();
        if (mx < bx || mx > bx + BTN_W) {
            return -1;
        }
        for (int i = 0; i < ACTIONS.length; i++) {
            int by = buttonY(i);
            if (my >= by && my <= by + BTN_H) {
                return i;
            }
        }
        return -1;
    }

    private boolean isSlotEnabled(int index) {
        if (pendingRequestId != 0) {
            return false;
        }
        return !releaseOnly || ACTIONS[index] == AbilityAction.ORDER_RELEASE;
    }

    @Override
    protected void init() {
        super.init();
        AbilityClientNetworking.setResultListener(resultListener);
        if (!selectionSent) {
            selectionSent = true;
            ClientPlayNetworking.send(new SelectTargetPayload(AbilityProtocol.PROTOCOL_VERSION, targetEntityId, targetUuid));
        }
    }

    @Override
    public void removed() {
        AbilityClientNetworking.clearResultListener(resultListener);
        if (ClientPlayNetworking.canSend(SelectTargetPayload.ID)) {
            ClientPlayNetworking.send(new SelectTargetPayload(
                    AbilityProtocol.PROTOCOL_VERSION, AbilityProtocol.NO_ENTITY_ID, AbilityProtocol.ZERO_UUID));
        }
        super.removed();
    }

    @Override
    public void tick() {
        if (client == null || client.world == null || releaseOnly) {
            return;
        }
        Entity entity = client.world.getEntityById(targetEntityId);
        if (entity == null || !entity.isAlive() || !entity.getUuid().equals(targetUuid)) {
            if (ClientGhostyOrderState.hasActiveOrder()) {
                releaseOnly = true;
                pendingRequestId = 0;
                statusMessage = Text.translatable("screen.abberationz.ghosty.target_gone");
                statusColor = COLOR_AMBER;
            } else {
                if (client.player != null) {
                    client.player.sendMessage(Text.translatable("screen.abberationz.ghosty.target_gone"), true);
                }
                close();
            }
        }
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);

        int px = panelX();
        int py = panelY();
        int ph = panelHeight();
        int centerX = width / 2;

        ctx.fill(px - 1, py - 1, px + PANEL_W + 1, py + ph + 1, COLOR_PANEL_BORDER);
        ctx.fill(px, py, px + PANEL_W, py + ph, COLOR_PANEL_BG);

        Text header = releaseOnly
                ? Text.translatable("screen.abberationz.ghosty.release_only")
                : Text.translatable("screen.abberationz.ghosty.title", targetName != null ? targetName : Text.literal("?"));
        ctx.drawCenteredTextWithShadow(textRenderer, header, centerX, py + 10, COLOR_TITLE);

        Text hint = Text.translatable("screen.abberationz.ghosty.hint");
        ctx.drawCenteredTextWithShadow(textRenderer, hint, centerX, py + 22, COLOR_HINT);

        ClientGhostyOrderState.Status active = ClientGhostyOrderState.get();
        if (active.hasActiveOrder()) {
            Text orderLabel = AbilityAction.fromWireId(active.orderActionWireId())
                    .map(action -> Text.translatable(action.translationKey()))
                    .orElseGet(() -> Text.translatable("screen.abberationz.ghosty.release_only"));
            int remainingSeconds = Math.max(0, (active.remainingTicks() + 19) / 20);
            Text activeLine = Text.translatable("screen.abberationz.ghosty.active", orderLabel, remainingSeconds);
            ctx.drawCenteredTextWithShadow(textRenderer, activeLine, centerX, py + 34, COLOR_ACTIVE);
        }

        if (statusMessage != null) {
            List<OrderedText> lines = textRenderer.wrapLines(statusMessage, PANEL_W - 16);
            int maxLines = Math.min(2, lines.size());
            int startLineY = active.hasActiveOrder() ? py + 46 : py + 40;
            for (int i = 0; i < maxLines; i++) {
                OrderedText line = lines.get(i);
                int lineX = centerX - textRenderer.getWidth(line) / 2;
                ctx.drawTextWithShadow(textRenderer, line, lineX, startLineY + i * 9, statusColor);
            }
        }

        int hover = slotAt(mx, my);
        int bx = buttonX();
        for (int i = 0; i < ACTIONS.length; i++) {
            int by = buttonY(i);
            boolean enabled = isSlotEnabled(i);
            boolean isRelease = ACTIONS[i] == AbilityAction.ORDER_RELEASE;

            int border;
            int bg;
            int textColor;
            if (!enabled) {
                border = COLOR_BTN_DISABLED_BORDER;
                bg = COLOR_BTN_DISABLED_BG;
                textColor = COLOR_TEXT_DISABLED;
            } else if (isRelease) {
                border = COLOR_RELEASE_BORDER;
                bg = i == hover ? COLOR_RELEASE_HOVER : COLOR_RELEASE_BG;
                textColor = COLOR_TEXT;
            } else {
                border = COLOR_BTN_BORDER;
                bg = i == hover ? COLOR_BTN_HOVER : COLOR_BTN_BG;
                textColor = COLOR_TEXT;
            }

            ctx.fill(bx - 1, by - 1, bx + BTN_W + 1, by + BTN_H + 1, border);
            ctx.fill(bx, by, bx + BTN_W, by + BTN_H, bg);

            Text label = Text.literal((i + 1) + ". ").append(LABELS[i]);
            int textX = bx + (BTN_W - textRenderer.getWidth(label)) / 2;
            int textY = by + (BTN_H - 8) / 2;
            ctx.drawText(textRenderer, label, textX, textY, textColor, false);
        }

        if (releaseOnly && hover >= 0 && ACTIONS[hover] != AbilityAction.ORDER_RELEASE) {
            ctx.drawTooltip(textRenderer, Text.translatable("screen.abberationz.ghosty.no_target"), mx, my);
        }
    }

    private void sendSlot(int index) {
        if (!isSlotEnabled(index)) {
            return;
        }
        AbilityAction action = ACTIONS[index];
        boolean hasTarget = action.requiresTarget();
        int entityId = hasTarget ? targetEntityId : AbilityProtocol.NO_ENTITY_ID;
        UUID uuid = hasTarget ? targetUuid : AbilityProtocol.ZERO_UUID;

        int requestId = nextRequestId();
        pendingRequestId = requestId;
        statusMessage = Text.translatable("screen.abberationz.ghosty.sending");
        statusColor = COLOR_PENDING;

        ClientPlayNetworking.send(new PerformAbilityPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                action.wireId(),
                requestId,
                hasTarget,
                entityId,
                uuid
        ));
    }

    private void handleResult(AbilityResultPayload payload) {
        if (payload == null || pendingRequestId == 0 || payload.requestId() != pendingRequestId) {
            return;
        }
        pendingRequestId = 0;

        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            statusMessage = Text.translatable(AbilityResultCode.PROTOCOL_MISMATCH.translationKey());
            statusColor = COLOR_ERROR;
            return;
        }
        if (payload.accepted()) {
            close();
            return;
        }

        AbilityResultCode code = AbilityResultCode.fromWireId(payload.resultWireId())
                .orElse(AbilityResultCode.UNKNOWN_ACTION);
        if (code == AbilityResultCode.RESELECT_TARGET) {
            releaseOnly = true;
        }
        Text message = Text.translatable(code.translationKey());
        if (code == AbilityResultCode.ON_COOLDOWN && payload.cooldownRemainingTicks() > 0) {
            double seconds = payload.cooldownRemainingTicks() / 20.0;
            message = message.copy().append(Text.literal(String.format(Locale.ROOT, " (%.1fs)", seconds)));
            statusColor = COLOR_AMBER;
        } else {
            statusColor = COLOR_ERROR;
        }
        statusMessage = message;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int slot = slotAt(mx, my);
            if (slot >= 0) {
                if (isSlotEnabled(slot)) {
                    sendSlot(slot);
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        for (int i = 0; i < KEYS.length; i++) {
            if (keyCode == KEYS[i]) {
                if (isSlotEnabled(i)) {
                    sendSlot(i);
                }
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
