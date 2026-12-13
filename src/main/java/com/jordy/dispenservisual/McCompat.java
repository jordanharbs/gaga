package com.jordy.dispenservisual;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;

/**
 * Minecraft 26.x moved some Minecraft/Gui methods around. These helpers look the methods up by name at
 * runtime (the game is unobfuscated, so names are stable), which keeps the mod compiling either way.
 */
final class McCompat {
    private McCompat() {}

    static void setScreen(Minecraft mc, Screen screen) {
        Object[] targets = {mc, mc.gui};
        for (Object t : targets) {
            if (t == null) continue;
            try {
                t.getClass().getMethod("setScreen", Screen.class).invoke(t, screen);
                return;
            } catch (ReflectiveOperationException ignored) {
            }
        }
        // Fallback: any public method taking exactly one Screen with "screen" in its name
        for (Object t : targets) {
            if (t == null) continue;
            for (Method m : t.getClass().getMethods()) {
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Screen.class
                        && m.getName().toLowerCase().contains("screen")) {
                    try {
                        m.invoke(t, screen);
                        return;
                    } catch (ReflectiveOperationException ignored) {
                    }
                }
            }
        }
        DispenserVisualClient.LOGGER.warn("Could not find a method to open a screen");
    }

    static void message(Minecraft mc, Component text) {
        Object p = mc.player;
        if (p == null) return;
        try {
            p.getClass().getMethod("displayClientMessage", Component.class, boolean.class).invoke(p, text, true);
            return;
        } catch (ReflectiveOperationException ignored) {
        }
        try {
            p.getClass().getMethod("sendSystemMessage", Component.class).invoke(p, text);
        } catch (ReflectiveOperationException ignored) {
        }
    }
}
