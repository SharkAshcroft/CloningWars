package com.clonewars.streamend.command;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.clone.Aggression;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Orders for a clone: guard a post, patrol waypoints, hold position, clear the target, assist on or off, aggression, curiosity on or off.
 * (The mode command sets follow, stay, sit, wander, defend, hunt, pickup, return and so on.) Only the owner may give these orders.
 */
final class AiCommands {
    private AiCommands() {}

    /** The clone named in the command, if it is one of the sender's own; otherwise the sender is told why not and null is returned. */
    @Nullable
    private static CloneEntity ownClone(CommandContext<CommandSourceStack> context, ServerPlayer player) throws CommandSyntaxException {
        Entity target = EntityArgument.getEntity(context, "clone");
        if (!(target instanceof CloneEntity clone)) {
            context.getSource().sendFailure(Component.translatable("message.clonewars.clone.not_a_clone"));
            return null;
        }
        if (!clone.isOwnedBy(player)) {
            context.getSource().sendFailure(Component.translatable("message.clonewars.clone.not_owner"));
            return null;
        }
        return clone;
    }

    /** Waypoints and posts are positions, so the clone and the player must be in the same dimension. */
    private static boolean sameWorld(CommandContext<CommandSourceStack> context, CloneEntity clone, ServerPlayer player) {
        if (clone.level() != player.level()) {
            context.getSource().sendFailure(Component.translatable("message.clonewars.storage.other_dimension"));
            return false;
        }
        return true;
    }

    // ---- guard <clone> [radius] ----

    static LiteralArgumentBuilder<CommandSourceStack> guard() {
        return Commands.literal("guard").then(Commands.argument("clone", EntityArgument.entity())
                .executes(context -> guard(context, ServerConfig.GUARD_RADIUS.get()))
                .then(Commands.argument("radius", IntegerArgumentType.integer(2, 64))
                        .executes(context -> guard(context, IntegerArgumentType.getInteger(context, "radius")))));
    }

