package com.clonewars.streamend.client.screen;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.menu.CloneTankMenu;
import com.clonewars.streamend.menu.TankButton;
import com.clonewars.streamend.registry.ModEntities;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.tank.TankPhase;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;

/**
 * The clone tank's control panel. Dark laboratory colours, one accent colour for live data, and amber/red only for things that
 * need attention. Everything shown here comes from the server through the menu; the buttons only ask, the server decides.
 */
public class CloneTankScreen extends AbstractContainerScreen<CloneTankMenu> {
    private static final int BACKGROUND = 0xF0101820;
    private static final int PANEL = 0xFF182430;
    private static final int PANEL_EDGE = 0xFF2C4152;
    private static final int ACCENT = 0xFF3FD0E0;
    private static final int OK = 0xFF50D890;
    private static final int WARN = 0xFFE0A030;
    private static final int BAD = 0xFFE05050;
    private static final int TEXT = 0xFFE6F0F5;
    private static final int DIM = 0xFF8FA5B3;
    private static final int BAR_BACK = 0xFF0B1118;

    private Button deploy;
    private Button recall;
    private Button recovery;
    private Button setReturn;
    private Button cancel;
    private Button adopt;

    @Nullable
    private CloneEntity preview;
    private UUID previewId = new UUID(0L, 0L);
    private String previewUrl = "";

    public CloneTankScreen(CloneTankMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 230;
        this.imageHeight = 246;
    }

    @Override
    protected void init() {
        super.init();
        deploy = addButton(TankButton.DEPLOY, 92, 100, 62, "deploy");
        recall = addButton(TankButton.RECALL, 158, 100, 62, "recall");
        recovery = addButton(TankButton.TOGGLE_RECOVERY, 92, 120, 62, "recovery_on");
        setReturn = addButton(TankButton.SET_RETURN, 158, 120, 62, "set_return");
        cancel = addButton(TankButton.CANCEL_INCUBATION, 92, 140, 128, "cancel");
        adopt = addButton(TankButton.ADOPT, 92, 140, 128, "adopt");
        updateButtons();
    }

    private Button addButton(TankButton id, int x, int y, int width, String key) {
        Button button = Button.builder(Component.translatable("gui.clonewars.tank." + key), b -> press(id))
                .bounds(leftPos + x, topPos + y, width, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.clonewars.tank." + key + ".tooltip")))
                .build();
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

    // ---- drawing ----

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, BACKGROUND);
        g.renderOutline(x, y, imageWidth, imageHeight, PANEL_EDGE);
        g.fill(x, y, x + imageWidth, y + 18, PANEL);
        g.fill(x, y + 18, x + imageWidth, y + 19, ACCENT);

        // portrait
        g.fill(x + 10, y + 24, x + 84, y + 110, BAR_BACK);
        g.renderOutline(x + 10, y + 24, 74, 86, PANEL_EDGE);
        // hint box under the portrait: wrapped text lives here, clear of the buttons on the right
        g.fill(x + 8, y + 113, x + 88, y + 152, PANEL);                 // ends above the "Inventory" title (y 154)
        g.renderOutline(x + 8, y + 113, 80, 39, PANEL_EDGE);
        TankPhase phase = menu.phase();
        CloneEntity entity = phase.occupied() ? previewEntity() : null;
        if (entity != null) {
            int scale = phase == TankPhase.INCUBATING ? 18 + (int) (14 * menu.progressPermille() / 1000.0F) : 32;
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + 10, y + 24, x + 84, y + 110, scale, 0.0625F, mouseX, mouseY, entity);
        }

