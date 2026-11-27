package com.clonewars.streamend.blockentity;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.block.CloneTankBlock;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.clone.CloneRegistry;
import com.clonewars.streamend.clone.CloneState;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.registry.ModBlockEntities;
import com.clonewars.streamend.registry.ModTags;
import com.clonewars.streamend.tank.TankLogic;
import com.clonewars.streamend.tank.TankPhase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The tank's block entity; it lives on the master block only. It holds a reference to its occupant (never the body itself, which
 * stays in the {@link CloneRegistry}) plus the tank's own state: owner, nutrient, and the recovery setting. The occupant's
 * lifecycle state decides what the tank is doing ({@link TankPhase}), so the two can never disagree.
 */
public class CloneTankBlockEntity extends BlockEntity {
    @Nullable
    private UUID owner;
    @Nullable
    private UUID occupant;
    private int nutrient;
    private boolean autoRecover = true;
    private final SimpleContainer nutrientSlot = new SimpleContainer(1);

    private boolean validated;
    /** Game time of the previous tick; a big gap means the chunk was unloaded and the tank catches up (see tankOfflineProgressMinutes). */
    private long lastTick = -1;
    private boolean stalled;

    // What the client needs to draw the tank and its GUI. Rebuilt from the registry on the server, synced as an update tag.
    private TankPhase viewPhase = TankPhase.EMPTY;
    private String viewName = "";
    private String viewSkinUrl = "";
    private String viewIdentity = "";
    /** Client drawing state for the pixel-by-pixel build (smoothed growth, 0..1, and when it was last updated). Not saved, not synced. */
    public float renderProgress = -1.0F;
    public float renderProgressTime;
    private boolean viewSlim;
    private UUID viewCloneId = new UUID(0L, 0L);
    private float viewHealth;
    private float viewMaxHealth;
    private int viewPermille;
    private boolean viewStalled;

