package com.mikutwinblades.item;

/**
 * Stage 3: Miku Twin Tang-Dao · 01 Resonant Concerto (三阶段 · 苍律双刃 · 01 绝响协奏).
 * - Left-Click: Ultimate alternating dual-blade melee slash combo
 * - Right-Click: Homing Boomerang Throws -> Hold (>=0.45s) & Release to cross both blades & fire Enhanced Miku Wave Beam!
 * - Left + Right Click (Stage 3 Exclusive!): Unfold Sound Domain (音之领域) — jumps music to singing start & rains 3D lyrics at exact LRC cadence!
 */
public class MikuTwinBladesStage3Item extends MikuTwinBladesStage2Item {
    public MikuTwinBladesStage3Item(Properties properties) {
        super(properties);
    }

    @Override
    public int getTier() {
        return 3;
    }
}
