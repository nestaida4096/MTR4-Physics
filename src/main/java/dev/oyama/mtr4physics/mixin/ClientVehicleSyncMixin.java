package dev.oyama.mtr4physics.mixin;

import dev.oyama.mtr4physics.physics.VehiclePhysicsRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Promotes the existing MTR vehicle update to a full motion update within a physics sync scope. */
@Mixin(targets = "org.mtr.core.data.Client", remap = false)
public abstract class ClientVehicleSyncMixin {
    @ModifyVariable(
            method = "update(Lorg/mtr/core/data/Vehicle;ZI)V",
            at = @At("HEAD"),
            argsOnly = true,
            index = 2,
            remap = false,
            require = 1
    )
    private boolean mtr4physics$forcePhysicsMotionUpdate(boolean needsUpdate) {
        return needsUpdate || VehiclePhysicsRuntime.forceMotionSyncForCurrentVehicle();
    }
}
