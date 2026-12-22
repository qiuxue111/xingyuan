package com.mikutwinblades.client.accessory;

import com.mikutwinblades.accessory.MikuAccessoryInventory;
import com.mikutwinblades.accessory.MikuAccessoryMenu;
import com.mikutwinblades.network.ToggleWeaponFormPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Sleek futuristic frosted-dark-glass & Miku leek-teal GUI for the Dynamic Auto-Expanding Special Accessory Slots:
 * - Left: Interactive 3D player model preview (shows flowing Miku Twin-Tails live the instant you equip the weapon!)
 * - Right: Auto-expanding 4x3 special accessory grid ("装一个加一个": starts with 1 slot, auto-grows to 12!)
 * - Bottom: Full player inventory & hotbar with Shift-Click quick equip/unequip!
 */
public class MikuAccessoryScreen extends AbstractContainerScreen<MikuAccessoryMenu> {
    private float lastMouseX;
    private float lastMouseY;

    public MikuAccessoryScreen(MikuAccessoryMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 176;
        this.imageHeight = 176;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 84;
    }

    @Override
    protected void init() {
        super.init();
        // Compact touch-friendly '大葱拟态' toggle button in the top-right title bar!
        this.addRenderableWidget(Button.builder(
                        Component.translatable("button.miku_twinblades.toggle_leek"),
                        b -> PacketDistributor.sendToServer(new ToggleWeaponFormPayload(true)))
                .bounds(this.leftPos + 124, this.topPos + 2, 48, 13)
                .build());
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        super.render(gfx, mouseX, mouseY, partialTick);
        this.renderTooltip(gfx, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        int w = this.imageWidth;
        int h = this.imageHeight;

        float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0036F);
        int borderCol = blendColor(0xFF39C5BB, 0xFF90FFF6, wave);

        // Main dark frosted glass panel
        gfx.fill(x, y, x + w, y + h, 0xEE0B171E);
        drawBorder(gfx, x, y, w, h, borderCol);
        gfx.fill(x + 1, y + 1, x + w - 1, y + 16, 0xAA102A34);

        // Left: 3D Player Model Preview Chamber
        int px1 = x + 8, py1 = y + 19, px2 = x + 76, py2 = y + 81;
        gfx.fill(px1, py1, px2, py2, 0xCC061015);
        drawBorder(gfx, px1, py1, px2 - px1, py2 - py1, 0xCC35B8B0);

        if (this.minecraft != null && this.minecraft.player != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    gfx, px1 + 2, py1 + 2, px2 - 2, py2 - 2,
                    26, 0.0625F, this.lastMouseX, this.lastMouseY, this.minecraft.player
            );
        }

        // Right: Auto-expanding Special Accessory Slot Panel
        int ax = x + 82, ay = y + 19, aw = 86, ah = 62;
        gfx.fill(ax, ay, ax + aw, ay + ah, 0x99081319);
        drawBorder(gfx, ax, ay, aw, ah, 0xAA2F9F98);

        int visibleSlots = this.menu.getVisibleSlotCount();
        int filledSlots = this.menu.getFilledCount();

        for (int i = 0; i < visibleSlots; i++) {
            int col = i % MikuAccessoryMenu.ACCESSORY_COLS;
            int row = i / MikuAccessoryMenu.ACCESSORY_COLS;
            int sx = x + MikuAccessoryMenu.ACCESSORY_GRID_X + col * 20 - 1;
            int sy = y + MikuAccessoryMenu.ACCESSORY_GRID_Y + row * 20 - 1;

            boolean isEmpty = this.menu.getAccessoryInventory().getItem(i).isEmpty();
            boolean isNewestSlot = isEmpty && (i == visibleSlots - 1);
            int slotBg = isEmpty ? 0xCC0B1D24 : 0xDD11333B;
            int slotBorder = isNewestSlot
                    ? blendColor(0xCC39C5BB, 0xFFFFFFFF, wave)
                    : (isEmpty ? 0xAA3A9A96 : 0xEE72FFF2);

            gfx.fill(sx, sy, sx + 18, sy + 18, slotBg);
            drawBorder(gfx, sx, sy, 18, 18, slotBorder);

            if (isNewestSlot) {
                // Crisp '+' indicator showing auto-expanding slot!
                int plusCol = blendColor(0x995CF2E6, 0xEEFFFFFF, wave);
                gfx.fill(sx + 8, sy + 5, sx + 10, sy + 13, plusCol);
                gfx.fill(sx + 5, sy + 8, sx + 13, sy + 10, plusCol);
            }
        }

        // Subtle status caption beneath accessory grid
        String cap = this.menu.hasTwinTailsActive()
                ? String.format("✦ 双马尾激活 (%d/%d)", filledSlots, MikuAccessoryInventory.MAX_SLOTS)
                : String.format("装入+1格 (%d/%d)", visibleSlots, MikuAccessoryInventory.MAX_SLOTS);
        int capCol = this.menu.hasTwinTailsActive() ? 0xFF78FFF4 : 0xFFA4CDD0;
        gfx.drawString(this.font, cap, ax + 3, ay + ah - 10, capCol, false);

        // Player Inventory (3x9) & Hotbar (1x9) slot frames
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawVanillaStyleSlot(gfx, x + 7 + col * 18, y + 93 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawVanillaStyleSlot(gfx, x + 7 + col * 18, y + 151);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        gfx.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFE6FFFD, false);
        gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF9AC8CA, false);
    }

    private static void drawVanillaStyleSlot(GuiGraphics gfx, int x, int y) {
        gfx.fill(x, y, x + 18, y + 18, 0xBB0C1A21);
        gfx.fill(x, y, x + 18, y + 1, 0x8820464E);
        gfx.fill(x, y, x + 1, y + 18, 0x8820464E);
        gfx.fill(x, y + 17, x + 18, y + 18, 0x88427D84);
        gfx.fill(x + 17, y, x + 18, y + 18, 0x88427D84);
    }

    private static void drawBorder(GuiGraphics gfx, int x, int y, int w, int h, int col) {
        gfx.fill(x, y, x + w, y + 1, col);
        gfx.fill(x, y + h - 1, x + w, y + h, col);
        gfx.fill(x, y, x + 1, y + h, col);
        gfx.fill(x + w - 1, y, x + w, y + h, col);
    }

    private static int blendColor(int c1, int c2, float t) {
        int a = Math.round(Mth.lerp(t, (c1 >>> 24) & 0xFF, (c2 >>> 24) & 0xFF));
        int r = Math.round(Mth.lerp(t, (c1 >> 16) & 0xFF, (c2 >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (c1 >> 8) & 0xFF, (c2 >> 8) & 0xFF));
        int b = Math.round(Mth.lerp(t, c1 & 0xFF, c2 & 0xFF));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
