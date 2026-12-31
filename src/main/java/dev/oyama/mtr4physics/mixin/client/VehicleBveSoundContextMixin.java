package dev.oyama.mtr4physics.mixin.client;

import dev.oyama.mtr4physics.sound.BveMotorSoundContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Associates each MTR per-car BVE sound update with its authoritative vehicle telemetry. */
@Mixin(targets = "org.mtr.mod.data.VehicleExtension", remap = false)
public abstract class VehicleBveSoundContextMixin {

    @Inject(method = "playMotorSound", at = @At("HEAD"), remap = false)
    private void mtr4physics$beginBveSoundContext(
            @Coerce Object vehicleResource,
            int carNumber,
            @Coerce Object bogiePosition,
            CallbackInfo ci
    ) {
        BveMotorSoundContext.begin(this, carNumber);
    }

    @Inject(method = "playMotorSound", at = @At("RETURN"), remap = false)
    private void mtr4physics$endBveSoundContext(
            @Coerce Object vehicleResource,
            int carNumber,
            @Coerce Object bogiePosition,
            CallbackInfo ci
    ) {
        BveMotorSoundContext.end();
    }
}
