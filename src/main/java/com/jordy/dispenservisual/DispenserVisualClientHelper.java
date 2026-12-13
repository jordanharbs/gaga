package com.jordy.dispenservisual;

import net.minecraft.client.Minecraft;

final class DispenserVisualClientHelper {
    private DispenserVisualClientHelper() {}

    static String currentDim() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? "none" : DispenserVisualClient.dimKey(mc.level);
    }
}
