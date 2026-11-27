package com.clonewars.streamend.client.render;

import java.util.Optional;

import com.clonewars.streamend.block.ControlPanelBlock;
import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.blockentity.ControlPanelBlockEntity;
import com.clonewars.streamend.registry.ModBlocks;
import com.clonewars.streamend.tank.TankPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Draws the stats of the clone in the neighbouring tank on the monitor: its name, what the tank is doing, its health and, while it is
 * growing, how far along it is. Text only (the bars are rows of "|"), drawn at full brightness like a screen.
 */
public class ControlPanelRenderer implements BlockEntityRenderer<ControlPanelBlockEntity> {
    private static final int TEXT = 0xFFE6F0F5;
    private static final int ACCENT = 0xFF3FD0E0;
    private static final int DIM = 0xFF5F7482;
    private static final int GOOD = 0xFF50D070;
    private static final int WARN = 0xFFE0A030;
    private static final int BAD = 0xFFE05050;

    /** One font pixel in blocks. The screen is 12/16 of a block wide, so it holds about 100 font pixels per line. */
    private static final float SCALE = 0.0075F;
    private static final int WIDTH = 98;
    private static final int BAR_SEGMENTS = 40;

    private final Font font;

    public ControlPanelRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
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

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));   // from here on, local +Z points out of the front of the screen
        // top-left corner of the screen's inner area, a hair in front of the glass (the screen face is 2/16 in front of the block centre)
        pose.translate(-0.375, 0.34375, 0.125 + 0.002);
        pose.scale(SCALE, -SCALE, SCALE);

        if (tank.isEmpty()) {
            line(pose, buffers, "NO TANK", 2, WARN);
            line(pose, buffers, "Put a clone tank", 18, DIM);
            line(pose, buffers, "next to this panel", 28, DIM);
        } else {
            draw(pose, buffers, tank.get());
        }
        pose.popPose();
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, CloneTankBlockEntity tank) {
        TankPhase phase = tank.getViewPhase();
        if (!phase.occupied()) {
            line(pose, buffers, "TANK EMPTY", 2, ACCENT);
            line(pose, buffers, "Use a sample or", 18, DIM);
            line(pose, buffers, "embryo to start", 28, DIM);
            return;
        }
        line(pose, buffers, font.plainSubstrByWidth(tank.getViewName(), WIDTH), 2, TEXT);
        int permille = tank.getViewPermille();
        switch (phase) {
            case INCUBATING -> line(pose, buffers, "GROWING " + permille / 10 + "%", 14, WARN);
            case READY -> line(pose, buffers, "READY", 14, GOOD);
            case RECOVERING -> line(pose, buffers, "RECOVERING", 14, WARN);
            default -> line(pose, buffers, "STORED", 14, ACCENT);
        }
        float max = tank.getViewMaxHealth();
        float health = tank.getViewHealth();
        float fraction = max > 0.0F ? Math.max(0.0F, Math.min(1.0F, health / max)) : 0.0F;
        int healthColor = fraction < 0.3F ? BAD : fraction < 0.6F ? WARN : GOOD;
        bar(pose, buffers, fraction, healthColor, 32);
        line(pose, buffers, "HP " + Math.round(health) + " / " + Math.round(max), 44, healthColor);
        if (phase == TankPhase.INCUBATING) {
            bar(pose, buffers, permille / 1000.0F, ACCENT, 60);
            line(pose, buffers, "GROWTH", 72, ACCENT);
        }
    }

    private void line(PoseStack pose, MultiBufferSource buffers, String text, int y, int color) {
        font.drawInBatch(text, 0, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }

    /** A bar made of "|" characters: the filled part in {@code color}, the rest dim. */
    private void bar(PoseStack pose, MultiBufferSource buffers, float fraction, int color, int y) {
        int filled = Math.round(fraction * BAR_SEGMENTS);
        String on = "|".repeat(filled);
        String off = "|".repeat(BAR_SEGMENTS - filled);
        line(pose, buffers, on, y, color);
        font.drawInBatch(off, font.width(on), y, DIM, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }
}
