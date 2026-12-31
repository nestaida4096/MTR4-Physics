package dev.oyama.mtr4physics.physics;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * JCM Vehicle Scripting bridge.
 *
 * Accepts the VehicleWrapper object itself so JavaScript never has to convert
 * its 64-bit vehicle ID through a floating-point Number.
 */
public final class VehicleStateJcmApi {
    private VehicleStateJcmApi() {}

    /** Returns the requested car state, or null until an authoritative snapshot is available. */
    public static VehicleStateApi.State getState(Object vehicleWrapper, int carIndex) {
        if (vehicleWrapper == null || carIndex < 0) return null;
        try {
            Method getId = vehicleWrapper.getClass().getMethod("getId");
            Object rawId = getId.invoke(vehicleWrapper);
            if (!(rawId instanceof Number number)) return null;
            return VehicleStateApi.getState(number.longValue(), carIndex).orElse(null);
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException
                 | RuntimeException exception) {
            return null;
        }
    }

    /** Convenience overload for the first car (car index 0). */
    public static VehicleStateApi.State getState(Object vehicleWrapper) {
        return getState(vehicleWrapper, 0);
    }
}
