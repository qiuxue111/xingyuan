package com.arisgear.registry;

import com.arisgear.ArisGearMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ArisGearMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ARIS_TAB = CREATIVE_TABS.register(
            "aris_gear_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.aris_gear.main"))
                    .icon(() -> new ItemStack(ModItems.ARIS_CHESTPLATE.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.ARIS_HELMET.get());
                        output.accept(ModItems.ARIS_CHESTPLATE.get());
                        output.accept(ModItems.ARIS_LEGGINGS.get());
                        output.accept(ModItems.ARIS_BOOTS.get());
                        output.accept(ModItems.ARIS_RAILGUN.get());
                    })
                    .build()
    );

    private ModCreativeTabs() {
    }
}
