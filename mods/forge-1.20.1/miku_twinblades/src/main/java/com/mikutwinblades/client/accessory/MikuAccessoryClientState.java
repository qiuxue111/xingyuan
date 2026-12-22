package com.mikutwinblades.client.accessory;

import com.mikutwinblades.accessory.MikuEquippedSlotResolver;
import com.mikutwinblades.accessory.MikuEquippedSlotResolver.EquippedInfo;
import com.mikutwinblades.item.MikuTwinBladesItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client cache of synced accessory visual states (Miku Twin-Tails active, weapon tier, weapon form,
 * and whether left/right floating head-origin blades/leeks are currently airborne hunting monsters)
 * plus a nested per-render-call stack so Vanilla PlayerModel layers & YSM 2.6.5 fallback NEVER clash!
 *
 * Reads live Curios / Accessories / Vanilla Helmet slots directly for the local player so Inventory
 * paperdoll previews react immediately on the same frame!
 */
public final class MikuAccessoryClientState {
    public record VisualState(
            boolean twinTailsActive, int tier, int weaponForm,
            boolean rightFloatAirborne, boolean leftFloatAirborne
    ) {
    }

    private static final Map<Integer, VisualState> STATES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Deque<Boolean>> RENDER_CALL_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private MikuAccessoryClientState() {
    }

    public static void pushRenderCall() {
        RENDER_CALL_STACK.get().push(Boolean.FALSE);
    }

    public static void markCurrentCallRenderedByLayer() {
        Deque<Boolean> st = RENDER_CALL_STACK.get();
        if (!st.isEmpty()) {
            st.pop();
            st.push(Boolean.TRUE);
        }
    }

    public static boolean popRenderCall() {
        Deque<Boolean> st = RENDER_CALL_STACK.get();
        return !st.isEmpty() && Boolean.TRUE.equals(st.pop());
    }

    public static void applySync(
            int playerId, boolean twinTailsActive, int tier, int weaponForm,
            boolean rightFloatAirborne, boolean leftFloatAirborne
    ) {
        if (!twinTailsActive) {
            STATES.remove(playerId);
        } else {
            STATES.put(playerId, new VisualState(true, Math.max(1, tier), weaponForm, rightFloatAirborne, leftFloatAirborne));
        }
    }

    public static boolean hasTwinTails(Player player) {
        if (player == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            EquippedInfo local = MikuEquippedSlotResolver.inspect(player);
            if (local.active()) {
                return true;
            }
        }
        VisualState st = STATES.get(player.getId());
        return st != null && st.twinTailsActive();
    }

    public static int getTwinTailsTier(Player player) {
        if (player == null) return 0;
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            EquippedInfo local = MikuEquippedSlotResolver.inspect(player);
            if (local.active()) {
                return local.highestTier();
            }
        }
        VisualState st = STATES.get(player.getId());
        return (st != null && st.twinTailsActive()) ? st.tier() : 0;
    }

    public static int getAccessoryWeaponForm(Player player) {
        if (player == null) return MikuTwinBladesItem.FORM_TANGDAO;
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            EquippedInfo local = MikuEquippedSlotResolver.inspect(player);
            if (local.active()) {
                return local.weaponForm();
            }
        }
        VisualState st = STATES.get(player.getId());
        return (st != null && st.twinTailsActive()) ? st.weaponForm() : MikuTwinBladesItem.FORM_TANGDAO;
    }

    public static boolean isFloatBladeAirborne(Player player, boolean isLeft) {
        if (player == null) return false;
        VisualState st = STATES.get(player.getId());
        if (st == null || !st.twinTailsActive()) {
            return false;
        }
        return isLeft ? st.leftFloatAirborne() : st.rightFloatAirborne();
    }

    public static void clearAll() {
        STATES.clear();
        RENDER_CALL_STACK.get().clear();
    }
}
