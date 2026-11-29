package com.clonewars.streamend.client.render;

import java.util.Optional;
import java.util.Random;

import org.joml.Matrix4f;

import com.clonewars.streamend.block.ControlPanelBlock;
import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.blockentity.ControlPanelBlockEntity;
import com.clonewars.streamend.registry.ModBlocks;
import com.clonewars.streamend.tank.TankPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Draws the live readout on the monitor's glass: the name of the clone in the neighbouring tank, what the tank is doing, health, a heartbeat
 * trace and, while it grows, a growth bar. It is a small CRT: a faint flickering wash, a bright band that rolls down the glass, a blinking
 * cursor and status light, a scrolling heartbeat, and static when there is no signal. The glass itself (scanlines, glow, glare, darker
 * corners) is baked into its texture and lights up at night.
 *
 * Never keep a vertex buffer across a text call: fetching a different render type closes the previous buffer, so every shape fetches its own.
 *
 * Everything is drawn in a flat "font pixel" space on the glass (about 100 across, 87 down, y pointing down). The coloured shapes are
 * additive so they glow on the dark glass, and sit a hair behind the text so they never cover it.
 */
public class ControlPanelRenderer implements BlockEntityRenderer<ControlPanelBlockEntity> {
    private static final int TEXT = 0xFFE6F8FA;
    private static final int ACCENT = 0xFF3FD0E0;
    private static final int DIM = 0xFF4E9AA3;
    private static final int GOOD = 0xFF50D890;
    private static final int WARN = 0xFFE0A030;
    private static final int BAD = 0xFFE05050;

    /** One font pixel in blocks. The glass is 12/16 of a block wide, about 100 font pixels. */
    private static final float SCALE = 0.0075F;
    /** From the block centre to the glass, along the facing direction (the glass is 4.6/16 in front of the centre). */
    private static final double GLASS = 4.6 / 16.0;
    private static final int OX = 4;     // margin inside the glass
    private static final int OY = 3;
    private static final int W = 92;     // usable width
    private static final float GLASS_W = 100.0F;
    private static final float GLASS_H = 87.0F;
    /** Shapes sit this far behind the text plane so text always wins the depth test. */
    private static final float BEHIND = -0.15F;

    private final Font font;

    public ControlPanelRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    /** The text is too small to read from far away, so it is not drawn from far away. */
    @Override
    public int getViewDistance() {
        return 24;
    }

