package com.clonewars.streamend.config;

import java.util.List;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server-side gameplay configuration (clonewars-server.toml, stored per world).
 * Values are only readable once the config has loaded, so gameplay code must not read them
 * during mod construction or registration.
 */
public final class ServerConfig {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    // --- Laboratory timings (ticks, 20 ticks = 1 second) ---
    public static final ModConfigSpec.IntValue MANUFACTURING_TICKS = B
            .comment("(Not used until Stage 6.) Time the Clone Fabricator needs to build one clone shell, in ticks.")
            .defineInRange("manufacturingTicks", 1200, 20, 1_728_000);
    public static final ModConfigSpec.IntValue INCUBATION_TICKS = B
            .comment("Time an embryo needs to mature in a tank, in ticks (1200 = one minute).")
            .defineInRange("incubationTicks", 2400, 20, 1_728_000);
    public static final ModConfigSpec.IntValue SEQUENCING_TICKS = B
            .comment("(Not used until Stage 6.) Time the DNA Sequencer needs to process one sample, in ticks.")
            .defineInRange("sequencingTicks", 600, 20, 1_728_000);
    public static final ModConfigSpec.DoubleValue TANK_RECOVERY_HP_PER_SECOND = B
            .comment("Health a stored clone regains per second while recovering in a tank that has nutrient.")
            .defineInRange("tankRecoveryHealthPerSecond", 1.0, 0.0, 100.0);

    // --- Clones ---
    public static final ModConfigSpec.IntValue MAX_CLONES_PER_OWNER = B
            .comment("Maximum number of living clones (stored or deployed) one player may own.")
            .defineInRange("maxClonesPerOwner", 8, 1, 256);
    public static final ModConfigSpec.DoubleValue CLONE_MAX_HEALTH = B
            .comment("Maximum health of a clone, in half-hearts.")
            .defineInRange("cloneMaxHealth", 20.0, 1.0, 1024.0);
    public static final ModConfigSpec.DoubleValue CLONE_BASE_ATTACK_DAMAGE = B
            .comment("Base melee damage of a clone before weapon bonuses.")
            .defineInRange("cloneBaseAttackDamage", 1.0, 0.0, 1024.0);
    public static final ModConfigSpec.DoubleValue SAMPLER_SELF_DAMAGE = B
            .comment("Health you lose when you prick yourself with the Genetic Sampler for a sample (never in creative, never below 1 heart left). 0 = painless.")
            .defineInRange("samplerSelfDamage", 1.0, 0.0, 10.0);
    public static final ModConfigSpec.BooleanValue ALLOW_PLAYER_SAMPLING = B
            .comment("Whether the Genetic Sampler may take a sample from another player (only their public name and skin).")
            .define("allowPlayerSampling", true);
    public static final ModConfigSpec.EnumValue<DeathPolicy> DEATH_POLICY = B
            .comment("What happens when a clone dies: LOST (default, the clone is gone for good) or RECOVER_AT_TANK.",
                    "RECOVER_AT_TANK brings it back with 1 health and nothing on it into its return tank, if that tank is loaded, empty and has the same owner;",
                    "otherwise it is lost. Its items always drop where it died.")
            .defineEnum("deathPolicy", DeathPolicy.LOST);

