package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VehicleTelemetryApiTest {
    @Test void publishesImmutableTelemetrySnapshots() {
        var snapshot = new VehicleTelemetryApi.Snapshot("train-1", System.currentTimeMillis(),
                1500, 120, 500, 800, 250, true, true, true);
        VehicleTelemetryApi.publish(snapshot);
        assertEquals(snapshot, VehicleTelemetryApi.getLatest("train-1").orElseThrow());
        VehicleTelemetryApi.remove("train-1");
        assertTrue(VehicleTelemetryApi.getLatest("train-1").isEmpty());
    }

    @Test
    void staleRemoteTelemetryIsReportedAsUnavailable() {
        var stale = new VehicleTelemetryApi.Snapshot("stale-train",
                System.currentTimeMillis() - 10_000, 1500, 20,
                480, 820, 210, true, true, true);
        VehicleTelemetryApi.receiveRemote(stale, System.currentTimeMillis() - 10_000);
        assertTrue(VehicleTelemetryApi.getLatest("stale-train").isEmpty());
        VehicleTelemetryApi.remove("stale-train");
    }

    @Test
    void remoteFreshnessUsesLocalPacketReceiptInsteadOfServerWallClock() {
        long now = System.currentTimeMillis();
        var serverClockBehind = new VehicleTelemetryApi.Snapshot("clock-behind",
                now - 60_000, 1500, 120, 470, 810, 230, true, true, true);
        VehicleTelemetryApi.receiveRemote(serverClockBehind);
        assertEquals(serverClockBehind,
                VehicleTelemetryApi.getLatest("clock-behind").orElseThrow());

        var serverClockAhead = new VehicleTelemetryApi.Snapshot("clock-ahead",
                now + 60_000, 1500, 120, 470, 810, 230, true, true, true);
        VehicleTelemetryApi.receiveRemote(serverClockAhead);
        assertEquals(serverClockAhead,
                VehicleTelemetryApi.getLatest("clock-ahead").orElseThrow());

        VehicleTelemetryApi.remove("clock-behind");
        VehicleTelemetryApi.remove("clock-ahead");
    }

    @Test
    void latestReceivedRemoteTelemetryWinsEvenWhenServerClockMovesBackward() {
        long now = System.currentTimeMillis();
        var beforeClockAdjustment = new VehicleTelemetryApi.Snapshot("train-2", now,
                1500, 120, 470, 810, 230, true, true, true);
        var afterClockAdjustment = new VehicleTelemetryApi.Snapshot("train-2", now - 100,
                750, 10, 500, 850, 0, false, false, false);
        VehicleTelemetryApi.receiveRemote(beforeClockAdjustment);
        VehicleTelemetryApi.receiveRemote(afterClockAdjustment);

        var current = VehicleTelemetryApi.getLatest("train-2").orElseThrow();
        assertEquals(750, current.contactLineVoltageV());
        assertEquals(10, current.motorCurrentA());
        assertFalse(current.sivAvailable());
        VehicleTelemetryApi.remove("train-2");
    }

    @Test
    void solvedElectricalTelemetryUpdatesElectricalFieldsAndPreservesPneumaticPressure() {
        VehicleTelemetryApi.publish(new VehicleTelemetryApi.Snapshot("solved-train",
                System.currentTimeMillis(), 1500, 20, 475, 830, 180,
                true, true, false));
        var solved = new ElectricalSystemModel.VehicleState(
                true, true, true, false, 0.82);

        VehicleTelemetryApi.publishSolvedElectrical("solved-train", 1230, 64, solved);

        var current = VehicleTelemetryApi.getLatest("solved-train").orElseThrow();
        assertEquals(1230, current.contactLineVoltageV(), 1.0e-9);
        assertEquals(64, current.motorCurrentA(), 1.0e-9);
        assertEquals(475, current.brakePipePressureKpa(), 1.0e-9);
        assertEquals(830, current.mainReservoirPressureKpa(), 1.0e-9);
        assertEquals(180, current.brakeCylinderPressureKpa(), 1.0e-9);
        assertEquals(0.82, current.tractionPowerFactor(), 1.0e-9);
        assertTrue(current.pneumaticDataAvailable());
        VehicleTelemetryApi.remove("solved-train");
    }

    @Test
    void failedPhysicsTickMarksTelemetryUnavailableInsteadOfReusingOldValues() {
        VehicleTelemetryApi.publish(new VehicleTelemetryApi.Snapshot("failed-train",
                System.currentTimeMillis(), 1500, 80, 480, 820, 210,
                true, true, true));
        VehicleTelemetryApi.markUnavailable("failed-train");

        var current = VehicleTelemetryApi.getLatest("failed-train").orElseThrow();
        assertFalse(current.electricalDataAvailable());
        assertFalse(current.pneumaticDataAvailable());
        assertFalse(current.tractionAvailable());
        assertEquals(480, current.brakePipePressureKpa(), 1.0e-9);
        assertEquals(820, current.mainReservoirPressureKpa(), 1.0e-9);
        assertEquals(210, current.brakeCylinderPressureKpa(), 1.0e-9);
        VehicleTelemetryApi.remove("failed-train");
    }

    @Test void rejectsNegativeTelemetry() {
        assertThrows(IllegalArgumentException.class, () ->
                new VehicleTelemetryApi.Snapshot("train-1", 100,
                        -1, 0, 0, 0, 0, false, false, false));
    }
}
