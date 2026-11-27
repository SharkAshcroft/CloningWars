package com.clonewars.streamend.client.skin;

import com.mojang.blaze3d.platform.NativeImage;

/**
 * Turns a downloaded skin into a texture the player model can use: accepts 64x64 and legacy 64x32 skins
 * (converted to 64x64) and makes the base body layers opaque, as the vanilla skin loader does. Anything else is
 * rejected. The legacy limb-mirroring table is reproduced from the known vanilla layout and has not been checked
 * in a running game yet.
 */
final class SkinImageProcessor {
    private SkinImageProcessor() {}

    /** Takes ownership of {@code source} (it is closed or returned) and returns a 64x64 image. */
    static NativeImage process(NativeImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        if (width != 64 || (height != 64 && height != 32)) {
            source.close();
            throw new IllegalArgumentException("skin must be 64x64 or 64x32, got " + width + "x" + height);
        }
        NativeImage image = source;
        if (height == 32) {
            image = new NativeImage(64, 64, true);
            image.copyFrom(source);
            source.close();
            // mirror the right arm/leg onto the left ones (legacy skins only have one of each)
            image.copyRect(4, 16, 16, 32, 4, 4, true, false);
            image.copyRect(8, 16, 16, 32, 4, 4, true, false);
            image.copyRect(0, 20, 24, 32, 4, 12, true, false);
            image.copyRect(4, 20, 16, 32, 4, 12, true, false);
            image.copyRect(8, 20, 8, 32, 4, 12, true, false);
            image.copyRect(12, 20, 16, 32, 4, 12, true, false);
            image.copyRect(44, 16, -8, 32, 4, 4, true, false);
            image.copyRect(48, 16, -8, 32, 4, 4, true, false);
            image.copyRect(40, 20, 0, 32, 4, 12, true, false);
            image.copyRect(44, 20, -8, 32, 4, 12, true, false);
            image.copyRect(48, 20, -16, 32, 4, 12, true, false);
            image.copyRect(52, 20, -8, 32, 4, 12, true, false);
        }
        setNoAlpha(image, 0, 0, 32, 16);     // head (base layer)
        setNoAlpha(image, 0, 16, 64, 32);    // right leg, body, right arm (base layer)
        setNoAlpha(image, 16, 48, 48, 64);   // left leg, left arm (base layer)
        return image;
    }

    private static void setNoAlpha(NativeImage image, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x++) {
            for (int y = y0; y < y1; y++) {
                image.setPixelRGBA(x, y, image.getPixelRGBA(x, y) | 0xFF000000);
            }
        }
    }
}
