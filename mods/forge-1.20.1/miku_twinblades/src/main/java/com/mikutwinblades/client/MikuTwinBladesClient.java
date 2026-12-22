package com.mikutwinblades.client;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mikutwinblades.client.music.MikuKeyMappings;
import com.mikutwinblades.client.music.MikuMusicEngine;
import com.mikutwinblades.client.renderer.MikuDomainNoteSwarm;
import com.mikutwinblades.client.renderer.MikuMeleeSlashArcRenderer;
import com.mikutwinblades.client.renderer.MikuTwinTailsRenderer;
import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.core.MikuTwinClientState.PlayerVisualState;
import com.mikutwinblades.core.MikuTwinPhase;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.network.CastSoundDomainPayload;
import com.mikutwinblades.network.MeleeSlashPayload;
import com.mikutwinblades.network.ReleaseWaveBeamPayload;
import com.mikutwinblades.network.SyncSoundDomainPayload;
import com.mikutwinblades.network.ThrowInputPayload;
import com.mikutwinblades.util.MikuTextGradient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import com.mikutwinblades.network.ModNetworking;
import org.lwjgl.glfw.GLFW;

/**
 * Client wiring for Miku Twin Tang-Dao · 01 (Stage 1 / Stage 2 / Stage 3):
 * - Stage 1: Left-Click melee slash combo; Right-Click curved boomerang throw
 * - Stage 2 / 3: Left-Click homing boomerang throw ONLY (no melee); Right-Click hold exclusively charges & releases Miku Wave Beam!
 * - Stage 3: Mouse Side Button 5 hold -> release unfolds Sound Domain (音之领域)!
 */
@EventBusSubscriber(modid = MikuTwinBladesMod.MOD_ID, value = Dist.CLIENT)
public final class MikuTwinBladesClient {
    // 1.20.1: additional models are registered/baked under a plain ResourceLocation (no ModelResourceLocation.standalone).
    public static final ResourceLocation TANGDAO_3D_MODEL =
            MikuTwinBladesMod.id("item/miku_tangdao_3d");
    public static final ResourceLocation BLADE_ONLY_MODEL =
            MikuTwinBladesMod.id("item/miku_tangdao_blade_only");
    public static final ResourceLocation LEEK_3D_MODEL =
            MikuTwinBladesMod.id("item/miku_leek_3d");
    public static final ResourceLocation LEEK_ITEM_MODEL =
            MikuTwinBladesMod.id("item/miku_twin_leek");

    private static final int STAGE2_BEAM_HOLD_TICKS = 9; // 0.45s hold -> release triggers Miku Wave Beam!
    private static final int DOMAIN_CHARGE_READY_TICKS = 10; // 0.5s Mouse5 charge -> release unfolds Sound Domain!

