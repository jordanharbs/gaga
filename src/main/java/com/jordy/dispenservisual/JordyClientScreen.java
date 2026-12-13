package com.jordy.dispenservisual;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Jordy Client menu. Fully custom drawn (no vanilla buttons): sidebar with tabs,
 * Visuals / Dispensers / Logs / Settings. Clickable areas are registered while drawing.
 */
public class JordyClientScreen extends Screen {
    // palette
    private static final int PANEL = 0xFF15151C;
    private static final int SIDE = 0xFF101016;
    private static final int CARD = 0xFF1D1D28;
    private static final int CARD_HOVER = 0xFF2A2A3B;
    private static final int ACCENT = 0xFF7C5CFF;
    private static final int ACCENT_DARK = 0xFF2B2358;
    private static final int ACCENT_LIGHT = 0xFFB9A2FF;
    private static final int TEXT = 0xFFE8E8F2;
    private static final int DIM = 0xFF8C8CA0;
    private static final int GREEN = 0xFF4ADE80;
    private static final int RED = 0xFFF87171;
    private static final int OFF_TRACK = 0xFF3A3A4A;

    private enum Tab {
        VISUALS("Visuals"), DISPENSERS("Dispensers"), LOGS("Logs"), SETTINGS("Settings");
        final String label;
        Tab(String label) { this.label = label; }
    }

    private record Region(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    // remembered between openings
    private static Tab lastTab = Tab.VISUALS;
    private static BlockPos lastTarget = null;
    private static String lastDim = null;

    private Tab tab = lastTab;
    private BlockPos target;
    private String dim;

    private EditBox search;
    private String searchText = "";
    private List<Item> allItems;
    private List<Item> filtered = List.of();
    private final Map<Item, ItemStack> stacks = new HashMap<>();
    private final Map<Item, String> names = new HashMap<>();

    private int gridScroll = 0;
    private int dispScroll = 0;
    private int logScroll = 0;

    private final List<Region> regions = new ArrayList<>();
    private Item hoverItem;

    public JordyClientScreen(BlockPos lookedAt, String dimKey) {
        super(Component.literal("Jordy Client"));
        if (lookedAt != null) {
            lastTarget = lookedAt;
            lastDim = dimKey;
        }
        this.target = lastTarget;
        this.dim = lastDim != null ? lastDim : dimKey;
    }

    // ------------------------------------------------------------ setup

    @Override
    protected void init() {
        search = new EditBox(this.font, 0, 0, 100, 12, Component.literal("Search"));
        search.setBordered(false);
        search.setTextColor(TEXT);
        search.setMaxLength(40);
        search.setHint(Component.literal("Search items..."));
        search.setValue(searchText);
        search.setResponder(s -> {
            searchText = s;
            gridScroll = 0;
            refilter();
        });
        addWidget(search);
        refilter();
    }

    private ItemStack stackOf(Item item) {
        return stacks.computeIfAbsent(item, Item::getDefaultInstance);
    }

    private String nameOf(Item item) {
        return names.computeIfAbsent(item, i -> stackOf(i).getHoverName().getString());
    }

    private void refilter() {
        if (allItems == null) {
            allItems = BuiltInRegistries.ITEM.keySet().stream()
                    .sorted(Comparator.comparing(Identifier::toString))
                    .map(id -> BuiltInRegistries.ITEM.getValue(id))
                    .filter(i -> i != Items.AIR)
                    .toList();
        }
        String q = searchText.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) {
            filtered = allItems;
        } else {
            filtered = allItems.stream()
                    .filter(i -> BuiltInRegistries.ITEM.getKey(i).toString().contains(q)
                            || nameOf(i).toLowerCase(Locale.ROOT).contains(q))
                    .toList();
        }
    }

    private void setTab(Tab t) {
        tab = t;
        lastTab = t;
    }

    // ------------------------------------------------------------ small drawing helpers

