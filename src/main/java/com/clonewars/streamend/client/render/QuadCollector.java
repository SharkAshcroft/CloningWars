package com.clonewars.streamend.client.render;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * A vertex consumer that records instead of drawing. Rendering a vanilla model into it yields every face of the model as a quad
 * with the exact positions, texture coordinates and normal vanilla would have used, so the pixel-by-pixel build never has to
 * re-derive the player model's texture layout.
 */
final class QuadCollector implements VertexConsumer {
    /** One recorded face: four corners and their texture coordinates, plus the face normal. */
    static final class Quad {
        final float[] x = new float[4];
        final float[] y = new float[4];
        final float[] z = new float[4];
        final float[] u = new float[4];
        final float[] v = new float[4];
        float nx;
        float ny;
        float nz;
    }

    private final List<Quad> quads = new ArrayList<>();
    private int vertexIndex = -1;

    List<Quad> quads() {
        return quads;
    }

    private Quad current() {
        return quads.get(vertexIndex / 4);
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        vertexIndex++;
        if (vertexIndex % 4 == 0) {
            quads.add(new Quad());
        }
        Quad quad = current();
        int corner = vertexIndex % 4;
        quad.x[corner] = x;
        quad.y[corner] = y;
        quad.z[corner] = z;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        Quad quad = current();
        int corner = vertexIndex % 4;
        quad.u[corner] = u;
        quad.v[corner] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        if (vertexIndex % 4 == 0) {   // all four corners of a face share one normal
            Quad quad = current();
            quad.nx = x;
            quad.ny = y;
            quad.nz = z;
        }
        return this;
    }
}
