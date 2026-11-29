package com.clonewars.streamend.remote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.clone.CloneRegistry;
import com.clonewars.streamend.clone.CloneState;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.network.RemoteHotbarPayload;
import com.clonewars.streamend.network.RemoteStatePayload;
import com.clonewars.streamend.network.RosterActionPayload;
import com.clonewars.streamend.network.RosterPayload;
import com.clonewars.streamend.registry.ModItems;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.phys.Vec3;
import com.clonewars.streamend.menu.CloneInventoryMenu;
import com.clonewars.streamend.menu.CloneSlotSwap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Stage 5: remote control. A player with the Remote Controller can open a roster of their clones and take over one that is loaded, in their
 * dimension and within {@code remoteControlRange}: the clone's own AI is switched off and it does what the player's keys and view say, seen from its
 * own eyes. Control ends when the player presses the release key, is hurt, dies, logs out, changes dimension or goes out of range, or when the
 * clone dies or unloads. The lifecycle state is REMOTE_CONTROLLED for the duration and returns to what it was.
 *
 * <p>With {@code signalDegradation} on, the signal gets worse beyond half the range: more and more ticks of input are lost, until the range limit.
 */
public final class RemoteControl {
    private static final int STALE_INPUT_TICKS = 10;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final ResourceLocation REACH_ID = CloneWars.id("remote_reach");

    private static final class Session {
        final UUID cloneId;
        final CloneState before;
        float lastHealth;
        RemoteInput latest = RemoteInput.NONE;
        RemoteInput applied = RemoteInput.NONE;
        int lastInputTick;
        int selected;
        java.util.List<ItemStack> lastSent = new ArrayList<>();
        long reachUntil;
        Vec3 menuAnchor;

        Session(UUID cloneId, CloneState before, float lastHealth, int tick) {
            this.cloneId = cloneId;
            this.before = before;
            this.lastHealth = lastHealth;
            this.lastInputTick = tick;
        }
    }

    private RemoteControl() {}

    public static boolean isControlling(UUID player) {
        return SESSIONS.containsKey(player);
    }

    /** Whether anyone is controlling this clone right now. */
    public static boolean isActive(UUID cloneId) {
        for (Session session : SESSIONS.values()) {
            if (session.cloneId.equals(cloneId)) {
                return true;
            }
        }
        return false;
    }

    public static void clear() {
        SESSIONS.clear();
    }

    // ---- the roster ----

