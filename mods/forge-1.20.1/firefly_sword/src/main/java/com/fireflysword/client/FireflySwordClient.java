package com.fireflysword.client;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.client.renderer.FireflyCataclysmRenderer;
import com.fireflysword.client.renderer.FireflyChargeVfxRenderer;
import com.fireflysword.client.renderer.FireflyDriveRenderer;
import com.fireflysword.client.renderer.FireflyItemDecorator;
import com.fireflysword.client.renderer.FireflyNovaRenderer;
import com.fireflysword.client.renderer.FireflyPhantomSwordRenderer;
import com.fireflysword.client.renderer.FireflyRenderTypes;
import com.fireflysword.client.renderer.FireflySkyCataclysmEffect;
import com.fireflysword.core.FireflySwingState;
import com.fireflysword.core.FireflySwingState.SwingSnapshot;
import com.fireflysword.core.FireflyWeaponPowerScanner;
import com.fireflysword.item.FireflySwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import com.fireflysword.network.FireflyUltPrimePayload;
import com.fireflysword.registry.ModEntities;
import com.fireflysword.registry.ModItems;
import com.fireflysword.registry.ModParticles;
import com.fireflysword.util.FireflyTextGradient;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

@EventBusSubscriber(modid = FireflySwordMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FireflySwordClient {
	private FireflySwordClient() {
	}

	/**
	 * Runs right before drawing the tooltip (AFTER CreativeModeInventoryScreen adds "战斗用品",
	 * AFTER Enchantments, and AFTER vanilla adds "在主手时：" / Attack Damage / Attack Speed!),
	 * unifying 100% of every line in the tooltip box under one continuous flowing Blue-White shimmer!
	 */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
		if (!(event.getItemStack().getItem() instanceof FireflySwordItem)) {
			return;
		}
		var elements = event.getTooltipElements();
		int visualRow = 0;
		for (int i = 0; i < elements.size(); i++) {
			var optText = elements.get(i).left();
			if (optText.isEmpty()) {
				continue;
			}
			String raw = optText.get().getString();
			if (raw.isEmpty()) {
				continue;
			}
			boolean isTitle = (i == 0);
			elements.set(i, Either.left(FireflyTextGradient.blueWhiteText(raw, isTitle, visualRow * 1.05F)));
			visualRow++;
		}
	}

	/**
	 * Replaces the vanilla purple tooltip border with an animated glowing Ice-Blue <-> Crystal-White
	 * border frame and icy midnight-navy glass backdrop for both Firefly Swords!
	 */
	@SubscribeEvent
	public static void onRenderTooltipColor(RenderTooltipEvent.Color event) {
		if (!(event.getItemStack().getItem() instanceof FireflySwordItem)) {
			return;
		}
		boolean ultimate = event.getItemStack().getItem() instanceof FireflyUltimateSwordItem;
		float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0032F);
		int topR = Math.round(Mth.lerp(wave, ultimate ? 110.0F : 88.0F, ultimate ? 255.0F : 224.0F));
		int topG = Math.round(Mth.lerp(wave, ultimate ? 216.0F : 206.0F, ultimate ? 242.0F : 250.0F));
		int topB = ultimate ? Math.round(Mth.lerp(wave, 255.0F, 178.0F)) : 255;

		int botR = Math.round(Mth.lerp(1.0F - wave, 62.0F, ultimate ? 225.0F : 180.0F));
		int botG = Math.round(Mth.lerp(1.0F - wave, 182.0F, 244.0F));
		int botB = 255;

		int borderTop = (0xF6 << 24) | (topR << 16) | (topG << 8) | topB;
		int borderBot = (0xEC << 24) | (botR << 16) | (botG << 8) | botB;

		event.setBackgroundStart(ultimate ? 0xEE081426 : 0xE8071322);
		event.setBackgroundEnd(ultimate ? 0xEE040A18 : 0xE8040B16);
		event.setBorderStart(borderTop);
		event.setBorderEnd(borderBot);
	}

	@SubscribeEvent
	public static void onClientTickPost(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		FireflyClientControls.onClientTick();
	}

	@SubscribeEvent
	public static void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
		FireflyClientUltState.reset();
		FireflyWeaponPowerScanner.rescan();
	}

	@SubscribeEvent
	public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
		FireflyClientControls.renderLockReticle(
				event.getEntity(),
				event.getPartialTick(),
				event.getPoseStack(),
				event.getMultiBufferSource()
		);
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		FireflySkyCataclysmEffect.onRenderSkyDome(event);
		FireflyChargeVfxRenderer.renderWorldChargeAuras(event);
	}

	@SubscribeEvent
	public static void onRenderGuiPost(RenderGuiEvent.Post event) {
		FireflySkyCataclysmEffect.onRenderScreenOverlay(event);
		FireflyChargeVfxRenderer.renderFirstPersonScreenFlanks(event);
	}

	@SubscribeEvent
	public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
		FireflySkyCataclysmEffect.onComputeFogColor(event);
	}

	@SubscribeEvent
	public static void onRenderFog(ViewportEvent.RenderFog event) {
		FireflySkyCataclysmEffect.onRenderFog(event);
	}

	@SubscribeEvent
	public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
		FireflySkyCataclysmEffect.onComputeCameraAngles(event);
	}

	/**
	 * Polls the delayed cut-launch VFX latch & smooth Sneak Lock-On camera tracking every render frame
	 * so 3D glowing crescent VFX and lock-on stay silky smooth even when YSM replaces the player model renderer!
	 */
	@SubscribeEvent
	public static void onRenderFramePre(TickEvent.RenderTickEvent event) {
		if (event.phase != TickEvent.Phase.START) {
			return;
		}
		FireflyClientControls.onRenderFramePre();

		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		SwingSnapshot snap = FireflySwingState.sampleActive(player.getId());
		if (snap == null) {
			return;
		}
		InteractionHand hand = snap.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		if (player.getItemInHand(hand).getItem() instanceof FireflySwordItem) {
			FireflySlashAnimator.checkAndSpawnDelayedVfx(player, snap);
		}
	}
}
