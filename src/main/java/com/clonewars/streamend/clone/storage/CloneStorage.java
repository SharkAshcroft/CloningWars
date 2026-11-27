package com.clonewars.streamend.clone.storage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.block.CloneTankBlock;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneNames;
import com.clonewars.streamend.clone.Notifier;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.clone.CloneRegistry;
import com.clonewars.streamend.clone.CloneState;
import com.clonewars.streamend.clone.CloneTemplate;
import com.clonewars.streamend.menu.CloneInventoryMenu;
import com.clonewars.streamend.config.DeathPolicy;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.config.TankDestroyedPolicy;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.item.GeneticSamplerItem;
import com.clonewars.streamend.skin.SkinResult;
import com.clonewars.streamend.tank.TankLogic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Every way a clone enters or leaves a tank. Rules that keep the clone safe:
 * <ul>
 *   <li>The frozen body lives only in the registry record; the tank holds just a reference.</li>
 *   <li>A clone is never in the world and in a tank at once: storing changes the record first and removes the entity
 *       last, deploying changes the record first and rolls it back if the entity cannot be added.</li>
 *   <li>Everything is validated before anything is changed, so a refused operation leaves no trace.</li>
 * </ul>
 * All methods run on the server thread.
 */
public final class CloneStorage {
    private CloneStorage() {}

    public static String dimensionId(Level level) {
        return level.dimension().location().toString();
    }

