package com.mikutwinblades.client;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mikutwinblades.client.accessory.MikuAccessoryScreen;
import com.mikutwinblades.client.music.MikuKeyMappings;
import com.mikutwinblades.client.music.MikuMusicEngine;
import com.mikutwinblades.client.music.MikuMusicHudOverlay;
import com.mikutwinblades.client.renderer.MikuBoomerangRenderer;
import com.mikutwinblades.client.renderer.MikuDomainNoteSwarm;
import com.mikutwinblades.client.renderer.MikuItemDecorator;
import com.mikutwinblades.client.renderer.MikuLyricMeteorRenderer;
import com.mikutwinblades.client.renderer.MikuMeleeSlashArcRenderer;
import com.mikutwinblades.client.renderer.MikuSonicRippleRenderer;
import com.mikutwinblades.client.renderer.MikuSoundDomainRenderer;
import com.mikutwinblades.client.renderer.MikuTwinTailsLayer;
import com.mikutwinblades.client.renderer.MikuTwinTailsRenderer;
import com.mikutwinblades.client.renderer.MikuWaveBeamRenderer;
import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.core.MikuTwinClientState.PlayerVisualState;
import com.mikutwinblades.core.MikuTwinPhase;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.network.CastSoundDomainPayload;
import com.mikutwinblades.network.MeleeSlashPayload;
import com.mikutwinblades.network.OpenAccessoryScreenPayload;
import com.mikutwinblades.network.ReleaseWaveBeamPayload;
import com.mikutwinblades.network.SyncSoundDomainPayload;
import com.mikutwinblades.network.ThrowInputPayload;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModItems;
import com.mikutwinblades.registry.ModMenus;
import com.mikutwinblades.registry.ModParticles;
import com.mikutwinblades.util.MikuTextGradient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client wiring for Miku Twin Tang-Dao · 01 (Stage 1 & Stage 2):
 * - Left-Click (All Stages): Alternating dual-blade melee slash combo
 * - Right-Click (Stage 1): Curved boomerang spinning-blade throws
 * - Right-Click (Stage 2): Homing boomerang throws -> Hold (>=0.45s) & Release to converge blades & fire Miku Wave Beam!
 * - Left + Right Click (Stage 2): Unfold Sound Domain -> jump custom music to singing start & rain 3D lyrics onto enemies!
 */
@EventBusSubscriber(modid = MikuTwinBladesMod.MOD_ID, value = Dist.CLIENT)
public final class MikuTwinBladesClient {
    public static final ModelResourceLocation TANGDAO_3D_MODEL =
            ModelResourceLocation.standalone(MikuTwinBladesMod.id("item/miku_tangdao_3d"));
    public static final ModelResourceLocation BLADE_ONLY_MODEL =
            ModelResourceLocation.standalone(MikuTwinBladesMod.id("item/miku_tangdao_blade_only"));
    public static final ModelResourceLocation LEEK_3D_MODEL =
            ModelResourceLocation.standalone(MikuTwinBladesMod.id("item/miku_leek_3d"));
    public static final ModelResourceLocation LEEK_ITEM_MODEL =
            ModelResourceLocation.standalone(MikuTwinBladesMod.id("item/miku_twin_leek"));

    private static final int STAGE2_BEAM_HOLD_TICKS = 9; // 0.45s hold -> release triggers Miku Wave Beam!
    private static final int DOMAIN_PRIME_WINDOW_TICKS = 24; // 1.2s LMB -> Hold RMB prime window!
    private static final int DOMAIN_CHARGE_READY_TICKS = 10; // 0.5s RMB charge -> release unfolds Sound Domain!

    private static int rightHoldSendCooldown = 0;
    private static int leftHoldSendCooldown = 0;
    private static boolean rightWasDown = false;
    private static int rightHoldTicks = 0;
    private static int domainPrimeTicks = 0;
    private static boolean domainCharging = false;
    private static int domainChargeTicks = 0;

    private static int activeDomainEntityId = -1;
    private static int activeDomainTicksRemaining = 0;

    private MikuTwinBladesClient() {
    }

