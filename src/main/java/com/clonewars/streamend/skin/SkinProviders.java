package com.clonewars.streamend.skin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Provider registry and id aliases. "auto" is handled by {@link SkinService}, not by a provider. */
public final class SkinProviders {
    public static final List<String> BUILTIN_IDS = List.of("auto", "mojang", "elyby", "server", "custom");

    private static final Map<String, SkinProvider> BUILTIN = Map.of(
            "mojang", new MojangSkinProvider(),
            "elyby", new ElyBySkinProvider(),
            "server", new ServerPlayerSkinProvider(),
            "custom", new CustomUrlSkinProvider());

    private SkinProviders() {}

    public static String normalize(String id) {
        String s = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "official", "minecraft", "microsoft" -> "mojang";
            case "ely.by", "ely" -> "elyby";
            case "aternos", "serverplayer", "server_player" -> "server";
            case "url" -> "custom";
            case "" -> "auto";
            default -> s;
        };
    }

    /** @return the provider, or null if the id is unknown (or is "auto") */
    public static SkinProvider get(String normalizedId, SkinSettings settings) {
        SkinProvider builtin = BUILTIN.get(normalizedId);
        if (builtin != null) {
            return builtin;
        }
        for (SkinSettings.ExtraServer extra : settings.extraServers()) {
            if (extra.id().equals(normalizedId)) {
                return new ExtraServerSkinProvider(extra);
            }
        }
        return null;
    }

    public static boolean isAuto(String normalizedId) {
        return normalizedId.equals("auto");
    }

    /** For command tab completion. Server thread only (reads config). */
    public static List<String> suggestionIds() {
        List<String> ids = new ArrayList<>(BUILTIN_IDS);
        for (SkinSettings.ExtraServer extra : SkinSettings.fromConfig().extraServers()) {
            ids.add(extra.id());
        }
        return ids;
    }
}