        // health
        float max = menu.maxHealth();
        bar(g, x + 92, y + 50, 128, 8, max <= 0 ? 0 : menu.health() / max,
                max > 0 && menu.health() / max < 0.3F ? BAD : OK);
        // progress (incubation only; a finished or stored clone has nothing left to grow)
        bar(g, x + 92, y + 66, 128, 8, phase == TankPhase.INCUBATING ? menu.progressPermille() / 1000.0F : phase.occupied() ? 1.0F : 0.0F,
                menu.stalled() ? WARN : ACCENT);
        // nutrient
        bar(g, x + 92, y + 84, 98, 8, menu.nutrientPermille() / 1000.0F, menu.nutrientPermille() == 0 && menu.stalled() ? WARN : ACCENT);
        // nutrient slot frame
        g.renderOutline(x + CloneTankMenu.NUTRIENT_X - 1, y + CloneTankMenu.NUTRIENT_Y - 1, 18, 18, ACCENT);
        // inventory area
        g.fill(x + CloneTankMenu.INVENTORY_X - 2, y + CloneTankMenu.INVENTORY_Y - 2,
                x + CloneTankMenu.INVENTORY_X + 164, y + CloneTankMenu.INVENTORY_Y + 78, PANEL);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);   // the hovered item slot's tooltip
        CloneTankBlockEntity tank = menu.getTank();
        boolean overName = mouseX >= leftPos + 92 && mouseX < leftPos + 220 && mouseY >= topPos + 32 && mouseY < topPos + 41;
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

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        TankPhase phase = menu.phase();
        CloneTankBlockEntity tank = menu.getTank();
        g.drawString(font, title, 10, 5, TEXT, false);

        // right column: every line is cut to the column width (128 px) so nothing can run into the panel edge
        drawFit(g, Component.translatable(phase.translationKey()), 92, 23, 128, phase == TankPhase.EMPTY ? DIM : ACCENT);
        String name = phase.occupied() && tank != null ? tank.getViewName() : "";
        if (!name.isEmpty()) {
            drawFit(g, Component.literal(name), 92, 32, 128, TEXT);   // 9px above the health label, so the two never touch
        }
        if (phase.occupied()) {
            drawFit(g, Component.translatable("gui.clonewars.tank.health", fmt(menu.health()), fmt(menu.maxHealth())), 92, 41, 128, DIM);
        }
        if (phase == TankPhase.INCUBATING) {
            drawFit(g, Component.translatable("gui.clonewars.tank.incubation", menu.progressPermille() / 10, clock(menu.secondsLeft())), 92, 57, 128, DIM);
        }
        drawFit(g, Component.translatable("gui.clonewars.tank.nutrient", menu.nutrientPermille() / 10), 92, 75, 96, DIM);

        // one short sentence saying what the tank is doing or waiting for, wrapped inside its own box (80 px wide, 4 lines)
        int used = drawWrapped(g, hint(phase), 11, 115, 76, 4, menu.stalled() ? WARN : DIM);
        Component second = hint2(phase);
        if (second != null && used <= 2) {
            drawWrapped(g, second, 11, 115 + used * 9 + 2, 76, 4 - used, DIM);
        }
        g.drawString(font, playerInventoryTitle, CloneTankMenu.INVENTORY_X, CloneTankMenu.INVENTORY_Y - 12, DIM, false);
    }

    /** One line cut to {@code maxWidth} pixels. */
    private void drawFit(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
        g.drawString(font, Language.getInstance().getVisualOrder(font.substrByWidth(text, maxWidth)), x, y, color, false);
    }

    /** Text wrapped to {@code width} pixels, at most {@code maxLines} lines; returns how many lines were drawn. */
    private int drawWrapped(GuiGraphics g, Component text, int x, int y, int width, int maxLines, int color) {
        List<FormattedCharSequence> lines = font.split(text, width);
        int count = Math.min(lines.size(), Math.max(0, maxLines));
        for (int i = 0; i < count; i++) {
            g.drawString(font, lines.get(i), x, y + i * 9, color, false);
        }
        return count;
    }

    private Component hint(TankPhase phase) {
        if (menu.stalled()) {
            return Component.translatable(phase == TankPhase.INCUBATING ? "gui.clonewars.tank.hint.needs_nutrient_incubating" : "gui.clonewars.tank.hint.needs_nutrient_recovery");
        }
        return Component.translatable("gui.clonewars.tank.hint." + phase.name().toLowerCase(java.util.Locale.ROOT));
    }

    @Nullable
    private Component hint2(TankPhase phase) {
        return phase == TankPhase.EMPTY && menu.unhousedCount() > 0 ? Component.translatable("gui.clonewars.tank.hint.unhoused") : null;
    }

    private static void bar(GuiGraphics g, int x, int y, int width, int height, float fraction, int color) {
        g.fill(x, y, x + width, y + height, BAR_BACK);
        int filled = Math.round((width - 2) * Math.max(0.0F, Math.min(1.0F, fraction)));
        if (filled > 0) {
            g.fill(x + 1, y + 1, x + 1 + filled, y + height - 1, color);
        }
        g.renderOutline(x, y, width, height, PANEL_EDGE);
    }

    private static String fmt(float value) {
        return value == Math.floor(value) ? Integer.toString((int) value) : String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    private static String clock(int seconds) {
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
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
