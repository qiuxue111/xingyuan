package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MikuTwinBladesMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
            CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.miku_twinblades.main"))
                    .icon(() -> new ItemStack(ModItems.MIKU_TWIN_TANGDAO_STAGE3.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.MIKU_TWIN_TANGDAO.get());
                        output.accept(ModItems.MIKU_TWIN_TANGDAO_STAGE2.get());
                        output.accept(ModItems.MIKU_TWIN_TANGDAO_STAGE3.get());
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