    public static void onTwinStateSynced(
            int playerId, int rightPhase, int leftPhase,
            int rightSeq, int leftSeq, int weaponForm, float tempoSpeed
    ) {
        int newMeleeMask = MikuTwinClientState.applySync(
                playerId, rightPhase, leftPhase, rightSeq, leftSeq, weaponForm, tempoSpeed);
        if ((newMeleeMask & 1) != 0) {
            MikuMeleeSlashArcRenderer.spawnForEntity(playerId, false, Math.floorMod(rightSeq, 2));
        }
        if ((newMeleeMask & 2) != 0) {
            MikuMeleeSlashArcRenderer.spawnForEntity(playerId, true, Math.floorMod(leftSeq, 2));
        }
    }

    public static void onSoundDomainStarted(int domainEntityId, int durationTicks) {
        activeDomainEntityId = domainEntityId;
        activeDomainTicksRemaining = durationTicks;
        MikuMusicEngine.startOrContinueForDomain();
    }

    public static boolean isSoundDomainActive() {
        if (activeDomainTicksRemaining > 0 && activeDomainEntityId >= 0) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            int myId = mc.player.getId();
            var list = mc.level.getEntitiesOfClass(
                    com.mikutwinblades.entity.MikuSoundDomainEntity.class,
                    mc.player.getBoundingBox().inflate(64.0),
                    dom -> dom.isAlive() && dom.getOwnerId() == myId
            );
            if (!list.isEmpty()) {
                activeDomainEntityId = list.get(0).getId();
                return true;
            }
        }
        return false;
    }

    public static void onDomainTrackSynced(int remainingTicks, boolean hasLrc) {
        if (!isSoundDomainActive()) {
            return;
        }
        activeDomainTicksRemaining = remainingTicks;
        PacketDistributor.sendToServer(new SyncSoundDomainPayload(remainingTicks, hasLrc, false));
    }

    public static void onDomainSongEnded() {
        boolean wasActive = isSoundDomainActive();
        activeDomainTicksRemaining = 0;
        activeDomainEntityId = -1;
        MikuDomainNoteSwarm.clearAll();
        if (wasActive) {
            PacketDistributor.sendToServer(new SyncSoundDomainPayload(0, false, true));
        }
    }

    public static boolean isStage2BeamReady() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || MikuTwinBladesItem.getTierOf(mc.player.getMainHandItem()) < 2) {
            return false;
        }
        return rightWasDown && !domainCharging && rightHoldTicks >= STAGE2_BEAM_HOLD_TICKS;
    }

    public static float getActiveDomainRemainingSec() {
        return Math.max(0.0F, activeDomainTicksRemaining / 20.0F);
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.BOOMERANG_BLADE.get(), MikuBoomerangRenderer::new);
        event.registerEntityRenderer(ModEntities.MIKU_WAVE_BEAM.get(), MikuWaveBeamRenderer::new);
        event.registerEntityRenderer(ModEntities.SOUND_DOMAIN.get(), MikuSoundDomainRenderer::new);
        event.registerEntityRenderer(ModEntities.LYRIC_METEOR.get(), MikuLyricMeteorRenderer::new);
        event.registerEntityRenderer(ModEntities.SONIC_RIPPLE.get(), MikuSonicRippleRenderer::new);
    }

    @SubscribeEvent
    public static void onAddPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new MikuTwinTailsLayer(playerRenderer));
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.ACCESSORY_MENU.get(), MikuAccessoryScreen::new);
    }

    @SubscribeEvent
    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.MIKU_NOTE.get(), MikuNoteParticle.Provider::new);
    }

    @SubscribeEvent
    public static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
        event.register(TANGDAO_3D_MODEL);
        event.register(BLADE_ONLY_MODEL);
        event.register(LEEK_3D_MODEL);
        event.register(LEEK_ITEM_MODEL);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        MikuKeyMappings.onRegisterKeyMappings(event);
    }

    @SubscribeEvent
    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        MikuMusicHudOverlay.onRegisterGuiLayers(event);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.MIKU_TWIN_TANGDAO.get(), MikuItemDecorator.INSTANCE);
        event.register(ModItems.MIKU_TWIN_TANGDAO_STAGE2.get(), MikuItemDecorator.INSTANCE);
        event.register(ModItems.MIKU_TWIN_TANGDAO_STAGE3.get(), MikuItemDecorator.INSTANCE);
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        if ((MikuMusicEngine.isActivelyPlaying() || MikuMusicEngine.isLoading())
                && event.getSound() != null
                && event.getSound().getSource() == SoundSource.MUSIC) {
            // Mute vanilla & modded background music completely while custom Miku music is playing!
            event.setSound(null);
        }
    }

    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        MikuTwinClientState.setPaused(Minecraft.getInstance().isPaused());
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            MikuMeleeSlashArcRenderer.renderAll(event.getPoseStack(), event.getCamera());
        }
    }

    /** Adds a sleek Miku-teal '✦饰品' button beside Survival & Creative Inventory screens without overlapping tabs or recipe book! */
    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen invScr) {
            int bx = invScr.getGuiLeft() + invScr.getXSize() - 38;
            int by = Math.max(4, invScr.getGuiTop() - 20);
            Button btn = Button.builder(Component.translatable("button.miku_twinblades.accessory"),
                            b -> PacketDistributor.sendToServer(new OpenAccessoryScreenPayload()))
                    .bounds(bx, by, 38, 18)
                    .build();
            event.addListener(btn);
        } else if (event.getScreen() instanceof CreativeModeInventoryScreen creScr) {
            int bx = creScr.getGuiLeft() + creScr.getXSize() + 4;
            int by = creScr.getGuiTop() + 4;
            Button btn = Button.builder(Component.translatable("button.miku_twinblades.accessory"),
                            b -> PacketDistributor.sendToServer(new OpenAccessoryScreenPayload()))
                    .bounds(bx, by, 38, 18)
                    .build();
            event.addListener(btn);
        }
    }

    /**
     * Unified Left-Click (Melee), Right-Click (Throw / Stage 2 Homing), and Stage 2 L+R (Sound Domain) handler!
     */
    @SubscribeEvent
    public static void onInteractionTriggered(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }
        int tier = MikuTwinBladesItem.getTierOf(player.getMainHandItem());
        if (tier <= 0) {
            return;
        }

        if (event.isAttack()) {
            // Allow normal block breaking when aiming straight at a block in survival (not attacking a mob)
            if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK && !player.isCreative()) {
                return;
            }
            event.setSwingHand(false);
            event.setCanceled(true);
            leftHoldSendCooldown = 3;
            PacketDistributor.sendToServer(new MeleeSlashPayload(false));
            return;
        }

        if (event.isUseItem()) {
            event.setSwingHand(false);
            event.setCanceled(true);
            if (domainCharging) {
                return;
            }
            rightHoldSendCooldown = 2;
            PacketDistributor.sendToServer(new ThrowInputPayload(false));
        }
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        MikuKeyMappings.handleClientTick();
        MikuMusicEngine.tickClient();

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            resetInputState();
            return;
        }

        // Track Sound Domain lifetime while active (lyrics paused; server emits beat-synced ground ripples automatically!)
        if (activeDomainTicksRemaining > 0) {
            if (!mc.isPaused()) {
                activeDomainTicksRemaining--;
            }
            boolean domainAlive = activeDomainEntityId >= 0 && mc.level.getEntity(activeDomainEntityId) != null;
            if (!domainAlive && activeDomainTicksRemaining < 100) {
                activeDomainTicksRemaining = 0;
                activeDomainEntityId = -1;
            }
        }

        if (mc.screen != null) {
            resetInputState();
            return;
        }
        int tier = MikuTwinBladesItem.getTierOf(player.getMainHandItem());
        if (tier <= 0) {
            resetInputState();
            return;
        }

        boolean rightDown = mc.options.keyUse.isDown();
        boolean leftDown = mc.options.keyAttack.isDown();
        boolean ultDown = tier >= 3 && isKeyHeld(mc, MikuKeyMappings.ULTIMATE_DOMAIN);

        // Stage 3 Sound Domain Ultimate Charge via Mouse Side Button 5 (Hold >= 0.5s -> Release!)
        if (ultDown) {
            if (!domainCharging) {
                domainCharging = true;
                domainChargeTicks = 0;
                player.playSound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.45F);
            } else {
                domainChargeTicks++;
                if (domainChargeTicks == DOMAIN_CHARGE_READY_TICKS) {
                    player.playSound(net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.70F, 1.55F);
                }
            }
            return;
        } else if (domainCharging) {
            if (tier >= 3 && domainChargeTicks >= DOMAIN_CHARGE_READY_TICKS) {
                PacketDistributor.sendToServer(new CastSoundDomainPayload(MikuMusicEngine.hasActiveLrc(), MikuMusicEngine.getEstimatedDomainDurationTicks()));
            }
            domainCharging = false;
            domainChargeTicks = 0;
            return;
        }

        // Right-Click Hold (continuous boomerang chain) & Release (Stage 2/3 Converge -> Miku Wave Beam!)
        if (rightDown) {
            if (!rightWasDown) {
                rightWasDown = true;
                rightHoldTicks = 0;
            } else {
                rightHoldTicks++;
            }
            if (rightHoldSendCooldown > 0) {
                rightHoldSendCooldown--;
            } else {
                PlayerVisualState st = MikuTwinClientState.getIfPresent(player.getId());
                boolean canThrow = (st == null)
                        || st.right.phase == MikuTwinPhase.IN_HAND
                        || st.left.phase == MikuTwinPhase.IN_HAND;
                if (canThrow) {
                    rightHoldSendCooldown = 2;
                    PacketDistributor.sendToServer(new ThrowInputPayload(true));
                }
            }
        } else if (rightWasDown) {
            // Right-Click RELEASED!
            if (tier >= 2 && rightHoldTicks >= STAGE2_BEAM_HOLD_TICKS) {
                PacketDistributor.sendToServer(new ReleaseWaveBeamPayload());
            }
            rightWasDown = false;
            rightHoldTicks = 0;
            rightHoldSendCooldown = 0;
        }

        // Left-Click Hold (continuous melee slash combo when not aiming at a survival block & not holding right)
        if (leftDown && !rightDown) {
            boolean diggingBlock = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK && !player.isCreative();
            if (!diggingBlock) {
                if (leftHoldSendCooldown > 0) {
                    leftHoldSendCooldown--;
                } else {
                    leftHoldSendCooldown = 4;
                    PacketDistributor.sendToServer(new MeleeSlashPayload(true));
                    if (tier >= 3) {
                        domainPrimeTicks = DOMAIN_PRIME_WINDOW_TICKS;
                    }
                }
            }
        } else {
            leftHoldSendCooldown = 0;
        }
    }

    private static void resetInputState() {
        rightHoldSendCooldown = 0;
        leftHoldSendCooldown = 0;
        rightWasDown = false;
        rightHoldTicks = 0;
        domainPrimeTicks = 0;
        domainCharging = false;
        domainChargeTicks = 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
        if (!(event.getItemStack().getItem() instanceof MikuTwinBladesItem)) {
            return;
        }
        var elements = event.getTooltipElements();
        int row = 0;
        for (int i = 0; i < elements.size(); i++) {
            var opt = elements.get(i).left();
            if (opt.isEmpty()) continue;
            String raw = opt.get().getString();
            if (raw.isEmpty()) continue;
            elements.set(i, Either.left(MikuTextGradient.mikuText(raw, i == 0, row * 0.9F)));
            row++;
        }
    }

    @SubscribeEvent
    public static void onRenderTooltipColor(RenderTooltipEvent.Color event) {
        if (!(event.getItemStack().getItem() instanceof MikuTwinBladesItem)) {
            return;
        }
        float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0032F);
        int topR = Math.round(Mth.lerp(wave, 57.0F, 248.0F));
        int topG = Math.round(Mth.lerp(wave, 212.0F, 128.0F));
        int topB = Math.round(Mth.lerp(wave, 202.0F, 186.0F));
        int botR = Math.round(Mth.lerp(1.0F - wave, 57.0F, 186.0F));
        int botG = Math.round(Mth.lerp(1.0F - wave, 224.0F, 255.0F));
        int botB = 248;

        event.setBackgroundStart(0xEE0D1A22);
        event.setBackgroundEnd(0xEC091219);
        event.setBorderStart((0xF6 << 24) | (topR << 16) | (topG << 8) | topB);
        event.setBorderEnd((0xEC << 24) | (botR << 16) | (botG << 8) | botB);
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
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetInputState();
        activeDomainEntityId = -1;
        activeDomainTicksRemaining = 0;
        MikuTwinClientState.clearAll();
        MikuAccessoryClientState.clearAll();
        MikuDomainNoteSwarm.clearAll();
        MikuMeleeSlashArcRenderer.clearAll();
        MikuTwinTailsRenderer.clearAll();
        MikuMusicEngine.stopAndCleanup();
    }
}
