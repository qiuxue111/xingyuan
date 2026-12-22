package com.fireflysword.registry;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.item.FireflyResonantSwordItem;
import com.fireflysword.item.FireflySwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

/**
 * Registers both Firefly Sword tiers permanently so removing SlashBlade NEVER deletes
 * player items or breaks worlds:
 * - FIREFLY_SWORD: Base luminous frosted energy sword
 * - FIREFLY_SWORD_RESONANT: Upgraded SlashBlade-adapted sword (uses genuine SlashBlade entities when
 *   SlashBlade is installed, and falls back smoothly to native Firefly energy beams when removed!)
 */
public final class ModItems {
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, FireflySwordMod.MOD_ID);

	public static final RegistryObject<FireflySwordItem> FIREFLY_SWORD = ITEMS.register(
			"firefly_sword",
			() -> new FireflySwordItem(
					Tiers.NETHERITE,
					new Item.Properties()
							.rarity(Rarity.EPIC)
							.fireResistant()
			)
	);

	public static final RegistryObject<FireflyResonantSwordItem> FIREFLY_SWORD_RESONANT = ITEMS.register(
			"firefly_sword_resonant",
			() -> new FireflyResonantSwordItem(
					Tiers.NETHERITE,
					new Item.Properties()
							.rarity(Rarity.EPIC)
							.fireResistant()
			)
	);

	public static final RegistryObject<FireflyUltimateSwordItem> FIREFLY_SWORD_ULTIMATE = ITEMS.register(
			"firefly_sword_ultimate",
			() -> new FireflyUltimateSwordItem(
					Tiers.NETHERITE,
					new Item.Properties()
							.durability(9999)
							.rarity(Rarity.EPIC)
							.fireResistant()
			)
	);

	private ModItems() {
	}
}
