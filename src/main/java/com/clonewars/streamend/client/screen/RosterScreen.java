package com.clonewars.streamend.client.screen;

import java.util.ArrayList;
import java.util.List;

import com.clonewars.streamend.network.RosterActionPayload;
import com.clonewars.streamend.network.RosterPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The remote control roster: all of your clones, loaded or not, in the tank or out, with their health, where they are and what they are doing.
 * Pick one, then Control it or switch it between following you and staying put. The server decides what is
 * possible (the buttons only reflect what it said), so this screen can be out of date by a moment but never wrong in what it can make happen.
 */
public class RosterScreen extends Screen {
    private static final int WIDTH = 300;
    private static final int HEIGHT = 206;
    private static final int ROW = 18;
    private static final int VISIBLE_ROWS = 8;
    private static final int BACKGROUND = 0xF0101820;
    private static final int PANEL = 0xFF182430;
    private static final int EDGE = 0xFF2C4152;
    private static final int ACCENT = 0xFF3FD0E0;
    private static final int TEXT = 0xFFE6F0F5;
    private static final int DIM = 0xFF8FA5B3;
    private static final int GOOD = 0xFF50D070;
    private static final int WARN = 0xFFE0A030;
    private static final int BAD = 0xFFE05050;
    private static final int SELECTED = 0x803FD0E0;

    private List<RosterPayload.Entry> entries;
    private int selected = -1;
    private int scroll;
    private Button controlButton;
    private Button followButton;

    private RosterScreen(List<RosterPayload.Entry> entries) {
        super(Component.translatable("screen.clonewars.roster.title"));
        this.entries = new ArrayList<>(entries);
        if (!this.entries.isEmpty()) {
            selected = 0;
        }
    }

