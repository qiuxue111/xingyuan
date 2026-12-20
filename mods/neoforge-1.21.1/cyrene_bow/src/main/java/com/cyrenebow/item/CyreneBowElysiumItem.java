package com.cyrenebow.item;

/**
 * Tier 2: Cyrene's Bow - Elysium in Bloom (昔涟之弓 · 盛放的乐土)
 * Visuals: Luminous Translucent Crystal Wing Skin (Ref Images 2 & 4).
 */
public class CyreneBowElysiumItem extends CyreneBowOriginItem {
    public CyreneBowElysiumItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getTier() {
        return 2;
    }

    @Override
    public boolean isSkinAppearance() {
        return true;
    }

    @Override
    public int getFullDrawTicks() {
        return 10;
    }

    @Override
    public int getUltimateDrawTicks() {
        return 16;
    }
}
