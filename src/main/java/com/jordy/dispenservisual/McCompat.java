package com.jordy.dispenservisual;

import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/**
 * Item icons: the name of the "draw an item" method changed between versions
 * (renderItem / item / fakeItem), so it is looked up by name once at runtime.
 */
final class McCompat {
    private static Method itemMethod;
    private static boolean searched;

    private McCompat() {}

    static void drawItem(Object graphics, ItemStack stack, int x, int y) {
        if (!searched) {
            searched = true;
            String[] names = {"fakeItem", "item", "renderFakeItem", "renderItem"};
            outer:
            for (String name : names) {
                for (Method m : graphics.getClass().getMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (m.getName().equals(name) && p.length == 3
                            && p[0] == ItemStack.class && p[1] == int.class && p[2] == int.class) {
                        itemMethod = m;
                        break outer;
                    }
                }
            }
            if (itemMethod == null) {
                DispenserVisualClient.LOGGER.warn("Could not find an item-drawing method; menu icons disabled");
            }
        }
        if (itemMethod == null) return;
        try {
            itemMethod.invoke(graphics, stack, x, y);
        } catch (ReflectiveOperationException ignored) {
        }
    }
}
