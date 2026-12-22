package com.mikutwinblades.client.accessory;

import com.mikutwinblades.accessory.MikuAccessoryInventory;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.registry.ModAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client cache of synced special accessory visual states (Miku Twin-Tails active, weapon tier, weapon form,
 * and whether left/right floating head-origin blades/leeks are currently airborne hunting monsters)
 * plus a nested per-render-call stack so Vanilla PlayerModel layers & YSM 2.6.5 fallback NEVER clash!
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
        VisualState st = STATES.get(player.getId());
        if (st != null && st.twinTailsActive()) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            MikuAccessoryInventory inv = player.getData(ModAttachments.ACCESSORY_INVENTORY);
            return inv.hasMikuWeaponEquipped();
        }
        return false;
    }

    public static int getTwinTailsTier(Player player) {
        if (player == null) return 0;
        VisualState st = STATES.get(player.getId());
        if (st != null && st.twinTailsActive()) {
            return st.tier();
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            return player.getData(ModAttachments.ACCESSORY_INVENTORY).getHighestMikuTier();
        }
        return 0;
    }

    public static int getAccessoryWeaponForm(Player player) {
        if (player == null) return MikuTwinBladesItem.FORM_TANGDAO;
        VisualState st = STATES.get(player.getId());
        if (st != null && st.twinTailsActive()) {
            return st.weaponForm();
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            return player.getData(ModAttachments.ACCESSORY_INVENTORY).getEquippedMikuForm();
        }
        return MikuTwinBladesItem.FORM_TANGDAO;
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
