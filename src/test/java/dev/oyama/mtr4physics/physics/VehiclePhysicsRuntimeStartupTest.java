package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehiclePhysicsRuntimeStartupTest {
    @Test
    void neutralAndServiceBrakeNotchesUsePositiveP5EquivalentStartupProbe() {
        assertEquals(1.0, VehiclePhysicsRuntime.startupTractionProbeScale(0), 1.0e-9);
        assertEquals(1.0, VehiclePhysicsRuntime.startupTractionProbeScale(-1), 1.0e-9);
        assertEquals(1.0, VehiclePhysicsRuntime.startupTractionProbeScale(-5), 1.0e-9);
        assertEquals(1.0, VehiclePhysicsRuntime.startupTractionProbeScale(-7), 1.0e-9);
    }

    @Test
    void positiveTractionNotchesKeepTheirDemandScale() {
        assertEquals(0.6, VehiclePhysicsRuntime.startupTractionProbeScale(3), 1.0e-9);
        assertEquals(1.0, VehiclePhysicsRuntime.startupTractionProbeScale(5), 1.0e-9);
        assertEquals(1.4, VehiclePhysicsRuntime.startupTractionProbeScale(7), 1.0e-9);
    }

    @Test
    void neutralAndServiceBrakeDoNotGateDoorCloseStartup() {
        assertTrue(VehiclePhysicsRuntime.startupCanProceedWithoutTraction(0));
        assertTrue(VehiclePhysicsRuntime.startupCanProceedWithoutTraction(-1));
        assertTrue(VehiclePhysicsRuntime.startupCanProceedWithoutTraction(-5));
        assertTrue(VehiclePhysicsRuntime.startupCanProceedWithoutTraction(-7));
        assertFalse(VehiclePhysicsRuntime.startupCanProceedWithoutTraction(1));
        assertFalse(VehiclePhysicsRuntime.startupCanProceedWithoutTraction(-8));
    }

    @Test
    void emergencyBrakeDoesNotPassTheStartupTractionProbe() {
        assertEquals(0.0, VehiclePhysicsRuntime.startupTractionProbeScale(-8), 1.0e-9);
    }
}