    @Nullable
    public static ServerLevel levelOf(MinecraftServer server, String dimension) {
        try {
            return server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dimension)));
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- embryo ----

    /** Puts an embryo into an empty tank and starts incubation. The caller removes the item only if this returns OK. */
    public static StorageResult insertEmbryo(ServerLevel level, CloneTankBlockEntity tank, ServerPlayer player, CloneTemplate template) {
        if (tank.hasOccupant()) {
            return StorageResult.TANK_OCCUPIED;
        }
        if (template == null || !template.isValid()) {
            return StorageResult.INVALID_EMBRYO;
        }
        MinecraftServer server = level.getServer();
        if (CloneManager.atLimit(server, player.getUUID())) {
            return StorageResult.AT_LIMIT;
        }
        CloneEntity fresh = CloneBodies.blank(level);
        if (fresh == null) {
            return StorageResult.FAILED;
        }
        UUID cloneId = UUID.randomUUID();
        String display = CloneNames.looksLikeUrl(template.name()) ? CloneNames.DEFAULT : CloneNames.sanitize(template.name());
        String request = template.provider() + "|" + template.name();
        fresh.initializeClone(cloneId, player.getUUID(), Component.literal(display),
                ServerConfig.CLONE_MAX_HEALTH.get(), ServerConfig.CLONE_BASE_ATTACK_DAMAGE.get());
        fresh.setSkinRequest(request);
        Optional<SkinResult> snapshot = template.snapshot();
        if (snapshot.isPresent()) {
            fresh.applySkin(snapshot.get(), request);
        } else {
            fresh.setSkinIdentity(template.provider() + ":" + template.name());
        }
        CompoundTag body = CloneBodies.freeze(fresh);
        if (body == null) {
            return StorageResult.FAILED;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        CloneRecord record = new CloneRecord(cloneId, player.getUUID());
        record.name = display;
        record.skinIdentity = fresh.getSkinIdentity();
        record.state = CloneState.INCUBATING;   // the embryo item is the finished output of manufacturing
        record.body = body;
        record.maxHealth = fresh.getMaxHealth();
        record.health = fresh.getHealth();
        record.setTank(dimensionId(level), tank.getBlockPos());
        record.setReturnTank(dimensionId(level), tank.getBlockPos());
        record.dimension = dimensionId(level);
        record.x = tank.getBlockPos().getX() + 1.0;
        record.y = tank.getBlockPos().getY();
        record.z = tank.getBlockPos().getZ() + 1.0;
        registry.put(record);
        tank.occupy(cloneId);
        CloneWars.debug("embryo of clone {} inserted into tank {}", cloneId, tank.getBlockPos());
        return StorageResult.OK;
    }

    // ---- store (recall) ----

    /** Freezes a deployed clone into an empty tank. The record changes first, the entity is removed last. */
    public static StorageResult store(ServerLevel level, CloneTankBlockEntity tank, CloneEntity clone) {
        if (tank.hasOccupant()) {
            return StorageResult.TANK_OCCUPIED;
        }
        Optional<UUID> id = clone.getCloneId();
        if (id.isEmpty() || clone.isRemoved() || !clone.isAlive() || clone.getOwnerId() == null
                || !clone.getOwnerId().equals(tank.getOwner())) {
            return clone.getOwnerId() != null && !clone.getOwnerId().equals(tank.getOwner()) ? StorageResult.NOT_OWNER : StorageResult.FAILED;
        }
        MinecraftServer server = level.getServer();
        CloneRegistry registry = CloneRegistry.get(server);
        Optional<CloneRecord> found = registry.get(id.get());
        if (found.isEmpty() || !found.get().isAlive()) {
            return StorageResult.FAILED;
        }
        CloneRecord record = found.get();
        if (record.state == CloneState.REMOTE_CONTROLLED) {
            return StorageResult.REMOTE_ACTIVE;
        }
        if (record.state != CloneState.DEPLOYED && record.state != CloneState.AUTONOMOUS) {
            return StorageResult.WRONG_STATE;
        }
        closeCloneInventories(server, clone);   // so nothing can be moved out of it after the snapshot
        if (clone.getMode() == CloneMode.RETURN) {
            clone.setMode(CloneMode.FOLLOW);   // RETURN was only the walk to the tank: it must not be frozen into the body, or the clone walks back in on deploy
        }
        CompoundTag body = CloneBodies.freeze(clone);
        if (body == null) {
            return StorageResult.FAILED;
        }
        CloneState before = record.state;
        if (!registry.transition(record.cloneId, CloneState.RECALLING) || !registry.transition(record.cloneId, CloneState.STORED)) {
            registry.rollbackState(record.cloneId, before);
            return StorageResult.FAILED;
        }
        record.body = body;
        record.setTank(dimensionId(level), tank.getBlockPos());
        if (!record.hasReturnTank()) {
            record.setReturnTank(dimensionId(level), tank.getBlockPos());
        }
        record.health = clone.getHealth();
        record.maxHealth = clone.getMaxHealth();
        record.dimension = dimensionId(level);
        record.x = tank.getBlockPos().getX() + 1.0;
        record.y = tank.getBlockPos().getY();
        record.z = tank.getBlockPos().getZ() + 1.0;
        registry.setDirty();
        clone.getInventory().clearContent();     // belt and braces: the only copy of the items is now the frozen body
        clone.discard();                         // the record already says STORED, so a leftover body would be refused on join
        tank.occupy(record.cloneId);
        level.playSound(null, tank.getBlockPos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.6F, 1.4F);
        CloneWars.debug("clone {} stored in tank {}", record.cloneId, tank.getBlockPos());
        return StorageResult.OK;
    }

    /**
     * Recalls a clone that is already loaded into its own home tank, wherever the owner is. This is what the Return order and
     * the remote panel build on. It needs a home tank that is loaded, empty, in the same dimension and within the recall
     * distance; the usual store rules (owner, state, atomic freeze) then apply.
     */
    public static StorageResult storeAtHome(CloneEntity clone) {
        MinecraftServer server = clone.getServer();
        Optional<UUID> id = clone.getCloneId();
        if (server == null || id.isEmpty()) {
            return StorageResult.FAILED;
        }
        Optional<CloneRecord> found = CloneRegistry.get(server).get(id.get());
        if (found.isEmpty() || !found.get().isAlive()) {
            return StorageResult.FAILED;
        }
        CloneRecord record = found.get();
        if (!record.hasReturnTank()) {
            return StorageResult.NO_HOME;
        }
        ServerLevel home = levelOf(server, record.returnTankDim);
        if (home == null || !home.isLoaded(record.returnTankPos)
                || !(home.getBlockEntity(record.returnTankPos) instanceof CloneTankBlockEntity tank)) {
            return StorageResult.NO_HOME;
        }
        if (home != clone.level()) {
            return StorageResult.OTHER_DIMENSION;
        }
        double range = ServerConfig.RECALL_DISTANCE.get();
        if (clone.distanceToSqr(Vec3.atCenterOf(record.returnTankPos)) > range * range) {
            return StorageResult.TOO_FAR;
        }
        return store(home, tank, clone);
    }

    /** Where this clone's home tank is, if it has one in the dimension the clone is standing in. */
    public static Optional<BlockPos> homePosition(CloneEntity clone) {
        MinecraftServer server = clone.getServer();
        Optional<UUID> id = clone.getCloneId();
        if (server == null || id.isEmpty()) {
            return Optional.empty();
        }
        Optional<CloneRecord> found = CloneRegistry.get(server).get(id.get());
        if (found.isEmpty() || !found.get().hasReturnTank()) {
            return Optional.empty();
        }
        ServerLevel home = levelOf(server, found.get().returnTankDim);
        return home != null && home == clone.level() ? Optional.of(found.get().returnTankPos) : Optional.empty();
    }

    private static void closeCloneInventories(MinecraftServer server, CloneEntity clone) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof CloneInventoryMenu menu && menu.cloneId() == clone.getId()) {
                player.closeContainer();   // hands back anything held on the cursor
            }
        }
    }

    // ---- deploy ----

    /**
     * Brings a housed clone into the world next to its tank (or next to {@code near} when it has no tank). Exactly one entity
     * is created, from the frozen body, and the frozen body is dropped only after the entity is in the world.
     */
    public static StorageResult deploy(ServerLevel level, @Nullable CloneTankBlockEntity tank, CloneRecord record,
                                       @Nullable Vec3 near, @Nullable BlockPos spotAround, boolean ignoreHealthRule) {
        if (!record.isAlive()) {
            return StorageResult.WRONG_STATE;
        }
        CloneState before = record.state;
        if (before != CloneState.READY && before != CloneState.STORED && before != CloneState.RECOVERING) {
            return StorageResult.WRONG_STATE;
        }
        if (record.body == null) {
            return StorageResult.NO_BODY;
        }
        if (!ignoreHealthRule && before != CloneState.READY
                && !TankLogic.healthyEnough(record.health, record.maxHealth, ServerConfig.MIN_DEPLOY_HEALTH_PERCENT.get())) {
            return StorageResult.TOO_INJURED;
        }
        BlockPos around = spotAround != null ? spotAround : tank != null ? tank.getBlockPos() : BlockPos.containing(near != null ? near : Vec3.ZERO);
        Optional<Vec3> spot = CloneBodies.findSpot(level, around, near);
        if (spot.isEmpty()) {
            return StorageResult.NO_ROOM;
        }
        Optional<CloneEntity> thawed = CloneBodies.thaw(record.body, level, record);
        if (thawed.isEmpty()) {
            return StorageResult.NO_BODY;   // unreadable: the frozen data stays exactly as it was
        }
        CloneEntity clone = thawed.get();
        if (clone.getMode() == CloneMode.RETURN) {
            clone.setMode(CloneMode.FOLLOW);   // bodies stored while in RETURN mode would otherwise walk straight back to the tank
        }
        clone.moveTo(spot.get().x, spot.get().y, spot.get().z, level.random.nextFloat() * 360.0F, 0.0F);
        clone.setDeltaMovement(Vec3.ZERO);
        clone.fallDistance = 0.0F;
        clone.clearFire();
        if (clone.getHealth() <= 0.0F) {
            clone.setHealth(1.0F);
        }
        CloneRegistry registry = CloneRegistry.get(level.getServer());
        if (!registry.transition(record.cloneId, CloneState.DEPLOYED)) {
            return StorageResult.FAILED;
        }
        if (!level.addFreshEntity(clone)) {
            registry.rollbackState(record.cloneId, before);   // body, tank link and everything else are untouched
            return StorageResult.FAILED;
        }
        record.body = null;
        record.clearTank();
        record.incubationTicks = 0;
        record.dimension = dimensionId(level);
        record.x = clone.getX();
        record.y = clone.getY();
        record.z = clone.getZ();
        record.health = clone.getHealth();
        record.maxHealth = clone.getMaxHealth();
        registry.setDirty();
        if (clone.getMode().isActive()) {
            registry.transition(record.cloneId, CloneState.AUTONOMOUS);   // it resumes the orders it had when it was stored
        }
        if (tank != null) {
            tank.vacate();
        }
        level.playSound(null, BlockPos.containing(spot.get()), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.6F, 1.4F);
        CloneWars.debug("clone {} deployed at {}", record.cloneId, spot.get());
        return StorageResult.OK;
    }

    // ---- recall from the world ----

    /** The nearest loaded clone of this owner that can be stored, within the recall distance, in the tank's level. */
    public static Optional<CloneEntity> nearestRecallable(ServerLevel level, CloneTankBlockEntity tank, UUID owner) {
        double range = ServerConfig.RECALL_DISTANCE.get();
        Vec3 center = Vec3.atCenterOf(tank.getBlockPos());
        AABB box = new AABB(center, center).inflate(range);
        CloneEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (CloneEntity clone : level.getEntitiesOfClass(CloneEntity.class, box,
                c -> c.isAlive() && c.getOwnerId() != null && c.getOwnerId().equals(owner) && c.getCloneId().isPresent())) {
            double d = clone.distanceToSqr(center);
            if (d <= range * range && d < bestDistance) {
                best = clone;
                bestDistance = d;
            }
        }
        return Optional.ofNullable(best);
    }

    // ---- adopt an unhoused clone ----

    /** Moves a clone whose tank was lost into an empty tank. Nothing is created or destroyed; only the reference changes. */
    public static StorageResult adopt(ServerLevel level, CloneTankBlockEntity tank, CloneRecord record) {
        if (tank.hasOccupant()) {
            return StorageResult.TANK_OCCUPIED;
        }
        if (!record.isUnhoused()) {
            return StorageResult.WRONG_STATE;
        }
        record.setTank(dimensionId(level), tank.getBlockPos());
        record.dimension = dimensionId(level);
        record.x = tank.getBlockPos().getX() + 1.0;
        record.y = tank.getBlockPos().getY();
        record.z = tank.getBlockPos().getZ() + 1.0;
        if (!record.hasReturnTank()) {
            record.setReturnTank(dimensionId(level), tank.getBlockPos());
        }
        CloneRegistry.get(level.getServer()).setDirty();
        tank.occupy(record.cloneId);
        return StorageResult.OK;
    }

    // ---- cancel incubation ----

    /** Takes an incubating embryo back out as an item. The clone never existed, so its record is removed (and the slot freed). */
    public static Optional<ItemStack> ejectEmbryo(ServerLevel level, CloneTankBlockEntity tank, CloneRecord record) {
        if (record.state != CloneState.INCUBATING || record.body == null) {
            return Optional.empty();
        }
        // handed back as a filled Genetic Sampler: that is the item players actually have, so they can put it straight back in a tank
        ItemStack stack = GeneticSamplerItem.filled(CloneTemplate.fromBody(record.body, record.name));
        CloneRegistry.get(level.getServer()).remove(record.cloneId);
        tank.vacate();
        return Optional.of(stack);
    }

    // ---- tank destroyed ----

    /**
     * Rules when an occupied tank is destroyed (by hand, by command, or by anything else that removes it):
     * an incubating embryo is dropped as an item; any other clone is released next to the tank (RELEASE policy) or, if there is
     * no safe spot or the policy is PRESERVE, kept unhoused in the registry and the owner is told. Nothing is ever erased.
     */
    public static void onTankDestroyed(ServerLevel level, CloneTankBlockEntity tank) {
        CloneRegistry registry = CloneRegistry.get(level.getServer());
        BlockPos master = tank.getBlockPos();
        Optional<CloneRecord> found = registry.findInTank(dimensionId(level), master);
        if (found.isEmpty() && tank.getOccupantId() != null) {
            found = registry.get(tank.getOccupantId()).filter(r -> r.isAlive() && r.body != null && r.state.isHoused());
        }
        if (found.isEmpty()) {
            return;
        }
        CloneRecord record = found.get();
        if (record.state == CloneState.INCUBATING) {
            ejectEmbryo(level, tank, record).ifPresent(stack -> Block.popResource(level, master.above(), stack));
            notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.embryo_returned", record.name);
            return;
        }
        if (ServerConfig.TANK_DESTROYED_POLICY.get() == TankDestroyedPolicy.RELEASE) {
            StorageResult result = deploy(level, null, record, null, master, true);
            if (result.ok()) {
                notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.destroyed_released", record.name);
                return;
            }
            CloneWars.LOGGER.warn("Could not release clone {} from the destroyed tank at {}: {}", record.cloneId, master, result);
        }
        record.clearTank();   // keep the frozen body, forget the tank
        registry.setDirty();
        notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.destroyed_preserved",
                record.name, master.getX(), master.getY(), master.getZ());
    }

    // ---- reconcile ----

    /** Finds clones whose tank block no longer exists (removed while its chunk was unloaded, for example) and unhouses them. */
    public static void reconcile(MinecraftServer server) {
        CloneRegistry registry = CloneRegistry.get(server);
        for (CloneRecord record : registry.withTankLink()) {
            ServerLevel level = levelOf(server, record.tankDim);
            if (level == null) {
                unhouse(server, registry, record);
                continue;
            }
            if (!level.isLoaded(record.tankPos)) {
                continue;   // cannot tell yet; checked again later
            }
            BlockState state = level.getBlockState(record.tankPos);
            if (!(state.getBlock() instanceof CloneTankBlock) || !CloneTankBlock.isMaster(state)) {
                unhouse(server, registry, record);
            }
        }
    }

    private static void unhouse(MinecraftServer server, CloneRegistry registry, CloneRecord record) {
        BlockPos pos = record.tankPos;
        record.clearTank();
        registry.setDirty();
        CloneWars.LOGGER.warn("Tank of clone {} at {} is gone; the clone is kept unhoused", record.cloneId, pos);
        notifyOwner(server, record.ownerId, "message.clonewars.tank.missing", record.name, pos.getX(), pos.getY(), pos.getZ());
    }

    // ---- death policy ----

    /** RECOVER_AT_TANK: after a death, tries to bring the clone back into its return tank. Returns true if it did. */
    public static boolean tryRecoverAtTank(CloneEntity clone) {
        if (ServerConfig.DEATH_POLICY.get() != DeathPolicy.RECOVER_AT_TANK || !(clone.level() instanceof ServerLevel)) {
            return false;
        }
        MinecraftServer server = clone.getServer();
        Optional<UUID> id = clone.getCloneId();
        if (server == null || id.isEmpty()) {
            return false;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        Optional<CloneRecord> found = registry.get(id.get()).filter(r -> r.isAlive() && r.state.hasBody() && r.hasReturnTank());
        if (found.isEmpty()) {
            return false;
        }
        CloneRecord record = found.get();
        ServerLevel level = levelOf(server, record.returnTankDim);
        if (level == null || !level.isLoaded(record.returnTankPos)
                || !(level.getBlockEntity(record.returnTankPos) instanceof CloneTankBlockEntity tank)
                || tank.hasOccupant() || !record.ownerId.equals(tank.getOwner())) {
            return false;
        }
        CompoundTag body = CloneBodies.freeze(clone);   // the items were already dropped, so this body is bare
        if (body == null) {
            return false;
        }
        body.putFloat("Health", 1.0F);
        for (String key : new String[] {"DeathTime", "HurtTime", "HurtByTimestamp", "ActiveEffects", "Fire", "FallDistance", "Motion"}) {
            body.remove(key);
        }
        CloneState before = record.state;
        if (!registry.transition(record.cloneId, CloneState.RECALLING) || !registry.transition(record.cloneId, CloneState.STORED)) {
            registry.rollbackState(record.cloneId, before);
            return false;
        }
        record.body = body;
        record.setTank(record.returnTankDim, record.returnTankPos);
        record.health = 1.0F;
        record.dimension = record.returnTankDim;
        record.x = record.returnTankPos.getX() + 1.0;
        record.y = record.returnTankPos.getY();
        record.z = record.returnTankPos.getZ() + 1.0;
        registry.setDirty();
        tank.occupy(record.cloneId);
        notifyOwner(server, record.ownerId, "message.clonewars.tank.death_recovered", record.name);
        return true;
    }

    /** Tells the owner now, or at their next login if they are offline. */
    public static void notifyOwner(MinecraftServer server, @Nullable UUID owner, String key, Object... args) {
        Notifier.tell(server, owner, key, args);
    }

    public static List<CloneRecord> unhoused(MinecraftServer server, UUID owner) {
        return CloneRegistry.get(server).unhousedOf(owner);
    }
}