    @Override
    public void render(ControlPanelBlockEntity panel, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = panel.getLevel();
        BlockState state = panel.getBlockState();
        if (level == null || !state.is(ModBlocks.CONTROL_PANEL.get()) || state.getValue(ControlPanelBlock.HALF) != DoubleBlockHalf.UPPER) {
            return;
        }
        Optional<CloneTankBlockEntity> tank = ControlPanelBlock.findTank(level, panel.getBlockPos(), state);
        Direction facing = state.getValue(ControlPanelBlock.FACING);
        float t = (level.getGameTime() + partialTick) / 20.0F;   // seconds; stops when the game is paused

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));   // from here on, local +Z points out of the front of the screen
        // top-left corner of the glass, a hair in front of it
        pose.translate(-0.375, 0.34375, GLASS + 0.002);
        pose.scale(SCALE, -SCALE, SCALE);
        Matrix4f m = pose.last().pose();

        // the glass is never completely still: a faint wash that flickers, and a band that rolls down it
        float flicker = 0.035F + 0.012F * (float) Math.sin(t * 43.0F) + 0.008F * (float) Math.sin(t * 17.0F);
        quad(buffers, m, 0, 0, GLASS_W, GLASS_H, argb(flicker, 0x2EC8D8));
        float band = ((t / 4.5F) % 1.0F) * (GLASS_H + 24.0F) - 12.0F;
        quad(buffers, m, 0, Math.max(0, band), GLASS_W, Math.min(GLASS_H, band + 12.0F), argb(0.07F, 0x9FF0F0));
        quad(buffers, m, 0, Math.max(0, band + 4.0F), GLASS_W, Math.min(GLASS_H, band + 8.0F), argb(0.05F, 0xC8FFFF));

        boolean blink = (int) (t * 2.0F) % 2 == 0;
        if (tank.isEmpty()) {
            noSignal(m, buffers, t, blink);
        } else {
            readout(m, buffers, tank.get(), t, blink);
        }
        pose.popPose();
    }

    // ---- screens ----

    private void noSignal(Matrix4f m, MultiBufferSource buffers, float t, boolean blink) {
        text(buffers, m, "NO SIGNAL", OX, OY, blink ? WARN : 0xFF8A6420);
        text(buffers, m, "NO TANK LINKED", OX, OY + 11, DIM);
        // static
        Random random = new Random((long) (t * 12.0F));
        for (int i = 0; i < 90; i++) {
            float x = OX + random.nextInt(W);
            float y = OY + 24 + random.nextInt(48);
            quad(buffers, m, x, y, x + 1.5F, y + 1.0F, argb(0.10F + random.nextFloat() * 0.25F, 0x8FEFF5));
        }
        prompt(m, buffers, "PLACE NEXT TO TANK", blink);
    }

    private void readout(Matrix4f m, MultiBufferSource buffers, CloneTankBlockEntity tank, float t, boolean blink) {
        TankPhase phase = tank.getViewPhase();
        if (!phase.occupied()) {
            text(buffers, m, "TANK EMPTY", OX, OY, ACCENT);
            text(buffers, m, "STANDBY", OX, OY + 11, DIM);
            ecg(buffers, m, OX, OY + 38, W, 16, t, 0.0F, 0xFF3C8E96);   // a flat line
            prompt(m, buffers, "INSERT SAMPLE", blink);
            return;
        }
        text(buffers, m, font.plainSubstrByWidth(tank.getViewName(), W), OX, OY, TEXT);

        int statusColor = switch (phase) {
            case READY -> GOOD;
            case STORED -> ACCENT;
            default -> WARN;
        };
        String status = switch (phase) {
            case INCUBATING -> "GROWING";
            case READY -> "READY";
            case RECOVERING -> "RECOVERING";
            default -> "STORED";
        };
        boolean pulsing = phase == TankPhase.INCUBATING || phase == TankPhase.RECOVERING;
        if (!pulsing || blink) {
            quad(buffers, m, OX, OY + 12, OX + 4, OY + 16, argb(1.0F, statusColor & 0xFFFFFF));
        }
        text(buffers, m, status, OX + 8, OY + 11, statusColor);

        float max = tank.getViewMaxHealth();
        float health = tank.getViewHealth();
        float fraction = max > 0.0F ? Math.max(0.0F, Math.min(1.0F, health / max)) : 0.0F;
        int healthColor = fraction < 0.3F ? BAD : fraction < 0.6F ? WARN : GOOD;
        text(buffers, m, "HP " + Math.round(health) + "/" + Math.round(max), OX, OY + 22, healthColor);
        bar(buffers, m, OX, OY + 32, W, 5, fraction, healthColor & 0xFFFFFF, t);
        ecg(buffers, m, OX, OY + 40, W, 16, t, fraction, 0xFF50D890);

        int permille = tank.getViewPermille();
        if (phase == TankPhase.INCUBATING) {
            bar(buffers, m, OX, OY + 58, W, 5, permille / 1000.0F, ACCENT & 0xFFFFFF, t);
            text(buffers, m, "GROWTH " + permille / 10 + "%", OX, OY + 65, ACCENT);
        } else {
            text(buffers, m, "SYSTEM OK", OX, OY + 62, DIM);
        }
        prompt(m, buffers, "", blink);
    }

    // ---- drawing helpers ----

    /** The terminal line at the bottom of the glass: "> message" and a blinking cursor. */
    private void prompt(Matrix4f m, MultiBufferSource buffers, String message, boolean blink) {
        String line = "> " + message;
        text(buffers, m, line, OX, OY + 74, 0xFF6FE6EE);
        if (blink) {
            float x = OX + font.width(line) + 1;
            quad(buffers, m, x, OY + 80, x + 5, OY + 82, argb(0.9F, 0x6FE6EE));
        }
    }

    /** Text with a faint glow (a dim copy a pixel to the right), full brightness like a screen. */
    private void text(MultiBufferSource buffers, Matrix4f m, String text, float x, float y, int color) {
        font.drawInBatch(text, x + 1, y, (color & 0x00FFFFFF) | 0x40000000, false, m, buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        font.drawInBatch(text, x, y, color, false, m, buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }

    /** A bar of little segments; the last lit one breathes a little so the bar looks live. */
    private static void bar(MultiBufferSource buffers, Matrix4f m, float x, float y, float width, float height, float fraction, int rgb, float t) {
        int segments = (int) (width / 4.0F);
        int lit = Math.round(segments * fraction);
        for (int i = 0; i < segments; i++) {
            float sx = x + i * 4.0F;
            if (i < lit) {
                float pulse = i == lit - 1 ? 0.65F + 0.35F * (float) Math.sin(t * 6.0F) : 1.0F;
                quad(buffers, m, sx, y, sx + 3.0F, y + height, argb(pulse, rgb));
            } else {
                quad(buffers, m, sx, y, sx + 3.0F, y + height, argb(0.35F, 0x0B2A30));
            }
        }
    }

    /**
     * A heartbeat trace scrolling to the left. {@code amplitude} 0 draws a flat line; a lower value than 1 gives a weaker beat. The older
     * (left) part of the trace is dimmer, so it looks like a fading phosphor trail.
     */
    private static void ecg(MultiBufferSource buffers, Matrix4f m, float x, float y, float width, float height, float t, float amplitude, int color) {
        float mid = y + height * 0.6F;
        float previous = mid;
        int columns = (int) (width / 2.0F);
        float speed = 34.0F;
        float beat = 46.0F;
        for (int i = 0; i < columns; i++) {
            float u = (((i * 2.0F + t * speed) % beat) + beat) % beat / beat;
            float v = wave(u) * amplitude;
            float py = mid - v * height * 0.55F;
            float top = Math.min(previous, py);
            float bottom = Math.max(previous, py) + 1.0F;
            float fade = 0.25F + 0.75F * i / columns;
            quad(buffers, m, x + i * 2.0F, top, x + i * 2.0F + 2.0F, bottom, argb(fade, color & 0xFFFFFF));
            previous = py;
        }
    }

    /** One heartbeat over 0..1: a small bump, the sharp spike, and a rounder bump after it. */
    private static float wave(float u) {
        if (u >= 0.12F && u < 0.22F) {
            return 0.12F * (float) Math.sin(Math.PI * (u - 0.12F) / 0.10F);
        }
        if (u >= 0.38F && u < 0.41F) {
            return -0.2F * (u - 0.38F) / 0.03F;
        }
        if (u >= 0.41F && u < 0.46F) {
            return -0.2F + 1.2F * (u - 0.41F) / 0.05F;
        }
        if (u >= 0.46F && u < 0.51F) {
            return 1.0F - 1.35F * (u - 0.46F) / 0.05F;
        }
        if (u >= 0.51F && u < 0.54F) {
            return -0.35F * (1.0F - (u - 0.51F) / 0.03F);
        }
        if (u >= 0.60F && u < 0.78F) {
            return 0.22F * (float) Math.sin(Math.PI * (u - 0.60F) / 0.18F);
        }
        return 0.0F;
    }

    private static int argb(float alpha, int rgb) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** A flat coloured rectangle in glass space, drawn on both sides (so it shows whichever way the winding ends up after the y flip). */
    private static void quad(MultiBufferSource buffers, Matrix4f m, float x0, float y0, float x1, float y1, int argb) {
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        // Ask for the buffer every time: drawing text in between hands the batch to another render type and closes the one we had before.
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        vc.addVertex(m, x0, y1, BEHIND).setColor(argb);
        vc.addVertex(m, x1, y1, BEHIND).setColor(argb);
        vc.addVertex(m, x1, y0, BEHIND).setColor(argb);
        vc.addVertex(m, x0, y0, BEHIND).setColor(argb);
        vc.addVertex(m, x0, y0, BEHIND).setColor(argb);
        vc.addVertex(m, x1, y0, BEHIND).setColor(argb);
        vc.addVertex(m, x1, y1, BEHIND).setColor(argb);
        vc.addVertex(m, x0, y1, BEHIND).setColor(argb);
    }
}
