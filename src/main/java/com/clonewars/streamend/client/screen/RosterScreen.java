package com.clonewars.streamend.client.screen;

import static com.clonewars.streamend.client.screen.CrtStyle.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.clonewars.streamend.client.screen.CrtStyle.CrtButton;
import com.clonewars.streamend.network.RosterActionPayload;
import com.clonewars.streamend.network.RosterPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The remote control roster, drawn as a CRT monitor like the tank screen: all of your clones, loaded or not, in the tank or out, with their
 * health, where they are and what they are doing. Pick one, then Control it or switch it between following you and staying put. The server
 * decides what is possible (the buttons only reflect what it said), so this screen can be out of date by a moment but never wrong in what it
 * can make happen.
 */
public class RosterScreen extends Screen {
    private static final int WIDTH = 300;
    private static final int HEIGHT = 212;
    private static final int TUBE_X = 8;
    private static final int TUBE_Y = 8;
    private static final int TUBE_W = 284;
    private static final int TUBE_H = 174;
    private static final int ROWS_Y = 26;
    private static final int ROW = 18;
    private static final int VISIBLE_ROWS = 8;
    private static final int BUTTON_Y = 188;
    private static final int BUTTON_H = 14;
    private static final int SELECTED = 0x383FD0E0;

    private List<RosterPayload.Entry> entries;
    private int selected = -1;
    private int scroll;
    private CrtButton controlButton;
    private CrtButton followButton;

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
        UUID keep = selectedEntry() != null ? selectedEntry().id() : null;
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
        int x = left() + 10;
        int y = top() + BUTTON_Y;
        controlButton = addRenderableWidget(new CrtButton(x, y, 90, BUTTON_H, Component.translatable("screen.clonewars.roster.control"),
                b -> act(RosterActionPayload.CONTROL, true)));
        followButton = addRenderableWidget(new CrtButton(x + 96, y, 90, BUTTON_H, Component.translatable("screen.clonewars.roster.follow"),
                b -> act(RosterActionPayload.TOGGLE_FOLLOW, false)));
        addRenderableWidget(new CrtButton(x + 192, y, 88, BUTTON_H, Component.translatable("screen.clonewars.roster.close"), b -> onClose()));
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
        chassis(g, x, y, WIDTH, HEIGHT);
        tube(g, x + TUBE_X, y + TUBE_Y, TUBE_W, TUBE_H);
        g.fill(x + TUBE_X + 2, y + 22, x + TUBE_X + TUBE_W - 2, y + 23, GRID);                 // under the header
        g.fill(x + TUBE_X + 2, y + TUBE_Y + TUBE_H - 14, x + TUBE_X + TUBE_W - 2, y + TUBE_Y + TUBE_H - 13, GRID);   // above the footer

        // rows: the selected one is lit like a highlighted line of a terminal
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int index = scroll + i;
            if (index >= entries.size()) {
                break;
            }
            if (index == selected) {
                int ry = y + ROWS_Y + i * ROW;
                g.fill(x + 10, ry - 1, x + WIDTH - 10, ry + ROW - 3, SELECTED);
                g.fill(x + 10, ry - 1, x + 12, ry + ROW - 3, ACCENT);
            }
        }
        if (entries.isEmpty()) {
            noise(g, x + TUBE_X + 4, y + TUBE_Y + 28, TUBE_W - 8, TUBE_H - 46, 140);
        }
        // when the two lower buttons leave room, a power light on the bezel
        g.fill(x + WIDTH - 16, y + BUTTON_Y + 5, x + WIDTH - 11, y + BUTTON_Y + 9, entries.isEmpty() ? 0xFF2C4A3C : OK);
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
        int tx = x + TUBE_X;
        int ty = y + TUBE_Y;

        // header: title on the left, how many are shown on the right
        glow(g, font, title.getString().toUpperCase(Locale.ROOT), tx + 4, ty + 4, PHOS);
        String count = entries.size() > VISIBLE_ROWS
                ? (scroll + 1) + "-" + Math.min(entries.size(), scroll + VISIBLE_ROWS) + " / " + entries.size()
                : Component.translatable("screen.clonewars.roster.online", entries.size()).getString().toUpperCase(Locale.ROOT);
        glow(g, font, count, tx + TUBE_W - 4 - font.width(count), ty + 4, PHOS_DIM);

        if (entries.isEmpty()) {
            String none = Component.translatable("screen.clonewars.roster.empty").getString();
            glow(g, font, none, x + (WIDTH - font.width(none)) / 2, y + 84, PHOS_DIM);
        }
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int index = scroll + i;
            if (index >= entries.size()) {
                break;
            }
            RosterPayload.Entry e = entries.get(index);
            int ry = y + ROWS_Y + i * ROW;
            boolean isSelected = index == selected;
            glow(g, font, font.plainSubstrByWidth(e.name(), 92), x + 16, ry + 3, isSelected ? TEXT : PHOS);
            glow(g, font, font.plainSubstrByWidth(stateLabel(e), 60), x + 112, ry + 3, e.controlling() ? ACCENT : PHOS_DIM);
            int hpColor = e.maxHealth() > 0 && e.health() / e.maxHealth() < 0.3F ? BAD : OK;
            glow(g, font, "\u2665 " + Math.round(e.health()) + "/" + Math.round(e.maxHealth()), x + 176, ry + 3, hpColor);
            glow(g, font, font.plainSubstrByWidth(whereLabel(e), 52), x + 234, ry + 3, e.canControl() ? PHOS : WARN);
        }

        // footer: a terminal line with a blinking cursor
        Component line = current == null
                ? Component.translatable("screen.clonewars.roster.footer_empty")
                : Component.translatable("screen.clonewars.roster.footer_selected", current.name());
        String footer = "> " + font.plainSubstrByWidth(line.getString(), TUBE_W - 24);
        int footerY = ty + TUBE_H - 11;
        glow(g, font, footer, tx + 4, footerY, PHOS);
        if (blink()) {
            g.fill(tx + 4 + font.width(footer) + 2, footerY + 6, tx + 4 + font.width(footer) + 7, footerY + 8, PHOS);
        }

        effects(g, tx, ty, TUBE_W, TUBE_H);
    }

    private static String stateLabel(RosterPayload.Entry e) {
        if (e.controlling()) {
            return Component.translatable("screen.clonewars.roster.controlling").getString();
        }
        String name = e.state().toLowerCase(Locale.ROOT).replace('_', ' ');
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
        int rowsTop = top() + ROWS_Y;
        if (button == 0 && mouseX >= x + 10 && mouseX < x + WIDTH - 10 && mouseY >= rowsTop - 1 && mouseY < rowsTop + VISIBLE_ROWS * ROW) {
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
}
