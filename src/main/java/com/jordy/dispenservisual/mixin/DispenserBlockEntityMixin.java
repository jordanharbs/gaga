package com.jordy.dispenservisual.mixin;

import com.jordy.dispenservisual.VisualConfig;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * REAL (not visual) behaviour: if you set a "fire slot" for a dispenser/dropper, it always fires that slot
 * (as long as the slot is not empty) instead of a random one. Works in singleplayer, LAN host, or a server
 * that has this mod installed.
 */
@Mixin(DispenserBlockEntity.class)
public abstract class DispenserBlockEntityMixin {
    @Inject(method = "getRandomSlot", at = @At("HEAD"), cancellable = true)
    private void dispenservisual$forceSlot(RandomSource random, CallbackInfoReturnable<Integer> cir) {
        DispenserBlockEntity self = (DispenserBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) return;
        int slot = VisualConfig.get().getFireSlot(level.dimension().toString(), self.getBlockPos());
        if (slot < 0 || slot >= self.getContainerSize()) return;
        if (!self.getItem(slot).isEmpty()) {
            cir.setReturnValue(slot);
        }
    }
}