    private static void rrect(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + w, y + h - 1, color);
    }

    private void txt(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        g.text(this.font, s, x, y, color, false);
    }

    private void bold(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        g.text(this.font, Component.literal(s).withStyle(ChatFormatting.BOLD), x, y, color, false);
    }

    private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
        txt(g, s, cx - this.font.width(s) / 2, y, color);
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void clickable(int x, int y, int w, int h, Runnable action) {
        regions.add(new Region(x, y, w, h, action));
    }

    /** A flat rounded button. action == null draws it disabled. */
    private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int base,
                        int mx, int my, Runnable action) {
        boolean hover = action != null && inside(mx, my, x, y, w, h);
        int color = action == null ? 0xFF1A1A22 : (hover ? lighten(base) : base);
        rrect(g, x, y, w, h, color);
        centered(g, label, x + w / 2, y + (h - 8) / 2, action == null ? 0xFF55556A : TEXT);
        if (action != null) clickable(x, y, w, h, action);
    }

    private static int lighten(int argb) {
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 28);
        int gr = Math.min(255, ((argb >> 8) & 0xFF) + 28);
        int b = Math.min(255, (argb & 0xFF) + 28);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, int mx, int my, Runnable action) {
        int w = 30, h = 14;
        rrect(g, x, y, w, h, on ? ACCENT : OFF_TRACK);
        int kx = on ? x + w - 12 : x + 2;
        rrect(g, kx, y + 2, 10, 10, TEXT);
        clickable(x, y, w, h, action);
    }

    private static String shortDim(String s) {
        int i = s.lastIndexOf('/');
        String t = i >= 0 ? s.substring(i + 1) : s;
        t = t.replace("]", "").trim();
        if (t.startsWith("minecraft:")) t = t.substring(10);
        return t;
    }

    private static String fmt(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    // ------------------------------------------------------------ main render

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        regions.clear();
        hoverItem = null;
        VisualConfig cfg = VisualConfig.get();

        g.fill(0, 0, this.width, this.height, 0xB0050508);

        int pw = Math.min(this.width - 16, 470);
        int ph = Math.min(this.height - 16, 290);
        int px = (this.width - pw) / 2;
        int py = (this.height - ph) / 2;
        int sw = 104;

        rrect(g, px - 1, py - 1, pw + 2, ph + 2, 0xFF3A2F7A);
        rrect(g, px, py, pw, ph, PANEL);
        rrect(g, px, py, sw, ph, SIDE);
        g.fill(px + sw, py + 8, px + sw + 1, py + ph - 8, 0xFF24242F);

        // brand
        bold(g, "JORDY CLIENT", px + 10, py + 10, ACCENT_LIGHT);
        txt(g, "Dispenser Visual", px + 10, py + 22, DIM);
        g.fill(px + 10, py + 34, px + sw - 10, py + 35, ACCENT_DARK);

        // tabs
        int ty = py + 42;
        for (Tab t : Tab.values()) {
            boolean sel = t == tab;
            boolean hover = inside(mx, my, px + 6, ty, sw - 12, 22);
            if (sel) {
                rrect(g, px + 6, ty, sw - 12, 22, ACCENT_DARK);
                g.fill(px + 6, ty + 3, px + 9, ty + 19, ACCENT);
            } else if (hover) {
                rrect(g, px + 6, ty, sw - 12, 22, CARD);
            }
            txt(g, t.label, px + 16, ty + 7, sel ? ACCENT_LIGHT : (hover ? TEXT : DIM));
            final Tab target = t;
            clickable(px + 6, ty, sw - 12, 22, () -> setTab(target));
            ty += 24;
        }

        // status pill (click = master toggle)
        int sy = py + ph - 30;
        button(g, px + 8, sy, sw - 16, 20, "Visuals: " + (cfg.enabled ? "ON" : "OFF"),
                cfg.enabled ? 0xFF1E5B3A : 0xFF5B1E28, mx, my, () -> {
                    cfg.enabled = !cfg.enabled;
                    cfg.save();
                    if (cfg.enabled) ClientLog.good("Visuals ON");
                    else ClientLog.bad("Visuals OFF");
                });

        // close
        int cxBtn = px + pw - 18;
        boolean hoverClose = inside(mx, my, cxBtn, py + 6, 12, 12);
        rrect(g, cxBtn, py + 6, 12, 12, hoverClose ? RED : CARD);
        centered(g, "x", cxBtn + 6, py + 8, TEXT);
        clickable(cxBtn, py + 6, 12, 12, this::onClose);

        // content area
        int cx = px + sw + 12;
        int cw = pw - sw - 24;
        int top = py + 10;
        int bottom = py + ph - 10;

        boolean visuals = tab == Tab.VISUALS;
        search.visible = visuals;
        search.active = visuals;
        if (!visuals) search.setFocused(false);

        bold(g, tab.label, cx, top, ACCENT_LIGHT);

        switch (tab) {
            case VISUALS -> renderVisuals(g, cfg, cx, top, cw, bottom, mx, my, delta);
            case DISPENSERS -> renderDispensers(g, cfg, cx, top, cw, bottom, mx, my);
            case LOGS -> renderLogs(g, cx, top, cw, bottom, mx, my);
            case SETTINGS -> renderSettings(g, cfg, cx, top, cw, bottom, mx, my);
        }

        // tooltip for hovered item
        if (hoverItem != null) {
            String name = nameOf(hoverItem);
            int w = this.font.width(name) + 8;
            int tx = Math.min(mx + 10, this.width - w - 2);
            int tyy = Math.max(my - 16, 2);
            rrect(g, tx, tyy, w, 14, 0xF0000000);
            g.outline(tx, tyy, w, 14, ACCENT);
            txt(g, name, tx + 4, tyy + 3, TEXT);
        }
    }

    // ------------------------------------------------------------ Visuals tab

    private void renderVisuals(GuiGraphicsExtractor g, VisualConfig cfg, int cx, int top, int cw, int bottom,
                               int mx, int my, float delta) {
        Item current = target == null ? null : cfg.getVisual(dim, target);
        int slot = target == null ? -1 : cfg.getFireSlot(dim, target);

        // target card
        int cardY = top + 14;
        rrect(g, cx, cardY, cw, 44, CARD);
        rrect(g, cx + 8, cardY + 12, 20, 20, 0xFF12121A);
        if (current != null) {
            McCompat.drawItem(g, stackOf(current), cx + 10, cardY + 14);
        } else {
            centered(g, "?", cx + 18, cardY + 18, DIM);
        }
        if (target == null) {
            txt(g, "No dispenser selected", cx + 36, cardY + 11, TEXT);
            txt(g, "Look at one and open this menu, or pick one in Dispensers", cx + 36, cardY + 24, DIM);
        } else {
            txt(g, current == null ? "No visual set" : "Shows as: " + nameOf(current), cx + 36, cardY + 11, TEXT);
            txt(g, "Dispenser " + fmt(target) + "  (" + shortDim(dim) + ")", cx + 36, cardY + 24, DIM);
            button(g, cx + cw - 52, cardY + 14, 44, 16, "Clear", 0xFF4A2530, mx, my,
                    current == null ? null : () -> {
                        cfg.clearVisual(dim, target);
                        cfg.save();
                        ClientLog.info("Cleared visual on " + fmt(target));
                    });
        }

        // fire slot row
        int rowY = top + 64;
        txt(g, "Fire slot*", cx, rowY + 5, DIM);
        int chipX = cx + 62;
        final BlockPos t = target;
        boolean can = t != null;
        button(g, chipX, rowY, 40, 16, "Random", slot < 0 ? ACCENT : CARD, mx, my, can ? () -> {
            cfg.setFireSlot(dim, t, -1);
            cfg.save();
            ClientLog.info("Dispenser " + fmt(t) + " fires random slots");
        } : null);
        chipX += 43;
        for (int i = 0; i < 9; i++) {
            final int s = i;
            button(g, chipX, rowY, 18, 16, String.valueOf(i + 1), slot == i ? ACCENT : CARD, mx, my, can ? () -> {
                cfg.setFireSlot(dim, t, s);
                cfg.save();
                ClientLog.good("Dispenser " + fmt(t) + " always fires slot " + (s + 1));
            } : null);
            chipX += 21;
        }

        // search field
        int searchY = top + 86;
        rrect(g, cx, searchY, cw, 18, CARD);
        g.outline(cx, searchY, cw, 18, search.isFocused() ? ACCENT : 0xFF2A2A38);
        search.setX(cx + 6);
        search.setY(searchY + 5);
        search.setWidth(cw - 70);
        search.extractRenderState(g, mx, my, delta);
        String count = filtered.size() + " items";
        txt(g, count, cx + cw - this.font.width(count) - 6, searchY + 5, DIM);

        // grid
        int gy = searchY + 24;
        int footer = 12;
        int areaH = bottom - footer - gy;
        int cols = Math.max(1, (cw - 8) / 22);
        int rows = Math.max(1, areaH / 22);
        int totalRows = (filtered.size() + cols - 1) / cols;
        gridScroll = Math.max(0, Math.min(gridScroll, Math.max(0, totalRows - rows)));

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int idx = (gridScroll + r) * cols + c;
                if (idx >= filtered.size()) break;
                Item item = filtered.get(idx);
                int x = cx + c * 22;
                int y = gy + r * 22;
                boolean hover = inside(mx, my, x, y, 20, 20);
                boolean selected = item == current;
                rrect(g, x, y, 20, 20, selected ? ACCENT : (hover ? CARD_HOVER : CARD));
                McCompat.drawItem(g, stackOf(item), x + 2, y + 2);
                if (hover) hoverItem = item;
                clickable(x, y, 20, 20, () -> {
                    if (t == null) {
                        ClientLog.bad("Pick a dispenser first (look at one, or use the Dispensers tab)");
                        return;
                    }
                    cfg.setVisual(dim, t, item);
                    cfg.save();
                    ClientLog.good("Dispenser " + fmt(t) + " now shows as " + nameOf(item));
                });
            }
        }
        if (totalRows > rows) {
            int trackH = rows * 22;
            g.fill(cx + cw - 3, gy, cx + cw, gy + trackH, 0xFF1A1A22);
            int barH = Math.max(12, trackH * rows / totalRows);
            int barY = gy + (trackH - barH) * gridScroll / Math.max(1, totalRows - rows);
            g.fill(cx + cw - 3, barY, cx + cw, barY + barH, ACCENT);
        }

        txt(g, "*Fire slot is real, not visual: needs singleplayer / LAN host / mod on server.",
                cx, bottom - 8, 0xFF626278);
    }

    // ------------------------------------------------------------ Dispensers tab

    private void renderDispensers(GuiGraphicsExtractor g, VisualConfig cfg, int cx, int top, int cw, int bottom,
                                  int mx, int my) {
        List<VisualConfig.Entry> list = cfg.entries();
        int startY = top + 16;
        int rowH = 30;
        int visible = Math.max(1, (bottom - startY) / rowH);
        dispScroll = Math.max(0, Math.min(dispScroll, Math.max(0, list.size() - visible)));

        if (list.isEmpty()) {
            txt(g, "No dispensers configured yet.", cx, startY + 6, DIM);
            txt(g, "Look at a dispenser, open this menu and pick an item in Visuals.", cx, startY + 20, DIM);
            return;
        }

        for (int i = 0; i < visible; i++) {
            int idx = dispScroll + i;
            if (idx >= list.size()) break;
            VisualConfig.Entry e = list.get(idx);
            int y = startY + i * rowH;
            boolean isTarget = e.pos().equals(target) && e.dim().equals(dim);
            rrect(g, cx, y, cw, rowH - 4, isTarget ? ACCENT_DARK : CARD);
            rrect(g, cx + 6, y + 3, 20, 20, 0xFF12121A);
            if (e.item() != null) McCompat.drawItem(g, stackOf(e.item()), cx + 8, y + 5);
            else centered(g, "-", cx + 16, y + 9, DIM);
            txt(g, e.item() == null ? "No visual" : nameOf(e.item()), cx + 32, y + 4, TEXT);
            String slotText = e.slot() >= 0 ? "  |  fires slot " + (e.slot() + 1) : "";
            txt(g, fmt(e.pos()) + "  (" + shortDim(e.dim()) + ")" + slotText, cx + 32, y + 15, DIM);

            final VisualConfig.Entry entry = e;
            button(g, cx + cw - 96, y + 5, 42, 16, "Edit", ACCENT_DARK, mx, my, () -> {
                target = entry.pos();
                dim = entry.dim();
                lastTarget = target;
                lastDim = dim;
                setTab(Tab.VISUALS);
            });
            button(g, cx + cw - 50, y + 5, 44, 16, "Delete", 0xFF4A2530, mx, my, () -> {
                cfg.remove(entry.dim(), entry.pos());
                cfg.save();
                ClientLog.info("Removed dispenser " + fmt(entry.pos()));
            });
        }
        if (list.size() > visible) {
            int trackH = visible * rowH - 4;
            g.fill(cx + cw + 2, startY, cx + cw + 5, startY + trackH, 0xFF1A1A22);
            int barH = Math.max(12, trackH * visible / list.size());
            int barY = startY + (trackH - barH) * dispScroll / Math.max(1, list.size() - visible);
            g.fill(cx + cw + 2, barY, cx + cw + 5, barY + barH, ACCENT);
        }
    }

    // ------------------------------------------------------------ Logs tab

    private void renderLogs(GuiGraphicsExtractor g, int cx, int top, int cw, int bottom, int mx, int my) {
        button(g, cx + cw - 50, top - 2, 46, 14, "Clear", 0xFF4A2530, mx, my, () -> {
            ClientLog.clear();
            logScroll = 0;
        });

        List<ClientLog.Entry> all = ClientLog.snapshot();
        int startY = top + 16;
        rrect(g, cx, startY, cw, bottom - startY, CARD);
        int lineH = 11;
        int visible = Math.max(1, (bottom - startY - 8) / lineH);
        logScroll = Math.max(0, Math.min(logScroll, Math.max(0, all.size() - visible)));

        if (all.isEmpty()) {
            txt(g, "No logs yet. Toggle visuals or fire a dispenser.", cx + 8, startY + 6, DIM);
            return;
        }
        for (int i = 0; i < visible; i++) {
            int idx = all.size() - 1 - logScroll - i; // newest first
            if (idx < 0) break;
            ClientLog.Entry e = all.get(idx);
            int y = startY + 5 + i * lineH;
            txt(g, e.time(), cx + 8, y, 0xFF626278);
            txt(g, e.msg(), cx + 8 + this.font.width("00:00:00") + 8, y, e.color());
        }
    }

    // ------------------------------------------------------------ Settings tab

    private void renderSettings(GuiGraphicsExtractor g, VisualConfig cfg, int cx, int top, int cw, int bottom,
                                int mx, int my) {
        int y = top + 16;
        settingRow(g, cx, y, cw, "Dispenser visuals", "Master switch. Key: V (rebind in Controls)",
                cfg.enabled, mx, my, () -> {
                    cfg.enabled = !cfg.enabled;
                    cfg.save();
                    if (cfg.enabled) ClientLog.good("Visuals ON");
                    else ClientLog.bad("Visuals OFF");
                });
        y += 32;
        settingRow(g, cx, y, cw, "Only if item is inside", "Only apply while that item is in the dispenser",
                cfg.requireItemInside, mx, my, () -> {
                    cfg.requireItemInside = !cfg.requireItemInside;
                    cfg.save();
                    ClientLog.info("Only-if-inside " + (cfg.requireItemInside ? "ON" : "OFF"));
                });
        y += 32;
        settingRow(g, cx, y, cw, "Picked-up item shows as visual", "Your inventory stack looks like the visual item",
                cfg.swapPickedUp, mx, my, () -> {
                    cfg.swapPickedUp = !cfg.swapPickedUp;
                    cfg.save();
                    ClientLog.info("Picked-up visual " + (cfg.swapPickedUp ? "ON" : "OFF"));
                });
        y += 40;
        rrect(g, cx, y, cw, 52, CARD);
        bold(g, "About", cx + 8, y + 6, ACCENT_LIGHT);
        txt(g, "Jordy Client - client-side visuals. Menu key: Right Shift (rebind in Controls).", cx + 8, y + 19, DIM);
        txt(g, "Items look different only on your screen; the server never knows.", cx + 8, y + 31, DIM);
    }

    private void settingRow(GuiGraphicsExtractor g, int cx, int y, int cw, String title, String desc,
                            boolean on, int mx, int my, Runnable action) {
        rrect(g, cx, y, cw, 28, CARD);
        txt(g, title, cx + 8, y + 5, TEXT);
        txt(g, desc, cx + 8, y + 16, DIM);
        toggle(g, cx + cw - 38, y + 7, on, mx, my, action);
    }

    // ------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            for (int i = regions.size() - 1; i >= 0; i--) {
                Region r = regions.get(i);
                if (r.contains(event.x(), event.y())) {
                    r.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int d = scrollY > 0 ? -1 : 1;
        switch (tab) {
            case VISUALS -> gridScroll += d;
            case DISPENSERS -> dispScroll += d;
            case LOGS -> logScroll -= d; // newest first: wheel up = older
            default -> { }
        }
        return true;
    }

    @Override
    public void onClose() {
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
