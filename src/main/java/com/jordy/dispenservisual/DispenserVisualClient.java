package com.jordy.dispenservisual;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client-only visual swap. When an item entity pops out of a dispenser you configured,
 * the item it shows on YOUR screen is replaced with the one you chose. The server is never touched.
 */
public class DispenserVisualClient implements ClientModInitializer {
    public static final String MOD_ID = "dispenservisual";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static KeyMapping toggleKey;
    private static KeyMapping menuKey;

    /** entity id -> item it should look like */
    private final Map<Integer, Item> tracked = new HashMap<>();
    /** "dimension|pos" -> item types seen inside that dispenser the last time you opened it */
    private final Map<String, Set<Item>> seenContents = new HashMap<>();

    @Override
    public void onInitializeClient() {
        VisualConfig.load();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        toggleKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.dispenservisual.toggle", InputConstants.KEY_V, category));
        menuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.dispenservisual.menu", InputConstants.KEY_B, category));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> watchDispenserScreen(client, screen));
    }

    public static String dimKey(ClientLevel level) {
        return level.dimension().toString();
    }

    private static String contentsKey(String dim, BlockPos pos) {
        return dim + "|" + pos.asLong();
    }

    // ------------------------------------------------------------ ticking

    private void onTick(Minecraft client) {
        VisualConfig cfg = VisualConfig.get();

        while (toggleKey.consumeClick()) {
            cfg.enabled = !cfg.enabled;
            cfg.save();
            if (!cfg.enabled) tracked.clear();
            McCompat.message(client,
                    Component.literal("Dispenser visuals: " + (cfg.enabled ? "ON" : "OFF")));
        }

        while (menuKey.consumeClick()) {
            if (client.level != null) {
                McCompat.setScreen(client, new DispenserVisualScreen(findLookedAtDispenser(client)));
            }
        }

        ClientLevel level = client.level;
        if (level == null) {
            tracked.clear();
            return;
        }
        if (!cfg.enabled) return;

        detectNewDrops(level, cfg);
        applyTracked(level);
    }

    private BlockPos findLookedAtDispenser(Minecraft client) {
        HitResult hit = client.hitResult;
        if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = bhr.getBlockPos();
            if (client.level.getBlockState(pos).getBlock() instanceof DispenserBlock) return pos; // dispenser + dropper
        }
        return null;
    }

    /** Looks for brand-new item entities right in front of each configured dispenser. */
    private void detectNewDrops(ClientLevel level, VisualConfig cfg) {
        String dim = dimKey(level);
        Map<Long, String> configured = cfg.dispensers.get(dim);
        if (configured == null || configured.isEmpty()) return;

        for (Map.Entry<Long, String> entry : configured.entrySet()) {
            BlockPos pos = BlockPos.of(entry.getKey());
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof DispenserBlock)) continue;

            Item visual = VisualConfig.parse(entry.getValue());
            if (visual == null) continue;

            if (cfg.requireItemInside) {
                Set<Item> inside = seenContents.get(contentsKey(dim, pos));
                if (inside == null || !inside.contains(visual)) continue;
            }

            Direction facing = state.getValue(DispenserBlock.FACING);
            AABB front = new AABB(pos.relative(facing)).inflate(0.3);
            List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, front);
            for (ItemEntity e : items) {
                if (e.tickCount <= 4 && !tracked.containsKey(e.getId())) {
                    tracked.put(e.getId(), visual);
                }
            }
        }
    }

    /** Keeps the swapped item applied (the server's entity data packet can arrive after we swap). */
    private void applyTracked(ClientLevel level) {
        Iterator<Map.Entry<Integer, Item>> it = tracked.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Item> entry = it.next();
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof ItemEntity itemEntity) || itemEntity.isRemoved()) {
                it.remove();
                continue;
            }
            Item visual = entry.getValue();
            ItemStack current = itemEntity.getItem();
            if (current.getItem() != visual) {
                int count = Math.min(Math.max(current.getCount(), 1), visual.getDefaultMaxStackSize());
                itemEntity.setItem(new ItemStack(visual, count));
            }
        }
    }

    // ------------------------------------------------------------ remembering dispenser contents

    private void watchDispenserScreen(Minecraft client, Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) return;
        if (!(containerScreen.getMenu() instanceof DispenserMenu menu)) return;
        if (client.level == null || !(client.hitResult instanceof BlockHitResult bhr)) return;

        String key = contentsKey(dimKey(client.level), bhr.getBlockPos());
        ScreenEvents.afterTick(screen).register(s -> {
            Set<Item> found = new HashSet<>();
            for (int i = 0; i < 9; i++) { // dispenser/dropper container slots are 0-8
                ItemStack stack = menu.getSlot(i).getItem();
                if (!stack.isEmpty()) found.add(stack.getItem());
            }
            seenContents.put(key, found);
        });
    }
}
