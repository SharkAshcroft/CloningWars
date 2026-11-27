package com.clonewars.streamend.menu;

import javax.annotation.Nullable;

import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.registry.ModMenus;
import com.clonewars.streamend.remote.RemoteControl;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/**
 * A clone's inventory, laid out like the player's own: the four armor slots, the main hand and the off hand, then the clone's 27 backpack slots,
 * then yours. Its health is sent along as data so the screen can show it. The armor and hand slots read and write the clone's real equipment,
 * so what is put there is what it wears and holds.
 *
 * <p>Slot order: 0 to 3 armor (head, chest, legs, feet), 4 main hand, 5 off hand, 6 to 32 backpack, 33 to 59 your inventory, 60 to 68 your hotbar.
 */
public class CloneInventoryMenu extends AbstractContainerMenu {
    public static final int BACKPACK_SIZE = 27;
    private static final EquipmentSlot[] EQUIPMENT = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final int BACKPACK_START = 6;
    private static final int PLAYER_START = BACKPACK_START + BACKPACK_SIZE;
    private static final int PLAYER_END = PLAYER_START + 36;

    // positions inside the screen (the screen draws its frames from the slots themselves)
    public static final int ARMOR_X = 8;
    public static final int ARMOR_Y = 18;
    public static final int HAND_X = 152;
    public static final int MAIN_HAND_Y = 36;
    public static final int OFF_HAND_Y = 62;
    public static final int BACKPACK_X = 8;
    public static final int BACKPACK_Y = 100;
    public static final int PLAYER_Y = 170;
    public static final int HOTBAR_Y = 228;

    // remote layout (a remote controller sees only the clone's inventory, set out like a player's: hotbar below two rows of backpack)
    public static final int REMOTE_MAIN_Y = 108;
    public static final int REMOTE_HOTBAR_Y = 148;
    private static final int REMOTE_HOTBAR_START = 5;   // after the 4 armor slots and the off hand
    private static final int REMOTE_MAIN_START = 14;
    private static final int REMOTE_END = 32;

    @Nullable
    private final CloneEntity clone;
    private final int cloneId;
    private final ContainerData health;
    private final boolean remote;

    /** Server side. */
    public CloneInventoryMenu(int id, Inventory inventory, CloneEntity clone) {
        this(id, inventory, clone, clone.getId(), clone.getInventory(), new EquipmentContainer(clone), healthData(clone),
                RemoteControl.controls(inventory.player.getUUID(), clone), RemoteControl.selectedSlot(inventory.player.getUUID()));
    }

