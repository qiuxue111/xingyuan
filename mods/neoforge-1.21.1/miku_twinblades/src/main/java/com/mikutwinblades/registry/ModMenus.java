package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.accessory.MikuAccessoryMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MikuTwinBladesMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<MikuAccessoryMenu>> ACCESSORY_MENU =
            MENUS.register("accessory_menu",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new MikuAccessoryMenu(id, inv)));

    private ModMenus() {
    }
}