    private static int rightHoldSendCooldown = 0;
    private static int leftHoldSendCooldown = 0;
    private static boolean rightWasDown = false;
    private static int rightHoldTicks = 0;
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
        ModNetworking.sendToServer(new SyncSoundDomainPayload(remainingTicks, hasLrc, false));
    }

    public static void onDomainSongEnded() {
        boolean wasActive = isSoundDomainActive();
        activeDomainTicksRemaining = 0;
        activeDomainEntityId = -1;
        MikuDomainNoteSwarm.clearAll();
        if (wasActive) {
            ModNetworking.sendToServer(new SyncSoundDomainPayload(0, false, true));
        }
    }

    public static boolean isStage2BeamReady() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || MikuTwinBladesItem.getTierOf(mc.player.getMainHandItem()) < 2) {
            return false;
        }
        return rightWasDown && !domainCharging && rightHoldTicks >= STAGE2_BEAM_HOLD_TICKS;
    }

    /** Normalized [0..1] Stage 2/3 right-click Miku Wave Beam charge progress for 1st-person converge pose. */
    public static float getStage2BeamChargeProgress() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !rightWasDown || domainCharging) {
            return 0.0F;
        }
        if (MikuTwinBladesItem.getTierOf(mc.player.getMainHandItem()) < 2) {
            return 0.0F;
        }
        return Mth.clamp((rightHoldTicks + 1.0F) / (float) STAGE2_BEAM_HOLD_TICKS, 0.0F, 1.0F);
    }

    public static float getActiveDomainRemainingSec() {
        return Math.max(0.0F, activeDomainTicksRemaining / 20.0F);
    }

    // NOTE: Forge 1.20.1 mod-bus registration events (renderers, layers, particles, models, keys, overlays,
    // item decorations) live in MikuClientRegistrations, annotated with bus = MOD.

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        if ((MikuMusicEngine.isActivelyPlaying() || MikuMusicEngine.isLoading())
                && event.getSound() != null
                && event.getSound().getSource() == SoundSource.MUSIC) {
            event.setSound(null);
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            MikuTwinClientState.setPaused(Minecraft.getInstance().isPaused());
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            MikuMeleeSlashArcRenderer.renderAll(event.getPoseStack(), event.getCamera());
        }
    }

    /**
     * Unified Left-Click & Right-Click input routing:
     * - Stage 1: LMB = melee slash, RMB = curved boomerang throw
     * - Stage 2 / 3: LMB = homing boomerang throw ONLY (no melee), RMB = dedicated Miku Wave Beam charge (no throw!)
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
            if (domainCharging) {
                return;
            }
            if (tier >= 2) {
                // Stage 2 / 3: Left-click launches homing boomerang blades (NO melee attack!)
                leftHoldSendCooldown = 2;
                ModNetworking.sendToServer(new ThrowInputPayload(false));
            } else {
                // Stage 1: Left-click melee slash combo
                leftHoldSendCooldown = 3;
                ModNetworking.sendToServer(new MeleeSlashPayload(false));
            }
            return;
        }

        if (event.isUseItem()) {
            event.setSwingHand(false);
            event.setCanceled(true);
            if (domainCharging) {
                return;
            }
            if (tier == 1) {
                // Stage 1: Right-click throws curved boomerang blade
                rightHoldSendCooldown = 2;
                ModNetworking.sendToServer(new ThrowInputPayload(false));
            }
            // Stage 2 / 3: Right-click is exclusively handled by the hold-to-charge Miku Wave Beam loop in onClientTickPost!
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MikuKeyMappings.handleClientTick();
        MikuMusicEngine.tickClient();

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            resetInputState();
            return;
        }

        // Track Sound Domain lifetime while active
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
                player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.45F);
            } else {
                domainChargeTicks++;
                if (domainChargeTicks == DOMAIN_CHARGE_READY_TICKS) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.70F, 1.55F);
                }
            }
            return;
        } else if (domainCharging) {
            if (tier >= 3 && domainChargeTicks >= DOMAIN_CHARGE_READY_TICKS) {
                ModNetworking.sendToServer(new CastSoundDomainPayload(
                        MikuMusicEngine.hasActiveLrc(), MikuMusicEngine.getEstimatedDomainDurationTicks()));
            }
            domainCharging = false;
            domainChargeTicks = 0;
            return;
        }

        // Right-Click Handling:
        // - Stage 1: continuous curved boomerang throw while held
        // - Stage 2 / 3: dedicated Miku Wave Beam charge (NO throw!) -> release at >= 0.45s fires beam!
        if (rightDown) {
            if (!rightWasDown) {
                rightWasDown = true;
                rightHoldTicks = 0;
                if (tier >= 2) {
                    player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.35F, 1.25F);
                }
            } else {
                rightHoldTicks++;
                if (tier >= 2 && rightHoldTicks == STAGE2_BEAM_HOLD_TICKS) {
                    player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.75F);
                }
            }

            if (tier == 1) {
                if (rightHoldSendCooldown > 0) {
                    rightHoldSendCooldown--;
                } else {
                    PlayerVisualState st = MikuTwinClientState.getIfPresent(player.getId());
                    boolean canThrow = (st == null)
                            || st.right.phase == MikuTwinPhase.IN_HAND
                            || st.left.phase == MikuTwinPhase.IN_HAND;
                    if (canThrow) {
                        rightHoldSendCooldown = 2;
                        ModNetworking.sendToServer(new ThrowInputPayload(true));
                    }
                }
            }
        } else if (rightWasDown) {
            if (tier >= 2 && rightHoldTicks >= STAGE2_BEAM_HOLD_TICKS) {
                ModNetworking.sendToServer(new ReleaseWaveBeamPayload());
            }
            rightWasDown = false;
            rightHoldTicks = 0;
            rightHoldSendCooldown = 0;
        }

        // Left-Click Hold Handling:
        // - Stage 1: continuous melee slash combo
        // - Stage 2 / 3: continuous homing boomerang chain throw (NO melee!)
        if (leftDown && !rightDown) {
            boolean diggingBlock = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK && !player.isCreative();
            if (!diggingBlock) {
                if (leftHoldSendCooldown > 0) {
                    leftHoldSendCooldown--;
                } else if (tier >= 2) {
                    PlayerVisualState st = MikuTwinClientState.getIfPresent(player.getId());
                    boolean canThrow = (st == null)
                            || st.right.phase == MikuTwinPhase.IN_HAND
                            || st.left.phase == MikuTwinPhase.IN_HAND;
                    if (canThrow) {
                        leftHoldSendCooldown = 2;
                        ModNetworking.sendToServer(new ThrowInputPayload(true));
                    }
                } else {
                    leftHoldSendCooldown = 4;
                    ModNetworking.sendToServer(new MeleeSlashPayload(true));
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
