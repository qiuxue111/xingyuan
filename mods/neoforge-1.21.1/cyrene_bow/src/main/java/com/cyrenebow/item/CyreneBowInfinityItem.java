package com.cyrenebow.item;

/**
 * Tier 3: Cyrene's Bow - Astral Custom "Oath of Infinity" (昔涟 · 星旅定制「『∞』的誓约」)
 * Visuals: Full Awakened Crystal Wing Skin + Golden Starburst Charge & Ultimate Arrow (Ref Images 2, 3, 4).
 */
public class CyreneBowInfinityItem extends CyreneBowElysiumItem {
    public CyreneBowInfinityItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getTier() {
        return 3;
    }

    @Override
    public int getFullDrawTicks() {
        return 8;
    }

    @Override
    public int getUltimateDrawTicks() {
        return 14;
    }
}