    // --- Clone tank ---
    public static final ModConfigSpec.BooleanValue INCUBATION_REQUIRES_NUTRIENT = B
            .comment("If true, an embryo only grows while the tank has nutrient (one unit per tick). Off by default so the early game needs no extra resource.")
            .define("incubationRequiresNutrient", false);
    public static final ModConfigSpec.IntValue TANK_OFFLINE_PROGRESS_MINUTES = B
            .comment("When a tank's chunk was unloaded and loads again, it catches up on growth and healing for the game time that passed,",
                    "up to this many minutes (game time only advances while the world is running). 0 = tanks only progress while loaded.")
            .defineInRange("tankOfflineProgressMinutes", 60, 0, 1440);
    public static final ModConfigSpec.IntValue TANK_NUTRIENT_CAPACITY = B
            .comment("How many nutrient units one tank holds. One unit pays for one tick of recovery (or incubation, if required).")
            .defineInRange("tankNutrientCapacity", 2000, 20, 1_000_000);
    public static final ModConfigSpec.IntValue TANK_NUTRIENT_UNITS_PER_ITEM = B
            .comment("Feed units a standard item adds: any item in the clonewars:tank_nutrients tag, and a food worth 6 nutrition. Other foods scale with their",
                    "nutrition (a food worth 3 adds half). Any edible item is accepted as feed.")
            .defineInRange("tankNutrientUnitsPerItem", 400, 1, 1_000_000);
    public static final ModConfigSpec.IntValue MIN_DEPLOY_HEALTH_PERCENT = B
            .comment("A stored clone below this health percentage cannot leave its tank until it has recovered (0 disables the rule).")
            .defineInRange("minDeployHealthPercent", 25, 0, 100);
    public static final ModConfigSpec.IntValue EMERGENCY_RECALL_HEALTH_PERCENT = B
            .comment("A deployed clone whose health falls below this percentage retreats into its home tank by itself, if that tank is loaded,",
                    "empty, in the same dimension and within recallDistance. 0 = off. Keep it below minDeployHealthPercent, or a clone",
                    "that has just left its tank could be sent straight back.")
            .defineInRange("emergencyRecallHealthPercent", 20, 0, 90);
    public static final ModConfigSpec.EnumValue<TankDestroyedPolicy> TANK_DESTROYED_POLICY = B
            .comment("What happens to a clone inside a tank that is destroyed: RELEASE (it climbs out, or is kept unhoused if there is no safe spot) or PRESERVE (always kept unhoused).",
                    "An embryo that was still incubating is always returned as an item. Nothing is ever silently erased.")
            .defineEnum("tankDestroyedPolicy", TankDestroyedPolicy.RELEASE);

    // --- AI ---
    public static final ModConfigSpec.IntValue AI_SEARCH_RADIUS = B
            .comment("Radius in blocks in which clones look for hostile targets.")
            .defineInRange("aiSearchRadius", 16, 4, 64);
    public static final ModConfigSpec.IntValue RETREAT_HEALTH_PERCENT = B
            .comment("A clone whose health is below this percentage stops fighting and runs to its owner when it is in trouble. 0 = never retreats.",
                    "Keep it at or below minDeployHealthPercent so a clone that has just left its tank is not already retreating, and above",
                    "emergencyRecallHealthPercent so it tries to escape before it is sent into its tank.")
            .defineInRange("retreatHealthPercent", 25, 0, 90);
    public static final ModConfigSpec.IntValue GUARD_RADIUS = B
            .comment("Default radius in blocks a guarding clone defends around its post (the guard command can set a different one).")
            .defineInRange("guardRadius", 10, 2, 64);
    public static final ModConfigSpec.IntValue STAY_RADIUS = B
            .comment("How far from its spot a clone on STAY may drift before it walks back.")
            .defineInRange("stayRadius", 3, 1, 16);
    public static final ModConfigSpec.IntValue WANDER_RADIUS = B
            .comment("How far from where it was set a WANDER clone strolls.")
            .defineInRange("wanderRadius", 16, 4, 64);
    public static final ModConfigSpec.BooleanValue CURIOSITY_ENABLED = B
            .comment("Clones stop now and then to look at interesting things: they sneak, point with an arm swing, look back at you and look at it again.",
                    "Applies in the idle, follow, stay and wander modes. Never harms anything.")
            .define("curiosityEnabled", true);
    public static final ModConfigSpec.IntValue CURIOSITY_RADIUS = B
            .comment("How far (blocks) a clone looks for things that catch its attention.")
            .defineInRange("curiosityRadius", 8, 4, 16);
    public static final ModConfigSpec.IntValue CURIOSITY_COOLDOWN_SECONDS = B
            .comment("Shortest pause between curious moments for one clone (the actual pause is up to 1.75 times this), so it does not stop every few blocks.")
            .defineInRange("curiosityCooldownSeconds", 12, 2, 300);
    public static final ModConfigSpec.BooleanValue PICKUP_ENABLED = B
            .comment("Whether clones may pick up items on the ground.")
            .define("pickupEnabled", true);
    public static final ModConfigSpec.IntValue PICKUP_RADIUS = B
            .comment("Radius in blocks in which clones collect items when pickup is enabled.")
            .defineInRange("pickupRadius", 8, 1, 16);
    public static final ModConfigSpec.IntValue RECALL_DISTANCE = B
            .comment("Maximum distance in blocks between a clone and a tank for the tank's Recall button to accept it (same dimension, loaded chunks only).")
            .defineInRange("recallDistance", 128, 4, 4096);
    public static final ModConfigSpec.BooleanValue ALLOW_TELEPORT_RECOVERY = B
            .comment("If pathfinding fails and a clone is far from its owner, allow a safe teleport next to the owner.")
            .define("allowTeleportRecovery", true);

