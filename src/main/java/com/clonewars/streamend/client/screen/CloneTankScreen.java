package com.clonewars.streamend.client.screen;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import static com.clonewars.streamend.client.screen.CrtStyle.*;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.client.screen.CrtStyle.CrtButton;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.menu.CloneTankMenu;
import com.clonewars.streamend.menu.TankButton;
import com.clonewars.streamend.registry.ModEntities;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.tank.TankPhase;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;

/**
 * The clone tank screen, opened from the control panel. The lower half is the ordinary inventory layout (the same grey panel and slot
 * grid as the E screen). The upper half is a CRT monitor: a dark teal tube with scanlines, a vignette, a slow rolling band and a
 * blinking cursor, showing the clone, its health, growth and feed, with the controls as buttons on the monitor's lower bezel.
 * Everything shown comes from the server through the menu; the buttons only ask, the server decides.
 */
public class CloneTankScreen extends AbstractContainerScreen<CloneTankMenu> {
    // ---- vanilla inventory look ----
    private static final int V_FILL = 0xFFC6C6C6;
    private static final int V_WHITE = 0xFFFFFFFF;
    private static final int V_SHADOW = 0xFF555555;
    private static final int V_BLACK = 0xFF000000;
    private static final int V_SLOT = 0xFF8B8B8B;
    private static final int V_SLOT_DARK = 0xFF373737;
    private static final int V_LABEL = 0xFF404040;

    // ---- layout (relative to the top-left corner of the screen) ----
    private static final int CHASSIS_X = 5;
    private static final int CHASSIS_Y = 5;
    private static final int CHASSIS_W = 166;
    private static final int CHASSIS_H = 143;
    private static final int SCREEN_X = 10;
    private static final int SCREEN_Y = 10;
    private static final int SCREEN_W = 156;
    private static final int SCREEN_H = 104;
    private static final int PORTRAIT_X = 14;
    private static final int PORTRAIT_Y = 28;
    private static final int PORTRAIT_W = 50;
    private static final int PORTRAIT_H = 58;
    private static final int COL_X = 70;
    private static final int COL_W = 92;
    private static final int ROW_1 = 118;
    private static final int ROW_2 = 132;
    private static final int BUTTON_H = 12;

    private CrtButton deploy;
    private CrtButton recall;
    private CrtButton recovery;
    private CrtButton setReturn;
    private CrtButton cancel;
    private CrtButton adopt;

    @Nullable
    private CloneEntity preview;
    private UUID previewId = new UUID(0L, 0L);
    private String previewUrl = "";

    public CloneTankScreen(CloneTankMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 248;
    }

    @Override
    protected void init() {
        super.init();
        deploy = addButton(TankButton.DEPLOY, 10, ROW_1, 50, "deploy");
        recall = addButton(TankButton.RECALL, 63, ROW_1, 50, "recall");
        recovery = addButton(TankButton.TOGGLE_RECOVERY, 116, ROW_1, 50, "recovery_on");
        setReturn = addButton(TankButton.SET_RETURN, 10, ROW_2, 50, "set_return");
        cancel = addButton(TankButton.CANCEL_INCUBATION, 63, ROW_2, 103, "cancel");
        adopt = addButton(TankButton.ADOPT, 63, ROW_2, 103, "adopt");
        updateButtons();
    }

    private CrtButton addButton(TankButton id, int x, int y, int width, String key) {
        CrtButton button = new CrtButton(leftPos + x, topPos + y, width, BUTTON_H, Component.translatable("gui.clonewars.tank." + key), b -> press(id));
        button.setTooltip(Tooltip.create(Component.translatable("gui.clonewars.tank." + key + ".tooltip")));
        return addRenderableWidget(button);
    }

