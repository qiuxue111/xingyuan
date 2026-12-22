package com.arisgear.flight;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe client-side mirror of each visible player's Aris Gear flight, thrust stage, exact target speed,
 * acceleration timer, and floating thruster state.
 */
public final class ArisClientState {
    public record PlayerVisualState(
            int energyTicks,
            int maxTicks,
            boolean flying,
            boolean fullSet,
            boolean steveBootsVisible,
            boolean ysmMorphed,
            int speedStage,       // 0 = idle/ground, 1 = Stage I (0-11s), 2 = Stage II (11-16s, 30m/s), 3 = Stage III (16-20s, 100m/s), 4 = Overdrive (20s+, 200m/s)
            int boostPct,         // 0..100 smooth progressive acceleration charge (0.25 per stage)
            int targetSpeedDeci,  // exact server-authoritative target speed in 0.1 m/s (e.g. 300 = 30.0 m/s, 2000 = 200.0 m/s)
            int accelTicks        // active flight acceleration ticks (220 = 11s, 320 = 16s, 400 = 20s)
    ) {
        public static final PlayerVisualState DEFAULT = new PlayerVisualState(0, 0, false, false, true, false, 0, 0, 120, 0);

        public float energyRatio() {
            return maxTicks > 0 ? Math.max(0.0F, Math.min(1.0F, (float) energyTicks / (float) maxTicks)) : 0.0F;
        }

        public float boostRatio() {
            return Math.max(0.0F, Math.min(1.0F, boostPct / 100.0F));
        }

        public float targetSpeedMs() {
            return targetSpeedDeci * 0.1F;
        }
    }

    private static final Map<Integer, PlayerVisualState> STATES = new ConcurrentHashMap<>();

    private ArisClientState() {
    }

    public static void update(int entityId, PlayerVisualState state) {
        STATES.put(entityId, state);
    }

    public static PlayerVisualState get(int entityId) {
        return STATES.getOrDefault(entityId, PlayerVisualState.DEFAULT);
    }

    public static void clear() {
        STATES.clear();
    }
}
