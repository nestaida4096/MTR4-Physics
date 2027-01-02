package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class VehicleStateApiTest {
    public static final class FakeVehicleWrapper {
        private final long id;
        public FakeVehicleWrapper(long id) { this.id = id; }
        public long getId() { return id; }
    }

    @Test void exposesVoltagePerCarCurrentAndPneumaticPressuresWithLongId() {
        long vehicleId = 9_007_199_254_741_117L; // Greater than JavaScript's exact integer range.
        VehicleStateApi.publish(vehicleId, 1500, List.of(12.5, -8.0, 0.0),
                480, 820, 210);
        var first = VehicleStateApi.getState(vehicleId, 0).orElseThrow();
        assertEquals(vehicleId, first.vehicleId());
        assertEquals(1500, first.contactLineVoltageV());
        assertEquals(12.5, first.motorCurrentA());
        assertEquals(480, first.brakePipePressureKpa());
        assertEquals(820, first.mainReservoirPressureKpa());
        assertEquals(210, first.brakeCylinderPressureKpa());
        assertEquals(-8.0, VehicleStateApi.getMotorCurrentA(vehicleId, 1).orElseThrow());
        assertTrue(VehicleStateApi.getState(vehicleId, 3).isEmpty());

        var fromWrapper = VehicleStateJcmApi.getState(new FakeVehicleWrapper(vehicleId), 1);
        assertNotNull(fromWrapper);
        assertEquals(vehicleId, fromWrapper.vehicleId());
        assertEquals(-8.0, fromWrapper.motorCurrentA());
        assertNull(VehicleStateJcmApi.getState(new FakeVehicleWrapper(vehicleId), 3));
        VehicleStateApi.remove(vehicleId);
    }

    @Test
    void staleRemoteTelemetryIsReportedAsUnavailable() {
        long vehicleId = Long.MIN_VALUE + 4567;
        var stale = new VehicleStateApi.Snapshot(vehicleId,
                System.currentTimeMillis() - 10_000, 1500,
                List.of(10.0), 480, 820, 210);
        VehicleStateApi.receiveRemote(stale, System.currentTimeMillis() - 10_000);

        assertTrue(VehicleStateApi.getState(vehicleId, 0).isEmpty());
        assertTrue(VehicleStateApi.getContactLineVoltageV(vehicleId).isEmpty());
        assertTrue(VehicleStateApi.getMotorCurrentA(vehicleId, 0).isEmpty());
        assertTrue(VehicleStateApi.getBrakePipePressureKpa(vehicleId).isEmpty());
        assertTrue(VehicleStateApi.getMainReservoirPressureKpa(vehicleId).isEmpty());
        assertTrue(VehicleStateApi.getBrakeCylinderPressureKpa(vehicleId).isEmpty());
        VehicleStateApi.remove(vehicleId);
    }

    @Test
    void latestReceivedRemoteStateWinsWhenServerClockMovesBackward() {
        long vehicleId = Long.MIN_VALUE + 9876;
        long now = System.currentTimeMillis();
        var beforeClockAdjustment = new VehicleStateApi.Snapshot(vehicleId, now, 1500,
                List.of(20.0), 470, 810, 230);
        var afterClockAdjustment = new VehicleStateApi.Snapshot(vehicleId, now - 100, 750,
                List.of(5.0), 500, 850, 0);
        VehicleStateApi.receiveRemote(beforeClockAdjustment);
        VehicleStateApi.receiveRemote(afterClockAdjustment);

        assertEquals(750, VehicleStateApi.getContactLineVoltageV(vehicleId).orElseThrow());
        assertEquals(5.0, VehicleStateApi.getMotorCurrentA(vehicleId, 0).orElseThrow());
        VehicleStateApi.remove(vehicleId);
    }

    @Test void acceptsRemoteSnapshotsForClientScripts() {
        long vehicleId = Long.MIN_VALUE + 12345;
        var snapshot = new VehicleStateApi.Snapshot(vehicleId, System.currentTimeMillis(), 750,
                List.of(3.25, -1.5), 500, 840, 180);
        VehicleStateApi.receiveRemote(snapshot);
        assertEquals(vehicleId, VehicleStateApi.getState(vehicleId, 1).orElseThrow().vehicleId());
        assertEquals(-1.5, VehicleStateJcmApi.getState(new FakeVehicleWrapper(vehicleId), 1).motorCurrentA());
        VehicleStateApi.clearRemote();
        assertTrue(VehicleStateApi.getState(vehicleId, 0).isEmpty());
    }
}
