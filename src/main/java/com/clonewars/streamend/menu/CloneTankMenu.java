package com.clonewars.streamend.menu;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.CloneRecord;
import com.clonewars.streamend.clone.CloneRegistry;
import com.clonewars.streamend.clone.CloneState;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.clone.storage.StorageResult;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.registry.ModMenus;
import com.clonewars.streamend.registry.ModTags;
import com.clonewars.streamend.tank.TankPhase;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The tank GUI's menu. The server owns all state: numbers reach the client through {@link ContainerData}, and every button is
 * a {@link #clickMenuButton} call that is re-validated here, so a modified client can ask for anything but is only ever given
 * what it is entitled to.
 */
public class CloneTankMenu extends AbstractContainerMenu {
    /** Where the slots are inside the 176 x 248 screen: the feed slot sits on the monitor, the inventory is laid out like the E screen. */
    public static final int NUTRIENT_X = 143;
    public static final int NUTRIENT_Y = 74;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 166;

    /** ContainerData indices, see {@link CloneTankBlockEntity#menuValue}. */
    public static final int D_PHASE = 0;
    public static final int D_PROGRESS = 1;
    public static final int D_SECONDS = 2;
    public static final int D_NUTRIENT = 3;
    public static final int D_HEALTH = 4;
    public static final int D_MAX_HEALTH = 5;
    public static final int D_AUTO = 6;
    public static final int D_STALLED = 7;
    public static final int D_UNHOUSED = 8;
    public static final int D_CAN_DEPLOY = 9;

    @Nullable
    private final CloneTankBlockEntity tank;
    private final ContainerData data;

    /** Server side. */
    public CloneTankMenu(int id, Inventory inventory, CloneTankBlockEntity tank) {
        this(id, inventory, tank, tank.getNutrientSlot(), serverData(tank, inventory.player));
    }

    /** Client side (the server sent the tank's position). */
    public CloneTankMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, inventory.player.level().getBlockEntity(buf.readBlockPos()) instanceof CloneTankBlockEntity t ? t : null,
                new SimpleContainer(1), new SimpleContainerData(CloneTankBlockEntity.MENU_VALUE_COUNT));
    }

    private CloneTankMenu(int id, Inventory inventory, @Nullable CloneTankBlockEntity tank, Container slot, ContainerData data) {
        super(ModMenus.CLONE_TANK.get(), id);
        this.tank = tank;
        this.data = data;
        checkContainerDataCount(data, CloneTankBlockEntity.MENU_VALUE_COUNT);
        addSlot(new Slot(slot, 0, NUTRIENT_X, NUTRIENT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return ModTags.isNutrient(stack);
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INVENTORY_X + col * 18, INVENTORY_Y + 58));
        }
        addDataSlots(data);
    }

    private static ContainerData serverData(CloneTankBlockEntity tank, Player viewer) {
        UUID viewerId = viewer.getUUID();
        return new ContainerData() {
            @Override
            public int get(int index) {
                return tank.menuValue(index, viewerId);
            }

            @Override
            public void set(int index, int value) { }

            @Override
            public int getCount() {
                return CloneTankBlockEntity.MENU_VALUE_COUNT;
            }
        };
    }

    // ---- values for the screen ----

    @Nullable
    public CloneTankBlockEntity getTank() {
        return tank;
    }

    public TankPhase phase() {
        return TankPhase.byOrdinal(data.get(D_PHASE));
    }

    public int progressPermille() {
        return data.get(D_PROGRESS);
    }

    public int secondsLeft() {
        return data.get(D_SECONDS);
    }

    public int nutrientPermille() {
        return data.get(D_NUTRIENT);
    }

    public float health() {
        return data.get(D_HEALTH) / 10.0F;
    }

    public float maxHealth() {
        return data.get(D_MAX_HEALTH) / 10.0F;
    }

    public boolean autoRecover() {
        return data.get(D_AUTO) != 0;
    }

    public boolean stalled() {
        return data.get(D_STALLED) != 0;
    }

    public int unhousedCount() {
        return data.get(D_UNHOUSED);
    }

    public boolean canDeploy() {
        return data.get(D_CAN_DEPLOY) != 0;
    }

    // ---- server-side actions ----

    @Override
    public boolean clickMenuButton(Player player, int id) {
        TankButton button = TankButton.byId(id);
        if (button == null || !(player instanceof ServerPlayer sp) || tank == null || tank.isRemoved()
                || !(sp.level() instanceof ServerLevel level) || !tank.canUse(sp) || !stillValid(sp)) {
            return false;
        }
        StorageResult result = switch (button) {
            case DEPLOY -> deploy(level, sp);
            case RECALL -> recall(level, sp);
            case TOGGLE_RECOVERY -> {
                tank.setAutoRecover(!tank.isAutoRecover());
                yield StorageResult.OK;
            }
            case SET_RETURN -> setReturn(level, sp);
            case CANCEL_INCUBATION -> cancel(level, sp);
            case ADOPT -> adopt(level, sp);
        };
        if (!result.ok()) {
            sp.displayClientMessage(Component.translatable(result.translationKey()), true);
        }
        return true;
    }

    private StorageResult deploy(ServerLevel level, ServerPlayer player) {
        Optional<CloneRecord> record = tank.occupantRecord();
        if (record.isEmpty()) {
            return StorageResult.TANK_EMPTY;
        }
        if (!record.get().ownerId.equals(player.getUUID())) {
            return StorageResult.NOT_OWNER;
        }
        return CloneStorage.deploy(level, tank, record.get(), player.position(), null, false);
    }

    private StorageResult recall(ServerLevel level, ServerPlayer player) {
        if (tank.hasOccupant()) {
            return StorageResult.TANK_OCCUPIED;
        }
        Optional<CloneEntity> clone = CloneStorage.nearestRecallable(level, tank, player.getUUID());
        if (clone.isEmpty()) {
            return StorageResult.NONE_IN_RANGE;
        }
        CloneEntity body = clone.get();
        Optional<CloneRecord> record = body.getCloneId().flatMap(id -> CloneRegistry.get(level.getServer()).get(id));
        if (record.isEmpty() || !record.get().isAlive()) {
            return StorageResult.FAILED;
        }
        if (record.get().state == CloneState.REMOTE_CONTROLLED) {
            return StorageResult.REMOTE_ACTIVE;
        }
        if (record.get().state != CloneState.DEPLOYED && record.get().state != CloneState.AUTONOMOUS) {
            return StorageResult.WRONG_STATE;
        }
        // No teleporting: this tank becomes the clone's home, and the clone walks there in RETURN mode (ReturnHomeGoal),
        // which stores it through the normal store rules once it arrives.
        record.get().setReturnTank(CloneStorage.dimensionId(level), tank.getBlockPos());
        CloneRegistry.get(level.getServer()).setDirty();
        String refusal = CloneManager.applyMode(body, CloneMode.RETURN);
        if (refusal != null) {
            return StorageResult.FAILED;
        }
        player.displayClientMessage(Component.translatable("message.clonewars.tank.recall_walking", record.get().name), true);
        return StorageResult.OK;
    }

    private StorageResult setReturn(ServerLevel level, ServerPlayer player) {
        Optional<CloneRecord> record = tank.occupantRecord();
        if (record.isEmpty()) {
            return StorageResult.TANK_EMPTY;
        }
        record.get().setReturnTank(CloneStorage.dimensionId(level), tank.getBlockPos());
        com.clonewars.streamend.clone.CloneRegistry.get(level.getServer()).setDirty();
        player.displayClientMessage(Component.translatable("message.clonewars.tank.return_set", record.get().name), true);
        return StorageResult.OK;
    }

    private StorageResult cancel(ServerLevel level, ServerPlayer player) {
        Optional<CloneRecord> record = tank.occupantRecord();
        if (record.isEmpty()) {
            return StorageResult.TANK_EMPTY;
        }
        if (record.get().state != CloneState.INCUBATING) {
            return StorageResult.WRONG_STATE;
        }
        Optional<ItemStack> stack = CloneStorage.ejectEmbryo(level, tank, record.get());
        if (stack.isEmpty()) {
            return StorageResult.FAILED;
        }
        if (!player.getInventory().add(stack.get())) {
            player.drop(stack.get(), false);
        }
        return StorageResult.OK;
    }

    private StorageResult adopt(ServerLevel level, ServerPlayer player) {
        if (tank.hasOccupant()) {
            return StorageResult.TANK_OCCUPIED;
        }
        List<CloneRecord> unhoused = CloneStorage.unhoused(level.getServer(), player.getUUID());
        if (unhoused.isEmpty()) {
            return StorageResult.NONE_IN_RANGE;
        }
        return CloneStorage.adopt(level, tank, unhoused.get(0));
    }

    // ---- standard menu plumbing ----

    @Override
    public boolean stillValid(Player player) {
        if (tank == null || tank.isRemoved() || !tank.canUse(player)) {
            return false;
        }
        Vec3 center = Vec3.atCenterOf(tank.getBlockPos()).add(0.5, 1.0, 0.5);
        return player.distanceToSqr(center) <= 100.0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == 0) {
            if (!moveItemStackTo(stack, 1, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!slots.get(0).mayPlace(stack) || !moveItemStackTo(stack, 0, 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
