package com.clonewars.streamend.client.render;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * A player model broken into its individual skin pixels, so a growing clone can be drawn being built pixel by pixel.
 *
 * <p>The model is rendered once into a {@link QuadCollector}; every recorded face is split by {@link PixelGrid} into one quad per skin
 * texel, whose texture coordinates point at exactly that texel, so the colours come straight from whatever skin texture is bound.
 * Pixels appear from the feet upward with a little random scatter, each one sliding in from just off the surface with a bright tint
 * while it is being placed. Built once per arm model and reused.
 */
final class PixelBuild {
    private static final float TEXTURE_SIZE = 64.0F;
    /** Width of the band of pixels that are currently being placed, in build-order units (the order runs 0..1). */
    private static final float FRONT = 0.06F;
    /** How far a pixel starts out from its final place, in blocks, before it slides in. */
    private static final float LIFT = 0.12F;

    private final int count;
    private final float[] corners;   // 12 floats per pixel: four corner positions
    private final float[] uvs;       // 8 floats per pixel: four (u, v)
    private final float[] normals;   // 3 floats per pixel
    private final float[] order;     // 0..1: when this pixel is placed

    private PixelBuild(List<float[]> pixels, List<float[]> pixelNormals) {
        this.count = pixels.size();
        this.corners = new float[count * 12];
        this.uvs = new float[count * 8];
        this.normals = new float[count * 3];
        this.order = new float[count];
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float[] centreY = new float[count];
        for (int i = 0; i < count; i++) {
            float[] p = pixels.get(i);
            System.arraycopy(p, 0, corners, i * 12, 12);
            System.arraycopy(p, 12, uvs, i * 8, 8);
            System.arraycopy(pixelNormals.get(i), 0, normals, i * 3, 3);
            centreY[i] = (p[1] + p[4] + p[7] + p[10]) * 0.25F;
            minY = Math.min(minY, centreY[i]);
            maxY = Math.max(maxY, centreY[i]);
        }
        float span = Math.max(1.0E-4F, maxY - minY);
        for (int i = 0; i < count; i++) {
            order[i] = 0.90F * ((centreY[i] - minY) / span) + 0.10F * noise(i);
        }
    }

    /** Records the model in its rest pose and splits it into pixels. */
    static PixelBuild capture(PlayerModel<LivingEntity> model) {
        QuadCollector collector = new QuadCollector();
        PoseStack stack = new PoseStack();
        stack.scale(-1.0F, -1.0F, 1.0F);          // same transform as the finished model: entity models are authored upside down
        stack.translate(0.0D, -1.501D, 0.0D);
        CloneTankRenderer.poseModel(model, 0.0F);
        model.renderToBuffer(stack, collector, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);

        List<float[]> pixels = new ArrayList<>();
        List<float[]> pixelNormals = new ArrayList<>();
        for (QuadCollector.Quad quad : collector.quads()) {
            float[] normal = {quad.nx, quad.ny, quad.nz};
            for (float[] pixel : PixelGrid.subdivide(quad.x, quad.y, quad.z, quad.u, quad.v, TEXTURE_SIZE, 0.05F)) {
                pixels.add(pixel);
                pixelNormals.add(normal);
            }
        }
        return new PixelBuild(pixels, pixelNormals);
    }

    int pixelCount() {
        return count;
    }

    /**
     * Draws the pixels placed so far.
     *
     * @param pose     the pose to draw with (position, spin and size of the clone inside the tank)
     * @param progress 0..1, how much of the clone has been built
     * @param time     animation time in ticks, for the shimmer on the pixels being placed
     */
    void render(PoseStack.Pose pose, VertexConsumer out, float progress, float time) {
        float edge = Mth.clamp(progress, 0.0F, 1.0F) * (1.0F + FRONT);   // at progress 1 every pixel is fully placed
        for (int i = 0; i < count; i++) {
            float placed = (edge - order[i]) / FRONT;
            if (placed <= 0.0F) {
                continue;                                     // not built yet
            }
            placed = Math.min(1.0F, placed);
            float glow = (1.0F - placed) * (0.8F + 0.2F * Mth.sin(time * 0.4F + order[i] * 40.0F));
            float lift = (1.0F - placed) * LIFT;
            int red = (int) (255.0F - 150.0F * glow);         // fresh pixels are tinted cyan and fade into the skin colour
            int alpha = (int) (255.0F * (0.30F + 0.70F * placed));
            float nx = normals[i * 3];
            float ny = normals[i * 3 + 1];
            float nz = normals[i * 3 + 2];
            for (int c = 0; c < 4; c++) {
                out.addVertex(pose, corners[i * 12 + c * 3] + nx * lift, corners[i * 12 + c * 3 + 1] + ny * lift, corners[i * 12 + c * 3 + 2] + nz * lift)
                        .setColor(red, 255, 255, alpha)
                        .setUv(uvs[i * 8 + c * 2], uvs[i * 8 + c * 2 + 1])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose, nx, ny, nz);
            }
        }
    }

    private static float noise(int i) {
        int h = i * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h & 0xFFFFFF) / 16777215.0F;
    }
}
