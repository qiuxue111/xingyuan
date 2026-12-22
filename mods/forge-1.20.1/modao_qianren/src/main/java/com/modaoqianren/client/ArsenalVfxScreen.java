package com.modaoqianren.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Sleek Translucent Cosmic-Glass VFX Control Center UI (星穹千刃武库 · 特效控制中心):
 * - Opened anytime via Hotkey [U] (customizable in Controls), `/vfx` / `/arsenalvfx` command,
 *   or Pause -> Mods -> 星愿 -> Config!
 * - Responsive layout for both desktop 1080p/4K AND compact mobile FCL/Pojav screens.
 * - Category filter tabs, smooth wheel & touch-drag scrolling, tactile ON/OFF glowing pills,
 *   and instant 1-click presets ("全部开启" / "性能极简" / "恢复默认") — zero restart needed!
 */
public final class ArsenalVfxScreen extends Screen {
    private static final int ROW_HEIGHT = 36;
    private static final int ROW_GAP = 5;

    private final Screen parent;
    private ArsenalVfxConfig.Category selectedCategory = ArsenalVfxConfig.Category.ALL;
    private float scrollOffset = 0.0F;
    private boolean draggingList = false;
    private boolean draggingScrollbar = false;
    private double dragStartY = 0.0;
    private float dragStartScroll = 0.0F;
    private double totalDragDist = 0.0;

    // Cached layout geometry per resize/render
    private int panelX, panelY, panelW, panelH;
    private int tabY, tabH;
    private int listX, listY, listW, listH;
    private int footerY, footerH;

    public ArsenalVfxScreen(Screen parent) {
        super(Component.literal("星穹千刃武库 · 特效控制中心"));
        this.parent = parent;
        ArsenalVfxConfig.ensureLoaded();
    }

    @Override
    protected void init() {
        super.init();
        computeLayout();
        clampScroll();
    }

    private void computeLayout() {
        this.panelW = Math.min(470, Math.max(280, this.width - 18));
        this.panelH = Math.min(324, Math.max(196, this.height - 16));
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        this.tabY = this.panelY + 34;
        this.tabH = 22;

        this.listX = this.panelX + 10;
        this.listY = this.tabY + this.tabH + 6;
        this.footerH = 28;
        this.footerY = this.panelY + this.panelH - this.footerH - 8;
        this.listW = this.panelW - 20;
        this.listH = Math.max(48, this.footerY - this.listY - 6);
    }

    private List<ArsenalVfxConfig.ToggleEntry> filteredEntries() {
        if (selectedCategory == ArsenalVfxConfig.Category.ALL) {
            return ArsenalVfxConfig.ENTRIES;
        }
        List<ArsenalVfxConfig.ToggleEntry> out = new ArrayList<>();
        for (ArsenalVfxConfig.ToggleEntry e : ArsenalVfxConfig.ENTRIES) {
            if (e.category() == selectedCategory) {
                out.add(e);
            }
        }
        return out;
    }

    private float maxScroll() {
        List<ArsenalVfxConfig.ToggleEntry> items = filteredEntries();
        int contentH = items.size() * (ROW_HEIGHT + ROW_GAP) - ROW_GAP + 6;
        return Math.max(0.0F, contentH - this.listH);
    }

    private void clampScroll() {
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0.0F, maxScroll());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    /**
     * Forge 1.20.1 Screen has the one-argument {@code renderBackground(GuiGraphics)} hook (the
     * mouse/partialTick overload only exists in 1.20.2+). Vanilla {@code Screen#render} calls this
     * hook at the start of the frame, so the custom translucent cosmic backdrop is drawn there
     * instead of the vanilla blur/dirt background.
     */
    @Override
    public void renderBackground(GuiGraphics gui) {
        // Lightweight translucent obsidian cosmic backdrop (shows the live world behind the UI!)
        gui.fillGradient(0, 0, this.width, this.height, 0xA4040714, 0xBA090E22);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        clampScroll();
        // 1.20.1: super.render() draws renderBackground(gui) (our gradient above) + any renderables.
        // The custom panel must be drawn AFTER it, unlike the 1.21 version where super.render() was last.
        super.render(gui, mouseX, mouseY, partialTick);

        float pulse = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0026F);
        int borderTop = lerpArgb(pulse, 0xFF4BE4FF, 0xFFD094FF);
        int borderBot = lerpArgb(1.0F - pulse, 0xFF3A8CFF, 0xFFFF96E2);

        // 1. Main Translucent Frosted Cosmic Panel
        gui.fillGradient(panelX, panelY, panelX + panelW, panelY + panelH, 0xEC091022, 0xF0060A17);
        drawGradientBorder(gui, panelX, panelY, panelW, panelH, borderTop, borderBot);

