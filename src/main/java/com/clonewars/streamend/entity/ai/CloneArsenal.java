package com.clonewars.streamend.entity.ai;

import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

/**
 * Using what is in the clone's own inventory: picking the best melee weapon or the bow out of it and into the main hand, and taking arrows from it.
 * Swapping never loses anything: the item that was in the hand goes into the slot the other one came from.
 */
public final class CloneArsenal {
    private CloneArsenal() {}

    public static boolean isBow(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BowItem;
    }

    public static boolean isCrossbow(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof CrossbowItem;
    }

    /** A bow or a crossbow: something it can shoot arrows with. */
    public static boolean isRanged(ItemStack stack) {
        return isBow(stack) || isCrossbow(stack);
    }

    public static boolean isArrow(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ArrowItem;
    }

    private static int slotOf(SimpleContainer inventory, java.util.function.Predicate<ItemStack> test) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (test.test(inventory.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    public static boolean hasRangedWeapon(CloneEntity clone) {
        return isRanged(clone.getMainHandItem()) || slotOf(clone.getInventory(), CloneArsenal::isRanged) >= 0;
    }

    public static boolean hasArrows(CloneEntity clone) {
        return slotOf(clone.getInventory(), CloneArsenal::isArrow) >= 0;
    }

    /** A bow or crossbow and at least one arrow to shoot with. */
    public static boolean armedForRange(CloneEntity clone) {
        return hasRangedWeapon(clone) && hasArrows(clone);
    }

    /** How good an item is as a melee weapon; an empty hand counts 1. Tools are weapons too, just worse ones. */
    public static double meleeScore(ItemStack stack) {
        if (stack.isEmpty()) {
            return 1.0;
        }
        Item item = stack.getItem();
        if (item instanceof SwordItem sword) {
            return 4.5 + sword.getTier().getAttackDamageBonus();
        }
        if (item instanceof AxeItem axe) {
            return 5.0 + axe.getTier().getAttackDamageBonus();
        }
        if (item instanceof TridentItem) {
            return 6.0;
        }
        if (item instanceof DiggerItem digger) {
            return 1.5 + digger.getTier().getAttackDamageBonus() * 0.5;
        }
        return 0.5;   // a bow, a crossbow, a block, a stick: better than nothing only barely
    }

    /** Swaps the best melee weapon from the inventory into the hand, if it beats what is held now. */
    public static void equipBestMelee(CloneEntity clone) {
        double held = meleeScore(clone.getMainHandItem());
        int bestSlot = -1;
        double best = held;
        SimpleContainer inventory = clone.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            double score = meleeScore(inventory.getItem(i));
            if (!inventory.getItem(i).isEmpty() && score > best + 0.01) {
                best = score;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            swapMainHand(clone, bestSlot);
        }
    }

    /** Puts a bow (or else a crossbow) in the hand, from the inventory if it is not already there. */
    public static boolean equipRanged(CloneEntity clone) {
        if (isRanged(clone.getMainHandItem())) {
            return true;
        }
        int slot = slotOf(clone.getInventory(), CloneArsenal::isBow);
        if (slot < 0) {
            slot = slotOf(clone.getInventory(), CloneArsenal::isCrossbow);
        }
        if (slot < 0) {
            return false;
        }
        swapMainHand(clone, slot);
        return true;
    }

    /** Takes one arrow out of the inventory and returns it (empty if there is none). */
    public static ItemStack takeArrow(CloneEntity clone) {
        SimpleContainer inventory = clone.getInventory();
        int slot = slotOf(inventory, CloneArsenal::isArrow);
        return slot < 0 ? ItemStack.EMPTY : inventory.removeItem(slot, 1);
    }

    /** Swaps what is in the clone's inventory slot with what is in its hand (nothing is lost; used when someone else picks its item). */
    public static void swapIntoMainHand(CloneEntity clone, int slot) {
        swapMainHand(clone, slot);
    }

    private static void swapMainHand(CloneEntity clone, int slot) {
        SimpleContainer inventory = clone.getInventory();
        ItemStack incoming = inventory.getItem(slot).copy();
        ItemStack held = clone.getMainHandItem().copy();
        clone.stopUsingItem();
        clone.setItemSlot(EquipmentSlot.MAINHAND, incoming);
        inventory.setItem(slot, held);
    }
}