    // --- Remote control ---
    public static final ModConfigSpec.IntValue REMOTE_CONTROL_RANGE = B
            .comment("Maximum distance in blocks between owner and clone for remote control (same dimension only). Clones are only tracked by the client up to 160 blocks, so values above that will not give a picture.")
            .defineInRange("remoteControlRange", 128, 16, 4096);
    public static final ModConfigSpec.BooleanValue SIGNAL_DEGRADATION = B
            .comment("If true, remote-control signal quality falls off with distance (from half the range, more and more input is lost) instead of working fully until the range limit.")
            .define("signalDegradation", false);

    // --- Skins ---
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SKIN_PROVIDER_ORDER = B
            .comment("Order the 'auto' skin source tries providers in. Built-in ids: server, mojang, elyby.",
                    "Ids of entries in extraSkinServers can be listed too.")
            .defineListAllowEmpty("skinProviderOrder", List.of("server", "mojang", "elyby"), () -> "mojang", o -> o instanceof String);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> EXTRA_SKIN_SERVERS = B
            .comment("Extra username-based skin servers, one per entry, as  id|https://host/path/{name}|format",
                    "format is 'png' (the URL returns the skin image) or 'json' (Ely.by/Mojang style textures JSON).",
                    "{name} is replaced by the URL-encoded username. Only public HTTPS hosts are allowed.",
                    "Example shape (verify the address yourself before using):  myserver|https://skins.example.com/{name}.png|png")
            .defineListAllowEmpty("extraSkinServers", List.of(), () -> "myserver|https://skins.example.com/{name}.png|png", o -> o instanceof String);
    public static final ModConfigSpec.BooleanValue ALLOW_CUSTOM_SKIN_URLS = B
            .comment("Allow the 'custom' skin source (a direct URL to a 64x64 or 64x32 PNG).")
            .define("allowCustomSkinUrls", true);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CUSTOM_SKIN_HOST_ALLOWLIST = B
            .comment("Hosts the 'custom' skin source may download from (subdomains included). Empty list blocks all custom URLs.")
            .defineListAllowEmpty("customSkinHostAllowlist", List.of("textures.minecraft.net", "skinsystem.ely.by"), () -> "i.imgur.com", o -> o instanceof String);
    public static final ModConfigSpec.IntValue SKIN_CACHE_MAX_ENTRIES = B
            .comment("Maximum number of resolved skins kept in the server cache.")
            .defineInRange("skinCacheMaxEntries", 256, 16, 4096);
    public static final ModConfigSpec.IntValue SKIN_CACHE_TTL_MINUTES = B
            .comment("How long a resolved skin is trusted before it is looked up again. A stale skin is still used if the lookup fails.")
            .defineInRange("skinCacheTtlMinutes", 120, 1, 10080);
    public static final ModConfigSpec.IntValue SKIN_REQUEST_TIMEOUT_SECONDS = B
            .comment("Timeout for each skin service request.")
            .defineInRange("skinRequestTimeoutSeconds", 8, 2, 30);

    // --- Debug ---
    public static final ModConfigSpec.BooleanValue DEBUG_LOGGING = B
            .comment("Log extra diagnostic information (lifecycle changes, network validation failures).")
            .define("debugLogging", false);

    public static final ModConfigSpec SPEC = B.build();

    private ServerConfig() {}

    public static boolean debugLogging() {
        return SPEC.isLoaded() && DEBUG_LOGGING.get();
    }
}
