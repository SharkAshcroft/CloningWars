package com.clonewars.streamend.clone;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.registry.ModEntities;
import com.clonewars.streamend.remote.RemoteControl;
import com.clonewars.streamend.skin.SkinProviders;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.skin.SkinService;
import com.clonewars.streamend.skin.SkinStatus;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Server-side clone lifecycle operations. Everything here runs on the server thread. */
public final class CloneManager {
    /** cloneId -> UUID of the entity that currently represents it. Used to refuse a second live body for one clone. */
    private static final Map<UUID, UUID> LOADED = new HashMap<>();

    private CloneManager() {}

    public static boolean atLimit(MinecraftServer server, UUID owner) {
        return CloneRegistry.get(server).aliveCount(owner) >= ServerConfig.MAX_CLONES_PER_OWNER.get();
    }

    /**
     * Creates a new clone next to the owner. Returns empty if the owner is at the clone limit or the entity could
     * not be created. A failed skin lookup is fine: the clone gets a default skin and remembers what was requested.
     *
     * @param providerId normalised provider id the skin was requested from
     * @param input      the username or URL that was requested
     */
    public static Optional<CloneEntity> spawn(ServerPlayer owner, SkinResult skin, String displayName,
                                              String providerId, String input) {
        MinecraftServer server = owner.getServer();
        ServerLevel level = owner.serverLevel();
        if (server == null || atLimit(server, owner.getUUID())) {
            return Optional.empty();
        }
        CloneEntity clone = ModEntities.CLONE.get().create(level);
        if (clone == null) {
            return Optional.empty();
        }
        UUID cloneId = UUID.randomUUID();
        String request = providerId + "|" + input;
        clone.initializeClone(cloneId, owner.getUUID(), Component.literal(CloneNames.sanitize(displayName)),
                ServerConfig.CLONE_MAX_HEALTH.get(), ServerConfig.CLONE_BASE_ATTACK_DAMAGE.get());
        clone.setSkinRequest(request);
        if (skin.hasTexture()) {
            clone.applySkin(skin, request);
        } else {
            clone.setSkinIdentity(providerId + ":" + input);
        }

        Vec3 ahead = owner.position().add(owner.getLookAngle().multiply(1.5, 0, 1.5));
        clone.moveTo(ahead.x, owner.getY(), ahead.z, owner.getYRot() + 180.0F, 0.0F);
        if (!hasGround(level, ahead) || !level.noCollision(clone)) {   // no floor in front (cliff, void) or no room: use the owner's spot
            clone.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot() + 180.0F, 0.0F);
        }

