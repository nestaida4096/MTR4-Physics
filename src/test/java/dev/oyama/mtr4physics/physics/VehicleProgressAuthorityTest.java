package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VehicleProgressAuthorityTest {
    @Test
    void clientRetainsServerProvidedProgress() {
        assertEquals(105.0,
                VehicleProgressAuthority.resolveClientWrite(true, 105.0, 108.0), 1.0e-9);
    }

    @Test
    void serverUsesItsRequestedProgress() {
        assertEquals(108.0,
                VehicleProgressAuthority.resolveClientWrite(false, 105.0, 108.0), 1.0e-9);
    }

    @Test
    void clientWithInvalidCurrentProgressUsesRequestedProgress() {
        assertEquals(108.0,
                VehicleProgressAuthority.resolveClientWrite(true, Double.NaN, 108.0), 1.0e-9);
    }
}
