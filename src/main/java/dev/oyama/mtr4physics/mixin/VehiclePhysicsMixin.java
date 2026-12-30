package dev.oyama.mtr4physics.mixin;

import dev.oyama.mtr4physics.physics.VehiclePhysicsRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Hooks the server-authoritative movement step in the pinned MTR core Vehicle. */
@Mixin(targets = "org.mtr.core.data.Vehicle", remap = false)
public abstract class VehiclePhysicsMixin {
    @Unique
    private double mtr4physics$speedAtStart;

    @Inject(method = "simulateMoving", at = @At("HEAD"), remap = false)
    private void mtr4physics$captureSpeed(long millisElapsed, @Coerce Object vehiclePositions,
                                          int currentIndex, CallbackInfo ci) {
        try {
            java.lang.reflect.Field field = findField(getClass(), "speed");
            mtr4physics$speedAtStart = field.getDouble(this);
        } catch (ReflectiveOperationException ignored) {
            mtr4physics$speedAtStart = 0;
        }
    }

    @Inject(method = "simulateMoving", at = @At("TAIL"), remap = false)
    private void mtr4physics$applyPhysics(long millisElapsed, @Coerce Object vehiclePositions,
                                          int currentIndex, CallbackInfo ci) {
        VehiclePhysicsRuntime.apply(this, mtr4physics$speedAtStart, millisElapsed);
    }

    @Unique
    private static java.lang.reflect.Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                java.lang.reflect.Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