        // 2. Header Bar
        gui.fillGradient(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + 32, 0x88132648, 0x330B142B);
        gui.fill(panelX + 10, panelY + 32, panelX + panelW - 10, panelY + 33, 0x5556D8FF);

        gui.drawString(this.font, "✦ 星穹千刃武库 · 特效控制中心", panelX + 12, panelY + 9, 0xFFF4FCFF, true);

        int onCount = ArsenalVfxConfig.countEnabled();
        int totalCount = ArsenalVfxConfig.ENTRIES.size();
        String badge = "已开启 " + onCount + "/" + totalCount;
        int badgeW = this.font.width(badge) + 12;
        int badgeX = panelX + panelW - badgeW - 10;
        int badgeY = panelY + 7;
        gui.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 16, onCount == 0 ? 0x8832384A : 0x88124262);
        drawRectOutline(gui, badgeX, badgeY, badgeW, 16, onCount == 0 ? 0xAA6A748A : 0xCC5CEAFF);
        gui.drawString(this.font, badge, badgeX + 6, badgeY + 4, onCount == 0 ? 0xFFB8C2D4 : 0xFFB8F8FF, false);

        if (panelW >= 370) {
            String hint = "[U] / /vfx 打开";
            int hw = this.font.width(hint);
            gui.drawString(this.font, hint, badgeX - hw - 10, panelY + 11, 0xFF8AA8C8, false);
        }

        // 3. Category Tabs
        ArsenalVfxConfig.Category[] cats = ArsenalVfxConfig.Category.values();
        int tabGap = 4;
        int availW = panelW - 20;
        int eachTabW = (availW - tabGap * (cats.length - 1)) / cats.length;
        for (int i = 0; i < cats.length; i++) {
            ArsenalVfxConfig.Category cat = cats[i];
            int tx = panelX + 10 + i * (eachTabW + tabGap);
            int ty = tabY;
            boolean active = (cat == selectedCategory);
            boolean hover = isInside(mouseX, mouseY, tx, ty, eachTabW, tabH);

            int bg = active ? 0xCC173154 : (hover ? 0x9912243E : 0x660B1528);
            gui.fill(tx, ty, tx + eachTabW, ty + tabH, bg);
            drawRectOutline(gui, tx, ty, eachTabW, tabH, active ? cat.accentColor : (hover ? 0x885A82B0 : 0x44324868));
            if (active) {
                gui.fill(tx + 2, ty + tabH - 2, tx + eachTabW - 2, ty + tabH, cat.accentColor);
            }
            int lw = this.font.width(cat.label);
            gui.drawString(this.font, cat.label, tx + (eachTabW - lw) / 2, ty + 7,
                    active ? 0xFFFFFFFF : (hover ? 0xFFD8EEFF : 0xFF9EB4CE), false);
        }

        // 4. Scrollable Toggle List (Scissor-Clipped!)
        List<ArsenalVfxConfig.ToggleEntry> items = filteredEntries();
        float maxSc = maxScroll();
        boolean hasScrollbar = maxSc > 1.0F;
        int rowW = hasScrollbar ? (listW - 9) : listW;

        gui.fill(listX - 1, listY - 1, listX + listW + 1, listY + listH + 1, 0x55040814);
        gui.enableScissor(listX, listY, listX + listW, listY + listH);
        for (int i = 0; i < items.size(); i++) {
            ArsenalVfxConfig.ToggleEntry entry = items.get(i);
            int ry = listY + 3 + i * (ROW_HEIGHT + ROW_GAP) - Math.round(scrollOffset);
            if (ry + ROW_HEIGHT < listY || ry > listY + listH) {
                continue;
            }

            boolean enabled = ArsenalVfxConfig.isEnabled(entry.key());
            boolean rowHover = isInside(mouseX, mouseY, listX, listY, rowW, listH)
                    && isInside(mouseX, mouseY, listX, ry, rowW, ROW_HEIGHT);

            int rowBg = enabled
                    ? (rowHover ? 0xB8142C4A : 0x920D1F38)
                    : (rowHover ? 0xA01C202E : 0x7E121622);
            gui.fill(listX, ry, listX + rowW, ry + ROW_HEIGHT, rowBg);

            int accent = enabled ? entry.category().accentColor : 0xFF4A5568;
            // Left vertical category accent bar
            gui.fill(listX, ry, listX + 3, ry + ROW_HEIGHT, accent);
            drawRectOutline(gui, listX, ry, rowW, ROW_HEIGHT, rowHover ? accent : (enabled ? 0x554A8AB8 : 0x38384256));

            // Right-aligned tactile ON/OFF pill switch
            int pillW = 48;
            int pillH = 18;
            int pillX = listX + rowW - pillW - 8;
            int pillY = ry + (ROW_HEIGHT - pillH) / 2;

            int pillFill = enabled ? 0xDD1478A4 : 0xBB252B3A;
            int pillBorder = enabled ? 0xFF6EF2FF : 0xFF566076;
            gui.fill(pillX, pillY, pillX + pillW, pillY + pillH, pillFill);
            drawRectOutline(gui, pillX, pillY, pillW, pillH, pillBorder);

            int knobW = 12;
            int knobX = enabled ? (pillX + pillW - knobW - 2) : (pillX + 2);
            gui.fill(knobX, pillY + 2, knobX + knobW, pillY + pillH - 2, enabled ? 0xFFF2FEFF : 0xFF8B95AA);

            String pillTxt = enabled ? "开" : "关";
            int ptx = enabled ? (pillX + 9) : (pillX + pillW - 18);
            gui.drawString(this.font, pillTxt, ptx, pillY + 5, enabled ? 0xFFFFFFFF : 0xFFAAB4C8, false);

            // Title & clipped one-line description
            int maxTextW = Math.max(60, pillX - (listX + 12) - 8);
            String title = clipToWidth(entry.title(), maxTextW);
            String sub = clipToWidth(entry.subtitle(), maxTextW);
            gui.drawString(this.font, title, listX + 10, ry + 6, enabled ? 0xFFF2FAFF : 0xFFA2AEC2, true);
            gui.drawString(this.font, sub, listX + 10, ry + 20, enabled ? 0xFF8EB8D8 : 0xFF687488, false);
        }
        gui.disableScissor();

        // Scrollbar track & glowing thumb
        if (hasScrollbar) {
            int sbX = listX + listW - 5;
            gui.fill(sbX, listY, sbX + 4, listY + listH, 0x5512203A);
            float ratio = listH / (listH + maxSc);
            int thumbH = Math.max(22, Math.round(listH * ratio));
            int thumbY = listY + Math.round((listH - thumbH) * (scrollOffset / maxSc));
            gui.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, draggingScrollbar ? 0xFF9AF6FF : 0xCC58C8FF);
        }

        // 5. Footer Quick-Action Bar (4 crisp buttons)
        gui.fill(panelX + 10, footerY - 4, panelX + panelW - 10, footerY - 3, 0x444E9EC8);
        String[] btnLabels = {"全部开启", "性能极简", "恢复默认", "完成"};
        int[] btnAccents = {0xFF4BE4FF, 0xFFFFD878, 0xFFC898FF, 0xFF64F4C8};
        int btnGap = 6;
        int btnW = (panelW - 20 - btnGap * 3) / 4;
        for (int i = 0; i < 4; i++) {
            int bx = panelX + 10 + i * (btnW + btnGap);
            int by = footerY + 2;
            int bh = footerH - 4;
            boolean hov = isInside(mouseX, mouseY, bx, by, btnW, bh);
            int bg = (i == 3)
                    ? (hov ? 0xDD1A5E68 : 0xBB124450)
                    : (hov ? 0xCC1B3152 : 0x990F1E36);
            gui.fill(bx, by, bx + btnW, by + bh, bg);
            drawRectOutline(gui, bx, by, btnW, bh, hov ? btnAccents[i] : 0x664A729A);
            int lw = this.font.width(btnLabels[i]);
            gui.drawString(this.font, btnLabels[i], bx + (btnW - lw) / 2, by + (bh - 8) / 2,
                    hov ? 0xFFFFFFFF : 0xFFDCEEFF, false);
        }
    }

    /** 1.20.1 scroll callback has three arguments (no separate horizontal scroll delta). */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (maxScroll() > 0.0F) {
            this.scrollOffset = Mth.clamp(this.scrollOffset - (float) delta * 26.0F, 0.0F, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        computeLayout();

        // 1. Category Tabs
        ArsenalVfxConfig.Category[] cats = ArsenalVfxConfig.Category.values();
        int tabGap = 4;
        int eachTabW = (panelW - 20 - tabGap * (cats.length - 1)) / cats.length;
        for (int i = 0; i < cats.length; i++) {
            int tx = panelX + 10 + i * (eachTabW + tabGap);
            if (isInside(mouseX, mouseY, tx, tabY, eachTabW, tabH)) {
                if (this.selectedCategory != cats[i]) {
                    this.selectedCategory = cats[i];
                    this.scrollOffset = 0.0F;
                    playClick();
                }
                return true;
            }
        }

        // 2. Scrollbar Drag
        float maxSc = maxScroll();
        if (maxSc > 1.0F && isInside(mouseX, mouseY, listX + listW - 10, listY, 12, listH)) {
            this.draggingScrollbar = true;
            updateScrollFromTrackY(mouseY);
            return true;
        }

        // 3. List area (supports BOTH instant click AND touch-drag scrolling!)
        if (isInside(mouseX, mouseY, listX, listY, listW, listH)) {
            this.draggingList = true;
            this.dragStartY = mouseY;
            this.dragStartScroll = this.scrollOffset;
            this.totalDragDist = 0.0;
            return true;
        }

        // 4. Footer buttons
        int btnGap = 6;
        int btnW = (panelW - 20 - btnGap * 3) / 4;
        for (int i = 0; i < 4; i++) {
            int bx = panelX + 10 + i * (btnW + btnGap);
            int by = footerY + 2;
            int bh = footerH - 4;
            if (isInside(mouseX, mouseY, bx, by, btnW, bh)) {
                playClick();
                switch (i) {
                    case 0 -> ArsenalVfxConfig.setAll(true);
                    case 1 -> ArsenalVfxConfig.applyLitePreset();
                    case 2 -> ArsenalVfxConfig.resetDefaults();
                    case 3 -> onClose();
                }
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && this.draggingScrollbar) {
            updateScrollFromTrackY(mouseY);
            return true;
        }
        if (button == 0 && this.draggingList) {
            this.totalDragDist += Math.abs(dragY);
            if (maxScroll() > 0.0F) {
                this.scrollOffset = Mth.clamp(this.dragStartScroll - (float) (mouseY - this.dragStartY), 0.0F, maxScroll());
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (this.draggingScrollbar) {
                this.draggingScrollbar = false;
                return true;
            }
            if (this.draggingList) {
                this.draggingList = false;
                // Treat as click-to-toggle if pointer didn't drag more than 5px!
                if (this.totalDragDist <= 5.5 && isInside(mouseX, mouseY, listX, listY, listW, listH)) {
                    List<ArsenalVfxConfig.ToggleEntry> items = filteredEntries();
                    int relY = (int) Math.floor((mouseY - listY - 3) + scrollOffset);
                    if (relY >= 0) {
                        int stride = ROW_HEIGHT + ROW_GAP;
                        int idx = relY / stride;
                        int inRow = relY % stride;
                        if (idx >= 0 && idx < items.size() && inRow <= ROW_HEIGHT) {
                            ArsenalVfxConfig.toggle(items.get(idx).key());
                            playClick();
                            return true;
                        }
                    }
                }
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromTrackY(double mouseY) {
        float maxSc = maxScroll();
        if (maxSc <= 0.0F) {
            this.scrollOffset = 0.0F;
            return;
        }
        float frac = Mth.clamp((float) ((mouseY - listY) / Math.max(1.0, listH)), 0.0F, 1.0F);
        this.scrollOffset = frac * maxSc;
    }

    private void playClick() {
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private String clipToWidth(String text, int maxW) {
        if (this.font.width(text) <= maxW) {
            return text;
        }
        String trimmed = this.font.plainSubstrByWidth(text, Math.max(12, maxW - this.font.width("…")));
        return trimmed + "…";
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static void drawRectOutline(GuiGraphics gui, int x, int y, int w, int h, int col) {
        gui.fill(x, y, x + w, y + 1, col);
        gui.fill(x, y + h - 1, x + w, y + h, col);
        gui.fill(x, y, x + 1, y + h, col);
        gui.fill(x + w - 1, y, x + w, y + h, col);
    }

    private static void drawGradientBorder(GuiGraphics gui, int x, int y, int w, int h, int topCol, int botCol) {
        gui.fill(x, y, x + w, y + 1, topCol);
        gui.fill(x, y + h - 1, x + w, y + h, botCol);
        gui.fillGradient(x, y, x + 1, y + h, topCol, botCol);
        gui.fillGradient(x + w - 1, y, x + w, y + h, topCol, botCol);
    }

    private static int lerpArgb(float t, int c0, int c1) {
        int a = Math.round(Mth.lerp(t, (c0 >>> 24) & 0xFF, (c1 >>> 24) & 0xFF));
        int r = Math.round(Mth.lerp(t, (c0 >>> 16) & 0xFF, (c1 >>> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (c0 >>> 8) & 0xFF, (c1 >>> 8) & 0xFF));
        int b = Math.round(Mth.lerp(t, c0 & 0xFF, c1 & 0xFF));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
