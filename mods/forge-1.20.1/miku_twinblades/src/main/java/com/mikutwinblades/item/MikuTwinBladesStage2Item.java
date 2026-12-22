package com.mikutwinblades.item;

/**
 * Stage 2: Miku Twin Tang-Dao · 01 Resonant Concerto (二阶段 · 苍律双刃 · 01 绝响协奏).
 * - Left-Click: Enhanced alternating dual-blade melee slash combo
 * - Right-Click: Homing Boomerang Throws -> Hold (>=0.45s) & Release to converge both blades and fire Miku Leek-Teal/White Wave Beam!
 * - Left + Right Click: Unfold Sound Domain (音之领域) — jumps music to singing start & rains glowing 3D lyrics onto enemies!
 */
public class MikuTwinBladesStage2Item extends MikuTwinBladesItem {
    public MikuTwinBladesStage2Item(Properties properties) {
        super(properties);
    }

    @Override
    public int getTier() {
        return 2;
    }
}
