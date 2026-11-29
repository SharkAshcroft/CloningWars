package com.clonewars.streamend.menu;

import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * While a clone is remote controlled, every screen it opens (a chest, a crafting table, a furnace, a horse...) must show and use the CLONE's
 * inventory where the player's inventory would be. The menu is built with the controller's own inventory, so its player-inventory slots are
 * swapped, on both sides, for slots over the clone's items. Nothing else about the menu changes.
 */
public final class CloneSlotSwap {
    private CloneSlotSwap() {}

    /** Replaces every slot of {@code menu} that sits on {@code playerInventory} with a slot on {@code view} (same position, same index). */
    public static void replace(AbstractContainerMenu menu, Container playerInventory, Container view) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot old = menu.slots.get(i);
            if (old.container == playerInventory) {
                Slot swapped = new Slot(view, old.getContainerSlot(), old.x, old.y);
                swapped.index = i;
                menu.slots.set(i, swapped);
            }
        }
    }

    /** The clone's 36 main inventory slots numbered like a player's (0 to 8 hotbar, 9 to 35 backpack); the selected hotbar slot is its main hand. */
    public static final class View implements Container {
        private final CloneEntity clone;

        public View(CloneEntity clone) {
            this.clone = clone;
        }

        private boolean isHand(int slot) {
            return slot >= 0 && slot < 9 && slot == clone.remoteHotbarSlot();
        }

        @Override
        public int getContainerSize() {
            return CloneEntity.INVENTORY_SIZE;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < getContainerSize(); i++) {
                if (!getItem(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            return isHand(slot) ? clone.getMainHandItem() : clone.getInventory().getItem(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack held = getItem(slot);
            if (held.isEmpty() || amount <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack taken = held.split(amount);
            if (held.isEmpty()) {
                setItem(slot, ItemStack.EMPTY);
            }
            return taken;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack held = getItem(slot);
            setItem(slot, ItemStack.EMPTY);
            return held;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (isHand(slot)) {
                clone.stopUsingItem();
                clone.setItemSlot(EquipmentSlot.MAINHAND, stack);
            } else {
                clone.getInventory().setItem(slot, stack);
            }
        }

        @Override
        public void setChanged() { }

        @Override
        public boolean stillValid(Player player) {
            return clone.isAlive();
        }

        @Override
        public void clearContent() { }
    }
}
