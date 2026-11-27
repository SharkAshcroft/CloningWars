package com.clonewars.streamend.command;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.block.CloneTankBlock;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneNames;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.clone.CloneRegistry;
import com.clonewars.streamend.clone.CloneState;
import com.clonewars.streamend.clone.CloneTemplate;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.clone.storage.StorageResult;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.item.CloneEmbryoItem;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.skin.SkinProviders;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.skin.SkinService;
import com.clonewars.streamend.skin.SkinStatus;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Tank-related commands (all operator-level, like the rest of /clonewars). Registered by {@link ModCommands}. */
final class TankCommands {
    private TankCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> embryo() {
        return Commands.literal("embryo")
                .then(Commands.argument("provider", StringArgumentType.word())
                        .suggests(ModCommands.PROVIDER_IDS)
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests(ModCommands.ONLINE_NAMES)
                                .executes(TankCommands::embryoByName)));
    }

    static LiteralArgumentBuilder<CommandSourceStack> embryoFromSampler() {
        return Commands.literal("embryo_from_sampler").executes(TankCommands::embryoFromSampler);
    }

    static LiteralArgumentBuilder<CommandSourceStack> release() {
        return Commands.literal("release")
                .then(Commands.argument("id", StringArgumentType.word()).executes(TankCommands::release));
    }

    static LiteralArgumentBuilder<CommandSourceStack> debug() {
        return Commands.literal("debug")
                .then(Commands.literal("cycle")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 50)).executes(TankCommands::cycle)));
    }

    // ---- embryo ----

    private static int embryoByName(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        String provider = StringArgumentType.getString(context, "provider");
        String name = StringArgumentType.getString(context, "name").trim();
        source.sendSuccess(() -> Component.translatable("message.clonewars.skin.resolving", CloneNames.sanitize(name)), false);
        UUID playerId = player.getUUID();
        SkinService.resolve(server, provider, name).whenComplete((result, error) -> server.execute(() -> {
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (online == null) {
                return;
            }
            String normalized = SkinProviders.normalize(provider);
            SkinResult skin = (error != null || result == null)
                    ? SkinResult.failure(normalized, SkinStatus.UNAVAILABLE, "internal error") : result;
            CloneTemplate template = skin.hasTexture()
                    ? new CloneTemplate(normalized, name, skin.textureUrl(), skin.slim(), skin.identity())
                    : new CloneTemplate(normalized, name, "", false, "");   // no skin yet: the clone keeps trying once deployed
            if (!template.isValid()) {
                online.sendSystemMessage(Component.translatable("message.clonewars.storage.invalid_embryo"));
                return;
            }
            give(online, CloneEmbryoItem.create(template));
            online.sendSystemMessage(Component.translatable("message.clonewars.embryo.given", CloneNames.sanitize(name)));
        }));
        return 1;
    }

    private static int embryoFromSampler(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        CloneTemplate template = player.getMainHandItem().get(ModDataComponents.CLONE_TEMPLATE.get());
        if (template == null || !template.isValid()) {
            source.sendFailure(Component.translatable("message.clonewars.sampler.no_sample"));
            return 0;
        }
        give(player, CloneEmbryoItem.create(template));
        source.sendSuccess(() -> Component.translatable("message.clonewars.embryo.given", CloneNames.sanitize(template.name())), false);
        return 1;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    // ---- release (rescue a housed or unhoused clone) ----

    private static int release(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String prefix = StringArgumentType.getString(context, "id").toLowerCase(java.util.Locale.ROOT);
        List<CloneRecord> matches = CloneRegistry.get(source.getServer()).ownedBy(player.getUUID()).stream()
                .filter(r -> r.isAlive() && r.state.isHoused() && r.body != null && r.cloneId.toString().startsWith(prefix)).toList();
        if (matches.size() != 1) {
            source.sendFailure(Component.translatable(matches.isEmpty() ? "message.clonewars.clone.id_none" : "message.clonewars.clone.id_ambiguous"));
            return 0;
        }
        CloneRecord record = matches.get(0);
        CloneTankBlockEntity tank = null;
        if (record.hasTank()) {
            ServerLevel tankLevel = CloneStorage.levelOf(source.getServer(), record.tankDim);
            if (tankLevel != null && tankLevel.isLoaded(record.tankPos) && tankLevel.getBlockEntity(record.tankPos) instanceof CloneTankBlockEntity t) {
                tank = t;
            }
        }
        StorageResult result = CloneStorage.deploy(player.serverLevel(), tank, record, player.position(), player.blockPosition(), true);
        if (!result.ok()) {
            source.sendFailure(Component.translatable(result.translationKey()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.clonewars.clone.released", record.name), false);
        return 1;
    }

    // ---- debug cycle: store -> deploy, N times, checking for duplicates and drift ----

    private static int cycle(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        int count = IntegerArgumentType.getInteger(context, "count");

        HitResult hit = player.pick(8.0, 1.0F, false);
        if (!(hit instanceof BlockHitResult blockHit) || blockHit.getType() != HitResult.Type.BLOCK) {
            return fail(source, "Look at a clone tank (within 8 blocks) first.");
        }
        BlockState state = level.getBlockState(blockHit.getBlockPos());
        if (!(state.getBlock() instanceof CloneTankBlock)
                || !(level.getBlockEntity(CloneTankBlock.masterPos(blockHit.getBlockPos(), state)) instanceof CloneTankBlockEntity tank)) {
            return fail(source, "Look at a clone tank (within 8 blocks) first.");
        }
        if (!tank.canUse(player)) {
            return fail(source, "That tank belongs to someone else.");
        }
        CloneRegistry registry = CloneRegistry.get(source.getServer());

        // Starting point: the tank holds a clone, or one of yours is near enough to be stored first.
        boolean startedStored = tank.hasOccupant();
        if (!startedStored) {
            Optional<CloneEntity> near = CloneStorage.nearestRecallable(level, tank, player.getUUID());
            if (near.isEmpty()) {
                return fail(source, "The tank is empty and none of your clones is within recall distance. Put a clone in the tank (or deploy one nearby) first.");
            }
            StorageResult stored = CloneStorage.store(level, tank, near.get());
            if (!stored.ok()) {
                return fail(source, "Could not store the starting clone: " + stored);
            }
        }
        Optional<CloneRecord> found = tank.occupantRecord();
        if (found.isEmpty() || found.get().state == CloneState.INCUBATING) {
            return fail(source, "The clone in the tank is still incubating; wait until it is ready.");
        }
        CloneRecord record = found.get();
        UUID id = record.cloneId;

        StorageResult first = CloneStorage.deploy(level, tank, record, player.position(), null, true);
        if (!first.ok()) {
            return fail(source, "Could not deploy the starting clone: " + first);
        }
        Optional<CloneEntity> entity = find(source.getServer(), id);
        if (entity.isEmpty()) {
            return fail(source, "Deployed, but no clone entity was found.");
        }
        String baseline = fingerprint(entity.get());

        for (int i = 1; i <= count; i++) {
            CloneEntity current = find(source.getServer(), id).orElse(null);
            if (current == null || countEntities(source.getServer(), id) != 1) {
                return fail(source, "Cycle " + i + ": expected exactly one clone body before storing, found " + countEntities(source.getServer(), id) + ".");
            }
            StorageResult stored = CloneStorage.store(level, tank, current);
            if (!stored.ok()) {
                return fail(source, "Cycle " + i + ": store failed: " + stored);
            }
            if (countEntities(source.getServer(), id) != 0) {
                return fail(source, "Cycle " + i + ": a clone body still exists in the world after storing (duplicate!).");
            }
            CloneRecord afterStore = registry.get(id).orElse(null);
            if (afterStore == null || afterStore.state != CloneState.STORED || afterStore.body == null || !tank.hasOccupant()) {
                return fail(source, "Cycle " + i + ": registry/tank disagree after storing.");
            }
            StorageResult deployed = CloneStorage.deploy(level, tank, afterStore, player.position(), null, true);
            if (!deployed.ok()) {
                return fail(source, "Cycle " + i + ": deploy failed: " + deployed);
            }
            int bodies = countEntities(source.getServer(), id);
            if (bodies != 1) {
                return fail(source, "Cycle " + i + ": " + bodies + " clone bodies exist after deploying (expected 1).");
            }
            CloneRecord afterDeploy = registry.get(id).orElse(null);
            if (afterDeploy == null || afterDeploy.state != CloneState.DEPLOYED || afterDeploy.body != null || afterDeploy.hasTank() || tank.hasOccupant()) {
                return fail(source, "Cycle " + i + ": registry/tank disagree after deploying.");
            }
            String now = fingerprint(find(source.getServer(), id).get());
            if (!now.equals(baseline)) {
                return fail(source, "Cycle " + i + ": the clone changed.\n before: " + baseline + "\n after:  " + now);
            }
        }
        if (startedStored) {
            find(source.getServer(), id).ifPresent(c -> CloneStorage.store(level, tank, c));
        }
        int passed = count;
        source.sendSuccess(() -> Component.literal("Passed: " + passed + " store/deploy cycles, always exactly one clone body, and its health, equipment, inventory, name, skin and owner never changed."), false);
        return count;
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal("[clone cycle test] FAILED: " + message));
        return 0;
    }

    private static Optional<CloneEntity> find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (e instanceof CloneEntity c && !c.isRemoved() && c.getCloneId().filter(id::equals).isPresent()) {
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    private static int countEntities(MinecraftServer server, UUID id) {
        int n = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (e instanceof CloneEntity c && !c.isRemoved() && c.getCloneId().filter(id::equals).isPresent()) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Everything that must survive storing: identity, owner, skin, health, equipment and the whole inventory. */
    private static String fingerprint(CloneEntity clone) {
        StringBuilder sb = new StringBuilder();
        sb.append(clone.getCloneId().map(UUID::toString).orElse("?")).append('|').append(clone.getOwnerId())
                .append('|').append(clone.getName().getString()).append('|').append(clone.getSkinIdentity())
                .append("|mode=").append(clone.getMode())
                .append("|hp=").append(clone.getHealth()).append('/').append(clone.getMaxHealth());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            sb.append('|').append(slot.getName()).append('=').append(describe(clone.getItemBySlot(slot)));
        }
        for (int i = 0; i < clone.getInventory().getContainerSize(); i++) {
            sb.append('|').append(describe(clone.getInventory().getItem(i)));
        }
        return sb.toString();
    }

    private static String describe(ItemStack stack) {
        return stack.isEmpty() ? "-" : stack.getCount() + "x" + stack.getItem() + "#" + stack.getComponentsPatch().hashCode();
    }
}
