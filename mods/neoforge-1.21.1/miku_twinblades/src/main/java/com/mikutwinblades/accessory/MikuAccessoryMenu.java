package com.mikutwinblades.accessory;

import com.mikutwinblades.registry.ModAttachments;
import com.mikutwinblades.registry.ModMenus;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Server-synced menu hosting up to 12 dynamically activating special accessory slots ("装一个加一个")
 * laid out cleanly in a 4x3 grid beside a live 3D player model preview + player inventory below!
 */
public class MikuAccessoryMenu extends AbstractContainerMenu {
    public static final int ACCESSORY_GRID_X = 88;
    public static final int ACCESSORY_GRID_Y = 22;
    public static final int ACCESSORY_COLS = 4;

    private final MikuAccessoryInventory accessoryInv;
    private final Player owner;

    public MikuAccessoryMenu(int containerId, Inventory playerInv) {
        this(containerId, playerInv, playerInv.player.getData(ModAttachments.ACCESSORY_INVENTORY));
    }

    public MikuAccessoryMenu(int containerId, Inventory playerInv, MikuAccessoryInventory accessoryInv) {
        super(ModMenus.ACCESSORY_MENU.get(), containerId);
        this.accessoryInv = accessoryInv;
        this.owner = playerInv.player;

        if (owner instanceof ServerPlayer sp) {
            accessoryInv.setChangeListener(() -> MikuAccessorySyncHandler.broadcastPlayerVisuals(sp));
        }

        // Dynamic Special Accessory Slots (0..11) — only active for index < accessoryInv.getVisibleSlotCount()!
        for (int i = 0; i < MikuAccessoryInventory.MAX_SLOTS; i++) {
            int col = i % ACCESSORY_COLS;
            int row = i / ACCESSORY_COLS;
            int sx = ACCESSORY_GRID_X + col * 20;
            int sy = ACCESSORY_GRID_Y + row * 20;
            this.addSlot(new DynamicAccessorySlot(accessoryInv, i, sx, sy));
        }

        // Player main inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 94 + row * 18));
            }
        }
        // Player hotbar (1x9)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, 152));
        }
    }

    public MikuAccessoryInventory getAccessoryInventory() {
        return accessoryInv;
    }

    public int getVisibleSlotCount() {
        return accessoryInv.getVisibleSlotCount();
    }

    public int getFilledCount() {
        return accessoryInv.getFilledCount();
    }

    public boolean hasTwinTailsActive() {
        return accessoryInv.hasMikuWeaponEquipped();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        result = stack.copy();

        int accCount = MikuAccessoryInventory.MAX_SLOTS;
        if (index < accCount) {
            // Shift-click from Accessory Slot -> Player Inventory
            if (!this.moveItemStackTo(stack, accCount, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // Shift-click from Player Inventory -> First empty active Accessory Slot (auto-expanding!)
            if (!MikuAccessoryInventory.isAcceptedSpecialItem(stack)) {
                return ItemStack.EMPTY;
            }
            int limit = accessoryInv.getVisibleSlotCount();
            if (!this.moveItemStackTo(stack, 0, limit, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == result.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return result;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        accessoryInv.compactGaps();
        if (player instanceof ServerPlayer sp) {
            accessoryInv.setChangeListener(null);
            MikuAccessorySyncHandler.broadcastPlayerVisuals(sp);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return accessoryInv.stillValid(player);
    }

    private static final class DynamicAccessorySlot extends Slot {
        private final MikuAccessoryInventory inv;
        private final int idx;

        DynamicAccessorySlot(MikuAccessoryInventory inv, int idx, int x, int y) {
            super(inv, idx, x, y);
            this.inv = inv;
            this.idx = idx;
        }

        @Override
        public boolean isActive() {
            return idx < inv.getVisibleSlotCount();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isActive() && inv.canPlaceItem(idx, stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
