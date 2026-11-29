package com.clonewars.streamend.client.screen;

import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The shared CRT look of the tank screen and the remote controller screen: a dark metal monitor with a dark teal tube, scanlines, a darkened
 * edge, a slow bright band rolling down, a little glare and phosphor-glow text, with the controls as one-colour dark grey buttons on the bezel.
 */
final class CrtStyle {
    static final int CHASSIS = 0xFF2B3038;
    static final int CHASSIS_LIGHT = 0xFF4A525C;
    static final int CHASSIS_DARK = 0xFF14171B;
    static final int INSET_DARK = 0xFF373737;
    static final int INSET_LIGHT = 0xFFFFFFFF;
    static final int BEZEL = 0xFF0C1014;
    static final int TUBE = 0xFF061417;
    static final int TUBE_DEEP = 0xFF030B0D;
    static final int GRID = 0xFF164A52;
    static final int UNLIT = 0xFF0B2226;
    static final int BUTTON = 0xFF3A3E44;      // every button on a monitor is this one dark grey
    static final int BUTTON_EDGE = 0xFF1B1E22;

    static final int PHOS = 0xFF6FE6EE;
    static final int PHOS_DIM = 0xFF3C8E96;
    static final int ACCENT = 0xFF3FD0E0;
    static final int OK = 0xFF50D890;
    static final int WARN = 0xFFE0A030;
    static final int BAD = 0xFFE05050;
    static final int TEXT = 0xFFD8FAFF;

    private CrtStyle() {}

    /** True for half of every second, for blinking cursors and lights. */
    static boolean blink() {
        return (System.currentTimeMillis() / 500L) % 2L == 0L;
    }

