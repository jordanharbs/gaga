package com.jordy.dispenservisual;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Saved to config/dispenservisual.json. Dispensers are remembered per dimension + block position. */
public final class VisualConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("dispenservisual.json");
    private static VisualConfig instance = new VisualConfig();

    public boolean enabled = true;
    /** If true, the visual only applies while the chosen item is inside that dispenser (as last seen when you opened it). */
    public boolean requireItemInside = false;
    /** If true, the item you pick up from a configured dispenser also shows as the visual item in your inventory. */
    public boolean swapPickedUp = true;
    /** dimension -> (block pos as long -> item id) */
    public Map<String, Map<Long, String>> dispensers = new HashMap<>();

    public static VisualConfig get() {
        return instance;
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                VisualConfig loaded = GSON.fromJson(Files.readString(FILE), VisualConfig.class);
                if (loaded != null) {
                    if (loaded.dispensers == null) loaded.dispensers = new HashMap<>();
                    instance = loaded;
                }
            }
        } catch (Exception e) {
            DispenserVisualClient.LOGGER.warn("Could not read config, using defaults", e);
        }
    }

    public void save() {
        try {
            Files.writeString(FILE, GSON.toJson(this));
        } catch (IOException e) {
            DispenserVisualClient.LOGGER.warn("Could not save config", e);
        }
    }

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

    public static Item parse(String id) {
        if (id == null) return null;
        Identifier ident = Identifier.tryParse(id);
        if (ident == null) return null;
        Item item = BuiltInRegistries.ITEM.getValue(ident);
        return item == Items.AIR ? null : item;
    }
}
