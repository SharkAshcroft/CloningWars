package com.clonewars.streamend.remote;

import java.util.OptionalInt;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * The clone's hands, as far as the game's own code is concerned. Almost everything a player can do in the world (use an item on a block, work a
 * chest, till soil, strip a log, tame a wolf, hang an item frame...) is written in the game against a {@link net.minecraft.world.entity.player.Player},
 * so instead of copying all of that, a clone that is being driven acts through this stand-in: a fake player that carries the controller's identity (so
 * a tamed pet belongs to the controller, spawn protection and permissions are theirs) and, for the length of every action, is the clone: same place,
 * same view, same pose, same sneaking, same held items, armor, inventory and effects. The items are the clone's own stack objects, so using one up
 * uses up the clone's. Anything that needs a screen is handed to the controller, who sees it; anything that needs a rider makes the clone the rider.
 *
 * <p>Use {@link #syncIn()} before acting and {@link #syncOut()} afterwards.
 */
public final class CloneActor extends FakePlayer {
    private static final EquipmentSlot[] ARMOR_BY_INDEX = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private final CloneEntity clone;
    private final ServerPlayer controller;

    public CloneActor(ServerLevel level, ServerPlayer controller, CloneEntity clone) {
        super(level, controller.getGameProfile());
        this.clone = clone;
        this.controller = controller;
    }

    public ServerPlayer controller() {
        return controller;
    }

    public CloneEntity clone() {
        return clone;
    }

    private int selectedSlot() {
        int slot = clone.remoteHotbarSlot();
        return slot >= 0 && slot < 9 ? slot : 0;
    }

    /** Makes this fake player the clone: where it stands and looks, how it stands, and everything it carries. */
    public void syncIn() {
        absMoveTo(clone.getX(), clone.getY(), clone.getZ(), clone.getYRot(), clone.getXRot());
        setYHeadRot(clone.getYHeadRot());
        yBodyRot = clone.yBodyRot;
        setPose(clone.getPose());
        setShiftKeyDown(clone.isShiftKeyDown());
        setSprinting(clone.isSprinting());
        setOnGround(clone.onGround());
        setDeltaMovement(clone.getDeltaMovement());
        fallDistance = clone.fallDistance;

        Inventory inv = getInventory();
        int selected = selectedSlot();
        inv.selected = selected;
        for (int i = 0; i < inv.items.size(); i++) {
            inv.items.set(i, i == selected ? clone.getMainHandItem() : clone.getInventory().getItem(i));
        }
        for (int i = 0; i < inv.armor.size(); i++) {
            inv.armor.set(i, clone.getItemBySlot(ARMOR_BY_INDEX[i]));
        }
        inv.offhand.set(0, clone.getOffhandItem());
        getActiveEffectsMap().clear();   // dig speed, jump boost and the like are read from the effects
        getActiveEffectsMap().putAll(clone.getActiveEffectsMap());
    }

    /** Gives back whatever the action did to the items: a stack used up, a bucket filled, a tool worn, a pickup. */
    public void syncOut() {
        Inventory inv = getInventory();
        int selected = selectedSlot();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (i == selected) {
                if (clone.getMainHandItem() != stack) {
                    clone.setItemSlot(EquipmentSlot.MAINHAND, stack);
                }
                clone.getInventory().setItem(i, ItemStack.EMPTY);
            } else {
                clone.getInventory().setItem(i, stack);
            }
        }
        for (int i = 0; i < inv.armor.size(); i++) {
            ItemStack stack = inv.armor.get(i);
            if (clone.getItemBySlot(ARMOR_BY_INDEX[i]) != stack) {
                clone.setItemSlot(ARMOR_BY_INDEX[i], stack);
            }
        }
        if (clone.getOffhandItem() != inv.offhand.get(0)) {
            clone.setItemSlot(EquipmentSlot.OFFHAND, inv.offhand.get(0));
        }
        // a use that starts "using" (eating, drinking, a shield) belongs to the clone, which is the one that ticks
        if (isUsingItem()) {
            InteractionHand hand = getUsedItemHand();
            stopUsingItem();
            if (!clone.isUsingItem()) {
                clone.startUsingItem(hand);
            }
        }
    }

    // ---- everything that needs a screen is shown to the controller ----

    @Override
    public OptionalInt openMenu(@Nullable MenuProvider provider, @Nullable Consumer<RegistryFriendlyByteBuf> extraDataWriter) {
        OptionalInt id = controller.openMenu(provider, extraDataWriter);
        if (id.isPresent()) {
            RemoteControl.onMenuOpened(controller, clone);
        }
        return id;
    }

    @Override
    public void openHorseInventory(AbstractHorse horse, Container container) {
        controller.openHorseInventory(horse, container);
        RemoteControl.onMenuOpened(controller, clone);
    }

    @Override
    public void openTextEdit(SignBlockEntity sign, boolean front) {
        controller.openTextEdit(sign, front);
        RemoteControl.extendReach(controller, 1200);
    }

    @Override
    public void openItemGui(ItemStack stack, InteractionHand hand) {
        controller.openItemGui(stack, hand);
    }

    // ---- a rider is the clone ----

    @Override
    public boolean startRiding(Entity entity, boolean force) {
        return clone.startRiding(entity, force);
    }
}
