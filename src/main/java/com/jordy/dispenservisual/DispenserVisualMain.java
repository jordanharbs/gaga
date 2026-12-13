package com.jordy.dispenservisual;

import net.fabricmc.api.ModInitializer;

/** Runs on both client and server so the "fire slot" mixin can read the config. */
public class DispenserVisualMain implements ModInitializer {
    @Override
    public void onInitialize() {
        VisualConfig.load();
    }
}