    /** Client side (the server sent the clone's entity id, whether this is a remote controller's view, and the selected hotbar slot). */
    public CloneInventoryMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, null, buf.readInt(), new SimpleContainer(BACKPACK_SIZE), new SimpleContainer(EQUIPMENT.length), new SimpleContainerData(2),
                buf.readBoolean(), buf.readInt());
    }

    private CloneInventoryMenu(int id, Inventory inventory, @Nullable CloneEntity clone, int cloneId, Container backpack, Container equipment,
            ContainerData health, boolean remote, int selectedHotbar) {
        super(ModMenus.CLONE_INVENTORY.get(), id);
        this.clone = clone;
        this.cloneId = cloneId;
        this.health = health;
        this.remote = remote;
        checkContainerSize(backpack, BACKPACK_SIZE);
        checkContainerDataCount(health, 2);

        for (int i = 0; i < 4; i++) {
            addSlot(new EquipmentSlotView(equipment, i, ARMOR_X, ARMOR_Y + i * 18));
        }
        if (remote) {
            // a remote controller sees only the clone, laid out like a player's inventory: off hand, hotbar (the selected slot IS its main hand), two backpack rows
            addSlot(new EquipmentSlotView(equipment, 5, HAND_X, OFF_HAND_Y));
            for (int col = 0; col < 9; col++) {
                if (col == selectedHotbar) {
                    addSlot(new EquipmentSlotView(equipment, 4, BACKPACK_X + col * 18, REMOTE_HOTBAR_Y));
                } else {
                    addSlot(new Slot(backpack, col, BACKPACK_X + col * 18, REMOTE_HOTBAR_Y));
                }
            }
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 9; col++) {
                    addSlot(new Slot(backpack, 9 + col + row * 9, BACKPACK_X + col * 18, REMOTE_MAIN_Y + row * 18));
                }
            }
            addDataSlots(health);
            return;
        }
        addSlot(new EquipmentSlotView(equipment, 4, HAND_X, MAIN_HAND_Y));
        addSlot(new EquipmentSlotView(equipment, 5, HAND_X, OFF_HAND_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(backpack, col + row * 9, BACKPACK_X + col * 18, BACKPACK_Y + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, PLAYER_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, HOTBAR_Y));
        }
        addDataSlots(health);
    }

    private static ContainerData healthData(CloneEntity clone) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return Math.round((index == 0 ? clone.getHealth() : clone.getMaxHealth()) * 2.0F);
            }

            @Override
            public void set(int index, int value) { }

            @Override
            public int getCount() {
                return 2;
            }
        };
    }

    public int cloneId() {
        return cloneId;
    }

    /** Whether this is a remote controller's view: only the clone's own inventory, no player inventory. */
    public boolean isRemote() {
        return remote;
    }

    // ---- remote view: nothing may touch the controller's real body or inventory ----

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!remote) {
            super.clicked(slotId, button, clickType, player);
            return;
        }
        boolean server = !player.level().isClientSide;
        if (clickType == ClickType.SWAP) {
            return;   // vanilla would swap with the player's own hotbar
        }
        if (clickType == ClickType.THROW && slotId >= 0 && slotId < slots.size()) {
            if (server && clone != null) {   // drop from the clone, not from the player
                Slot slot = slots.get(slotId);
                if (slot.hasItem() && slot.mayPickup(player)) {
                    ItemStack held = slot.getItem();
                    clone.throwItem(slot.remove(button == 0 ? 1 : held.getCount()));
                }
            }
            return;
        }
        if (clickType == ClickType.PICKUP && slotId == -999) {
            if (server && clone != null && !getCarried().isEmpty()) {
                clone.throwItem(button == 0 ? getCarried() : getCarried().split(1));
                if (button == 0) {
                    setCarried(ItemStack.EMPTY);
                }
            }
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public void removed(Player player) {
        if (remote && clone != null && !player.level().isClientSide && !getCarried().isEmpty()) {
            ItemStack left = clone.getInventory().addItem(getCarried());   // what is on the cursor goes into the clone, not into the player
            setCarried(ItemStack.EMPTY);
            if (!left.isEmpty()) {
                clone.throwItem(left);
            }
        }
        super.removed(player);
    }

    /** Health in points (a heart is 2). */
    public float health() {
        return health.get(0) / 2.0F;
    }

    public float maxHealth() {
        return health.get(1) / 2.0F;
    }

    @Override
    public boolean stillValid(Player player) {
        return clone == null || (clone.isAlive() && !clone.isRemoved()
                && (player.distanceToSqr(clone) < 64.0 || RemoteControl.controls(player.getUUID(), clone)));   // a remote controller can open it from afar
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (remote) {
            boolean moved = false;
            if (index >= REMOTE_HOTBAR_START && stack.getItem() instanceof ArmorItem armor) {
                int armorSlot = armorIndex(armor.getEquipmentSlot());
                if (armorSlot >= 0 && !slots.get(armorSlot).hasItem()) {
                    moved = moveItemStackTo(stack, armorSlot, armorSlot + 1, false);
                }
            }
            if (!moved) {
                if (index >= REMOTE_HOTBAR_START && index < REMOTE_MAIN_START) {
                    moved = moveItemStackTo(stack, REMOTE_MAIN_START, REMOTE_END, false);   // hotbar to backpack
                } else if (index >= REMOTE_MAIN_START) {
                    moved = moveItemStackTo(stack, REMOTE_HOTBAR_START, REMOTE_MAIN_START, false);   // backpack to hotbar
                } else {
                    moved = moveItemStackTo(stack, REMOTE_HOTBAR_START, REMOTE_END, false);   // armor or off hand to wherever there is room
                }
            }
            if (!moved) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            if (stack.getCount() == original.getCount()) {
                return ItemStack.EMPTY;
            }
            slot.onTake(player, stack);
            return original;
        }
        if (index < PLAYER_START) {
            if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) {   // from the clone to you
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = false;
            if (stack.getItem() instanceof ArmorItem armor) {   // armor goes on, if the matching slot is free
                int armorSlot = armorIndex(armor.getEquipmentSlot());
                if (armorSlot >= 0 && !slots.get(armorSlot).hasItem()) {
                    moved = moveItemStackTo(stack, armorSlot, armorSlot + 1, false);
                }
            }
            if (!moved && !moveItemStackTo(stack, BACKPACK_START, PLAYER_START, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == original.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return original;
    }

    private static int armorIndex(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 0;
            case CHEST -> 1;
            case LEGS -> 2;
            case FEET -> 3;
            default -> -1;
        };
    }

    /** The clone's equipment as a container: armor, then main hand, then off hand. Reads and writes the entity itself. */
    private static final class EquipmentContainer implements Container {
        private final CloneEntity clone;

        private EquipmentContainer(CloneEntity clone) {
            this.clone = clone;
        }

        @Override
        public int getContainerSize() {
            return EQUIPMENT.length;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < EQUIPMENT.length; i++) {
                if (!getItem(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            return clone.getItemBySlot(EQUIPMENT[slot]);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack held = getItem(slot);
            if (held.isEmpty() || amount <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack taken = held.split(amount);
            if (held.isEmpty()) {
                clone.setItemSlot(EQUIPMENT[slot], ItemStack.EMPTY);
            }
            return taken;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack held = getItem(slot);
            clone.setItemSlot(EQUIPMENT[slot], ItemStack.EMPTY);
            return held;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            clone.setItemSlot(EQUIPMENT[slot], stack);
        }

        @Override
        public void setChanged() { }

        @Override
        public boolean stillValid(Player player) {
            return clone.isAlive();
        }

        @Override
        public void clearContent() {
            for (EquipmentSlot slot : EQUIPMENT) {
                clone.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    /** One of the equipment slots: armor slots only take their own kind of armor (one piece), the hands take anything. */
    private static final class EquipmentSlotView extends Slot {
        private final int which;

        private EquipmentSlotView(Container container, int which, int x, int y) {
            super(container, which, x, y);
            this.which = which;
            switch (which) {
                case 0 -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_HELMET);
                case 1 -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE);
                case 2 -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS);
                case 3 -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS);
                case 5 -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD);
                default -> { }
            }
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (which >= 4) {
                return true;
            }
            return stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == EQUIPMENT[which];
        }

        @Override
        public int getMaxStackSize() {
            return which < 4 ? 1 : super.getMaxStackSize();
        }
    }
}