    /** The monitor's body: dark metal with a bevel, set into whatever is behind it, with a screw in each corner. */
    static void chassis(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x - 1, y - 1, x + w + 1, y + 1, INSET_DARK);
        g.fill(x - 1, y - 1, x + 1, y + h + 1, INSET_DARK);
        g.fill(x - 1, y + h - 1, x + w + 1, y + h + 1, INSET_LIGHT);
        g.fill(x + w - 1, y - 1, x + w + 1, y + h + 1, INSET_LIGHT);
        g.fill(x, y, x + w, y + h, CHASSIS);
        g.fill(x, y, x + w, y + 1, CHASSIS_LIGHT);
        g.fill(x, y, x + 1, y + h, CHASSIS_LIGHT);
        g.fill(x, y + h - 1, x + w, y + h, CHASSIS_DARK);
        g.fill(x + w - 1, y, x + w, y + h, CHASSIS_DARK);
        for (int[] corner : new int[][] {{x + 2, y + 2}, {x + w - 4, y + 2}, {x + 2, y + h - 4}, {x + w - 4, y + h - 4}}) {
            g.fill(corner[0], corner[1], corner[0] + 2, corner[1] + 2, 0xFF8A929C);
            g.fill(corner[0] + 1, corner[1] + 1, corner[0] + 2, corner[1] + 2, 0xFF4A525C);
        }
    }

    /** The tube: a dark bezel ring, the dark teal glass and rounded corners. */
    static void tube(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, BEZEL);
        g.fill(x, y, x + w, y + h, TUBE);
        roundCorners(g, x, y, w, h);
    }

    /** Cuts the corners of the tube so it is not a sharp rectangle. */
    static void roundCorners(GuiGraphics g, int x, int y, int w, int h) {
        int[][] cut = {{0, 0}, {1, 0}, {2, 0}, {0, 1}, {1, 1}, {0, 2}};
        for (int[] c : cut) {
            g.fill(x + c[0], y + c[1], x + c[0] + 1, y + c[1] + 1, BEZEL);
            g.fill(x + w - 1 - c[0], y + c[1], x + w - c[0], y + c[1] + 1, BEZEL);
            g.fill(x + c[0], y + h - 1 - c[1], x + c[0] + 1, y + h - c[1], BEZEL);
            g.fill(x + w - 1 - c[0], y + h - 1 - c[1], x + w - c[0], y + h - c[1], BEZEL);
        }
    }

    /** Scanlines, a darkened edge, a slow bright band rolling down the tube and a little glare, drawn over everything on the tube. */
    static void effects(GuiGraphics g, int x, int y, int w, int h) {
        for (int row = y; row < y + h; row += 2) {
            g.fill(x, row + 1, x + w, row + 2, 0x26000000);
        }
        int[] vignette = {0x60, 0x48, 0x34, 0x22, 0x14, 0x0A};
        for (int i = 0; i < vignette.length; i++) {
            g.renderOutline(x + i, y + i, w - 2 * i, h - 2 * i, vignette[i] << 24);
        }
        long t = System.currentTimeMillis() % 5000L;
        int band = y - 10 + (int) (t * (h + 20) / 5000L);
        int y0 = Math.max(band, y);
        int y1 = Math.min(band + 10, y + h);
        if (y1 > y0) {
            g.fill(x, y0, x + w, y1, 0x0C9FF0F0);
        }
        g.fill(x + 6, y + 5, x + 24, y + 6, 0x30FFFFFF);
        g.fill(x + 6, y + 5, x + 7, y + 14, 0x30FFFFFF);
    }

    /** Text with a faint glow (a dim copy a pixel to the right), like phosphor. */
    static void glow(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int color) {
        g.drawString(font, text, x + 1, y, (color & 0x00FFFFFF) | 0x40000000, false);
        g.drawString(font, text, x, y, color, false);
    }

    static void glow(GuiGraphics g, Font font, String text, int x, int y, int color) {
        g.drawString(font, text, x + 1, y, (color & 0x00FFFFFF) | 0x40000000, false);
        g.drawString(font, text, x, y, color, false);
    }

    /** A bar made of little segments: lit ones in {@code color}, the rest dark. */
    static void segmentBar(GuiGraphics g, int x, int y, int width, int height, float fraction, int color) {
        g.fill(x, y, x + width, y + height, TUBE_DEEP);
        g.renderOutline(x, y, width, height, GRID);
        int count = (width - 2) / 4;
        int lit = Math.round(count * Math.max(0.0F, Math.min(1.0F, fraction)));
        for (int i = 0; i < count; i++) {
            int sx = x + 1 + i * 4;
            g.fill(sx, y + 1, sx + 3, y + height - 1, i < lit ? color : UNLIT);
        }
    }

    /** Corner brackets, like a targeting frame. */
    static void brackets(GuiGraphics g, int x, int y, int w, int h) {
        int len = 6;
        int c = ACCENT;
        g.fill(x, y, x + len, y + 1, c);
        g.fill(x, y, x + 1, y + len, c);
        g.fill(x + w - len, y, x + w, y + 1, c);
        g.fill(x + w - 1, y, x + w, y + len, c);
        g.fill(x, y + h - 1, x + len, y + h, c);
        g.fill(x, y + h - len, x + 1, y + h, c);
        g.fill(x + w - len, y + h - 1, x + w, y + h, c);
        g.fill(x + w - 1, y + h - len, x + w, y + h, c);
    }

    /** Static, for when there is nothing to show: sparse pixels that change a few times a second. */
    static void noise(GuiGraphics g, int x, int y, int w, int h, int dots) {
        Random random = new Random(System.currentTimeMillis() / 120L);
        for (int i = 0; i < dots; i++) {
            int dx = random.nextInt(w);
            int dy = random.nextInt(h);
            int alpha = 0x20 + random.nextInt(0x30);
            g.fill(x + dx, y + dy, x + dx + 1, y + dy + 1, (alpha << 24) | 0x6FE6EE);
        }
    }

    /** A button on a monitor's bezel: one flat dark grey, whatever it does; only its text dims when it cannot be used. */
    static final class CrtButton extends Button {
        CrtButton(int x, int y, int width, int height, Component message, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), BUTTON);
            g.renderOutline(getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused() && active ? ACCENT : BUTTON_EDGE);
            Minecraft mc = Minecraft.getInstance();
            g.drawCenteredString(mc.font, getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, active ? TEXT : 0xFF6B7480);
        }
    }
}
