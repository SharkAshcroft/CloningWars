package com.clonewars.streamend.client.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits one model face (a quad with a skin texture region) into one small quad per skin pixel, so the face can be built up pixel by
 * pixel. It only does geometry on plain float arrays, so it is unit-tested without Minecraft.
 *
 * <p>A quad is four corners p0..p3 in drawing order with a (u, v) each. The face is treated as a parallelogram: {@code s} runs from p0
 * to p1 and {@code t} from p0 to p3, and both position and texture coordinate vary linearly with them. The number of cells along each
 * direction is the number of skin texels the face spans in that direction, so every cell covers exactly one texel.
 *
 * <p>Each result has 20 floats: 12 for four corner positions (x,y,z each) followed by 8 for four (u,v) pairs, in the same corner order
 * as the source quad so winding (and therefore facing) is preserved.
 */
public final class PixelGrid {
    public static final int FLOATS_PER_PIXEL = 20;

    private PixelGrid() {}

    /**
     * @param x,y,z   four corner positions
     * @param u,v     four corner texture coordinates, normalised 0..1
     * @param texSize texture width/height in texels (64 for skins)
     * @param inset   how far, in texels, to pull each pixel's texture coordinates toward its centre, so nearest-neighbour sampling never
     *                picks up a neighbouring texel
     */
    public static List<float[]> subdivide(float[] x, float[] y, float[] z, float[] u, float[] v, float texSize, float inset) {
        int cellsS = cells(u[1] - u[0], v[1] - v[0], texSize);
        int cellsT = cells(u[3] - u[0], v[3] - v[0], texSize);
        List<float[]> out = new ArrayList<>(cellsS * cellsT);
        for (int i = 0; i < cellsS; i++) {
            for (int j = 0; j < cellsT; j++) {
                float s0 = (float) i / cellsS;
                float s1 = (float) (i + 1) / cellsS;
                float t0 = (float) j / cellsT;
                float t1 = (float) (j + 1) / cellsT;
                float[] pixel = new float[FLOATS_PER_PIXEL];
                float[] ss = {s0, s1, s1, s0};
                float[] tt = {t0, t0, t1, t1};
                float centreU = 0.0F;
                float centreV = 0.0F;
                for (int c = 0; c < 4; c++) {
                    pixel[c * 3] = at(x, ss[c], tt[c]);
                    pixel[c * 3 + 1] = at(y, ss[c], tt[c]);
                    pixel[c * 3 + 2] = at(z, ss[c], tt[c]);
                    pixel[12 + c * 2] = at(u, ss[c], tt[c]);
                    pixel[12 + c * 2 + 1] = at(v, ss[c], tt[c]);
                    centreU += pixel[12 + c * 2] * 0.25F;
                    centreV += pixel[12 + c * 2 + 1] * 0.25F;
                }
                float pull = inset / texSize;
                for (int c = 0; c < 4; c++) {
                    pixel[12 + c * 2] += Math.signum(centreU - pixel[12 + c * 2]) * pull;
                    pixel[12 + c * 2 + 1] += Math.signum(centreV - pixel[12 + c * 2 + 1]) * pull;
                }
                out.add(pixel);
            }
        }
        return out;
    }

    /** Linear position on the parallelogram: p0 + s * (p1 - p0) + t * (p3 - p0). */
    private static float at(float[] q, float s, float t) {
        return q[0] + s * (q[1] - q[0]) + t * (q[3] - q[0]);
    }

    /** Texels spanned along one edge: the larger of the u and v change (a face edge is axis-aligned in the texture), at least 1. */
    static int cells(float du, float dv, float texSize) {
        return Math.max(1, Math.round(Math.max(Math.abs(du), Math.abs(dv)) * texSize));
    }
}
