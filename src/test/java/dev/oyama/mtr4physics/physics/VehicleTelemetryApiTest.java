package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VehicleTelemetryApiTest {
    @Test void publishesImmutableTelemetrySnapshots() {
        var snapshot = new VehicleTelemetryApi.Snapshot("train-1", 100,
                1500, 120, 500, 800, 250, true, true, true);
        VehicleTelemetryApi.publish(snapshot);
        assertEquals(snapshot, VehicleTelemetryApi.getLatest("train-1").orElseThrow());
        VehicleTelemetryApi.remove("train-1");
        assertTrue(VehicleTelemetryApi.getLatest("train-1").isEmpty());
    }

    @Test void rejectsNegativeTelemetry() {
        assertThrows(IllegalArgumentException.class, () ->
                new VehicleTelemetryApi.Snapshot("train-1", 100,
                        -1, 0, 0, 0, 0, false, false, false));
    }
}
