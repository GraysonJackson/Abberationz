package net.xansidev.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.xansidev.network.CharmActionPayload;
import org.lwjgl.glfw.GLFW;

// I found most of this to be fairly readable and just make buttons at positions.

public class CharmScreen extends Screen {
    private static final int BTN_W = 200, BTN_H = 24, GAP = 8;
    private static final int GOLD = 0xFFF5C542, GOLD_HOVER = 0xFFFFE066, BORDER = 0xFF8A6A00, TEXT = 0xFF3B2A00;

    private static final Text[] LABELS = {
            Text.translatable("screen.abberationz.charm.flee"),
            Text.translatable("screen.abberationz.charm.follow"),
            Text.translatable("screen.abberationz.charm.protect")
    };
    private static final int[] KEYS = { GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_3 }; // you can guess these keycodes lul

    private final int targetId;   // we remember the animal by id, not by crosshair
    private final Text targetName;

    public CharmScreen(int targetId, Text targetName) {
        super(Text.translatable("screen.abberationz.charm"));
        this.targetId = targetId;
        this.targetName = targetName;
    }

    private int startY() { return height / 2 - 40; }
    private int buttonX() { return width / 2 - BTN_W / 2; }
    private int buttonY(int i) { return startY() + i * (BTN_H + GAP); }

    private int buttonAt(double mx, double my) {
        for (int i = 0; i < 3; i++) {
            if (mx >= buttonX() && mx <= buttonX() + BTN_W
                    && my >= buttonY(i) && my <= buttonY(i) + BTN_H) return i;
        }
        return -1;
    }

    @Override
    public void tick() {
        // If the animal died or despawned while the menu is open, just close i found otherwise it has bugs.
        if (client == null || client.world == null) return;
        Entity e = client.world.getEntityById(targetId);
        if (e == null || !e.isAlive()) close();
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);

        ctx.drawCenteredTextWithShadow(textRenderer,
                Text.translatable("screen.abberationz.charm.title", targetName),
                width / 2, startY() - 28, 0xFFE066);
        ctx.drawCenteredTextWithShadow(textRenderer,
                Text.translatable("screen.abberationz.charm.hint"),
                width / 2, startY() - 16, 0xCCCCCC);

        int hover = buttonAt(mx, my);
        for (int i = 0; i < 3; i++) {
            int x = buttonX(), y = buttonY(i);
            ctx.fill(x - 1, y - 1, x + BTN_W + 1, y + BTN_H + 1, BORDER);
            ctx.fill(x, y, x + BTN_W, y + BTN_H, i == hover ? GOLD_HOVER : GOLD);

            Text label = Text.literal((i + 1) + ". ").append(LABELS[i]);
            int tx = x + BTN_W / 2 - textRenderer.getWidth(label) / 2;
            ctx.drawText(textRenderer, label, tx, y + (BTN_H - 8) / 2, TEXT, false);
        }
    }

    private void choose(int action) {
        ClientPlayNetworking.send(new CharmActionPayload(targetId, action));
        close();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = buttonAt(mx, my);
        if (button == 0 && i >= 0) {
            choose(i);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        for (int i = 0; i < 3; i++) {
            if (keyCode == KEYS[i]) {
                choose(i);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldPause() { return false; }
}