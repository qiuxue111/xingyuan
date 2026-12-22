package com.fireflysword.core;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.item.FireflyResonantSwordItem;
import com.fireflysword.item.FireflySwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.server.ServerStartedEvent;

import java.text.DecimalFormat;
import java.util.Set;
import java.util.UUID;

/**
 * Cross-mod weapon attack power detector for Firefly Sword v3.1.0.
 *
 * Scans every registered external Item across all installed mods for its effective MAINHAND
 * Attributes.ATTACK_DAMAGE value (supporting DataComponents, getDefaultAttributeModifiers, and
 * ItemAttributeModifierEvent), excluding Firefly Sword's own items, then dynamically sets:
 * - Tier 3 (流萤·终焉手信「焦土灭星」): max(100, 100% of highest installed weapon attack)
 * - Tier 2 (流萤·春日手信「星火过载」):  max(50,  50% of highest installed weapon attack)
 * - Tier 1 (流萤·春日手信 光剑):          max(10,  10% of highest installed weapon attack)
 */
public final class FireflyWeaponPowerScanner {
	public static final double TIER_3_MIN_ATTACK = 100.0;
	public static final double TIER_2_MIN_ATTACK = 50.0;
	public static final double TIER_1_MIN_ATTACK = 10.0;
	private static final double BASE_PLAYER_ATTACK = 1.0;
	private static final double MAX_SANE_ATTACK = 1_000_000_000.0;
	/** Vanilla 1.20.1 main-hand attack damage modifier UUID (Item.BASE_ATTACK_DAMAGE_UUID is protected). */
	private static final UUID BASE_ATTACK_DAMAGE_UUID = UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF");
	private static final UUID BASE_ATTACK_SPEED_UUID = UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");
	private static final Set<String> EXCLUDED_NAMESPACES = Set.of(FireflySwordMod.MOD_ID, "castorice_scythe");
	private static final ThreadLocal<Boolean> SCANNING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	private static volatile ScanResult cached = null;

	public record ScanResult(
			Item strongestItem,
			ResourceLocation strongestItemId,
			double maxAttack,
			double tier3Attack,
			double tier2Attack,
			double tier1Attack,
			int scannedCount
	) {
	}

	private FireflyWeaponPowerScanner() {
	}

	public static ScanResult getOrScan() {
		ScanResult snap = cached;
		if (snap == null) {
			snap = rescan();
		}
		return snap;
	}

	public static synchronized ScanResult rescan() {
		if (Boolean.TRUE.equals(SCANNING.get())) {
			return cached != null ? cached : fallbackResult();
		}
		SCANNING.set(Boolean.TRUE);
		try {
			Item bestItem = Items.NETHERITE_AXE;
			ResourceLocation bestId = BuiltInRegistries.ITEM.getKey(Items.NETHERITE_AXE);
			double bestAttack = 10.0; // Vanilla Netherite Axe baseline
			int scanned = 0;

			for (Item item : BuiltInRegistries.ITEM) {
				ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
				if (id == null || EXCLUDED_NAMESPACES.contains(id.getNamespace())) {
					continue;
				}
				scanned++;
				double atk = inspectMainhandAttackDamage(item);
				if (Double.isFinite(atk) && atk > bestAttack && atk <= MAX_SANE_ATTACK) {
					bestAttack = atk;
					bestItem = item;
					bestId = id;
				}
			}

			double t3 = roundClean(Math.max(TIER_3_MIN_ATTACK, bestAttack));
			double t2 = roundClean(Math.max(TIER_2_MIN_ATTACK, bestAttack * 0.5));
			double t1 = roundClean(Math.max(TIER_1_MIN_ATTACK, bestAttack * 0.1));

			ScanResult result = new ScanResult(bestItem, bestId, bestAttack, t3, t2, t1, scanned);
			cached = result;

			FireflySwordMod.LOGGER.info(
					"Cross-mod weapon scan complete: scanned {} external items | strongest={} ({} ATK) -> Tier1={} (10%, min {}) | Tier2={} (50%, min {}) | Tier3={} (100%, min {})",
					scanned, bestId, formatDamage(bestAttack),
					formatDamage(t1), formatDamage(TIER_1_MIN_ATTACK),
					formatDamage(t2), formatDamage(TIER_2_MIN_ATTACK),
					formatDamage(t3), formatDamage(TIER_3_MIN_ATTACK)
			);
			return result;
		} finally {
			SCANNING.set(Boolean.FALSE);
		}
	}

