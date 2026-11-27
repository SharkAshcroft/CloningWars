package com.clonewars.streamend.clone;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Authoritative record of one clone, kept in {@link CloneRegistry}. Identity (cloneId), owner, name, skin identity
 * and lifecycle state live here independently of whatever entity currently represents the clone.
 *
 * <p>While a clone has no body in the world (incubating, ready, stored, recovering, or unhoused after its tank was
 * lost) its complete frozen entity data is kept in {@link #body}. The registry is the only place that data lives, so
 * a tank can be destroyed, unloaded or corrupted without ever taking the clone with it.
 */
public final class CloneRecord {
    public final UUID cloneId;
    public UUID ownerId;
    public String name = "";
    /** Provider-qualified skin identity, e.g. "ely.by:Name"; empty if the clone uses a default skin. */
    public String skinIdentity = "";
    public CloneState state = CloneState.DEPLOYED;
    public String dimension = "";
    public double x;
    public double y;
    public double z;
    /** Why the clone was lost, and whether its owner has been told yet (shown at next login if they were offline). */
    public String lossNote = "";
    public boolean lossUnread;

    /** Frozen entity data while the clone has no body in the world; null while it is deployed. */
    @Nullable
    public CompoundTag body;
    /** The tank (master block) currently housing the clone; an empty dimension means none. */
    public String tankDim = "";
    public BlockPos tankPos = BlockPos.ZERO;
    /** The tank the clone returns to (Return command, death recovery); an empty dimension means none. */
    public String returnTankDim = "";
    public BlockPos returnTankPos = BlockPos.ZERO;
    /** Incubation progress in ticks. Kept here, not in the tank, so it survives losing the tank's block entity. */
    public int incubationTicks;
    public float health;
    public float maxHealth;

    public CloneRecord(UUID cloneId, UUID ownerId) {
        this.cloneId = cloneId;
        this.ownerId = ownerId;
    }

    public boolean isAlive() {
        return state.isAlive();
    }

    public boolean hasTank() {
        return !tankDim.isEmpty();
    }

    public boolean isAtTank(String dim, BlockPos pos) {
        return hasTank() && tankDim.equals(dim) && tankPos.equals(pos);
    }

    public void setTank(String dim, BlockPos pos) {
        this.tankDim = dim;
        this.tankPos = pos.immutable();
    }

    public void clearTank() {
        this.tankDim = "";
        this.tankPos = BlockPos.ZERO;
    }

    public boolean hasReturnTank() {
        return !returnTankDim.isEmpty();
    }

    public void setReturnTank(String dim, BlockPos pos) {
        this.returnTankDim = dim;
        this.returnTankPos = pos.immutable();
    }

    public void clearReturnTank() {
        this.returnTankDim = "";
        this.returnTankPos = BlockPos.ZERO;
    }

    /** A clone that is alive, has a frozen body, and is not in any tank (its tank was destroyed or lost). */
    public boolean isUnhoused() {
        return isAlive() && state.isHoused() && body != null && !hasTank();
    }

    /** Updates the health summary and, if the clone is frozen, the health inside its frozen body too. */
    public void setHealth(float value) {
        this.health = value;
        if (body != null) {
            body.putFloat("Health", value);
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("CloneId", cloneId);
        tag.putUUID("OwnerId", ownerId);
        tag.putString("Name", name);
        tag.putString("SkinIdentity", skinIdentity);
        tag.putString("State", state.name());
        tag.putString("Dimension", dimension);
        tag.putDouble("X", x);
        tag.putDouble("Y", y);
        tag.putDouble("Z", z);
        tag.putString("LossNote", lossNote);
        tag.putBoolean("LossUnread", lossUnread);
        if (body != null) {
            tag.put("Body", body.copy());
        }
        tag.putString("TankDim", tankDim);
        tag.putLong("TankPos", tankPos.asLong());
        tag.putString("ReturnTankDim", returnTankDim);
        tag.putLong("ReturnTankPos", returnTankPos.asLong());
        tag.putInt("IncubationTicks", incubationTicks);
        tag.putFloat("Health", health);
        tag.putFloat("MaxHealth", maxHealth);
        return tag;
    }

    public static CloneRecord load(CompoundTag tag) {
        CloneRecord r = new CloneRecord(tag.getUUID("CloneId"), tag.getUUID("OwnerId"));
        r.name = tag.getString("Name");
        r.skinIdentity = tag.getString("SkinIdentity");
        r.state = CloneState.byName(tag.getString("State"));
        r.dimension = tag.getString("Dimension");
        r.x = tag.getDouble("X");
        r.y = tag.getDouble("Y");
        r.z = tag.getDouble("Z");
        r.lossNote = tag.getString("LossNote");
        r.lossUnread = tag.getBoolean("LossUnread");
        if (tag.contains("Body", Tag.TAG_COMPOUND)) {
            r.body = tag.getCompound("Body");
        }
        r.tankDim = tag.getString("TankDim");
        r.tankPos = BlockPos.of(tag.getLong("TankPos"));
        r.returnTankDim = tag.getString("ReturnTankDim");
        r.returnTankPos = BlockPos.of(tag.getLong("ReturnTankPos"));
        r.incubationTicks = Math.max(0, tag.getInt("IncubationTicks"));
        r.health = tag.getFloat("Health");
        r.maxHealth = tag.getFloat("MaxHealth");
        return r;
    }
}