    /** Opens the roster, or refreshes it if it is already open. */
    public static void open(List<RosterPayload.Entry> entries) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RosterScreen screen) {
            screen.setEntries(entries);
        } else {
            mc.setScreen(new RosterScreen(entries));
        }
    }

    private void setEntries(List<RosterPayload.Entry> fresh) {
        java.util.UUID keep = selectedEntry() != null ? selectedEntry().id() : null;
        entries = new ArrayList<>(fresh);
        selected = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(keep)) {
                selected = i;
            }
        }
        if (selected < 0 && !entries.isEmpty()) {
            selected = 0;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, entries.size() - VISIBLE_ROWS)));
    }

    private RosterPayload.Entry selectedEntry() {
        return selected >= 0 && selected < entries.size() ? entries.get(selected) : null;
    }

    private int left() {
        return (width - WIDTH) / 2;
    }

    private int top() {
        return (height - HEIGHT) / 2;
    }

    @Override
    protected void init() {
        int x = left() + 8;
        int y = top() + HEIGHT - 28;
        controlButton = addRenderableWidget(new FlatButton(x, y, 90, 20, Component.translatable("screen.clonewars.roster.control"),
                b -> act(RosterActionPayload.CONTROL, true)));
        followButton = addRenderableWidget(new FlatButton(x + 96, y, 90, 20, Component.translatable("screen.clonewars.roster.follow"),
                b -> act(RosterActionPayload.TOGGLE_FOLLOW, false)));
        addRenderableWidget(new FlatButton(x + 192, y, 92, 20, Component.translatable("screen.clonewars.roster.close"), b -> onClose()));
    }

    private void act(int action, boolean closeAfter) {
        RosterPayload.Entry entry = selectedEntry();
        if (entry == null) {
            return;
        }
        PacketDistributor.sendToServer(new RosterActionPayload(entry.id(), action));
        if (closeAfter) {
            onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x90000000);
        int x = left();
        int y = top();
        g.fill(x, y, x + WIDTH, y + HEIGHT, BACKGROUND);
        g.renderOutline(x, y, WIDTH, HEIGHT, EDGE);
        g.fill(x, y, x + WIDTH, y + 15, PANEL);
        g.fill(x, y + 15, x + WIDTH, y + 16, ACCENT);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        RosterPayload.Entry current = selectedEntry();
        controlButton.active = current != null && current.canControl();
        followButton.active = current != null && current.loaded() && !current.controlling();
        followButton.setMessage(Component.translatable(current != null && "FOLLOW".equals(current.mode()) ? "screen.clonewars.roster.stay" : "screen.clonewars.roster.follow"));
        super.render(g, mouseX, mouseY, partialTick);

        int x = left();
        int y = top();
        g.drawString(font, title, x + 8, y + 4, TEXT, false);
        if (entries.isEmpty()) {
            g.drawString(font, Component.translatable("screen.clonewars.roster.empty"), x + 8, y + 30, DIM, false);
            return;
        }
        int rowsTop = y + 22;
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int index = scroll + i;
            if (index >= entries.size()) {
                break;
            }
            RosterPayload.Entry e = entries.get(index);
            int ry = rowsTop + i * ROW;
            if (index == selected) {
                g.fill(x + 6, ry - 1, x + WIDTH - 6, ry + ROW - 3, SELECTED);
            }
            g.drawString(font, font.plainSubstrByWidth(e.name(), 96), x + 10, ry + 3, TEXT, false);
            g.drawString(font, stateLabel(e), x + 110, ry + 3, e.controlling() ? ACCENT : DIM, false);
            int hpColor = e.maxHealth() > 0 && e.health() / e.maxHealth() < 0.3F ? BAD : GOOD;
            g.drawString(font, "\u2665 " + Math.round(e.health()) + "/" + Math.round(e.maxHealth()), x + 176, ry + 3, hpColor, false);
            g.drawString(font, whereLabel(e), x + 232, ry + 3, e.canControl() ? TEXT : WARN, false);
        }
        if (entries.size() > VISIBLE_ROWS) {
            g.drawString(font, (scroll + 1) + "-" + Math.min(entries.size(), scroll + VISIBLE_ROWS) + " / " + entries.size(), x + WIDTH - 60, y + 4, DIM, false);
        }
    }

    private static String stateLabel(RosterPayload.Entry e) {
        if (e.controlling()) {
            return Component.translatable("screen.clonewars.roster.controlling").getString();
        }
        String name = e.state().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String whereLabel(RosterPayload.Entry e) {
        if ("STORED".equals(e.state()) || "INCUBATING".equals(e.state())) {
            return Component.translatable("screen.clonewars.roster.in_tank").getString();
        }
        if (!e.loaded()) {
            return Component.translatable("screen.clonewars.roster.unloaded").getString();
        }
        if (e.distance() < 0) {
            return Component.translatable("screen.clonewars.roster.other_dimension").getString();
        }
        return Math.round(e.distance()) + " m";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = left();
        int rowsTop = top() + 22;
        if (button == 0 && mouseX >= x + 6 && mouseX < x + WIDTH - 6 && mouseY >= rowsTop - 1 && mouseY < rowsTop + VISIBLE_ROWS * ROW) {
            int index = scroll + (int) ((mouseY - rowsTop) / ROW);
            if (index >= 0 && index < entries.size()) {
                selected = index;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (entries.size() > VISIBLE_ROWS) {
            scroll = Math.max(0, Math.min(entries.size() - VISIBLE_ROWS, scroll - (int) Math.signum(scrollY)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Every button on this screen is drawn in the same single colour; only the text dims when the button cannot be used. */
    private static final class FlatButton extends Button {
        private static final int FILL = 0xFF1F6F78;

        FlatButton(int x, int y, int width, int height, Component message, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), FILL);
            if (isHoveredOrFocused() && active) {
                g.renderOutline(getX(), getY(), getWidth(), getHeight(), TEXT);
            }
            Minecraft mc = Minecraft.getInstance();
            g.drawCenteredString(mc.font, getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, active ? TEXT : DIM);
        }
    }
}
