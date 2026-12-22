package com.cyrenebow.core;

import com.cyrenebow.CyreneBowMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.server.ServerStartedEvent;

import java.text.DecimalFormat;
import java.util.Set;

/**
 * Cross-mod weapon damage scaler for Cyrene's Bow (mutually excluding sibling arsenal mods so they never inflate each other):
 * - Tier 1 (往昔的起点):       max(12,  15% of strongest external weapon)
 * - Tier 2 (盛放的乐土):       max(48,  55% of strongest external weapon)
 * - Tier 3 (『∞』的誓约):      max(100, 100% of strongest external weapon)
 */
public final class CyrenePowerScanner {
    public static final double TIER_1_MIN = 12.0;
    public static final double TIER_2_MIN = 48.0;
    public static final double TIER_3_MIN = 100.0;

    private static final double BASE_PLAYER_ATTACK = 1.0;
    private static final double MAX_SANE_ATTACK = 1_000_000_000.0;
    private static final Set<String> EXCLUDED_NAMESPACES = Set.of(
            CyreneBowMod.MOD_ID, "castorice_scythe", "firefly_sword", "modao_qianren"
    );
    private static final ThreadLocal<Boolean> SCANNING = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static volatile ScanResult cached = null;

    public record ScanResult(
            Item strongestItem,
            ResourceLocation strongestItemId,
            double maxAttack,
            double tier1Damage,
            double tier2Damage,
            double tier3Damage,
            int scannedCount
    ) {
    }

    private CyrenePowerScanner() {
    }

    public static ScanResult getOrScan() {
        ScanResult snap = cached;
        return snap != null ? snap : rescan();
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
                double atk = inspectMainhandAttack(item);
                if (Double.isFinite(atk) && atk > bestAttack && atk <= MAX_SANE_ATTACK) {
                    bestAttack = atk;
                    bestItem = item;
                    bestId = id;
                }
            }

            double t1 = roundClean(Math.max(TIER_1_MIN, bestAttack * 0.15));
            double t2 = roundClean(Math.max(TIER_2_MIN, bestAttack * 0.55));
            double t3 = roundClean(Math.max(TIER_3_MIN, bestAttack));

            ScanResult res = new ScanResult(bestItem, bestId, bestAttack, t1, t2, t3, scanned);
            cached = res;
            return res;
        } finally {
            SCANNING.set(Boolean.FALSE);
        }
    }

    private static double inspectMainhandAttack(Item item) {
        try {
            ItemStack sample = item.getDefaultInstance();
            if (sample == null || sample.isEmpty()) {
                return 0.0;
            }
            final double[] add = {0.0};
            final double[] mulBase = {0.0};
            final double[] mulTotal = {1.0};
            final boolean[] found = {false};
            sample.getAttributeModifiers(EquipmentSlot.MAINHAND).forEach((attr, mod) -> {
                if (!Attributes.ATTACK_DAMAGE.equals(attr)) {
                    return;
                }
                found[0] = true;
                double amt = mod.getAmount();
                if (!Double.isFinite(amt)) return;
                if (mod.getOperation() == AttributeModifier.Operation.ADDITION) {
                    add[0] += amt;
                } else if (mod.getOperation() == AttributeModifier.Operation.MULTIPLY_BASE) {
                    mulBase[0] += amt;
                } else if (mod.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL) {
                    mulTotal[0] *= (1.0 + amt);
                }
            });
            if (!found[0]) return 0.0;
            double total = (BASE_PLAYER_ATTACK + add[0]) * (1.0 + mulBase[0]) * mulTotal[0];
            return Math.max(0.0, total);
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    private static ScanResult fallbackResult() {
        return new ScanResult(Items.NETHERITE_AXE, BuiltInRegistries.ITEM.getKey(Items.NETHERITE_AXE),
                10.0, TIER_1_MIN, TIER_2_MIN, TIER_3_MIN, 0);
    }

    private static double roundClean(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    public static String formatDamage(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05) {
            return Long.toString(Math.round(v));
        }
        return new DecimalFormat("0.#").format(v);
    }

    public static double getTierDamage(int tier) {
        ScanResult r = getOrScan();
        return switch (tier) {
            case 3 -> r.tier3Damage();
            case 2 -> r.tier2Damage();
            default -> r.tier1Damage();
        };
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        rescan();
    }
}
