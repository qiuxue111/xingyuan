package com.castoricescythe.core;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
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
 * Cross-mod weapon attack power detector for Castorice's Scythe v2.0.0.
 * Mutually excludes BOTH castorice_scythe and firefly_sword so neither mod inflates the other:
 * - Tier 1 (哀悼之镰):         max(10,  10% of strongest external weapon)
 * - Tier 2 (死龙·玻吕刻斯):    max(50,  50% of strongest external weapon)
 * - Tier 3 (遗世冥域):         max(100, 100% of strongest external weapon)
 */
public final class CastoricePowerScanner {
    public static final double TIER_3_MIN_ATTACK = 100.0;
    public static final double TIER_2_MIN_ATTACK = 50.0;
    public static final double TIER_1_MIN_ATTACK = 10.0;

    private static final double BASE_PLAYER_ATTACK = 1.0;
    private static final double MAX_SANE_ATTACK = 1_000_000_000.0;
    /** Vanilla 1.20.1 main-hand attack damage / speed modifier UUIDs (Item.BASE_ATTACK_*_UUID is protected). */
    private static final UUID BASE_ATTACK_DAMAGE_UUID = UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF");
    private static final UUID BASE_ATTACK_SPEED_UUID = UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");
    private static final Set<String> EXCLUDED_NAMESPACES = Set.of(CastoriceScytheMod.MOD_ID, "firefly_sword");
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

    private CastoricePowerScanner() {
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
            double bestAttack = 10.0;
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

            CastoriceScytheMod.LOGGER.info(
                    "Castorice cross-mod scan: scanned {} external items | strongest={} ({} ATK) -> T1={} (min {}) | T2={} (min {}) | T3={} (min {})",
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

            // Forge 1.20.1: ItemStack#getAttributeModifiers returns the live main-hand modifier map.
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
        if (item instanceof CastoriceThanatosScytheItem) {
            return getTier3Attack();
        }
        if (item instanceof CastoricePolluxScytheItem) {
            return getTier2Attack();
        }
        return getTier1Attack();
    }

    public static double getMinAttackForItem(Item item) {
        if (item instanceof CastoriceThanatosScytheItem) {
            return TIER_3_MIN_ATTACK;
        }
        if (item instanceof CastoricePolluxScytheItem) {
            return TIER_2_MIN_ATTACK;
        }
        return TIER_1_MIN_ATTACK;
    }

    public static String formatDamage(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.05) {
            return Long.toString(Math.round(value));
        }
        return new DecimalFormat("0.#").format(value);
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

    @SubscribeEvent
    public static void onItemAttributeModifiers(ItemAttributeModifierEvent event) {
        if (Boolean.TRUE.equals(SCANNING.get())) {
            return;
        }
        Item item = event.getItemStack().getItem();
        if (!(item instanceof CastoriceScytheItem)) {
            return;
        }
        if (event.getSlotType() != EquipmentSlot.MAINHAND) {
            return;
        }
        double targetTotalAttack = getTargetAttackForItem(item);
        double modifierAmount = targetTotalAttack - BASE_PLAYER_ATTACK;
        // Forge 1.20.1's ItemAttributeModifierEvent has no replaceModifier(Attribute, modifier, EquipmentSlotGroup).
        // Remove the vanilla main-hand attack damage modifiers and add our dynamic value instead.
        event.removeAttribute(Attributes.ATTACK_DAMAGE);
        event.addModifier(Attributes.ATTACK_DAMAGE,
                new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", modifierAmount, AttributeModifier.Operation.ADDITION));
        // NeoForge 1.21.1 supplied these attack speeds via Item.Properties#attributes(...).
        // Forge 1.20.1 has no such property, so apply the original per-tier speeds through the attribute event.
        double attackSpeed = item instanceof CastoriceThanatosScytheItem ? -2.0D
                : item instanceof CastoricePolluxScytheItem ? -2.2D : -2.4D;
        event.removeAttribute(Attributes.ATTACK_SPEED);
        event.addModifier(Attributes.ATTACK_SPEED,
                new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", attackSpeed, AttributeModifier.Operation.ADDITION));
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        rescan();
    }
}
