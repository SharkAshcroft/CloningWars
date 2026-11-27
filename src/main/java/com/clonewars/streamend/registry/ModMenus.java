package com.clonewars.streamend.registry;

import com.clonewars.streamend.CloneWars;
import com.clonewars.streamend.menu.CloneInventoryMenu;
import com.clonewars.streamend.menu.CloneTankMenu;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, CloneWars.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<CloneTankMenu>> CLONE_TANK =
            MENUS.register("clone_tank", () -> IMenuTypeExtension.create(CloneTankMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<CloneInventoryMenu>> CLONE_INVENTORY =
            MENUS.register("clone_inventory", () -> IMenuTypeExtension.create(CloneInventoryMenu::new));

    private ModMenus() {}
}