    public CloneTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CLONE_TANK.get(), pos, state);
        nutrientSlot.addListener(c -> setChanged());
    }

    // ---- ownership ----

    @Nullable
    public UUID getOwner() {
        return owner;
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        setChanged();
    }

    /** Only the owner may use a tank. A tank placed without a player (a command, say) is claimed by the first player to use it. */
    public boolean canUse(Player player) {
        return owner == null || owner.equals(player.getUUID());
    }

    public void claimIfUnowned(Player player) {
        if (owner == null) {
            setOwner(player.getUUID());
        }
    }

    // ---- occupant ----

    @Nullable
    public UUID getOccupantId() {
        return occupant;
    }

    public boolean hasOccupant() {
        return occupant != null;
    }

    public void occupy(UUID cloneId) {
        this.occupant = cloneId;
        this.stalled = false;
        setChanged();
        refreshView(true);
    }

    public void vacate() {
        this.occupant = null;
        this.stalled = false;
        setChanged();
        refreshView(true);
    }

    public Optional<CloneRecord> occupantRecord() {
        if (occupant == null || !(level instanceof ServerLevel sl)) {
            return Optional.empty();
        }
        return CloneRegistry.get(sl.getServer()).get(occupant);
    }

    // ---- nutrient and settings ----

    public SimpleContainer getNutrientSlot() {
        return nutrientSlot;
    }

    public int getNutrient() {
        return nutrient;
    }

    public boolean isAutoRecover() {
        return autoRecover;
    }

    public void setAutoRecover(boolean value) {
        this.autoRecover = value;
        setChanged();
    }

    public boolean isStalled() {
        return stalled;
    }

    // ---- ticking (server) ----

    public static void serverTick(Level level, BlockPos pos, BlockState state, CloneTankBlockEntity tank) {
        if (level instanceof ServerLevel sl) {
            tank.tick(sl);
        }
    }

    private void tick(ServerLevel level) {
        long time = level.getGameTime();
        long skipped = TankLogic.catchUpTicks(lastTick, time, ServerConfig.TANK_OFFLINE_PROGRESS_MINUTES.get() * 1200L);
        lastTick = time;
        boolean firstTick = !validated;
        if (firstTick || time % 100 == 0) {
            if (!validate(level)) {
                return;   // the tank was damaged and has been taken apart
            }
            validated = true;
            if (firstTick) {
                refreshView(true);   // only once: a forced update re-meshes the block on every client
            }
        }
        if (skipped > 0 && occupant != null) {
            absorbAll();             // use what is waiting in the slot before counting up the missed time
            catchUp(level, skipped);
        }
        if (time % 10 == 0) {
            absorbNutrient();
        }
        boolean wasStalled = stalled;
        stalled = false;
        if (occupant != null) {
            CloneRegistry registry = CloneRegistry.get(level.getServer());
            Optional<CloneRecord> found = registry.get(occupant);
            if (found.isPresent()) {
                step(level, registry, found.get());
            }
        }
        if (time % 20 == 0 || wasStalled != stalled) {
            refreshView(false);
        }
    }

    private void step(ServerLevel level, CloneRegistry registry, CloneRecord record) {
        switch (record.state) {
            case INCUBATING -> {
                TankLogic.IncubationStep step = TankLogic.incubate(record.incubationTicks, ServerConfig.INCUBATION_TICKS.get(),
                        nutrient, ServerConfig.INCUBATION_REQUIRES_NUTRIENT.get());
                if (step.nutrient() != nutrient) {
                    nutrient = step.nutrient();
                    setChanged();
                }
                stalled = step.stalled();
                if (step.ticks() != record.incubationTicks) {
                    record.incubationTicks = step.ticks();
                    registry.setDirty();
                }
                if (step.done() && registry.transition(record.cloneId, CloneState.READY)) {
                    level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 0.8F);
                    CloneStorage.notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.ready", record.name);
                    refreshView(true);
                }
            }
            case STORED -> {
                switch (TankLogic.storedAction(autoRecover, record.health, record.maxHealth, nutrient, ServerConfig.TANK_RECOVERY_HP_PER_SECOND.get())) {
                    case START_RECOVERY -> {
                        registry.transition(record.cloneId, CloneState.RECOVERING);
                        refreshView(true);
                    }
                    case WAIT_FOR_NUTRIENT -> stalled = true;
                    case NONE -> { }
                }
            }
            case RECOVERING -> {
                if (!autoRecover) {
                    registry.transition(record.cloneId, CloneState.STORED);
                    refreshView(true);
                    return;
                }
                TankLogic.RecoveryStep step = TankLogic.recover(record.health, record.maxHealth, nutrient, ServerConfig.TANK_RECOVERY_HP_PER_SECOND.get());
                if (step.nutrient() != nutrient) {
                    nutrient = step.nutrient();
                    setChanged();
                }
                if (step.health() != record.health) {
                    record.setHealth(step.health());
                    registry.setDirty();
                }
                if (step.done() || step.stalled()) {
                    registry.transition(record.cloneId, CloneState.STORED);
                    stalled = step.stalled();
                    if (step.done()) {
                        CloneStorage.notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.recovered", record.name);
                    }
                    refreshView(true);
                }
            }
            default -> { }
        }
    }

    /** Applies the growth and healing a tank missed while its chunk was unloaded, in one step. */
    private void catchUp(ServerLevel level, long elapsed) {
        CloneRegistry registry = CloneRegistry.get(level.getServer());
        Optional<CloneRecord> found = registry.get(occupant);
        if (found.isEmpty()) {
            return;
        }
        CloneRecord record = found.get();
        switch (record.state) {
            case INCUBATING -> {
                TankLogic.IncubationStep step = TankLogic.catchUpIncubation(record.incubationTicks, ServerConfig.INCUBATION_TICKS.get(),
                        nutrient, ServerConfig.INCUBATION_REQUIRES_NUTRIENT.get(), elapsed);
                nutrient = step.nutrient();
                record.incubationTicks = step.ticks();
                registry.setDirty();
                setChanged();
                if (step.done() && registry.transition(record.cloneId, CloneState.READY)) {
                    CloneStorage.notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.ready", record.name);
                }
            }
            case STORED, RECOVERING -> {
                double rate = ServerConfig.TANK_RECOVERY_HP_PER_SECOND.get();
                if (!autoRecover || rate <= 0.0 || record.health >= record.maxHealth) {
                    return;
                }
                TankLogic.RecoveryStep step = TankLogic.catchUpRecovery(record.health, record.maxHealth, nutrient, rate, elapsed);
                nutrient = step.nutrient();
                record.setHealth(step.health());
                registry.setDirty();
                setChanged();
                if (step.done() || step.stalled()) {
                    registry.transition(record.cloneId, CloneState.STORED);
                    if (step.done()) {
                        CloneStorage.notifyOwner(level.getServer(), record.ownerId, "message.clonewars.tank.recovered", record.name);
                    }
                } else {
                    registry.transition(record.cloneId, CloneState.RECOVERING);
                }
            }
            default -> { }
        }
        CloneWars.debug("tank at {} caught up on {} skipped ticks", worldPosition, elapsed);
        refreshView(true);
    }

    /** Moves as much of the nutrient slot into the tank as fits. */
    private void absorbAll() {
        for (int i = 0; i < 64; i++) {
            int before = nutrient;
            absorbNutrient();
            if (nutrient == before) {
                return;
            }
        }
    }

    private void absorbNutrient() {
        ItemStack stack = nutrientSlot.getItem(0);
        int units = ModTags.nutrientUnits(stack, ServerConfig.TANK_NUTRIENT_UNITS_PER_ITEM.get());   // any food, scaled by how nourishing it is
        if (ModTags.isNutrient(stack) && TankLogic.canTakeItem(nutrient, ServerConfig.TANK_NUTRIENT_CAPACITY.get(), units)) {
            stack.shrink(1);
            nutrientSlot.setItem(0, stack.isEmpty() ? ItemStack.EMPTY : stack);
            nutrient += units;
            setChanged();
        }
    }

    /** Makes the tank agree with the registry, which is the authority: drops a stale reference, adopts a clone that points here. */
    private boolean validate(ServerLevel level) {
        if (CloneTankBlock.integrity(level, worldPosition) == CloneTankBlock.Integrity.BROKEN) {
            CloneWars.LOGGER.warn("Tank at {} is missing parts (changed without block updates?); taking it apart safely", worldPosition);
            CloneTankBlock.collapse(level, worldPosition);
            return false;
        }
        CloneRegistry registry = CloneRegistry.get(level.getServer());
        String dim = CloneStorage.dimensionId(level);
        if (occupant != null) {
            Optional<CloneRecord> record = registry.get(occupant);
            boolean fine = record.isPresent() && record.get().isAlive() && record.get().body != null
                    && record.get().state.isHoused() && record.get().isAtTank(dim, worldPosition);
            if (!fine) {
                CloneWars.LOGGER.warn("Tank at {} no longer holds clone {}; clearing its reference", worldPosition, occupant);
                occupant = null;
                setChanged();
                refreshView(true);
            }
        }
        if (occupant == null) {
            Optional<CloneRecord> pointing = registry.findInTank(dim, worldPosition);
            if (pointing.isPresent()) {
                CloneWars.LOGGER.info("Tank at {} adopted clone {} that the registry places here", worldPosition, pointing.get().cloneId);
                occupant = pointing.get().cloneId;
                setChanged();
                refreshView(true);
            }
        }
        return true;
    }

    // ---- destruction ----

    /** Called by the block just before the master block is removed. Applies the destroyed-tank rules, then drops loose items. */
    public void onDestroyed(ServerLevel level) {
        CloneStorage.onTankDestroyed(level, this);
        Containers.dropContents(level, worldPosition.above(), nutrientSlot);   // the nutrient already absorbed is lost with the tank
    }

    // ---- view (what the client sees) ----

    /** Rebuilds the client view from the registry; sends an update only if something visible changed (or {@code force}). */
    public void refreshView(boolean force) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        TankPhase phase = TankPhase.EMPTY;
        String name = "";
        String skinUrl = "";
        String identity = "";
        boolean slim = false;
        UUID cloneId = new UUID(0L, 0L);
        float health = 0.0F;
        float max = 0.0F;
        int permille = 0;
        Optional<CloneRecord> found = occupant == null ? Optional.empty() : CloneRegistry.get(sl.getServer()).get(occupant);
        if (found.isPresent() && found.get().body != null) {
            CloneRecord r = found.get();
            phase = TankPhase.of(r.state);
            name = r.name;
            cloneId = r.cloneId;
            identity = r.skinIdentity;
            skinUrl = r.body.getString("SkinUrl");
            slim = r.body.getBoolean("SkinSlim");
            health = r.health;
            max = r.maxHealth;
            permille = r.state == CloneState.INCUBATING ? TankLogic.permille(r.incubationTicks, ServerConfig.INCUBATION_TICKS.get()) : 1000;
        }
        boolean changed = force || phase != viewPhase || !name.equals(viewName) || !skinUrl.equals(viewSkinUrl) || !identity.equals(viewIdentity) || slim != viewSlim
                || !cloneId.equals(viewCloneId) || health != viewHealth || max != viewMaxHealth || permille != viewPermille
                || stalled != viewStalled;
        if (!changed) {
            return;
        }
        viewPhase = phase;
        viewName = name;
        viewSkinUrl = skinUrl;
        viewIdentity = identity;
        viewSlim = slim;
        viewCloneId = cloneId;
        viewHealth = health;
        viewMaxHealth = max;
        viewPermille = permille;
        viewStalled = stalled;
        sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public String getViewIdentity() {
        return viewIdentity;
    }

    public TankPhase getViewPhase() {
        return viewPhase;
    }

    public String getViewName() {
        return viewName;
    }

    public String getViewSkinUrl() {
        return viewSkinUrl;
    }

    public boolean isViewSlim() {
        return viewSlim;
    }

    public UUID getViewCloneId() {
        return viewCloneId;
    }

    public float getViewHealth() {
        return viewHealth;
    }

    public float getViewMaxHealth() {
        return viewMaxHealth;
    }

    /** 0..1000; below 1000 only while an embryo is still growing. */
    public int getViewPermille() {
        return viewPermille;
    }

    // ---- GUI data (server side values for the open menu) ----

    public int menuValue(int index, @Nullable UUID viewer) {
        Optional<CloneRecord> record = occupantRecord();
        switch (index) {
            case 0:
                return record.map(r -> TankPhase.of(r.state).ordinal()).orElse(TankPhase.EMPTY.ordinal());
            case 1:
                return record.map(r -> r.state == CloneState.INCUBATING ? TankLogic.permille(r.incubationTicks, ServerConfig.INCUBATION_TICKS.get()) : 1000).orElse(0);
            case 2:
                return record.map(r -> r.state == CloneState.INCUBATING ? TankLogic.secondsLeft(r.incubationTicks, ServerConfig.INCUBATION_TICKS.get()) : 0).orElse(0);
            case 3:
                return TankLogic.permille(nutrient, ServerConfig.TANK_NUTRIENT_CAPACITY.get());
            case 4:
                return record.map(r -> Math.round(r.health * 10.0F)).orElse(0);
            case 5:
                return record.map(r -> Math.round(r.maxHealth * 10.0F)).orElse(0);
            case 6:
                return autoRecover ? 1 : 0;
            case 7:
                return stalled ? 1 : 0;
            case 8:
                return viewer != null && level instanceof ServerLevel sl ? CloneRegistry.get(sl.getServer()).unhousedOf(viewer).size() : 0;
            case 9:
                return record.map(r -> (r.state == CloneState.READY || r.state == CloneState.STORED || r.state == CloneState.RECOVERING)
                        && (r.state == CloneState.READY
                        || TankLogic.healthyEnough(r.health, r.maxHealth, ServerConfig.MIN_DEPLOY_HEALTH_PERCENT.get())) ? 1 : 0).orElse(0);
            default:
                return 0;
        }
    }

    public static final int MENU_VALUE_COUNT = 10;

    // ---- persistence and sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        if (occupant != null) {
            tag.putUUID("Occupant", occupant);
        }
        tag.putInt("Nutrient", nutrient);
        tag.putBoolean("AutoRecover", autoRecover);
        tag.putLong("LastTick", lastTick);
        ItemStack slot = nutrientSlot.getItem(0);
        if (!slot.isEmpty()) {
            tag.put("NutrientItem", slot.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        occupant = tag.hasUUID("Occupant") ? tag.getUUID("Occupant") : null;
        nutrient = Math.max(0, tag.getInt("Nutrient"));
        autoRecover = !tag.contains("AutoRecover") || tag.getBoolean("AutoRecover");
        lastTick = tag.contains("LastTick") ? tag.getLong("LastTick") : -1L;
        nutrientSlot.setItem(0, tag.contains("NutrientItem", Tag.TAG_COMPOUND)
                ? ItemStack.parse(registries, tag.getCompound("NutrientItem")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY);
        if (tag.contains("View", Tag.TAG_COMPOUND)) {
            CompoundTag v = tag.getCompound("View");
            viewPhase = TankPhase.byOrdinal(v.getInt("Phase"));
            viewName = v.getString("Name");
            viewSkinUrl = v.getString("SkinUrl");
            viewIdentity = v.getString("Identity");
            viewSlim = v.getBoolean("Slim");
            viewCloneId = v.hasUUID("CloneId") ? v.getUUID("CloneId") : new UUID(0L, 0L);
            viewHealth = v.getFloat("Health");
            viewMaxHealth = v.getFloat("MaxHealth");
            viewPermille = v.getInt("Permille");
            viewStalled = v.getBoolean("Stalled");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        CompoundTag v = new CompoundTag();
        v.putInt("Phase", viewPhase.ordinal());
        v.putString("Name", viewName);
        v.putString("SkinUrl", viewSkinUrl);
        v.putString("Identity", viewIdentity);
        v.putBoolean("Slim", viewSlim);
        v.putUUID("CloneId", viewCloneId);
        v.putFloat("Health", viewHealth);
        v.putFloat("MaxHealth", viewMaxHealth);
        v.putInt("Permille", viewPermille);
        v.putBoolean("Stalled", viewStalled);
        tag.put("View", v);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** True if the player may use this tank, with a plain reason otherwise (shown on their action bar). */
    public boolean checkAccess(ServerPlayer player) {
        if (canUse(player)) {
            return true;
        }
        player.displayClientMessage(Component.translatable("message.clonewars.tank.not_owner"), true);
        return false;
    }
}
