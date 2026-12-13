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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Jordy Client - client-only visual swap.
 *  1. Item entities that pop out of a configured dispenser look like your chosen item.
 *  2. When you pick one up, the stack that lands in your inventory also looks like your chosen item
 *     (and turns back to the real item while any screen is open, so moving it around never glitches).
 * The server is never touched, so the real item is still what you actually own.
 */
public class DispenserVisualClient implements ClientModInitializer {
    public static final String MOD_ID = "dispenservisual";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static KeyMapping toggleKey;
    private static KeyMapping menuKey;

    /** A dropped item entity we are disguising. */
    private static final class Tracked {
        final Item visual;
        Item real; // learned once the server's entity data arrives
        double x, y, z;

        Tracked(Item visual, ItemEntity e) {
            this.visual = visual;
            this.x = e.getX();
            this.y = e.getY();
            this.z = e.getZ();
        }
    }

    /** A picked-up item we are waiting to see arrive in the inventory. */
    private static final class Pending {
        final Item real, visual;
        int ticksLeft = 40;

        Pending(Item real, Item visual) {
            this.real = real;
            this.visual = visual;
        }
    }

    /** An inventory slot we are disguising. */
    private static final class SlotSwap {
        final Item real, visual;

        SlotSwap(Item real, Item visual) {
            this.real = real;
            this.visual = visual;
        }
    }

    private final Map<Integer, Tracked> tracked = new HashMap<>();
    private final List<Pending> pending = new ArrayList<>();
    private final Map<Integer, SlotSwap> swaps = new HashMap<>();
    /** "dimension|pos" -> item types seen inside that dispenser the last time you opened it */
    private final Map<String, Set<Item>> seenContents = new HashMap<>();

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        toggleKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.dispenservisual.toggle", InputConstants.KEY_V, category));
        menuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.dispenservisual.menu", InputConstants.KEY_RSHIFT, category));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> watchDispenserScreen(client, screen));
        ClientLog.add("Jordy Client loaded", ClientLog.ACCENT);
    }

    public static String dimKey(ClientLevel level) {
        return level.dimension().toString();
    }

    private static String contentsKey(String dim, BlockPos pos) {
        return dim + "|" + pos.asLong();
    }

    private static String nameOf(Item item) {
        return item.getDefaultInstance().getHoverName().getString();
    }

    private static String fmt(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    // ------------------------------------------------------------ ticking

    private void onTick(Minecraft client) {
        VisualConfig cfg = VisualConfig.get();

        while (toggleKey.consumeClick()) {
            cfg.enabled = !cfg.enabled;
            cfg.save();
            if (cfg.enabled) ClientLog.good("Visuals ON");
            else ClientLog.bad("Visuals OFF");
        }

        while (menuKey.consumeClick()) {
            if (client.level != null) {
                client.gui.setScreen(new JordyClientScreen(findLookedAtDispenser(client), dimKey(client.level)));
            }
        }

        ClientLevel level = client.level;
        LocalPlayer player = client.player;
        if (level == null || player == null) {
            tracked.clear();
            pending.clear();
            swaps.clear();
            return;
        }

        boolean screenOpen = client.gui.screen() != null;

        if (!cfg.enabled) {
            tracked.clear();
            pending.clear();
            restoreSwaps(player);
            return;
        }

        detectNewDrops(level, cfg);
        applyTracked(level, player, cfg);

        if (cfg.swapPickedUp) {
            processPending(player);
            if (screenOpen) {
                revertToReal(player); // no disguise while any screen is open -> no glitching
            } else {
                maintainSwaps(player);
            }
        } else {
            pending.clear();
            restoreSwaps(player);
        }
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
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, front)) {
                if (e.tickCount <= 4 && !tracked.containsKey(e.getId())) {
                    tracked.put(e.getId(), new Tracked(visual, e));
                    ClientLog.good("Dispenser " + fmt(pos) + " fired -> shown as " + nameOf(visual));
                }
            }
        }
    }

    /** Keeps the swapped item applied (the server's entity data packet can arrive after we swap). */
    private void applyTracked(ClientLevel level, LocalPlayer player, VisualConfig cfg) {
        Iterator<Map.Entry<Integer, Tracked>> it = tracked.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Tracked> entry = it.next();
            Tracked t = entry.getValue();
            Entity entity = level.getEntity(entry.getKey());

            if (!(entity instanceof ItemEntity itemEntity) || itemEntity.isRemoved()) {
                // Gone. If it vanished right next to us, treat it as picked up.
                if (cfg.swapPickedUp && t.real != null && t.real != t.visual
                        && player.distanceToSqr(t.x, t.y, t.z) < 6.25) {
                    pending.add(new Pending(t.real, t.visual));
                }
                it.remove();
                continue;
            }

            t.x = itemEntity.getX();
            t.y = itemEntity.getY();
            t.z = itemEntity.getZ();

            ItemStack current = itemEntity.getItem();
            if (t.real == null && !current.isEmpty() && current.getItem() != t.visual) {
                t.real = current.getItem();
            }
            if (current.getItem() != t.visual) {
                int count = Math.min(Math.max(current.getCount(), 1), t.visual.getDefaultMaxStackSize());
                itemEntity.setItem(new ItemStack(t.visual, count));
            }
        }
    }

    // ------------------------------------------------------------ inventory visual

    /** After a pickup, find the stack of the real item in the inventory and disguise it. */
    private void processPending(LocalPlayer player) {
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            boolean done = false;
            // 0-8 hotbar, 9-35 main inventory
            for (int slot = 0; slot < 36 && !done; slot++) {
                if (swaps.containsKey(slot)) continue;
                ItemStack stack = player.getInventory().getItem(slot);
                if (!stack.isEmpty() && stack.getItem() == p.real) {
                    swaps.put(slot, new SlotSwap(p.real, p.visual));
                    ClientLog.good("Picked up -> inventory shows " + nameOf(p.visual));
                    done = true;
                }
            }
            if (done || --p.ticksLeft <= 0) it.remove();
        }
    }

    /** Re-applies the disguise if the server resends the slot, and forgets slots that changed. */
    private void maintainSwaps(LocalPlayer player) {
        Iterator<Map.Entry<Integer, SlotSwap>> it = swaps.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, SlotSwap> entry = it.next();
            int slot = entry.getKey();
            SlotSwap swap = entry.getValue();
            ItemStack stack = player.getInventory().getItem(slot);

            if (stack.getItem() == swap.real && !stack.isEmpty()) {
                int count = Math.min(stack.getCount(), swap.visual.getDefaultMaxStackSize());
                player.getInventory().setItem(slot, new ItemStack(swap.visual, count));
            } else if (stack.getItem() != swap.visual) {
                it.remove(); // you moved/used it; stop tracking
            }
        }
    }

    /** Shows the real items while a screen is open, but keeps the records so the disguise comes back after. */
    private void revertToReal(LocalPlayer player) {
        for (Map.Entry<Integer, SlotSwap> entry : swaps.entrySet()) {
            int slot = entry.getKey();
            SlotSwap swap = entry.getValue();
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && stack.getItem() == swap.visual) {
                player.getInventory().setItem(slot, new ItemStack(swap.real, stack.getCount()));
            }
        }
    }

    /** Puts the real items back on screen for good (toggle off / setting off). */
    private void restoreSwaps(LocalPlayer player) {
        if (swaps.isEmpty()) return;
        revertToReal(player);
        swaps.clear();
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