    private void press(TankButton button) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button.ordinal());
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    private void updateButtons() {
        if (deploy == null) {
            return;
        }
        TankPhase phase = menu.phase();
        boolean housed = phase == TankPhase.READY || phase == TankPhase.STORED || phase == TankPhase.RECOVERING;
        deploy.active = housed && menu.canDeploy();
        deploy.setTooltip(Tooltip.create(Component.translatable(housed && !menu.canDeploy()
                ? "gui.clonewars.tank.deploy.too_injured" : "gui.clonewars.tank.deploy.tooltip")));
        recall.active = phase == TankPhase.EMPTY;
        recovery.setMessage(Component.translatable(menu.autoRecover() ? "gui.clonewars.tank.recovery_on" : "gui.clonewars.tank.recovery_off"));
        setReturn.active = phase.occupied();
        cancel.visible = phase == TankPhase.INCUBATING;
        cancel.active = cancel.visible;
        adopt.visible = phase == TankPhase.EMPTY && menu.unhousedCount() > 0;
        adopt.active = adopt.visible;
        if (adopt.visible) {
            adopt.setMessage(Component.translatable("gui.clonewars.tank.adopt_count", menu.unhousedCount()));
        }
    }

    // ---- drawing: panel, monitor, slots ----

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        vanillaPanel(g, x, y, imageWidth, imageHeight);
        chassis(g, x + CHASSIS_X, y + CHASSIS_Y, CHASSIS_W, CHASSIS_H);

        // the tube, in a dark bezel, with rounded corners
        tube(g, x + SCREEN_X, y + SCREEN_Y, SCREEN_W, SCREEN_H);
        g.fill(x + SCREEN_X + 2, y + SCREEN_Y + 14, x + SCREEN_X + SCREEN_W - 2, y + SCREEN_Y + 15, GRID);   // under the header line
        g.fill(x + SCREEN_X + 2, y + 93, x + SCREEN_X + SCREEN_W - 2, y + 94, GRID);                        // above the message lines

        TankPhase phase = menu.phase();

        // portrait
        int px = x + PORTRAIT_X;
        int py = y + PORTRAIT_Y;
        g.fill(px, py, px + PORTRAIT_W, py + PORTRAIT_H, TUBE_DEEP);
        CloneEntity entity = phase.occupied() ? previewEntity() : null;
        if (entity != null) {
            int scale = phase == TankPhase.INCUBATING ? 12 + (int) (10 * menu.progressPermille() / 1000.0F) : 22;
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, py, px + PORTRAIT_W, py + PORTRAIT_H, scale, 0.0625F, mouseX, mouseY, entity);
        } else {
            noise(g, px, py, PORTRAIT_W, PORTRAIT_H, 70);
        }
        brackets(g, px - 1, py - 1, PORTRAIT_W + 2, PORTRAIT_H + 2);

        // health, growth, feed
        float max = menu.maxHealth();
        float ratio = max <= 0 ? 0 : menu.health() / max;
        segmentBar(g, x + COL_X, y + 47, COL_W, 6, ratio, ratio < 0.3F ? BAD : ratio < 0.6F ? WARN : OK);
        segmentBar(g, x + COL_X, y + 66, COL_W, 6, phase == TankPhase.INCUBATING ? menu.progressPermille() / 1000.0F : phase.occupied() ? 1.0F : 0.0F,
                menu.stalled() ? WARN : ACCENT);
        segmentBar(g, x + COL_X, y + 85, 64, 6, menu.nutrientPermille() / 1000.0F, menu.nutrientPermille() == 0 && menu.stalled() ? WARN : ACCENT);

        // the feed slot, framed like part of the monitor
        int fx = x + CloneTankMenu.NUTRIENT_X - 1;
        int fy = y + CloneTankMenu.NUTRIENT_Y - 1;
        g.fill(fx, fy, fx + 18, fy + 18, TUBE_DEEP);
        g.renderOutline(fx, fy, 18, 18, GRID);

        // when there is no extra button on the lower bezel, show the monitor's badge and a power light
        if (!cancel.visible && !adopt.visible) {
            g.fill(x + 63, y + ROW_2, x + 166, y + ROW_2 + BUTTON_H, BEZEL);
            g.drawString(font, "CW-CRT 9", x + 67, y + ROW_2 + 2, 0xFF5B6570, false);
            g.fill(x + 155, y + ROW_2 + 4, x + 160, y + ROW_2 + 8, phase.occupied() ? OK : 0xFF2C4A3C);
        }

        // the inventory, laid out like the E screen
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                slotCell(g, x + CloneTankMenu.INVENTORY_X + col * 18, y + CloneTankMenu.INVENTORY_Y + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            slotCell(g, x + CloneTankMenu.INVENTORY_X + col * 18, y + CloneTankMenu.INVENTORY_Y + 58);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);   // the hovered item slot's tooltip
        CloneTankBlockEntity tank = menu.getTank();
        boolean overName = mouseX >= leftPos + COL_X && mouseX < leftPos + COL_X + COL_W && mouseY >= topPos + 28 && mouseY < topPos + 37;
        if (overName && tank != null && menu.phase().occupied()) {
            java.util.List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.translatable("gui.clonewars.tank.identity.id", tank.getViewCloneId().toString().substring(0, 8)));
            lines.add(Component.translatable("gui.clonewars.tank.identity.skin",
                    tank.getViewIdentity().isEmpty() ? Component.translatable("gui.clonewars.tank.identity.default") : Component.literal(tank.getViewIdentity())));
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
        boolean overFeed = mouseX >= leftPos + CloneTankMenu.NUTRIENT_X - 1 && mouseX < leftPos + CloneTankMenu.NUTRIENT_X + 17
                && mouseY >= topPos + CloneTankMenu.NUTRIENT_Y - 1 && mouseY < topPos + CloneTankMenu.NUTRIENT_Y + 17;
        if (overFeed && menu.getSlot(0).getItem().isEmpty()) {
            // an empty slot has no item tooltip, so explain what it is for
            g.renderComponentTooltip(font, List.of(
                    Component.translatable("gui.clonewars.tank.feed.title"),
                    Component.translatable("gui.clonewars.tank.feed.line1"),
                    Component.translatable("gui.clonewars.tank.feed.line2"),
                    Component.translatable("gui.clonewars.tank.feed.line3")), mouseX, mouseY);
        }
    }

    /** Text (relative to the screen's corner), drawn after the slots; the CRT effects go over it last. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        TankPhase phase = menu.phase();
        CloneTankBlockEntity tank = menu.getTank();
        boolean blink = (System.currentTimeMillis() / 500L) % 2L == 0L;

        // header: title on the left, status light and word on the right
        crt(g, fit(Component.literal(title.getString().toUpperCase(Locale.ROOT)), 80), SCREEN_X + 4, SCREEN_Y + 4, PHOS);
        String status = Component.translatable(phase.translationKey()).getString().toUpperCase(Locale.ROOT);
        int statusColor = switch (phase) {
            case EMPTY -> PHOS_DIM;
            case READY -> OK;
            case STORED -> ACCENT;
            default -> WARN;
        };
        int statusX = SCREEN_X + SCREEN_W - 4 - font.width(status);
        boolean pulsing = phase == TankPhase.INCUBATING || phase == TankPhase.RECOVERING;
        if (!pulsing || blink) {
            g.fill(statusX - 8, SCREEN_Y + 5, statusX - 3, SCREEN_Y + 10, statusColor);
        }
        crt(g, Language.getInstance().getVisualOrder(Component.literal(status)), statusX, SCREEN_Y + 4, statusColor);

        // the clone
        if (phase.occupied()) {
            String name = tank != null ? tank.getViewName() : "";
            crt(g, fit(Component.literal(name), COL_W), COL_X, 28, TEXT);
            crt(g, fit(Component.translatable("gui.clonewars.tank.health", fmt(menu.health()), fmt(menu.maxHealth())), COL_W), COL_X, 38, PHOS_DIM);
            Component growth = phase == TankPhase.INCUBATING
                    ? Component.translatable("gui.clonewars.tank.incubation", menu.progressPermille() / 10, clock(menu.secondsLeft()))
                    : Component.translatable("gui.clonewars.tank.growth_done");
            crt(g, fit(growth, COL_W), COL_X, 57, PHOS_DIM);
        } else {
            crt(g, fit(Component.translatable("gui.clonewars.tank.no_clone"), COL_W), COL_X, 28, PHOS_DIM);
            String noSignal = Component.translatable("gui.clonewars.tank.no_signal").getString();
            g.drawString(font, noSignal, PORTRAIT_X + (PORTRAIT_W - font.width(noSignal)) / 2, PORTRAIT_Y + PORTRAIT_H / 2 - 4, PHOS_DIM, false);
        }
        crt(g, fit(Component.translatable("gui.clonewars.tank.nutrient", menu.nutrientPermille() / 10), 64), COL_X, 76, PHOS_DIM);

        // message lines at the bottom of the tube, typed like a terminal, with a blinking cursor
        Component first = Component.literal("> ").append(hint(phase));
        List<FormattedCharSequence> lines = font.split(first, SCREEN_W - 8);
        int shown = Math.min(2, lines.size());
        int lastWidth = 0;
        for (int i = 0; i < shown; i++) {
            FormattedCharSequence line = lines.get(i);
            if (i == 1 && lines.size() > 2) {
                line = fit(first, SCREEN_W - 8);   // no room for a third line: never run past the tube
            }
            crt(g, line, SCREEN_X + 4, 96 + i * 9, menu.stalled() ? WARN : PHOS);
            lastWidth = font.width(line);
        }
        Component second = hint2(phase);
        if (second != null && shown == 1) {
            crt(g, fit(second, SCREEN_W - 8), SCREEN_X + 4, 105, WARN);
            shown = 2;
            lastWidth = font.width(fit(second, SCREEN_W - 8));
        }
        if (blink) {
            g.fill(SCREEN_X + 4 + lastWidth + 2, 96 + (shown - 1) * 9 + 6, SCREEN_X + 4 + lastWidth + 7, 96 + (shown - 1) * 9 + 8, PHOS);
        }

        CrtStyle.effects(g, SCREEN_X, SCREEN_Y, SCREEN_W, SCREEN_H);
        g.drawString(font, playerInventoryTitle, CloneTankMenu.INVENTORY_X, CloneTankMenu.INVENTORY_Y - 12, V_LABEL, false);
    }

    // ---- CRT effects ----

    /** Text with a faint glow, like phosphor. */
    private void crt(GuiGraphics g, FormattedCharSequence text, int x, int y, int color) {
        CrtStyle.glow(g, font, text, x, y, color);
    }

    private FormattedCharSequence fit(Component text, int maxWidth) {
        return Language.getInstance().getVisualOrder(font.substrByWidth(text, maxWidth));
    }

    // ---- drawing: vanilla look ----

    /** The ordinary grey container panel: black edge with cut corners, white highlight top and left, dark shadow bottom and right. */
    private static void vanillaPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y, x + w - 1, y + h, V_BLACK);
        g.fill(x, y + 1, x + w, y + h - 1, V_BLACK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, V_FILL);
        g.fill(x + 1, y + 1, x + w - 3, y + 3, V_WHITE);
        g.fill(x + 1, y + 1, x + 3, y + h - 3, V_WHITE);
        g.fill(x + 3, y + h - 3, x + w - 1, y + h - 1, V_SHADOW);
        g.fill(x + w - 3, y + 3, x + w - 1, y + h - 1, V_SHADOW);
    }

    /** One inventory slot background; {@code sx, sy} is where the item is drawn. */
    private static void slotCell(GuiGraphics g, int sx, int sy) {
        int x = sx - 1;
        int y = sy - 1;
        g.fill(x, y, x + 18, y + 18, V_SLOT);
        g.fill(x, y, x + 17, y + 1, V_SLOT_DARK);
        g.fill(x, y, x + 1, y + 17, V_SLOT_DARK);
        g.fill(x + 1, y + 17, x + 18, y + 18, V_WHITE);
        g.fill(x + 17, y + 1, x + 18, y + 18, V_WHITE);
    }

    // ---- text helpers ----

    private Component hint(TankPhase phase) {
        if (menu.stalled()) {
            return Component.translatable(phase == TankPhase.INCUBATING ? "gui.clonewars.tank.hint.needs_nutrient_incubating" : "gui.clonewars.tank.hint.needs_nutrient_recovery");
        }
        return Component.translatable("gui.clonewars.tank.hint." + phase.name().toLowerCase(Locale.ROOT));
    }

    @Nullable
    private Component hint2(TankPhase phase) {
        return phase == TankPhase.EMPTY && menu.unhousedCount() > 0 ? Component.translatable("gui.clonewars.tank.hint.unhoused") : null;
    }

    private static String fmt(float value) {
        return value == Math.floor(value) ? Integer.toString((int) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    private static String clock(int seconds) {
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** A throw-away clone body used only to draw the portrait; it is never added to the world. */
    @Nullable
    private CloneEntity previewEntity() {
        CloneTankBlockEntity tank = menu.getTank();
        Minecraft mc = Minecraft.getInstance();
        if (tank == null || mc.level == null) {
            return null;
        }
        UUID id = tank.getViewCloneId();
        String url = tank.getViewSkinUrl();
        if (preview == null || !id.equals(previewId) || !url.equals(previewUrl)) {
            preview = new CloneEntity(ModEntities.CLONE.get(), mc.level);
            preview.initializeClone(id, id, Component.literal(tank.getViewName()), 20.0, 1.0);
            if (!url.isEmpty()) {
                preview.applySkin(SkinResult.ok("preview", "preview:" + id, tank.getViewName(), url, tank.isViewSlim()), "");
            }
            previewId = id;
            previewUrl = url;
        }
        return preview;
    }
}
