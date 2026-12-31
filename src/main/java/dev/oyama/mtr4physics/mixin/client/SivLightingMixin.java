package dev.oyama.mtr4physics.mixin.client;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Gates MTR's dedicated LIGHT render stage when the vehicle's server-reported
 * auxiliary inverter (SIV) is unavailable. MTR's INTERIOR/EXTERIOR geometry
 * remains untouched; ALWAYS_ON_LIGHT warning/door indicators remain available.
 */
@Mixin(targets = "org.mtr.mod.resource.ModelPropertiesPart", remap = false)
public abstract class SivLightingMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private void mtr4physics$gateSivLights(
            @Coerce Object texture,
            @Coerce Object storedMatrixTransformations,
            @Coerce Object vehicle,
            int carNumber,
            int[] scrollingDisplayIndexTracker,
            int light,
            @Coerce Object openDoorways,
            boolean fromResourcePackCreator,
            CallbackInfo ci
    ) {
        if (vehicle == null) return;
        try {
            Object renderStage = readField(this, "renderStage");
            if (renderStage == null || !"LIGHT".equals(renderStage.toString())) return;

            Object idValue;
            try {
                Method getId = vehicle.getClass().getMethod("getId");
                idValue = getId.invoke(vehicle);
            } catch (NoSuchMethodException ignored) {
                idValue = readField(vehicle, "id");
            }
            if (!(idValue instanceof Number number)) return;

            if (!MTR4PhysicsClient.isSivAvailable(number.longValue())) {
                ci.cancel();
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Fail open: if MTR changes its model schema, retain native rendering.
        }
    }

    private static Object readField(Object target, String name) throws ReflectiveOperationException {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
