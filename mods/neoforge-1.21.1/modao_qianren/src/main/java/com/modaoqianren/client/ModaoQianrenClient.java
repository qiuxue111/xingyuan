package com.modaoqianren.client;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.client.renderer.ThousandBladesRenderer;
import com.modaoqianren.client.renderer.ModaoRenderTypes;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.item.ModaoQianrenItem;
import com.modaoqianren.network.LeftClickPrimePayload;
import com.modaoqianren.network.Stage2BurstPayload;
import com.modaoqianren.registry.ModEntities;
import com.modaoqianren.registry.ModItems;
import com.modaoqianren.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterNamedRenderTypesEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side wiring for Thousand Demon Daggers (魔刀千刃):
 * - Registers ThousandBladesRenderer & all 8 OBJ shard BakedModels + blade-only BakedModel
 * - Registers ItemProperties ("modao_qianren:blade_state") for full / shattered switching
 * - Captures Left-Click on Tier 3 (even when swinging in midair!) to prime the LMB -> RMB Ultimate
 */
@EventBusSubscriber(modid = ModaoQianrenMod.MOD_ID, value = Dist.CLIENT)
public final class ModaoQianrenClient {
    public static final ModelResourceLocation[] SHARD_MODELS = new ModelResourceLocation[8];
    public static final ModelResourceLocation BLADE_ONLY_MODEL =
            ModelResourceLocation.standalone(ModaoQianrenMod.id("item/modao_blade_only"));

    static {
        for (int i = 0; i < 8; i++) {
            SHARD_MODELS[i] = ModelResourceLocation.standalone(
                    ModaoQianrenMod.id(String.format("item/modao_shard_%02d", i + 1))
            );
        }
    }

    private static final BakedModel[] CACHED_SHARDS = new BakedModel[8];

    private static boolean waitForUseRelease;

    private ModaoQianrenClient() {
    }

    public static BakedModel[] getShardBakedModels() {
        ModelManager mm = Minecraft.getInstance().getModelManager();
        for (int i = 0; i < SHARD_MODELS.length; i++) {
            CACHED_SHARDS[i] = mm.getModel(SHARD_MODELS[i]);
        }
        return CACHED_SHARDS;
    }

    @SubscribeEvent
    public static void onRegisterCrystalMaterial(RegisterNamedRenderTypesEvent event) {
        event.register(ModaoQianrenMod.id("amethyst"), RenderType.translucent(), ModaoRenderTypes.CRYSTAL_SHARD);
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
        for (ModelResourceLocation loc : SHARD_MODELS) {
            event.register(loc);
        }
        event.register(BLADE_ONLY_MODEL);
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            var propId = ModaoQianrenMod.id("blade_state");
            var fn = (net.minecraft.client.renderer.item.ClampedItemPropertyFunction) (stack, level, entity, seed) -> {
                if (entity == null) {
                    return 0.0F;
                }
                if (!ItemStack.isSameItemSameComponents(entity.getMainHandItem(), stack)) {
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

    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        ModaoClientState.setPaused(Minecraft.getInstance().isPaused());
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }
        if (!mc.options.keyUse.isDown()) {
            waitForUseRelease = false;
        }
    }

    @SubscribeEvent
    public static void onInteractionTriggered(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }
        if (player.getMainHandItem().getItem() instanceof ModaoQianrenItem item) {
            if (event.isUseItem()) {
                if (waitForUseRelease) {
                    event.setSwingHand(false);
                    event.setCanceled(true);
                    return;
                }
                if (item.getWeaponTier() == 1) {
                    // Tier 1 executes one split beat per deliberate RMB click; holding RMB never auto-repeats or twitches!
                    waitForUseRelease = true;
                }
            }
            if (!event.isAttack() || player.isUsingItem() || ModaoClientState.isActivelyShattered(player.getId())) {
                return;
            }
            if (item.getWeaponTier() >= 3) {
                ModaoClientState.markClientComboPrimed();
            }
            PacketDistributor.sendToServer(new LeftClickPrimePayload());
        }
    }

    /**
     * Captures Left-Click while holding Right-Click in Stage 2 (vanilla swallows keyAttack inside isUsingItem()!)
     * to trigger the explosive outward shatter burst & magnetic snap-back!
     */
    @SubscribeEvent
    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            if (mc.options.keyUse.matchesMouse(event.getButton())) {
                waitForUseRelease = false;
            }
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        if (mc.screen != null || !mc.options.keyAttack.matchesMouse(event.getButton())) {
            return;
        }
        if (tryTriggerStage2Burst(mc)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            if (mc.options.keyUse.matches(event.getKey(), event.getScanCode())) {
                waitForUseRelease = false;
            }
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        if (mc.screen != null || !mc.options.keyAttack.matches(event.getKey(), event.getScanCode())) {
            return;
        }
        tryTriggerStage2Burst(mc);
    }

    private static boolean tryTriggerStage2Burst(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !player.isUsingItem()
                || !(player.getUseItem().getItem() instanceof ModaoQianrenItem item) || item.getWeaponTier() < 2) {
            return false;
        }
        // The server validates the live hold. Do not lose an early click to entity-spawn latency.
        PacketDistributor.sendToServer(new Stage2BurstPayload());
        return true;
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        waitForUseRelease = false;
        ModaoClientState.clearAll();
        ModaoSwingState.clearAll();
    }
}
