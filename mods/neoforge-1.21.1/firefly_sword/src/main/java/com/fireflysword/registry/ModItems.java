package com.fireflysword.registry;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.item.FireflyResonantSwordItem;
import com.fireflysword.item.FireflySwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers both Firefly Sword tiers permanently so removing SlashBlade NEVER deletes
 * player items or breaks worlds:
 * - FIREFLY_SWORD: Base luminous frosted energy sword
 * - FIREFLY_SWORD_RESONANT: Upgraded SlashBlade-adapted sword (uses genuine SlashBlade entities when
 *   SlashBlade is installed, and falls back smoothly to native Firefly energy beams when removed!)
 */
public final class ModItems {
	public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(FireflySwordMod.MOD_ID);

	public static final DeferredItem<FireflySwordItem> FIREFLY_SWORD = ITEMS.register(
			"firefly_sword",
			() -> new FireflySwordItem(
					Tiers.NETHERITE,
					new Item.Properties()
							.attributes(SwordItem.createAttributes(Tiers.NETHERITE, 5, -2.2F))
							.rarity(Rarity.EPIC)
							.fireResistant()
			)
	);

	public static final DeferredItem<FireflyResonantSwordItem> FIREFLY_SWORD_RESONANT = ITEMS.register(
			"firefly_sword_resonant",
			() -> new FireflyResonantSwordItem(
					Tiers.NETHERITE,
					new Item.Properties()
							.attributes(SwordItem.createAttributes(Tiers.NETHERITE, 45, -2.1F))
							.rarity(Rarity.EPIC)
							.fireResistant()
			)
	);

	public static final DeferredItem<FireflyUltimateSwordItem> FIREFLY_SWORD_ULTIMATE = ITEMS.register(
			"firefly_sword_ultimate",
			() -> new FireflyUltimateSwordItem(
					Tiers.NETHERITE,
					new Item.Properties()
							.durability(9999)
							.attributes(SwordItem.createAttributes(Tiers.NETHERITE, 95, -1.9F))
							.rarity(Rarity.EPIC)
							.fireResistant()
			)
	);

	private ModItems() {
	}
}
