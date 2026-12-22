package com.modaoqianren.registry;

import com.modaoqianren.ModaoQianrenMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Dedicated unified Creative Mode Tab ("星穹 · 千刃武库") bringing together all 12 tiered weapons
 * (Firefly Sword, Castorice's Scythe, Thousand Demon Daggers, Cyrene's Bow) and the 5 Aris Armed Gear
 * floating armor + Sword of Light Railgun items in one convenient tab!
 */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ModaoQianrenMod.MOD_ID);

    private static final List<String> ALL_ARSENAL_IDS = List.of(
            // Firefly Sword (流萤光剑 · 一/二/三阶)
            "firefly_sword:firefly_sword",
            "firefly_sword:firefly_sword_resonant",
            "firefly_sword:firefly_sword_ultimate",
            // Castorice's Scythe (遐蝶镰刀 · 一/二/三阶)
            "castorice_scythe:castorice_scythe",
            "castorice_scythe:castorice_scythe_pollux",
            "castorice_scythe:castorice_scythe_thanatos",
            // Thousand Demon Daggers (魔刀千刃 · 一/二/三阶)
            "modao_qianren:modao_qianren_tier1",
            "modao_qianren:modao_qianren_tier2",
            "modao_qianren:modao_qianren_tier3",
            // Cyrene's Bow (昔涟之弓 · 一/二/三阶)
            "cyrene_bow:cyrene_bow_origin",
            "cyrene_bow:cyrene_bow_elysium",
            "cyrene_bow:cyrene_bow_infinity",
            // Miku Twin Blades (葱音未来 · 一/二/三阶)
            "miku_twinblades:miku_twin_tangdao",
            "miku_twinblades:miku_twin_tangdao_stage2",
            "miku_twinblades:miku_twin_tangdao_stage3",
            // Aris Armed Gear (临战爱丽丝 · 史蒂夫浮游四件套 + 光之剑电磁炮 + 三阶超大扛肩光之剑：超新星)
            "aris_gear:aris_helmet",
            "aris_gear:aris_chestplate",
            "aris_gear:aris_leggings",
            "aris_gear:aris_boots",
            "aris_gear:aris_railgun",
            "aris_gear:aris_supernova_railgun",
            "aris_gear:aris_supernova_railgun_t2",
            "aris_gear:aris_supernova_railgun_t3"
    );

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ARSENAL_TAB = CREATIVE_TABS.register(
            "arsenal_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.modao_qianren.arsenal"))
                    .icon(() -> new ItemStack(ModItems.MODAO_QIANREN_TIER3.get()))
                    .displayItems((params, output) -> {
                        for (String rawId : ALL_ARSENAL_IDS) {
                            ResourceLocation id = ResourceLocation.parse(rawId);
                            BuiltInRegistries.ITEM.getOptional(id).ifPresent((Item item) -> output.accept(item));
                        }
                    })
                    .build()
    );

    private ModCreativeTabs() {
    }
}