    public static void openRoster(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new RosterPayload(buildRoster(player)));
    }

    private static List<RosterPayload.Entry> buildRoster(ServerPlayer player) {
        MinecraftServer server = player.server;
        CloneRegistry registry = CloneRegistry.get(server);
        int range = ServerConfig.REMOTE_CONTROL_RANGE.get();
        List<RosterPayload.Entry> entries = new ArrayList<>();
        for (CloneRecord record : registry.ownedBy(player.getUUID())) {
            if (!record.isAlive()) {
                continue;
            }
            Optional<CloneEntity> body = CloneManager.loadedBody(server, record.cloneId);
            boolean loaded = body.isPresent();
            boolean sameDimension = loaded && body.get().level() == player.level();
            float distance = sameDimension ? (float) body.get().distanceTo(player) : -1.0F;
            boolean live = record.state == CloneState.DEPLOYED || record.state == CloneState.AUTONOMOUS;
            boolean controlling = record.state == CloneState.REMOTE_CONTROLLED && isActive(record.cloneId);
            boolean canControl = loaded && sameDimension && distance <= range && live;
            CloneEntity c = body.orElse(null);
            entries.add(new RosterPayload.Entry(record.cloneId, record.name, record.state.name(), c != null ? c.getHealth() : record.health,
                    c != null ? c.getMaxHealth() : record.maxHealth, c != null ? c.level().dimension().location().toString() : record.dimension,
                    c != null ? c.blockPosition().getX() : (int) record.x, c != null ? c.blockPosition().getY() : (int) record.y,
                    c != null ? c.blockPosition().getZ() : (int) record.z, loaded, distance, canControl, controlling,
                    c != null ? c.getMode().name() : ""));
        }
        return entries;
    }

    // ---- what the panel asks for ----

    public static void handleAction(ServerPlayer player, UUID cloneId, int action) {
        MinecraftServer server = player.server;
        if (action == RosterActionPayload.RELEASE) {
            stop(server, player.getUUID(), "message.clonewars.remote.released");
            return;
        }
        if (action == RosterActionPayload.OPEN_INVENTORY || action == RosterActionPayload.DROP_ONE || action == RosterActionPayload.DROP_STACK
                || action == RosterActionPayload.SWAP_HANDS || action == RosterActionPayload.CLOSE_MENU || action == RosterActionPayload.DROP_CARRIED
                || action == RosterActionPayload.DROP_SLOT) {
            Session session = SESSIONS.get(player.getUUID());
            if (session != null) {   // only meaningful while controlling: these are the player's own keys, done by the clone
                CloneManager.loadedBody(server, session.cloneId).ifPresent(clone -> playerKey(player, clone, action, cloneId));
            }
            return;
        }
        if (!player.getInventory().contains(stack -> stack.is(ModItems.REMOTE_CONTROLLER.get()))) {
            return;   // only with the controller on you
        }
        Optional<CloneRecord> found = CloneRegistry.get(server).get(cloneId);
        if (found.isEmpty() || !found.get().ownerId.equals(player.getUUID()) || !found.get().isAlive()) {
            return;
        }
        switch (action) {
            case RosterActionPayload.CONTROL -> start(player, found.get());
            case RosterActionPayload.TOGGLE_FOLLOW -> {
                toggleFollow(player, found.get());
                openRoster(player);
            }
            case RosterActionPayload.REFRESH -> openRoster(player);
            default -> { }
        }
    }

    /** Q, Ctrl+Q, F and E while controlling: the clone drops what it holds, swaps its hands, or opens its own inventory. */
    private static void playerKey(ServerPlayer player, CloneEntity clone, int action, UUID data) {
        switch (action) {
            case RosterActionPayload.OPEN_INVENTORY -> {
                if (player.containerMenu == player.inventoryMenu) {   // not on top of a chest that is already open
                    clone.openInventory(player);
                }
            }
            case RosterActionPayload.CLOSE_MENU -> closeForeignMenu(player, clone);
            case RosterActionPayload.DROP_CARRIED -> {
                AbstractContainerMenu menu = player.containerMenu;
                ItemStack carried = menu.getCarried();
                if (menu != player.inventoryMenu && !(menu instanceof CloneInventoryMenu) && !carried.isEmpty()) {
                    ItemStack out;
                    if (data.getLeastSignificantBits() == 0L) {
                        out = carried.copy();
                        menu.setCarried(ItemStack.EMPTY);
                    } else {
                        out = carried.split(1);
                    }
                    clone.throwItem(out);
                    clone.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                }
            }
            case RosterActionPayload.DROP_SLOT -> {
                AbstractContainerMenu menu = player.containerMenu;
                int index = (int) data.getMostSignificantBits();
                if (menu != player.inventoryMenu && !(menu instanceof CloneInventoryMenu) && index >= 0 && index < menu.slots.size()) {
                    Slot slot = menu.slots.get(index);
                    if (slot.hasItem() && slot.mayPickup(player)) {
                        int count = data.getLeastSignificantBits() == 0L ? 1 : slot.getItem().getCount();
                        clone.throwItem(slot.remove(count));
                        clone.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                }
            }
            case RosterActionPayload.DROP_ONE, RosterActionPayload.DROP_STACK -> {
                ItemStack held = clone.getMainHandItem();
                if (!held.isEmpty()) {
                    ItemStack out = action == RosterActionPayload.DROP_STACK ? held.copy() : held.copyWithCount(1);
                    held.shrink(out.getCount());
                    if (held.isEmpty()) {
                        clone.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                    }
                    clone.stopUsingItem();
                    clone.throwItem(out);
                    clone.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                }
            }
            case RosterActionPayload.SWAP_HANDS -> {
                ItemStack main = clone.getMainHandItem().copy();
                ItemStack off = clone.getOffhandItem().copy();
                clone.stopUsingItem();
                clone.setItemSlot(EquipmentSlot.MAINHAND, off);
                clone.setItemSlot(EquipmentSlot.OFFHAND, main);
            }
            default -> { }
        }
    }

    /** The hotbar slot the controller has selected, or -1 when they are not controlling. */
    public static int selectedSlot(UUID playerId) {
        Session session = SESSIONS.get(playerId);
        return session == null ? -1 : session.selected;
    }

    private static void toggleFollow(ServerPlayer player, CloneRecord record) {
        Optional<CloneEntity> body = CloneManager.loadedBody(player.server, record.cloneId);
        if (body.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.clonewars.remote.unloaded"), true);
            return;
        }
        CloneEntity clone = body.get();
        CloneManager.setMode(clone, clone.getMode() == CloneMode.FOLLOW ? CloneMode.IDLE : CloneMode.FOLLOW);
    }

    // ---- starting and stopping ----

    private static void start(ServerPlayer player, CloneRecord record) {
        MinecraftServer server = player.server;
        if (SESSIONS.containsKey(player.getUUID())) {
            stop(server, player.getUUID(), null);   // switching from one clone to another
        }
        Optional<CloneEntity> body = CloneManager.loadedBody(server, record.cloneId);
        String refusal = null;
        if (!player.isAlive() || player.isSpectator()) {
            refusal = "message.clonewars.remote.you";
        } else if (body.isEmpty()) {
            refusal = "message.clonewars.remote.unloaded";
        } else if (body.get().level() != player.level()) {
            refusal = "message.clonewars.remote.dimension";
        } else if (body.get().distanceTo(player) > ServerConfig.REMOTE_CONTROL_RANGE.get()) {
            refusal = "message.clonewars.remote.range";
        } else if (isActive(record.cloneId)) {
            refusal = "message.clonewars.remote.busy";
        } else if (record.state != CloneState.DEPLOYED && record.state != CloneState.AUTONOMOUS) {
            refusal = "message.clonewars.remote.state";
        }
        if (refusal != null) {
            player.displayClientMessage(Component.translatable(refusal), true);
            openRoster(player);
            return;
        }
        CloneEntity clone = body.get();
        CloneState before = record.state;
        if (!CloneRegistry.get(server).transition(record.cloneId, CloneState.REMOTE_CONTROLLED)) {
            player.displayClientMessage(Component.translatable("message.clonewars.remote.state"), true);
            return;
        }
        Session session = new Session(record.cloneId, before, player.getHealth(), server.getTickCount());
        session.latest = RemoteInput.neutral(clone.getYRot(), clone.getXRot());
        session.applied = session.latest;
        SESSIONS.put(player.getUUID(), session);
        clone.setRemoteControlled(true);
        initHotbar(clone, session);
        PacketDistributor.sendToPlayer(player, new RemoteStatePayload(clone.getId(), record.name, ServerConfig.REMOTE_CONTROL_RANGE.get(),
                ServerConfig.SIGNAL_DEGRADATION.get()));
        syncHotbar(player, session, clone, true);
        CloneWars.debug("{} took remote control of clone {}", player.getGameProfile().getName(), record.cloneId);
    }

    /** Ends a player's remote control. {@code reasonKey} is a translation key shown to them, or null for none. */
    public static void stop(MinecraftServer server, UUID playerId, @Nullable String reasonKey) {
        Session session = SESSIONS.remove(playerId);
        if (session == null) {
            return;
        }
        CloneRegistry registry = CloneRegistry.get(server);
        Optional<CloneRecord> record = registry.get(session.cloneId);
        if (record.isPresent() && record.get().state == CloneState.REMOTE_CONTROLLED) {
            registry.transition(session.cloneId, session.before);
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        CloneManager.loadedBody(server, session.cloneId).ifPresent(clone -> {
            if (player != null) {
                closeForeignMenu(player, clone);
            }
            clone.setRemoteControlled(false);
        });
        if (player != null) {
            setReach(player, 0.0);
            PacketDistributor.sendToPlayer(player, new RemoteStatePayload(-1, "", 0, false));
            if (reasonKey != null) {
                player.displayClientMessage(Component.translatable(reasonKey), true);
            }
        }
    }

    public static void onLogout(ServerPlayer player) {
        stop(player.server, player.getUUID(), null);
    }

    // ---- input and the per-tick checks ----

    public static void onInput(ServerPlayer player, RemoteInput input) {
        Session session = SESSIONS.get(player.getUUID());
        if (session != null) {
            session.latest = input.sanitized();
            session.lastInputTick = player.server.getTickCount();
            if (session.latest.hotbar() >= 0 && session.latest.hotbar() != session.selected) {
                CloneManager.loadedBody(player.server, session.cloneId).ifPresent(clone -> selectSlot(clone, session, session.latest.hotbar()));
            }
            if (!ServerConfig.SIGNAL_DEGRADATION.get()) {
                // no waiting for the end of the tick: the clone has it before its next step
                session.applied = session.latest;
                CloneManager.loadedBody(player.server, session.cloneId).ifPresent(clone -> clone.setRemoteInput(session.applied));
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) {
            return;
        }
        int range = ServerConfig.REMOTE_CONTROL_RANGE.get();
        for (UUID playerId : new ArrayList<>(SESSIONS.keySet())) {
            Session session = SESSIONS.get(playerId);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            Optional<CloneEntity> body = CloneManager.loadedBody(server, session.cloneId);
            if (player == null) {
                stop(server, playerId, null);
            } else if (!player.isAlive()) {
                stop(server, playerId, null);
            } else if (body.isEmpty() || !body.get().isAlive()) {
                stop(server, playerId, "message.clonewars.remote.lost");
            } else if (body.get().level() != player.level()) {
                stop(server, playerId, "message.clonewars.remote.dimension");
            } else if (player.getHealth() < session.lastHealth - 0.01F) {
                stop(server, playerId, "message.clonewars.remote.hurt");   // your own body is defenceless while you are away
            } else {
                CloneEntity clone = body.get();
                session.lastHealth = player.getHealth();
                double distance = clone.distanceTo(player);
                if (distance > range) {
                    stop(server, playerId, "message.clonewars.remote.range");
                    continue;
                }
                RemoteInput use = server.getTickCount() - session.lastInputTick > STALE_INPUT_TICKS
                        ? RemoteInput.neutral(session.latest.yaw(), session.latest.pitch()) : session.latest;
                if (ServerConfig.SIGNAL_DEGRADATION.get() && distance > range * 0.5) {
                    double quality = 1.0 - (distance - range * 0.5) / (range * 0.5);
                    if (player.getRandom().nextDouble() > quality) {
                        use = session.applied;   // this tick's input was lost on the way
                    }
                }
                session.applied = use;
                clone.setRemoteInput(use);
                boolean foreign = player.containerMenu != player.inventoryMenu && !(player.containerMenu instanceof CloneInventoryMenu);
                if (foreign && session.menuAnchor != null && clone.position().distanceToSqr(session.menuAnchor) > 100.0) {
                    closeForeignMenu(player, clone);   // it walked away from the chest: like a player, the screen closes
                    foreign = false;
                }
                boolean leased = server.getTickCount() < session.reachUntil;
                setReach(player, foreign || leased ? Math.min(59.0, player.distanceTo(clone) + 3.0) : 0.0);
                syncHotbar(player, session, clone, false);
            }
        }
    }

    // ---- the hotbar: the clone's first nine inventory slots, with the selected slot's item in its hand ----

    private static void moveToHand(CloneEntity clone, int slot) {
        ItemStack item = clone.getInventory().getItem(slot).copy();
        clone.stopUsingItem();
        clone.setItemSlot(EquipmentSlot.MAINHAND, item);
        clone.getInventory().setItem(slot, ItemStack.EMPTY);
    }

    /** What it is holding when control starts becomes the item of a hotbar slot (it is never lost or duplicated). */
    private static void initHotbar(CloneEntity clone, Session session) {
        var inventory = clone.getInventory();
        ItemStack hand = clone.getMainHandItem();
        if (hand.isEmpty()) {
            session.selected = 0;
            moveToHand(clone, 0);
            clone.setRemoteHotbarSlot(0);
            return;
        }
        int free = -1;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).isEmpty()) {
                free = i;
                break;
            }
        }
        if (free < 0) {
            session.selected = 0;   // full: leave things as they are
        } else if (free < 9) {
            session.selected = free;   // the held item belongs to that (empty) hotbar slot
        } else {
            inventory.setItem(free, hand.copy());   // keep it safely in the backpack and hold slot 0's item instead
            session.selected = 0;
            moveToHand(clone, 0);
        }
        clone.setRemoteHotbarSlot(session.selected);
    }

    /** Selecting a hotbar slot: the held item goes back into the slot it came from and the new slot's item is taken in hand. */
    private static void selectSlot(CloneEntity clone, Session session, int slot) {
        var inventory = clone.getInventory();
        if (slot == session.selected || slot < 0 || slot >= 9) {
            return;
        }
        ItemStack hand = clone.getMainHandItem();
        ItemStack incoming = inventory.getItem(slot).copy();
        clone.stopUsingItem();
        if (hand.isEmpty()) {
            clone.setItemSlot(EquipmentSlot.MAINHAND, incoming);
            inventory.setItem(slot, ItemStack.EMPTY);
        } else if (inventory.getItem(session.selected).isEmpty()) {
            inventory.setItem(session.selected, hand.copy());
            clone.setItemSlot(EquipmentSlot.MAINHAND, incoming);
            inventory.setItem(slot, ItemStack.EMPTY);
        } else {
            clone.setItemSlot(EquipmentSlot.MAINHAND, incoming);   // the old slot got something else meanwhile: swap instead
            inventory.setItem(slot, hand.copy());
        }
        session.selected = slot;
        clone.setRemoteHotbarSlot(slot);
    }

    /** Tells the player's HUD what the hotbar holds, whenever it changes. */
    private static void syncHotbar(ServerPlayer player, Session session, CloneEntity clone, boolean force) {
        List<ItemStack> now = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            now.add((i == session.selected ? clone.getMainHandItem() : clone.getInventory().getItem(i)).copy());
        }
        boolean changed = force || session.lastSent.size() != now.size();
        for (int i = 0; !changed && i < now.size(); i++) {
            changed = !ItemStack.matches(now.get(i), session.lastSent.get(i));
        }
        if (changed) {
            session.lastSent = now;
            PacketDistributor.sendToPlayer(player, new RemoteHotbarPayload(now, session.selected));
        }
    }

    /** Whether this player is remote controlling this clone (so they may keep its inventory open from afar). */
    public static boolean controls(UUID playerId, CloneEntity clone) {
        Session session = SESSIONS.get(playerId);
        return session != null && clone.getCloneId().map(session.cloneId::equals).orElse(false);
    }

    // ---- screens the clone opens (chests, crafting tables, furnaces, horses...): the controller sees them, the clone's items fill them ----

    /** Called by the {@link CloneActor} right after the game opened a screen for the controller on the clone's behalf. */
    public static void onMenuOpened(ServerPlayer owner, CloneEntity clone) {
        Session session = SESSIONS.get(owner.getUUID());
        AbstractContainerMenu menu = owner.containerMenu;
        if (session == null || menu == owner.inventoryMenu || menu instanceof CloneInventoryMenu) {
            return;
        }
        session.menuAnchor = clone.position();
        setReach(owner, Math.min(59.0, owner.distanceTo(clone) + 3.0));   // so the screen is still valid from where the controller's body stands
        CloneSlotSwap.replace(menu, owner.getInventory(), new CloneSlotSwap.View(clone));   // the clone's inventory where a player's would be
        menu.broadcastChanges();
    }

    /** Keeps the controller within "reach" of what the clone is editing (a sign, a book) for a while. */
    public static void extendReach(ServerPlayer owner, int ticks) {
        Session session = SESSIONS.get(owner.getUUID());
        if (session != null) {
            session.reachUntil = owner.server.getTickCount() + ticks;
            setReach(owner, 59.0);
        }
    }

    /**
     * The game checks the distance from the controller's own body to the block or entity a screen belongs to, and the clone is somewhere else. While a
     * screen of the clone's is open, the controller's reach is lengthened by as much as it takes (the game allows up to 64 blocks); 0 puts it back.
     */
    private static void setReach(ServerPlayer player, double extra) {
        AttributeInstance block = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        AttributeInstance entity = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
        if (extra <= 0.0) {
            if (block != null) {
                block.removeModifier(REACH_ID);
            }
            if (entity != null) {
                entity.removeModifier(REACH_ID);
            }
            return;
        }
        if (block != null) {
            block.addOrUpdateTransientModifier(new AttributeModifier(REACH_ID, extra, AttributeModifier.Operation.ADD_VALUE));
        }
        if (entity != null) {
            entity.addOrUpdateTransientModifier(new AttributeModifier(REACH_ID, extra, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    /**
     * Closes one of the clone's screens the way the game does, but with the clone doing the tidying: what is on the cursor or left in a crafting grid
     * goes back into the clone's inventory (or is thrown from the clone), not into the controller's pockets.
     */
    public static void closeForeignMenu(ServerPlayer owner, CloneEntity clone) {
        AbstractContainerMenu menu = owner.containerMenu;
        if (menu == owner.inventoryMenu) {
            return;
        }
        CloneActor actor = clone.remoteActor();
        if (menu instanceof CloneInventoryMenu || actor == null) {
            owner.closeContainer();
            return;
        }
        actor.syncIn();
        try {
            menu.removed(actor);
        } finally {
            actor.syncOut();
        }
        owner.inventoryMenu.transferState(menu);
        NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Close(owner, menu));
        owner.containerMenu = owner.inventoryMenu;
        owner.connection.send(new ClientboundContainerClosePacket(menu.containerId));
        setReach(owner, 0.0);
    }

    // ---- clean-up of stale state ----

    /** A record that says REMOTE_CONTROLLED with nobody controlling (a restart, a crash) goes back to AUTONOMOUS. */
    public static void reconcileAll(MinecraftServer server) {
        CloneRegistry registry = CloneRegistry.get(server);
        for (CloneRecord record : new ArrayList<>(registry.ownedByAnyone())) {
            if (record.state == CloneState.REMOTE_CONTROLLED && !isActive(record.cloneId)) {
                registry.transition(record.cloneId, CloneState.AUTONOMOUS);
                CloneManager.loadedBody(server, record.cloneId).ifPresent(clone -> clone.setRemoteControlled(false));
            }
        }
    }
}
