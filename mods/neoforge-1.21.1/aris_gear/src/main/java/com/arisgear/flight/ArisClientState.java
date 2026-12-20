package com.arisgear.flight;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe client-side mirror of each visible player's Aris Gear flight & visual mode state.
 */
public final class ArisClientState {
    public record PlayerVisualState(
            int energyTicks,
            int maxTicks,
            boolean flying,
            boolean fullSet,
            boolean arisAvatarMode,
            boolean steveBootsVisible
    ) {
        public static final PlayerVisualState DEFAULT = new PlayerVisualState(0, 0, false, false, false, true);

        public float energyRatio() {
            return maxTicks > 0 ? Math.max(0.0F, Math.min(1.0F, (float) energyTicks / (float) maxTicks)) : 0.0F;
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
