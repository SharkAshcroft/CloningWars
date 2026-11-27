package com.clonewars.streamend.skin;

import java.util.Optional;

/** Reads just the PNG header, so the server can sanity-check a texture without any client classes. */
public record PngInfo(int width, int height) {
    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    public static Optional<PngInfo> read(byte[] data) {
        if (data == null || data.length < 24) {
            return Optional.empty();
        }
        for (int i = 0; i < SIGNATURE.length; i++) {
            if (data[i] != SIGNATURE[i]) {
                return Optional.empty();
            }
        }
        if (data[12] != 'I' || data[13] != 'H' || data[14] != 'D' || data[15] != 'R') {
            return Optional.empty();
        }
        return Optional.of(new PngInfo(readInt(data, 16), readInt(data, 20)));
    }

    private static int readInt(byte[] d, int o) {
        return ((d[o] & 0xFF) << 24) | ((d[o + 1] & 0xFF) << 16) | ((d[o + 2] & 0xFF) << 8) | (d[o + 3] & 0xFF);
    }

    /** Standard modern (64x64) or legacy (64x32) skin. */
    public boolean isSkinSized() {
        return width == 64 && (height == 64 || height == 32);
    }
}