    private static int guard(CommandContext<CommandSourceStack> context, int radius) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CloneEntity clone = ownClone(context, player);
        if (clone == null || !sameWorld(context, clone, player)) {
            return 0;
        }
        BlockPos post = player.blockPosition();
        clone.orders().setGuard(post.asLong(), radius);   // the post is where you are standing
        CloneManager.applyMode(clone, CloneMode.GUARD);
        context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.guard_set", clone.getDisplayName(), post.toShortString(), radius), false);
        return 1;
    }

    // ---- waypoint add|list|clear|remove ----

    static LiteralArgumentBuilder<CommandSourceStack> waypoint() {
        return Commands.literal("waypoint")
                .then(Commands.literal("add").then(Commands.argument("clone", EntityArgument.entity()).executes(AiCommands::waypointAdd)))
                .then(Commands.literal("list").then(Commands.argument("clone", EntityArgument.entity()).executes(AiCommands::waypointList)))
                .then(Commands.literal("clear").then(Commands.argument("clone", EntityArgument.entity()).executes(AiCommands::waypointClear)))
                .then(Commands.literal("remove").then(Commands.argument("clone", EntityArgument.entity())
                        .then(Commands.argument("index", IntegerArgumentType.integer(1, CloneOrders.MAX_WAYPOINTS)).executes(AiCommands::waypointRemove))));
    }

    private static int waypointAdd(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CloneEntity clone = ownClone(context, player);
        if (clone == null || !sameWorld(context, clone, player)) {
            return 0;
        }
        BlockPos here = player.blockPosition();   // the waypoint is where you are standing
        switch (clone.orders().addWaypoint(here.asLong())) {
            case ADDED -> context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.waypoint_added",
                    clone.orders().waypointCount(), here.toShortString()), false);
            case DUPLICATE -> context.getSource().sendFailure(Component.translatable("message.clonewars.clone.waypoint_duplicate"));
            case FULL -> context.getSource().sendFailure(Component.translatable("message.clonewars.clone.waypoint_full", CloneOrders.MAX_WAYPOINTS));
        }
        return 1;
    }

    private static int waypointList(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CloneEntity clone = ownClone(context, player);
        if (clone == null) {
            return 0;
        }
        List<Long> points = clone.orders().waypoints();
        if (points.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.waypoint_none"), false);
            return 0;
        }
        for (int i = 0; i < points.size(); i++) {
            int number = i + 1;
            BlockPos pos = BlockPos.of(points.get(i));
            boolean current = i == Math.floorMod(clone.orders().patrolIndex(), points.size());
            context.getSource().sendSuccess(() -> Component.translatable(current ? "message.clonewars.clone.waypoint_entry_next" : "message.clonewars.clone.waypoint_entry",
                    number, pos.toShortString()), false);
        }
        return points.size();
    }

    private static int waypointClear(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CloneEntity clone = ownClone(context, player);
        if (clone == null) {
            return 0;
        }
        clone.orders().clearWaypoints();
        endPatrolIfNeeded(context, clone);
        context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.waypoint_cleared"), false);
        return 1;
    }

    private static int waypointRemove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CloneEntity clone = ownClone(context, player);
        if (clone == null) {
            return 0;
        }
        int index = IntegerArgumentType.getInteger(context, "index");
        if (!clone.orders().removeWaypoint(index)) {
            context.getSource().sendFailure(Component.translatable("message.clonewars.clone.waypoint_missing", index));
            return 0;
        }
        endPatrolIfNeeded(context, clone);
        context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.waypoint_removed", index), false);
        return 1;
    }

    /** A patrol needs at least two waypoints: if the list got too short, the clone stays where it is instead of patrolling nothing. */
    private static void endPatrolIfNeeded(CommandContext<CommandSourceStack> context, CloneEntity clone) {
        if (clone.getMode() == CloneMode.PATROL && clone.orders().waypointCount() < 2) {
            CloneManager.applyMode(clone, CloneMode.STAY);
            context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.patrol_ended", clone.getDisplayName()), false);
        }
    }

    // ---- hold / assist / curious <clone> <true|false> ----

    static LiteralArgumentBuilder<CommandSourceStack> hold() {
        return switchCommand("hold", (clone, on) -> clone.setHolding(on), "message.clonewars.clone.hold_on", "message.clonewars.clone.hold_off");
    }

    static LiteralArgumentBuilder<CommandSourceStack> assist() {
        return switchCommand("assist", (clone, on) -> {
            clone.setAssisting(on);
            clone.setTarget(null);
        }, "message.clonewars.clone.assist_on", "message.clonewars.clone.assist_off");
    }

    static LiteralArgumentBuilder<CommandSourceStack> curious() {
        return switchCommand("curious", (clone, on) -> clone.setCurious(on), "message.clonewars.clone.curious_on", "message.clonewars.clone.curious_off");
    }

    private interface Setter {
        void apply(CloneEntity clone, boolean on);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> switchCommand(String name, Setter setter, String onKey, String offKey) {
        return Commands.literal(name).then(Commands.argument("clone", EntityArgument.entity())
                .then(Commands.argument("on", BoolArgumentType.bool()).executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    CloneEntity clone = ownClone(context, player);
                    if (clone == null) {
                        return 0;
                    }
                    boolean on = BoolArgumentType.getBool(context, "on");
                    setter.apply(clone, on);
                    context.getSource().sendSuccess(() -> Component.translatable(on ? onKey : offKey, clone.getDisplayName()), false);
                    return 1;
                })));
    }

    // ---- cleartarget <clone> ----

    static LiteralArgumentBuilder<CommandSourceStack> clearTarget() {
        return Commands.literal("cleartarget").then(Commands.argument("clone", EntityArgument.entity()).executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            CloneEntity clone = ownClone(context, player);
            if (clone == null) {
                return 0;
            }
            clone.clearTarget(100);   // drops the target and does not pick a new one for five seconds
            context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.target_cleared", clone.getDisplayName()), false);
            return 1;
        }));
    }

    // ---- aggression <clone> <passive|defensive|aggressive> ----

    static LiteralArgumentBuilder<CommandSourceStack> aggression() {
        return Commands.literal("aggression").then(Commands.argument("clone", EntityArgument.entity())
                .then(Commands.argument("level", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                java.util.Arrays.stream(Aggression.values()).map(a -> a.name().toLowerCase(Locale.ROOT)).toList(), builder))
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            CloneEntity clone = ownClone(context, player);
                            if (clone == null) {
                                return 0;
                            }
                            String wanted = StringArgumentType.getString(context, "level").toLowerCase(Locale.ROOT);
                            for (Aggression level : Aggression.values()) {
                                if (level.name().toLowerCase(Locale.ROOT).equals(wanted)) {
                                    clone.setAggression(level);
                                    context.getSource().sendSuccess(() -> Component.translatable("message.clonewars.clone.aggression_set",
                                            clone.getDisplayName(), Component.translatable(level.translationKey())), false);
                                    return 1;
                                }
                            }
                            context.getSource().sendFailure(Component.translatable("message.clonewars.clone.aggression_unknown", wanted));
                            return 0;
                        })));
    }
}