	private static double inspectMainhandAttackDamage(Item item) {
		try {
			ItemStack sample = item.getDefaultInstance();
			if (sample == null || sample.isEmpty()) {
				return 0.0;
			}
			final double[] addVal = {0.0};
			final double[] addMulBase = {0.0};
			final double[] mulTotal = {1.0};
			final boolean[] foundAttack = {false};

			sample.getAttributeModifiers(EquipmentSlot.MAINHAND).forEach((attr, mod) -> {
				if (attr == Attributes.ATTACK_DAMAGE) {
					double amt = mod.getAmount();
					if (!Double.isFinite(amt)) {
						return;
					}
					foundAttack[0] = true;
					switch (mod.getOperation()) {
						case ADDITION -> addVal[0] += amt;
						case MULTIPLY_BASE -> addMulBase[0] += amt;
						case MULTIPLY_TOTAL -> mulTotal[0] *= (1.0 + amt);
					}
				}
			});

			if (!foundAttack[0]) {
				return 0.0;
			}
			double total = (BASE_PLAYER_ATTACK + addVal[0]) * (1.0 + addMulBase[0]) * mulTotal[0];
			return (Double.isFinite(total) && total > 0.0) ? total : 0.0;
		} catch (Throwable ignored) {
			return 0.0;
		}
	}

	public static double getTier3Attack() {
		return getOrScan().tier3Attack();
	}

	public static double getTier2Attack() {
		return getOrScan().tier2Attack();
	}

	public static double getTier1Attack() {
		return getOrScan().tier1Attack();
	}

	public static double getTargetAttackForItem(Item item) {
		if (item instanceof FireflyUltimateSwordItem) {
			return getTier3Attack();
		}
		if (item instanceof FireflyResonantSwordItem) {
			return getTier2Attack();
		}
		return getTier1Attack();
	}

	public static double getMinAttackForItem(Item item) {
		if (item instanceof FireflyUltimateSwordItem) {
			return TIER_3_MIN_ATTACK;
		}
		if (item instanceof FireflyResonantSwordItem) {
			return TIER_2_MIN_ATTACK;
		}
		return TIER_1_MIN_ATTACK;
	}

	public static String formatDamage(double value) {
		if (Math.abs(value - Math.rint(value)) < 0.05) {
			return Long.toString(Math.round(value));
		}
		DecimalFormat df = new DecimalFormat("0.#");
		return df.format(value);
	}

	private static double roundClean(double v) {
		return Math.round(v * 10.0) / 10.0;
	}

	private static ScanResult fallbackResult() {
		return new ScanResult(
				Items.NETHERITE_AXE,
				BuiltInRegistries.ITEM.getKey(Items.NETHERITE_AXE),
				10.0, TIER_3_MIN_ATTACK, TIER_2_MIN_ATTACK, TIER_1_MIN_ATTACK, 0
		);
	}

	/**
	 * Dynamically applies the scanned 100% / 50% / 10% Attack Damage to all 3 Firefly Swords
	 * for both actual melee combat damage AND the tooltip "在主手时：X 攻击伤害" readout!
	 */
	@SubscribeEvent
	public static void onItemAttributeModifiers(ItemAttributeModifierEvent event) {
		if (Boolean.TRUE.equals(SCANNING.get())) {
			return;
		}
		Item item = event.getItemStack().getItem();
		if (!(item instanceof FireflySwordItem)) {
			return;
		}
		if (event.getSlotType() != EquipmentSlot.MAINHAND) {
			return;
		}
		double targetTotalAttack = getTargetAttackForItem(item);
		double modifierAmount = targetTotalAttack - BASE_PLAYER_ATTACK;
		// Forge 1.20.1 event has no replaceModifier(Attribute, modifier, EquipmentSlotGroup).
		// Remove the vanilla main-hand attack damage modifiers and add our dynamic value instead.
		event.removeAttribute(Attributes.ATTACK_DAMAGE);
		event.addModifier(Attributes.ATTACK_DAMAGE,
				new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", modifierAmount, AttributeModifier.Operation.ADDITION));
		// The NeoForge 1.21.1 registration supplied these attack speeds through Item.Properties.attributes(...).
		// Forge 1.20.1 has no such property, so apply the same per-tier speeds through the attribute event.
		double attackSpeed = item instanceof FireflyUltimateSwordItem ? -1.9D
				: item instanceof FireflyResonantSwordItem ? -2.1D : -2.2D;
		event.removeAttribute(Attributes.ATTACK_SPEED);
		event.addModifier(Attributes.ATTACK_SPEED,
				new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", attackSpeed, AttributeModifier.Operation.ADDITION));
	}

	/**
	 * Refreshes the cross-mod scan once a server/world starts so datapack-configured mods are also captured.
	 */
	@SubscribeEvent
	public static void onServerStarted(ServerStartedEvent event) {
		rescan();
	}
}
