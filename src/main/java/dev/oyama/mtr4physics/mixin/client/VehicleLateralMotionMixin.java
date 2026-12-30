package dev.oyama.mtr4physics.mixin.client;

import dev.oyama.mtr4physics.physics.LateralMotionRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drives MTR's existing per-car render oscillation from the suspension model. */
@Mixin(targets = "org.mtr.mod.data.VehicleExtension", remap = false)
public abstract class VehicleLateralMotionMixin {
    @Inject(method = "simulate", at = @At("TAIL"), remap = false)
    private void mtr4physics$updateLateralMotion(long millisElapsed, CallbackInfo ci) {
        LateralMotionRuntime.update(this, millisElapsed);
    }
}
