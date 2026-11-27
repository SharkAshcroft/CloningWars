package com.clonewars.streamend.clone;

/** Cleans up names that come from commands or samples before they become a clone's display name. */
public final class CloneNames {
    public static final int MAX_LENGTH = 32;
    public static final String DEFAULT = "Clone";

    private CloneNames() {}

    /** Removes control and formatting characters, collapses whitespace, trims, and limits the length (by code points). */
    public static String sanitize(String raw) {
        if (raw == null) {
            return DEFAULT;
        }
        StringBuilder out = new StringBuilder();
        boolean lastSpace = true;   // also trims leading spaces
        for (int i = 0; i < raw.length(); ) {
            int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0x00A7 || Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                    || Character.getType(cp) == Character.UNASSIGNED || Character.getType(cp) == Character.SURROGATE) {
                continue;
            }
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                if (!lastSpace) {
                    out.append(' ');
                }
                lastSpace = true;
                continue;
            }
            out.appendCodePoint(cp);
            lastSpace = false;
        }
        String cleaned = out.toString().trim();
        if (cleaned.codePointCount(0, cleaned.length()) > MAX_LENGTH) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_LENGTH)).trim();
        }
        return cleaned.isEmpty() ? DEFAULT : cleaned;
    }

    /** True if the text looks like a URL rather than a player name (such inputs never become the display name). */
    public static boolean looksLikeUrl(String text) {
        String t = text == null ? "" : text.trim().toLowerCase(java.util.Locale.ROOT);
        return t.startsWith("http://") || t.startsWith("https://");
    }
}
