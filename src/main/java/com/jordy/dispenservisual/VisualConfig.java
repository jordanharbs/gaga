package com.jordy.dispenservisual;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Saved to config/dispenservisual.json. Dispensers are remembered per dimension + block position. */
public final class VisualConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("dispenservisual");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("dispenservisual.json");
    private static VisualConfig instance = new VisualConfig();

    public boolean enabled = true;
    /** Visual only applies while the chosen item is inside that dispenser (as last seen when you opened it). */
    public boolean requireItemInside = false;
    /** The item you pick up from a configured dispenser also shows as the visual item in your inventory. */
    public boolean swapPickedUp = true;
    /** dimension -> (block pos as long -> item id) */
    public Map<String, Map<Long, String>> dispensers = new HashMap<>();
    /** dimension -> (block pos as long -> slot index 0-8). REAL behaviour, see the mixin. */
    public Map<String, Map<Long, Integer>> fireSlots = new ConcurrentHashMap<>();

    public record Entry(String dim, BlockPos pos, Item item, int slot) {}

    public static VisualConfig get() {
        return instance;
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                VisualConfig loaded = GSON.fromJson(Files.readString(FILE), VisualConfig.class);
                if (loaded != null) {
                    if (loaded.dispensers == null) loaded.dispensers = new HashMap<>();
                    Map<String, Map<Long, Integer>> fixed = new ConcurrentHashMap<>();
                    if (loaded.fireSlots != null) {
                        for (Map.Entry<String, Map<Long, Integer>> e : loaded.fireSlots.entrySet()) {
                            fixed.put(e.getKey(), new ConcurrentHashMap<>(e.getValue()));
                        }
                    }
                    loaded.fireSlots = fixed;
                    instance = loaded;
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read config, using defaults", e);
        }
    }

    public void save() {
        try {
            Files.writeString(FILE, GSON.toJson(this));
        } catch (IOException e) {
            LOGGER.warn("Could not save config", e);
        }
    }

    // ---- visual item

    public Item getVisual(String dim, BlockPos pos) {
        Map<Long, String> map = dispensers.get(dim);
        if (map == null) return null;
        return parse(map.get(pos.asLong()));
    }

    public void setVisual(String dim, BlockPos pos, Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        dispensers.computeIfAbsent(dim, k -> new HashMap<>()).put(pos.asLong(), id.toString());
    }

    public void clearVisual(String dim, BlockPos pos) {
        Map<Long, String> map = dispensers.get(dim);
        if (map != null) map.remove(pos.asLong());
    }

    // ---- fire slot (real)

    /** @return slot 0-8, or -1 for "random" (vanilla). Safe to call from the server thread. */
    public int getFireSlot(String dim, BlockPos pos) {
        Map<Long, Integer> map = fireSlots.get(dim);
        if (map == null) return -1;
        Integer v = map.get(pos.asLong());
        return v == null ? -1 : v;
    }

    public void setFireSlot(String dim, BlockPos pos, int slot) {
        if (slot < 0) {
            Map<Long, Integer> map = fireSlots.get(dim);
            if (map != null) map.remove(pos.asLong());
        } else {
            fireSlots.computeIfAbsent(dim, k -> new ConcurrentHashMap<>()).put(pos.asLong(), slot);
        }
    }

    // ---- listing

    /** Every dispenser that has a visual and/or a fire slot. */
    public List<Entry> entries() {
        Set<String> keys = new HashSet<>();
        List<Entry> out = new ArrayList<>();
        for (String dim : dispensers.keySet()) {
            for (Long l : dispensers.get(dim).keySet()) keys.add(dim + "|" + l);
        }
        for (String dim : fireSlots.keySet()) {
            for (Long l : fireSlots.get(dim).keySet()) keys.add(dim + "|" + l);
        }
        for (String key : keys) {
            int cut = key.lastIndexOf('|');
            String dim = key.substring(0, cut);
            BlockPos pos = BlockPos.of(Long.parseLong(key.substring(cut + 1)));
            out.add(new Entry(dim, pos, getVisual(dim, pos), getFireSlot(dim, pos)));
        }
        out.sort((a, b) -> {
            int c = a.dim().compareTo(b.dim());
            if (c != 0) return c;
            return Long.compare(a.pos().asLong(), b.pos().asLong());
        });
        return out;
    }

    public void remove(String dim, BlockPos pos) {
        clearVisual(dim, pos);
        setFireSlot(dim, pos, -1);
    }

    public static Item parse(String id) {
        if (id == null) return null;
        Identifier ident = Identifier.tryParse(id);
        if (ident == null) return null;
        Item item = BuiltInRegistries.ITEM.getValue(ident);
        return item == Items.AIR ? null : item;
    }
}
