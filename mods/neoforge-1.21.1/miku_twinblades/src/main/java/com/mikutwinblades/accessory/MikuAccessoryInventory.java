package com.mikutwinblades.accessory;

import com.mikutwinblades.item.MikuTwinBladesItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * Dynamic Auto-Expanding Special Accessory Inventory (自动检测、装一个加一个):
 * - Starts with 1 visible special slot; equipping an item automatically reveals another empty slot right beside it!
 * - Scales smoothly from 1 up to 12 slots, compacting cleanly when closed.
 * - Equipping ANY Miku Twin Blades (Stage 1 / 2 / 3) activates the glowing cyan-white Miku Twin-Tails on the player's head!
 */
public class MikuAccessoryInventory implements Container, INBTSerializable<CompoundTag> {
    public static final int MAX_SLOTS = 12;

    private final NonNullList<ItemStack> items = NonNullList.withSize(MAX_SLOTS, ItemStack.EMPTY);
    private Runnable changeListener = null;

    public void setChangeListener(Runnable listener) {
        this.changeListener = listener;
    }

    public static boolean isAcceptedSpecialItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        // Accept any Miku Twin Blades (all 3 stages) and any single-stack special weapon/equipment so dynamic slot growth works freely!
        return stack.getItem() instanceof MikuTwinBladesItem || stack.getMaxStackSize() == 1;
    }

    public int getFilledCount() {
        int count = 0;
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (!items.get(i).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Auto-expanding slot count ("装一个加一个"):
     * Always provides at least 1 trailing empty slot beyond the highest filled index (minimum 1, maximum 12),
     * without shifting slots out from under the cursor mid-swap!
     */
    public int getVisibleSlotCount() {
        int highestFilled = -1;
        int filled = 0;
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (!items.get(i).isEmpty()) {
                highestFilled = i;
                filled++;
            }
        }
        return Math.min(MAX_SLOTS, Math.max(highestFilled + 2, filled + 1));
    }

    /** Packs any interior gaps neatly to the front when the accessory menu closes. */
    public void compactGaps() {
        int write = 0;
        for (int read = 0; read < MAX_SLOTS; read++) {
            ItemStack s = items.get(read);
            if (!s.isEmpty()) {
                if (write != read) {
                    items.set(write, s);
                    items.set(read, ItemStack.EMPTY);
                }
                write++;
            }
        }
    }

    public boolean hasMikuWeaponEquipped() {
        return getHighestMikuTier() > 0;
    }

    public int getHighestMikuTier() {
        int best = 0;
        for (int i = 0; i < MAX_SLOTS; i++) {
            int t = MikuTwinBladesItem.getTierOf(items.get(i));
            if (t > best) {
                best = t;
            }
        }
        return best;
    }

    /** Returns the weapon form (0 = Tang-Dao, 1 = Twin Leeks) of the highest-tier Miku weapon equipped in accessory slots. */
    public int getEquippedMikuForm() {
        int bestTier = 0;
        int form = MikuTwinBladesItem.FORM_TANGDAO;
        for (int i = 0; i < MAX_SLOTS; i++) {
            ItemStack st = items.get(i);
            int t = MikuTwinBladesItem.getTierOf(st);
            if (t > bestTier) {
                bestTier = t;
                form = MikuTwinBladesItem.getWeaponForm(st);
            }
        }
        return form;
    }

    /** Toggles weapon form on all equipped Miku Twin Blades inside accessory slots; returns new form or -1 if none equipped. */
    public int toggleEquippedMikuForm() {
        if (!hasMikuWeaponEquipped()) {
            return -1;
        }
        int nextForm = (getEquippedMikuForm() == MikuTwinBladesItem.FORM_TWIN_LEEKS)
                ? MikuTwinBladesItem.FORM_TANGDAO
                : MikuTwinBladesItem.FORM_TWIN_LEEKS;
        for (int i = 0; i < MAX_SLOTS; i++) {
            ItemStack st = items.get(i);
            if (st.getItem() instanceof MikuTwinBladesItem) {
                MikuTwinBladesItem.setWeaponForm(st, nextForm);
            }
        }
        setChanged();
        return nextForm;
    }

    @Override
    public int getContainerSize() {
        return MAX_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return (slot >= 0 && slot < MAX_SLOTS) ? items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= MAX_SLOTS) return;
        items.set(slot, stack);
        if (!stack.isEmpty() && stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot >= 0 && slot < getVisibleSlotCount() && isAcceptedSpecialItem(stack);
    }

    @Override
    public void setChanged() {
        if (changeListener != null) {
            changeListener.run();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return player != null && player.isAlive();
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        ContainerHelper.saveAllItems(tag, items, provider);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
        items.clear();
        ContainerHelper.loadAllItems(nbt, items, provider);
        compactGaps();
    }
}
