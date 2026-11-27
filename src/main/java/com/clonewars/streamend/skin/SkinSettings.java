package com.clonewars.streamend.skin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.config.ServerConfig;

/** Immutable snapshot of the skin config, taken on the server thread so worker threads never read config values. */
public record SkinSettings(Duration timeout, int cacheMaxEntries, Duration cacheTtl, List<String> order,
                           boolean allowCustom, List<String> hostAllowlist, List<ExtraServer> extraServers,
                           boolean debug) {

    /** A user-configured username-based skin server. */
    public record ExtraServer(String id, String template, String format) {}

    public static SkinSettings fromConfig() {
        List<ExtraServer> extras = new ArrayList<>();
        for (String raw : ServerConfig.EXTRA_SKIN_SERVERS.get()) {
            String[] parts = raw.split("\\|");
            if (parts.length != 3) {
                CloneWars.LOGGER.warn("Ignoring extraSkinServers entry (expected id|url|format): {}", raw);
                continue;
            }
            String id = parts[0].trim().toLowerCase(Locale.ROOT);
            String template = parts[1].trim();
            String format = parts[2].trim().toLowerCase(Locale.ROOT);
            boolean idOk = id.matches("[a-z0-9_]{1,24}") && !SkinProviders.BUILTIN_IDS.contains(id);
            boolean formatOk = format.equals("png") || format.equals("json");
            // {name} must come after the host, otherwise a player could choose which host is contacted
            int hostEnd = template.indexOf('/', 8);
            boolean nameAfterHost = hostEnd > 0 && template.indexOf("{name}") > hostEnd;
            if (!idOk || !formatOk || !template.startsWith("https://") || !nameAfterHost) {
                CloneWars.LOGGER.warn("Ignoring invalid extraSkinServers entry: {}", raw);
                continue;
            }
            extras.add(new ExtraServer(id, template, format));
        }
        return new SkinSettings(
                Duration.ofSeconds(ServerConfig.SKIN_REQUEST_TIMEOUT_SECONDS.get()),
                ServerConfig.SKIN_CACHE_MAX_ENTRIES.get(),
                Duration.ofMinutes(ServerConfig.SKIN_CACHE_TTL_MINUTES.get()),
                List.copyOf(ServerConfig.SKIN_PROVIDER_ORDER.get()),
                ServerConfig.ALLOW_CUSTOM_SKIN_URLS.get(),
                List.copyOf(ServerConfig.CUSTOM_SKIN_HOST_ALLOWLIST.get()),
                List.copyOf(extras),
                ServerConfig.debugLogging());
    }
}
