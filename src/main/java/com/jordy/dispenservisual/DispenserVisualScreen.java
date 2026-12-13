package com.jordy.dispenservisual;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Menu: look at a dispenser, press the menu key, then pick the item it should visually shoot out.
 * Built only from stock widgets (no custom rendering) to stay compatible across rendering changes.
 */
public class DispenserVisualScreen extends Screen {
    private static final int PER_PAGE = 8;

    private final BlockPos target; // null if you weren't looking at a dispenser
    private final String dim;
    private String search = "";
    private int page = 0;
    private List<Item> filtered = List.of();

    public DispenserVisualScreen(BlockPos target) {
        super(Component.translatable("screen.dispenservisual.title"));
        this.target = target;
        this.dim = DispenserVisualClientHelper.currentDim();
    }

    @Override
    protected void init() {
        VisualConfig cfg = VisualConfig.get();
        int cx = this.width / 2;

        addRenderableWidget(new StringWidget(cx - 150, 8, 300, 9, this.title, this.font));

        Component status;
        if (target == null) {
            status = Component.literal("Look at a dispenser, then reopen this menu");
        } else {
            Item cur = cfg.getVisual(dim, target);
            String curName = cur == null ? "none" : cur.getDefaultInstance().getHoverName().getString();
            status = Component.literal("Dispenser " + target.getX() + " " + target.getY() + " " + target.getZ()
                    + "  |  visual: " + curName);
        }
        addRenderableWidget(new StringWidget(cx - 150, 22, 300, 9, status, this.font));

        EditBox box = new EditBox(this.font, cx - 100, 40, 200, 20, Component.literal("Search items"));
        box.setHint(Component.literal("Search items (e.g. diamond)"));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            page = 0;
            rebuildWidgets();
        });
        addRenderableWidget(box);
        setInitialFocus(box);

        String q = search.toLowerCase(Locale.ROOT).trim();
        filtered = BuiltInRegistries.ITEM.keySet().stream()
                .filter(id -> q.isEmpty() || id.toString().contains(q))
                .sorted(Comparator.comparing(Identifier::toString))
                .map(id -> BuiltInRegistries.ITEM.getValue(id))
                .filter(item -> item != Items.AIR)
                .toList();
        int maxPage = Math.max(0, (filtered.size() - 1) / PER_PAGE);
        page = Math.min(page, maxPage);

        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= filtered.size()) break;
            Item item = filtered.get(idx);
            Button b = Button.builder(item.getDefaultInstance().getHoverName(), btn -> {
                cfg.setVisual(dim, target, item);
                cfg.save();
                rebuildWidgets();
            }).bounds(cx - 150 + (i % 2) * 152, 66 + (i / 2) * 22, 148, 20).build();
            b.active = target != null;
            addRenderableWidget(b);
        }

        Button prev = Button.builder(Component.literal("< Prev"), b -> { page--; rebuildWidgets(); })
                .bounds(cx - 150, 158, 70, 20).build();
        prev.active = page > 0;
        addRenderableWidget(prev);
        addRenderableWidget(new StringWidget(cx - 70, 164, 140, 9,
                Component.literal("Page " + (page + 1) + " / " + (maxPage + 1)), this.font));
        Button next = Button.builder(Component.literal("Next >"), b -> { page++; rebuildWidgets(); })
                .bounds(cx + 80, 158, 70, 20).build();
        next.active = page < maxPage;
        addRenderableWidget(next);

        addRenderableWidget(Button.builder(
                Component.literal("Visuals: " + (cfg.enabled ? "ON" : "OFF")), b -> {
                    cfg.enabled = !cfg.enabled;
                    cfg.save();
                    rebuildWidgets();
                }).bounds(cx - 150, 184, 148, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Only if item inside: " + (cfg.requireItemInside ? "ON" : "OFF")), b -> {
                    cfg.requireItemInside = !cfg.requireItemInside;
                    cfg.save();
                    rebuildWidgets();
                }).bounds(cx + 2, 184, 148, 20).build());

        Button clear = Button.builder(Component.literal("Clear this dispenser"), b -> {
            cfg.clearVisual(dim, target);
            cfg.save();
            rebuildWidgets();
        }).bounds(cx - 150, 208, 148, 20).build();
        clear.active = target != null && cfg.getVisual(dim, target) != null;
        addRenderableWidget(clear);

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(cx + 2, 208, 148, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Picked-up item shows as visual: " + (cfg.swapPickedUp ? "ON" : "OFF")), b -> {
                    cfg.swapPickedUp = !cfg.swapPickedUp;
                    cfg.save();
                    rebuildWidgets();
                }).bounds(cx - 150, 232, 300, 20).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
