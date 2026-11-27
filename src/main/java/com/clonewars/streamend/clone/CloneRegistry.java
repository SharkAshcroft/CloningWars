package com.clonewars.streamend.clone;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.clonewars.streamend.CloneWars;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * World-level index of every clone ever created, stored with the overworld's data (clonewars_clones.dat).
 * It decides who owns a clone, how many an owner has, and whether a clone is still alive, independent of
 * which chunks are loaded.
 */
public final class CloneRegistry extends SavedData {
    private static final String NAME = "clonewars_clones";

    /** Longest notice queue kept per owner; the oldest are dropped first. */
    public static final int MAX_NOTICES_PER_OWNER = 25;

    /** A message for a player who was offline when something happened to one of their clones. */
    public record Notice(String key, List<String> args) {}

    private final Map<UUID, CloneRecord> records = new LinkedHashMap<>();
    /** Records that could not be read. They are kept exactly as found and written back on save, never dropped. */
    private final List<CompoundTag> unreadable = new ArrayList<>();
    private final Map<UUID, List<Notice>> notices = new LinkedHashMap<>();

    public static CloneRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(CloneRegistry::new, CloneRegistry::load, null), NAME);
    }

    public static CloneRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        CloneRegistry registry = new CloneRegistry();
        ListTag list = tag.getList("Clones", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            try {
                CloneRecord record = CloneRecord.load(list.getCompound(i));
                registry.records.put(record.cloneId, record);
            } catch (RuntimeException e) {
                // Never drop it: saving without it would erase the clone for good. Keep the raw data so it can be repaired.
                registry.unreadable.add(list.getCompound(i).copy());
                CloneWars.LOGGER.error("Clone record #{} in {} could not be read and is being kept unchanged (not loaded)", i, NAME, e);
            }
        }
        CompoundTag noticeTag = tag.getCompound("Notices");
        for (String key : noticeTag.getAllKeys()) {
            try {
                List<Notice> queue = new ArrayList<>();
                ListTag entries = noticeTag.getList(key, Tag.TAG_COMPOUND);
                for (int i = 0; i < entries.size(); i++) {
                    CompoundTag entry = entries.getCompound(i);
                    List<String> args = new ArrayList<>();
                    ListTag argTag = entry.getList("Args", Tag.TAG_STRING);
                    for (int a = 0; a < argTag.size(); a++) {
                        args.add(argTag.getString(a));
                    }
                    queue.add(new Notice(entry.getString("Key"), args));
                }
                registry.notices.put(UUID.fromString(key), queue);
            } catch (IllegalArgumentException e) {
                CloneWars.LOGGER.warn("Ignoring a notice queue with a bad owner id '{}'", key);
            }
        }
        return registry;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (CloneRecord record : records.values()) {
            list.add(record.save());
        }
        for (CompoundTag raw : unreadable) {
            list.add(raw.copy());
        }
        tag.put("Clones", list);
        CompoundTag noticeTag = new CompoundTag();
        for (Map.Entry<UUID, List<Notice>> entry : notices.entrySet()) {
            ListTag entries = new ListTag();
            for (Notice notice : entry.getValue()) {
                CompoundTag n = new CompoundTag();
                n.putString("Key", notice.key());
                ListTag args = new ListTag();
                for (String arg : notice.args()) {
                    args.add(StringTag.valueOf(arg));
                }
                n.put("Args", args);
                entries.add(n);
            }
            if (!entries.isEmpty()) {
                noticeTag.put(entry.getKey().toString(), entries);
            }
        }
        tag.put("Notices", noticeTag);
        return tag;
    }

    public Optional<CloneRecord> get(UUID cloneId) {
        return Optional.ofNullable(records.get(cloneId));
    }

    public void put(CloneRecord record) {
        records.put(record.cloneId, record);
        setDirty();
    }

    public void remove(UUID cloneId) {
        if (records.remove(cloneId) != null) {
            setDirty();
        }
    }

    /** Moves a clone to a new lifecycle state if the state machine allows it. Returns false (and changes nothing) otherwise. */
    public boolean transition(UUID cloneId, CloneState next) {
        CloneRecord record = records.get(cloneId);
        if (record == null) {
            return false;
        }
        if (record.state == next) {
            return true;
        }
        if (!record.state.canTransitionTo(next)) {
            CloneWars.LOGGER.warn("Refused clone state change {} -> {} for clone {}", record.state, next, cloneId);
            return false;
        }
        record.state = next;
        if (next == CloneState.DEAD) {
            record.body = null;          // a lost clone keeps no frozen body, tank link or growth progress
            record.clearTank();
            record.incubationTicks = 0;
        }
        setDirty();
        return true;
    }

    /** How many records could not be read and are being kept unchanged. */
    public int unreadableCount() {
        return unreadable.size();
    }

    /** Queues a message for an owner who is offline; shown at their next login. */
    public void addNotice(UUID owner, String key, List<String> args) {
        List<Notice> queue = notices.computeIfAbsent(owner, k -> new ArrayList<>());
        queue.add(new Notice(key, List.copyOf(args)));
        while (queue.size() > MAX_NOTICES_PER_OWNER) {
            queue.remove(0);
        }
        setDirty();
    }

    /** Takes (and clears) the queued messages for an owner. */
    public List<Notice> drainNotices(UUID owner) {
        List<Notice> queue = notices.remove(owner);
        if (queue == null || queue.isEmpty()) {
            return List.of();
        }
        setDirty();
        return queue;
    }

    /**
     * Puts a record back into the state it had before a failed operation (for example a deploy whose entity could not be
     * added to the world). Bypasses the transition table on purpose and is meant for rollback only.
     */
    public void rollbackState(UUID cloneId, CloneState previous) {
        CloneRecord record = records.get(cloneId);
        if (record != null && record.state != previous) {
            record.state = previous;
            setDirty();
        }
    }

    public void markDead(UUID cloneId) {
        transition(cloneId, CloneState.DEAD);
    }

    /** Clones that occupy one of the owner's slots (a bare template or a lost clone does not). */
    public int aliveCount(UUID owner) {
        int count = 0;
        for (CloneRecord record : records.values()) {
            if (record.state.countsTowardLimit() && record.ownerId.equals(owner)) {
                count++;
            }
        }
        return count;
    }

    public List<CloneRecord> findByPrefix(String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<CloneRecord> result = new ArrayList<>();
        for (CloneRecord record : records.values()) {
            if (record.cloneId.toString().startsWith(p)) {
                result.add(record);
            }
        }
        return result;
    }

    /** The clone the registry says is housed in the tank at this position (normally at most one). */
    public Optional<CloneRecord> findInTank(String dimension, BlockPos tankPos) {
        for (CloneRecord record : records.values()) {
            if (record.isAlive() && record.state.isHoused() && record.body != null && record.isAtTank(dimension, tankPos)) {
                return Optional.of(record);
            }
        }
        return Optional.empty();
    }

    /** Every living clone that has a tank link (used to check that the tanks still exist). */
    public List<CloneRecord> withTankLink() {
        List<CloneRecord> result = new ArrayList<>();
        for (CloneRecord record : records.values()) {
            if (record.isAlive() && record.hasTank()) {
                result.add(record);
            }
        }
        return result;
    }

    /** The owner's clones that are safe in the registry but not in any tank. */
    public List<CloneRecord> unhousedOf(UUID owner) {
        List<CloneRecord> result = new ArrayList<>();
        for (CloneRecord record : records.values()) {
            if (record.ownerId.equals(owner) && record.isUnhoused()) {
                result.add(record);
            }
        }
        return result;
    }

    /** Every record (a copy of the list; used by housekeeping that looks at all clones). */
    public List<CloneRecord> ownedByAnyone() {
        return new ArrayList<>(records.values());
    }

    public List<CloneRecord> ownedBy(UUID owner) {
        List<CloneRecord> result = new ArrayList<>();
        for (CloneRecord record : records.values()) {
            if (record.ownerId.equals(owner)) {
                result.add(record);
            }
        }
        return result;
    }
}
