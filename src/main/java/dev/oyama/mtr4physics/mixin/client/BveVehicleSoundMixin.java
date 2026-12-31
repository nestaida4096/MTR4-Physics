package dev.oyama.mtr4physics.mixin.client;

import dev.oyama.mtr4physics.sound.BveMotorSoundContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.OptionalDouble;

/**
 * Adjusts only the signed motor-output argument supplied to MTR's existing
 * BVE4/BVE5/6 data evaluators. CSV parsing, sample selection and loop playback
 * remain native MTR behavior.
 */
@Mixin(targets = "org.mtr.mod.sound.BveVehicleSound", remap = false)
public abstract class BveVehicleSoundMixin {

    @ModifyArg(
            method = "playMotorSound",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/mtr/mod/sound/BveMotorDataBase;getVolume(IFF)F",
                    remap = false
            ),
            index = 2,
            remap = false
    )
    private float mtr4physics$usePhysicsCurrentForVolume(float nativeOutput) {
        OptionalDouble output = BveMotorSoundContext.currentMotorOutput();
        return output.isPresent() ? (float) output.getAsDouble() : nativeOutput;
    }

    @ModifyArg(
            method = "playMotorSound",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/mtr/mod/sound/BveMotorDataBase;getPitch(IFF)F",
                    remap = false
            ),
            index = 2,
            remap = false
    )
    private float mtr4physics$usePhysicsCurrentForPitch(float nativeOutput) {
        OptionalDouble output = BveMotorSoundContext.currentMotorOutput();
        return output.isPresent() ? (float) output.getAsDouble() : nativeOutput;
    }
}