        CloneRegistry registry = CloneRegistry.get(server);
        CloneRecord record = new CloneRecord(cloneId, owner.getUUID());
        fill(record, clone, level);
        registry.put(record);                       // registered before the entity exists, so the join check finds it
        if (!level.addFreshEntity(clone)) {
            registry.remove(cloneId);
            return Optional.empty();
        }
        CloneWars.debug("spawned clone {} for {} (skin '{}')", cloneId, owner.getGameProfile().getName(), record.skinIdentity);
        return Optional.of(clone);
    }

    /**
     * Join check, in order: refuse entities that bypass the registry (for example /summon), refuse ghosts of clones
     * already lost, refuse a second live body for a clone that already has one, and rebuild a missing record.
     */
    public static void onJoin(CloneEntity clone, EntityJoinLevelEvent event) {
        MinecraftServer server = clone.getServer();
        if (server == null) {
            return;
        }
        Optional<UUID> id = clone.getCloneId();
        if (id.isEmpty() || clone.getOwnerId() == null) {
            CloneWars.LOGGER.warn("Refused a clone entity without identity or owner at {} (use /clonewars clone spawn)", clone.blockPosition());
            event.setCanceled(true);
            return;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        Optional<CloneRecord> record = registry.get(id.get());
        if (record.isPresent() && !record.get().isAlive()) {
            CloneWars.LOGGER.warn("Discarded entity of clone {} which is recorded as lost", id.get());
            event.setCanceled(true);
            return;
        }
        if (record.isPresent() && !record.get().state.hasBody()) {
            // e.g. recorded as stored in a tank: a body in the world as well would be a duplicate
            CloneWars.LOGGER.warn("Discarded entity of clone {} whose record says {} (no body expected)", id.get(), record.get().state);
            event.setCanceled(true);
            return;
        }
        UUID existing = LOADED.get(id.get());
        if (existing != null && !existing.equals(clone.getUUID()) && isLive(server, existing)) {
            CloneWars.LOGGER.warn("Discarded a duplicate body of clone {} (another one is already loaded)", id.get());
            event.setCanceled(true);
            return;
        }
        LOADED.put(id.get(), clone.getUUID());
        if (record.isPresent() && record.get().state == CloneState.REMOTE_CONTROLLED && !RemoteControl.isActive(id.get())) {
            registry.transition(id.get(), CloneState.AUTONOMOUS);   // it was being remote controlled when the world was saved: nobody is now
        }
        if (record.isEmpty()) {
            CloneRecord recovered = new CloneRecord(id.get(), clone.getOwnerId());
            fill(recovered, clone, (ServerLevel) event.getLevel());
            registry.put(recovered);                // world data was lost or imported: rebuild the record from the entity
            CloneWars.LOGGER.warn("Rebuilt missing registry record for clone {}", id.get());
        }
    }

    private static boolean isLive(MinecraftServer server, UUID entityUuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(entityUuid);
            if (entity != null && !entity.isRemoved()) {
                return true;
            }
        }
        return false;
    }

    /** The loaded body of a clone, if it has one right now. */
    public static Optional<CloneEntity> loadedBody(MinecraftServer server, UUID cloneId) {
        UUID entityId = LOADED.get(cloneId);
        if (entityId == null) {
            return Optional.empty();
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(entityId) instanceof CloneEntity body && !body.isRemoved()) {
                return Optional.of(body);
            }
        }
        return Optional.empty();
    }

    public static void onUnloaded(CloneEntity clone) {
        clone.getCloneId().ifPresent(id -> LOADED.remove(id, clone.getUUID()));
    }

    public static void clearLoaded() {
        LOADED.clear();
    }

    public static void syncRecord(CloneEntity clone) {
        MinecraftServer server = clone.getServer();
        Optional<UUID> id = clone.getCloneId();
        if (server == null || id.isEmpty() || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        registry.get(id.get()).filter(CloneRecord::isAlive).filter(record -> record.state.hasBody()).ifPresent(record -> {
            fill(record, clone, level);   // a housed clone keeps its tank as its location, so a leftover entity must not overwrite it
            registry.setDirty();
        });
    }

    /** Gives the clone a mode and keeps its lifecycle state in step: DEPLOYED while idle, AUTONOMOUS while acting on orders. */
    public static void setMode(CloneEntity clone, CloneMode mode) {
        clone.setMode(mode);
        MinecraftServer server = clone.getServer();
        Optional<UUID> id = clone.getCloneId();
        if (server == null || id.isEmpty()) {
            return;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        registry.get(id.get()).ifPresent(record -> {
            if (record.state == CloneState.DEPLOYED && mode.isActive()) {
                registry.transition(record.cloneId, CloneState.AUTONOMOUS);
            } else if (record.state == CloneState.AUTONOMOUS && !mode.isActive()) {
                registry.transition(record.cloneId, CloneState.DEPLOYED);
            }
        });
    }

    /**
     * Gives the clone a mode together with whatever that mode needs: STAY, WANDER and GUARD remember the spot it is standing on,
     * PATROL needs at least two waypoints and RETURN needs a home tank in this dimension.
     *
     * @return the language key explaining why it was refused, or null when the mode was set
     */
    @Nullable
    public static String applyMode(CloneEntity clone, CloneMode mode) {
        long here = clone.blockPosition().asLong();
        switch (mode) {
            case PATROL -> {
                if (clone.orders().waypointCount() < 2) {
                    return "message.clonewars.clone.patrol_needs_waypoints";
                }
            }
            case RETURN -> {
                if (CloneStorage.homePosition(clone).isEmpty()) {
                    return "message.clonewars.clone.no_home";
                }
            }
            case STAY -> clone.orders().setStayPost(here);
            case WANDER -> clone.orders().setWanderOrigin(here);
            case GUARD -> {
                if (clone.orders().guardPost() == CloneOrders.NONE) {
                    clone.orders().setGuard(here, ServerConfig.GUARD_RADIUS.get());
                }
            }
            default -> { }
        }
        setMode(clone, mode);
        return null;
    }

    /** The clone died: it is lost (default death policy), unless RECOVER_AT_TANK brings it back. The owner is told now, or at next login if offline. */
    public static void onDeath(CloneEntity clone, @Nullable DamageSource source) {
        if (com.clonewars.streamend.clone.storage.CloneStorage.tryRecoverAtTank(clone)) {
            return;   // RECOVER_AT_TANK: it is back in its tank, so it is not lost
        }
        String note = source == null ? "" : source.getLocalizedDeathMessage(clone).getString();
        markLost(clone, note, true);
    }

    /** Admin removal: everything the clone carries is dropped first, then the clone is recorded as lost and discarded. */
    public static void removeSafely(CloneEntity clone) {
        clone.dropAllContents();
        markLost(clone, "removed by an administrator", false);
        clone.discard();
    }

    private static void markLost(CloneEntity clone, String note, boolean notify) {
        MinecraftServer server = clone.getServer();
        Optional<UUID> id = clone.getCloneId();
        if (server == null || id.isEmpty()) {
            return;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        registry.get(id.get()).filter(CloneRecord::isAlive).ifPresent(record -> {
            if (clone.level() instanceof ServerLevel level) {
                fill(record, clone, level);
            }
            record.lossNote = note;
            if (!registry.transition(id.get(), CloneState.DEAD)) {
                return;
            }
            record.lossUnread = notify;
            registry.setDirty();
            if (notify) {
                ServerPlayer owner = server.getPlayerList().getPlayer(record.ownerId);
                if (owner != null) {
                    deliverNotice(owner, record);
                    record.lossUnread = false;
                }
            }
        });
    }

    private static void deliverNotice(ServerPlayer player, CloneRecord record) {
        player.sendSystemMessage(Component.translatable("message.clonewars.clone.lost_notice",
                record.name, record.dimension, (int) record.x, (int) record.y, (int) record.z,
                record.lossNote.isEmpty() ? "?" : record.lossNote));
    }

    /** Tells a player about clones lost while they were offline. */
    public static void deliverLossNotices(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        boolean changed = false;
        for (CloneRecord record : registry.ownedBy(player.getUUID())) {
            if (record.lossUnread) {
                deliverNotice(player, record);
                record.lossUnread = false;
                changed = true;
            }
        }
        if (changed) {
            registry.setDirty();
        }
    }

    private static boolean hasGround(ServerLevel level, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos);
        for (int i = 1; i <= 3; i++) {
            if (level.getBlockState(feet.below(i)).blocksMotion()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Looks the clone's skin up again using what was originally requested. Applies it only if a texture was found, so a
     * failed refresh never loses the current skin. {@code done} (may be null) is called on the server thread.
     */
    public static void refreshSkin(CloneEntity clone, @Nullable Consumer<SkinResult> done) {
        MinecraftServer server = clone.getServer();
        String request = clone.getSkinRequest();
        int bar = request.indexOf('|');
        if (server == null || bar <= 0) {
            if (done != null) {
                done.accept(SkinResult.failure("auto", SkinStatus.INVALID_INPUT, "nothing to refresh"));
            }
            return;
        }
        String provider = request.substring(0, bar);
        String input = request.substring(bar + 1);
        SkinService.resolve(server, provider, input).whenComplete((result, error) -> server.execute(() -> {
            if (clone.isRemoved() || !clone.isAlive()) {
                return;
            }
            SkinResult outcome = (error != null || result == null)
                    ? SkinResult.failure(SkinProviders.normalize(provider), SkinStatus.UNAVAILABLE, "internal error") : result;
            if (outcome.hasTexture()) {
                clone.applySkin(outcome, request);
            }
            CloneWars.debug("skin refresh for clone {}: {}", clone.getCloneId().orElse(null), outcome.status());
            if (done != null) {
                done.accept(outcome);
            }
        }));
    }

    private static void fill(CloneRecord record, CloneEntity clone, ServerLevel level) {
        record.name = clone.getName().getString();
        record.skinIdentity = clone.getSkinIdentity();
        record.dimension = level.dimension().location().toString();
        record.x = clone.getX();
        record.y = clone.getY();
        record.z = clone.getZ();
        record.maxHealth = clone.getMaxHealth();
        record.health = clone.getHealth();
    }
}
