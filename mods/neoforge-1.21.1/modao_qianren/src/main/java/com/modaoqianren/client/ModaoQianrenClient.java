package com.modaoqianren.client;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.client.renderer.ModaoItemDecorator;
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
import com.modaoqianren.util.ModaoTextGradient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.commands.Commands;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterNamedRenderTypesEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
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

    public static final KeyMapping KEY_ULTIMATE = new KeyMapping(
            "key.modao_qianren.ultimate",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_5,
            "key.categories.modao_qianren"
    );

    public static final KeyMapping KEY_VFX_SETTINGS = new KeyMapping(
            "key.modao_qianren.vfx_settings",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_U,
            "key.categories.modao_qianren"
    );

    private static final int ULT_CHARGE_TICKS = 10;
    private static boolean waitForUseRelease;
    private static boolean ultCharging;
    private static int ultChargeTicks;
    private static boolean pendingOpenVfxScreen;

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
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_ULTIMATE);
        event.register(KEY_VFX_SETTINGS);
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vfx").executes(ctx -> {
            pendingOpenVfxScreen = true;
            return 1;
        }));
        event.getDispatcher().register(Commands.literal("arsenalvfx").executes(ctx -> {
            pendingOpenVfxScreen = true;
            return 1;
        }));
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.MODAO_QIANREN_TIER1.get(), ModaoItemDecorator.INSTANCE);
        event.register(ModItems.MODAO_QIANREN_TIER2.get(), ModaoItemDecorator.INSTANCE);
        event.register(ModItems.MODAO_QIANREN_TIER3.get(), ModaoItemDecorator.INSTANCE);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
        if (!(event.getItemStack().getItem() instanceof ModaoQianrenItem item)) {
            return;
        }
        int tier = item.getWeaponTier();
        var elements = event.getTooltipElements();
        int visualRow = 0;
        for (int i = 0; i < elements.size(); i++) {
            var opt = elements.get(i).left();
            if (opt.isEmpty()) continue;
            String raw = opt.get().getString();
            if (raw.isEmpty()) continue;
            elements.set(i, Either.left(ModaoTextGradient.amethystText(raw, i == 0, visualRow * 1.05F, tier)));
            visualRow++;
        }
    }

    @SubscribeEvent
    public static void onRenderTooltipColor(RenderTooltipEvent.Color event) {
        if (!(event.getItemStack().getItem() instanceof ModaoQianrenItem item)) {
            return;
        }
        int tier = item.getWeaponTier();
        boolean ult = tier >= 3;
        boolean upgraded = tier >= 2;
        float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0032F);
        int topR = Math.round(Mth.lerp(wave, ult ? 202.0F : (upgraded ? 178.0F : 150.0F), ult ? 255.0F : 242.0F));
        int topG = Math.round(Mth.lerp(wave, ult ? 110.0F : (upgraded ? 96.0F : 78.0F), ult ? 222.0F : 206.0F));
        int topB = ult ? Math.round(Mth.lerp(wave, 255.0F, 158.0F)) : 255;

        int botR = Math.round(Mth.lerp(1.0F - wave, ult ? 148.0F : 118.0F, ult ? 238.0F : 212.0F));
        int botG = Math.round(Mth.lerp(1.0F - wave, 52.0F, ult ? 178.0F : 136.0F));
        int botB = 255;

        event.setBackgroundStart(ult ? 0xEE18082B : (upgraded ? 0xEC130722 : 0xE80F061C));
        event.setBackgroundEnd(ult ? 0xEE0B0318 : 0xE8080312);
        event.setBorderStart((0xF6 << 24) | (topR << 16) | (topG << 8) | topB);
        event.setBorderEnd((0xEC << 24) | (botR << 16) | (botG << 8) | botB);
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
        ArsenalVfxConfig.ensureLoaded();
        ModList.get().getModContainerById(ModaoQianrenMod.MOD_ID).ifPresent(container ->
                container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new ArsenalVfxScreen(parent))
        );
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
        if (pendingOpenVfxScreen && mc.screen == null) {
            pendingOpenVfxScreen = false;
            mc.setScreen(new ArsenalVfxScreen(null));
            return;
        }
        if (player == null || mc.screen != null) {
            if (ultCharging) {
                ultCharging = false;
                ultChargeTicks = 0;
                if (player != null) {
                    PacketDistributor.sendToServer(new LeftClickPrimePayload(LeftClickPrimePayload.ACTION_CANCEL));
                }
            }
            return;
        }
        while (KEY_VFX_SETTINGS.consumeClick()) {
            mc.setScreen(new ArsenalVfxScreen(null));
            return;
        }
        if (!mc.options.keyUse.isDown()) {
            waitForUseRelease = false;
        }
        // Mouse Side Button 5 Ultimate Charge (Hold >= 0.5s -> Release to unleash Stage 3 Ultimate!)
        boolean holdingTier3 = player.getMainHandItem().getItem() instanceof ModaoQianrenItem item
                && item.getWeaponTier() >= 3
                && !ModaoClientState.isActivelyShattered(player.getId());
        boolean ultDown = holdingTier3 && isKeyHeld(mc, KEY_ULTIMATE);
        if (ultDown) {
            if (!ultCharging) {
                ultCharging = true;
                ultChargeTicks = 0;
                PacketDistributor.sendToServer(new LeftClickPrimePayload(LeftClickPrimePayload.ACTION_START));
                player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 1.35F);
            } else {
                ultChargeTicks++;
                if (ultChargeTicks == ULT_CHARGE_TICKS) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.72F, 1.55F);
                }
            }
        } else if (ultCharging) {
            int held = ultChargeTicks;
            ultCharging = false;
            ultChargeTicks = 0;
            if (holdingTier3 && held >= ULT_CHARGE_TICKS) {
                PacketDistributor.sendToServer(new LeftClickPrimePayload(LeftClickPrimePayload.ACTION_RELEASE));
            } else {
                PacketDistributor.sendToServer(new LeftClickPrimePayload(LeftClickPrimePayload.ACTION_CANCEL));
            }
        }
    }

    private static boolean isKeyHeld(Minecraft mc, KeyMapping key) {
        if (mc.screen != null) {
            return false;
        }
        InputConstants.Key bound = key.getKey();
        if (bound.getValue() == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
        long win = mc.getWindow().getWindow();
        if (bound.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(win, bound.getValue()) == GLFW.GLFW_PRESS;
        }
        return GLFW.glfwGetKey(win, bound.getValue()) == GLFW.GLFW_PRESS;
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
        ultCharging = false;
        ultChargeTicks = 0;
        ModaoClientState.clearAll();
        ModaoSwingState.clearAll();
    }
}
