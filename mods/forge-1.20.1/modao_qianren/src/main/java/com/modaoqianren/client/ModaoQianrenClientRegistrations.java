package com.modaoqianren.client;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.client.renderer.ModaoItemDecorator;
import com.modaoqianren.client.renderer.ModaoRenderTypes;
import com.modaoqianren.client.renderer.ThousandBladesRenderer;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.registry.ModEntities;
import com.modaoqianren.registry.ModItems;
import com.modaoqianren.registry.ModParticles;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterNamedRenderTypesEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Forge 1.20.1 MOD-bus registration events for the modao_qianren client.
 * <p>
 * Split out from {@link ModaoQianrenClient} (FORGE bus) because Forge 1.20.1 delivers mod-lifecycle
 * registration events only to subscribers bound to {@code Mod.EventBusSubscriber.Bus.MOD}.
 * <p>
 * NeoForge 1.21.1 -> Forge 1.20.1 mapping:
 * <ul>
 *   <li>{@code IConfigScreenFactory} extension point does not exist in Forge 1.20.1; the equivalent
 *       {@code ConfigScreenHandler.ConfigScreenFactory} extension point is registered in
 *       {@link #onClientSetup(FMLClientSetupEvent)} so Mods -> Config opens {@link ArsenalVfxScreen}.</li>
 *   <li>{@code ItemStack.isSameItemSameComponents} -> {@code ItemStack.isSameItemSameTags}.</li>
 *   <li>{@code RegisterNamedRenderTypesEvent} prefixes the active mod namespace automatically, so the
 *       name is passed without the {@code modao_qianren:} prefix (matching "render_type": "modao_qianren:amethyst").</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = ModaoQianrenMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ModaoQianrenClientRegistrations {
    private ModaoQianrenClientRegistrations() {
    }

    @SubscribeEvent
    public static void onRegisterCrystalMaterial(RegisterNamedRenderTypesEvent event) {
        // Forge 1.20.1 namespaces the name with the active mod id automatically -> modao_qianren:amethyst
        event.register("amethyst", RenderType.translucent(), ModaoRenderTypes.CRYSTAL_SHARD);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(ModaoQianrenClient.KEY_ULTIMATE);
        event.register(ModaoQianrenClient.KEY_VFX_SETTINGS);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.MODAO_QIANREN_TIER1.get(), ModaoItemDecorator.INSTANCE);
        event.register(ModItems.MODAO_QIANREN_TIER2.get(), ModaoItemDecorator.INSTANCE);
        event.register(ModItems.MODAO_QIANREN_TIER3.get(), ModaoItemDecorator.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.THOUSAND_BLADES.get(), ThousandBladesRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.MODAO_SLASH.get(), ModaoSlashParticle.Provider::new);
    }

    @SubscribeEvent
    public static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
        for (var loc : ModaoQianrenClient.SHARD_MODELS) {
            event.register(loc);
        }
        event.register(ModaoQianrenClient.BLADE_ONLY_MODEL);
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ArsenalVfxConfig.ensureLoaded();
        // Forge 1.20.1 equivalent of NeoForge's IConfigScreenFactory extension point.
        ModList.get().getModContainerById(ModaoQianrenMod.MOD_ID).ifPresent(container ->
                container.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                        () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new ArsenalVfxScreen(parent)))
        );
        event.enqueueWork(() -> {
            var propId = ModaoQianrenMod.id("blade_state");
            var fn = (ClampedItemPropertyFunction) (stack, level, entity, seed) -> {
                if (entity == null) {
                    return 0.0F;
                }
                if (!ItemStack.isSameItemSameTags(entity.getMainHandItem(), stack)) {
                    return 0.0F;
                }
                // ClampedItemPropertyFunction only passes [0, 1] to JSON overrides.
                return ModaoClientState.getBladeState(entity.getId()) * 0.5F;
            };
            ItemProperties.register(ModItems.MODAO_QIANREN_TIER1.get(), propId, fn);
            ItemProperties.register(ModItems.MODAO_QIANREN_TIER2.get(), propId, fn);
            ItemProperties.register(ModItems.MODAO_QIANREN_TIER3.get(), propId, fn);
        });
    }
}
