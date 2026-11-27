package com.clonewars.streamend.command;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.clone.storage.StorageResult;
import com.clonewars.streamend.clone.CloneNames;
import com.clonewars.streamend.clone.CloneTemplate;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.clone.CloneRegistry;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.network.PingService;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.skin.SkinProviders;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.skin.SkinService;
import com.clonewars.streamend.skin.SkinStatus;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

public final class ModCommands {
    static final SuggestionProvider<CommandSourceStack> PROVIDER_IDS =
            (context, builder) -> SharedSuggestionProvider.suggest(SkinProviders.suggestionIds(), builder);

    static final SuggestionProvider<CommandSourceStack> ONLINE_NAMES = (context, builder) ->
            SharedSuggestionProvider.suggest(context.getSource().getServer().getPlayerList().getPlayerNamesArray(), builder);

    private ModCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("clonewars")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("ping").executes(ModCommands::ping))
                .then(TankCommands.debug())
                .then(Commands.literal("clone")
                        .then(Commands.literal("spawn")
                                .then(Commands.argument("provider", StringArgumentType.word())
                                        .suggests(PROVIDER_IDS)
                                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                                .suggests(ONLINE_NAMES)
                                                .executes(ModCommands::cloneSpawn))))
                        .then(Commands.literal("spawn_template").executes(ModCommands::cloneSpawnTemplate))
                        .then(TankCommands.embryo())
                        .then(TankCommands.embryoFromSampler())
                        .then(TankCommands.release())
                        .then(AiCommands.guard())
                        .then(AiCommands.waypoint())
                        .then(AiCommands.hold())
                        .then(AiCommands.clearTarget())
                        .then(AiCommands.assist())
                        .then(AiCommands.aggression())
                        .then(AiCommands.curious())
                        .then(Commands.literal("list").executes(ModCommands::cloneList))
                        .then(Commands.literal("info")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .executes(ModCommands::cloneInfo)))
                        .then(Commands.literal("mode")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                        java.util.Arrays.stream(CloneMode.values()).map(m -> m.name().toLowerCase(Locale.ROOT)).toList(), builder))
                                                .executes(ModCommands::cloneMode))))
                        .then(Commands.literal("recall")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .executes(ModCommands::cloneRecall)))
                        .then(Commands.literal("unequip")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .executes(ModCommands::cloneUnequip)))
                        .then(Commands.literal("refresh")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .executes(ModCommands::cloneRefresh)))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .executes(ModCommands::cloneRemove)))
                        .then(Commands.literal("forget")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(context -> cloneForget(context, false))
                                        .then(Commands.literal("confirm").executes(context -> cloneForget(context, true)))))
                        .then(Commands.literal("skin")
                                .then(Commands.argument("clone", EntityArgument.entity())
                                        .then(Commands.argument("provider", StringArgumentType.word())
                                                .suggests(PROVIDER_IDS)
                                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                                        .suggests(ONLINE_NAMES)
                                                        .executes(ModCommands::cloneSkin)))))));
    }

    /** Network self-test: server pings the player's client, the client answers, the server confirms in chat. */
    private static int ping(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PingService.start(player);
        context.getSource().sendSuccess(() -> Component.translatable("command.clonewars.ping.sent"), false);
        return 1;
    }

    // ---- /clonewars clone spawn <provider> <name or url> ----

    private static int cloneSpawn(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        return startSpawn(context.getSource(), player,
                StringArgumentType.getString(context, "provider"), StringArgumentType.getString(context, "name").trim());
    }

    private static int startSpawn(CommandSourceStack source, ServerPlayer player, String provider, String name) {
        MinecraftServer server = source.getServer();
        if (CloneManager.atLimit(server, player.getUUID())) {
            source.sendFailure(Component.translatable("message.clonewars.clone.limit", ServerConfig.MAX_CLONES_PER_OWNER.get()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.clonewars.skin.resolving", CloneNames.sanitize(name)), false);
        UUID playerId = player.getUUID();
        SkinService.resolve(server, provider, name).whenComplete((result, error) ->
                server.execute(() -> finishSpawn(server, playerId, provider, name, result, error)));
        return 1;
    }

    // ---- /clonewars clone spawn_template (uses the sample on the Genetic Sampler in your main hand) ----

    private static int cloneSpawnTemplate(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        CloneTemplate template = held.get(ModDataComponents.CLONE_TEMPLATE.get());
        if (template == null || !template.isValid()) {
            source.sendFailure(Component.translatable("message.clonewars.sampler.no_sample"));
            return 0;
        }
        var snapshot = template.snapshot();
        if (snapshot.isPresent()) {
            // the sample carries the skin, so no lookup is needed and an outage cannot get in the way
            if (CloneManager.atLimit(source.getServer(), player.getUUID())) {
                source.sendFailure(Component.translatable("message.clonewars.clone.limit", ServerConfig.MAX_CLONES_PER_OWNER.get()));
                return 0;
            }
            finishSpawn(source.getServer(), player.getUUID(), template.provider(), template.name(), snapshot.get(), null);
            return 1;
        }
        return startSpawn(source, player, template.provider(), template.name());
    }

    private static void finishSpawn(MinecraftServer server, UUID playerId, String provider, String name,
                                    SkinResult result, Throwable error) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;   // logged out while the lookup ran
        }
        String normalized = SkinProviders.normalize(provider);
        SkinResult skin = (error != null || result == null)
                ? SkinResult.failure(normalized, SkinStatus.UNAVAILABLE, "internal error") : result;
        String display = CloneNames.looksLikeUrl(name) ? CloneNames.DEFAULT
                : skin.hasTexture() && !skin.displayName().isEmpty() ? skin.displayName() : name;

        Optional<CloneEntity> clone = CloneManager.spawn(player, skin, display, normalized, name);
        if (clone.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.clonewars.clone.spawn_failed"));
        } else if (skin.hasTexture()) {
            player.sendSystemMessage(Component.translatable("message.clonewars.clone.spawned",
                    display, skin.providerId(), skin.identity()));
        } else {
            player.sendSystemMessage(Component.translatable("message.clonewars.clone.spawned_fallback",
                    display, Component.translatable(skin.status().translationKey())));
        }
    }

    // ---- /clonewars clone list ----

    private static int cloneList(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        List<CloneRecord> records = CloneRegistry.get(source.getServer()).ownedBy(player.getUUID());
        if (records.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("message.clonewars.clone.list_empty"), false);
            return 0;
        }
        for (CloneRecord record : records) {
            Component state = Component.translatable(record.state.translationKey());
            source.sendSuccess(() -> Component.translatable("message.clonewars.clone.list_entry",
                    record.name, record.cloneId.toString().substring(0, 8), state,
                    record.skinIdentity.isEmpty() ? "-" : record.skinIdentity), false);
            if (record.isUnhoused()) {
                source.sendSuccess(() -> Component.translatable("message.clonewars.clone.list_unhoused"), false);
            } else if (record.hasTank()) {
                source.sendSuccess(() -> Component.translatable("message.clonewars.clone.list_in_tank",
                        record.tankDim, record.tankPos.getX(), record.tankPos.getY(), record.tankPos.getZ()), false);
            }
        }
        return records.size();
    }

    // ---- /clonewars clone skin <clone> <provider> <name or url> ----

    private static int cloneSkin(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        String provider = StringArgumentType.getString(context, "provider");
        String name = StringArgumentType.getString(context, "name").trim();
        SkinService.resolve(server, provider, name).whenComplete((result, error) -> server.execute(() -> {
            if (clone.isRemoved() || !clone.isAlive()) {
                return;
            }
            if (error != null || result == null || !result.hasTexture()) {
                Component why = Component.translatable(result == null ? SkinStatus.UNAVAILABLE.translationKey() : result.status().translationKey());
                source.sendFailure(Component.translatable("message.clonewars.skin.change_failed", why));
                return;
            }
            clone.applySkin(result, SkinProviders.normalize(provider) + "|" + name);   // identity, inventory, equipment, health untouched
            source.sendSuccess(() -> Component.translatable("message.clonewars.skin.changed",
                    clone.getDisplayName(), result.providerId(), result.identity()), true);
        }));
        return 1;
    }

    // ---- /clonewars clone refresh <clone> ----

    private static int cloneRefresh(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        if (clone.getSkinRequest().isEmpty()) {
            source.sendFailure(Component.translatable("message.clonewars.skin.refresh_nothing"));
            return 0;
        }
        CloneManager.refreshSkin(clone, result -> {
            if (result.hasTexture()) {
                source.sendSuccess(() -> Component.translatable("message.clonewars.skin.refreshed",
                        clone.getDisplayName(), result.identity()), true);
            } else {
                source.sendFailure(Component.translatable("message.clonewars.skin.change_failed",
                        Component.translatable(result.status().translationKey())));
            }
        });
        return 1;
    }

    // ---- /clonewars clone remove <clone> ----

    private static int cloneRemove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        Component name = clone.getDisplayName();
        CloneManager.removeSafely(clone);
        source.sendSuccess(() -> Component.translatable("message.clonewars.clone.removed", name), true);
        return 1;
    }

    // ---- /clonewars clone forget <id prefix> ----

    private static int cloneForget(CommandContext<CommandSourceStack> context, boolean confirmed) {
        CommandSourceStack source = context.getSource();
        String prefix = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
        if (prefix.length() < 6) {
            source.sendFailure(Component.translatable("message.clonewars.clone.forget_short"));
            return 0;
        }
        List<CloneRecord> matches = CloneRegistry.get(source.getServer()).findByPrefix(prefix);
        if (matches.isEmpty()) {
            source.sendFailure(Component.translatable("message.clonewars.clone.forget_none", prefix));
            return 0;
        }
        if (matches.size() > 1) {
            source.sendFailure(Component.translatable("message.clonewars.clone.forget_ambiguous", prefix));
            return 0;
        }
        CloneRecord record = matches.get(0);
        if (record.isAlive() && !confirmed) {
            // anything still alive (stored, incubating, unhoused, or walking around) is destroyed by forgetting it
            source.sendFailure(Component.translatable("message.clonewars.clone.forget_confirm", record.name, record.cloneId.toString().substring(0, 8)));
            return 0;
        }
        var loaded = CloneManager.loadedBody(source.getServer(), record.cloneId);
        if (loaded.isPresent()) {
            // it is in the world right now: remove it properly (its items drop) instead of leaving a ghost that vanishes later
            CloneManager.removeSafely(loaded.get());
            source.sendSuccess(() -> Component.translatable("message.clonewars.clone.forgot_removed", record.name), true);
            return 1;
        }
        CloneRegistry.get(source.getServer()).markDead(record.cloneId);
        source.sendSuccess(() -> Component.translatable("message.clonewars.clone.forgot", record.name), true);
        return 1;
    }

    // ---- /clonewars clone info <clone> ----

    private static int cloneInfo(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        MinecraftServer server = source.getServer();
        String id = clone.getCloneId().map(UUID::toString).orElse("-");
        var record = clone.getCloneId().flatMap(cloneId -> CloneRegistry.get(server).get(cloneId));
        Component state = Component.translatable(record.map(r -> r.state.translationKey()).orElse("state.clonewars.unknown"));
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.header", clone.getDisplayName(), id), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.owner", ownerName(server, clone.getOwnerId()), state), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.mode", Component.translatable(clone.getMode().translationKey())), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.activity", Component.translatable("activity.clonewars." + clone.getActivity().name().toLowerCase(Locale.ROOT)),
                Component.translatable(clone.isHolding() ? "ai.clonewars.on" : "ai.clonewars.off")), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.stance", Component.translatable(clone.getAggression().translationKey()),
                Component.translatable(clone.isAssisting() ? "ai.clonewars.on" : "ai.clonewars.off"),
                Component.translatable(clone.isCurious() ? "ai.clonewars.on" : "ai.clonewars.off")), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.posts", posText(clone.orders().guardPost()), clone.orders().guardRadius(),
                posText(clone.orders().stayPost()), clone.orders().waypointCount()), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.health",
                String.format(Locale.ROOT, "%.1f", clone.getHealth()), String.format(Locale.ROOT, "%.1f", clone.getMaxHealth())), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.location", clone.level().dimension().location().toString(),
                (int) clone.getX(), (int) clone.getY(), (int) clone.getZ()), false);
        source.sendSuccess(() -> Component.translatable("message.clonewars.info.skin",
                clone.getSkinIdentity().isEmpty() ? "-" : clone.getSkinIdentity(),
                clone.getSkinRequest().isEmpty() ? "-" : clone.getSkinRequest(),
                Component.translatable(clone.getSkinUrl().isEmpty() ? "message.clonewars.info.skin_default" : "message.clonewars.info.skin_loaded")), false);
        return 1;
    }

    private static String ownerName(MinecraftServer server, UUID ownerId) {
        if (ownerId == null) {
            return "-";
        }
        ServerPlayer online = server.getPlayerList().getPlayer(ownerId);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        var cache = server.getProfileCache();
        if (cache != null) {
            var profile = cache.get(ownerId);
            if (profile.isPresent()) {
                return profile.get().getName();
            }
        }
        return ownerId.toString();
    }

    // ---- /clonewars clone unequip <clone> ----

    private static int cloneUnequip(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        clone.returnEquipmentTo(player);
        source.sendSuccess(() -> Component.translatable("message.clonewars.clone.unequipped", clone.getDisplayName()), true);
        return 1;
    }

    // ---- /clonewars clone mode <clone> <idle|follow> ----

    private static int cloneMode(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        if (!clone.isOwnedBy(player)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_owner"));
            return 0;
        }
        String wanted = StringArgumentType.getString(context, "mode").toLowerCase(Locale.ROOT);
        CloneMode mode = null;
        for (CloneMode candidate : CloneMode.values()) {
            if (candidate.name().toLowerCase(Locale.ROOT).equals(wanted)) {
                mode = candidate;
            }
        }
        if (mode == null) {
            source.sendFailure(Component.translatable("message.clonewars.clone.mode_unknown", wanted));
            return 0;
        }
        String refusal = CloneManager.applyMode(clone, mode);
        if (refusal != null) {
            source.sendFailure(Component.translatable(refusal));
            return 0;
        }
        CloneMode set = mode;
        source.sendSuccess(() -> Component.translatable("message.clonewars.clone.mode_set", clone.getDisplayName(), Component.translatable(set.translationKey())), false);
        return 1;
    }

    // ---- /clonewars clone recall <clone> (to its home tank, from wherever it is, within the recall distance) ----

    private static int cloneRecall(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return 0;
        }
        if (!clone.isOwnedBy(player)) {
            source.sendFailure(Component.translatable("message.clonewars.clone.not_owner"));
            return 0;
        }
        Component name = clone.getDisplayName();
        StorageResult result = CloneStorage.storeAtHome(clone);
        if (result.ok()) {
            source.sendSuccess(() -> Component.translatable("message.clonewars.clone.recalled", name), false);
            return 1;
        }
        source.sendFailure(Component.translatable(result.translationKey()));
        return 0;
    }

    private static String posText(long packed) {
        return packed == com.clonewars.streamend.ai.CloneOrders.NONE ? "-" : net.minecraft.core.BlockPos.of(packed).toShortString();
    }
}
