package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.tank.TankLogic;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class ModTags {
    /** Extra items a clone tank accepts as feed besides food. Data packs may add to or replace this tag. */
    public static final TagKey<Item> TANK_NUTRIENTS = TagKey.create(Registries.ITEM, CloneWars.id("tank_nutrients"));

    private ModTags() {}

    /** Feed is anything edible (it has food properties), plus anything in the clonewars:tank_nutrients tag. */
    public static boolean isNutrient(ItemStack stack) {
        return !stack.isEmpty() && (stack.has(DataComponents.FOOD) || stack.is(TANK_NUTRIENTS));
    }

    /** Feed units one item of this stack is worth: tag items give the standard amount, food scales with its nutrition. */
    public static int nutrientUnits(ItemStack stack, int unitsPerItem) {
        int units = stack.is(TANK_NUTRIENTS) ? unitsPerItem : 0;
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null) {
            units = Math.max(units, TankLogic.foodUnits(food.nutrition(), unitsPerItem));
        }
        return Math.max(units, isNutrient(stack) ? 1 : 0);
    }
}
