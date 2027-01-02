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
    void olderRemoteTelemetryCannotReplaceNewerSamples() {
        long now = System.currentTimeMillis();
        var newer = new VehicleTelemetryApi.Snapshot("train-2", now,
                1500, 120, 470, 810, 230, true, true, true);
        var older = new VehicleTelemetryApi.Snapshot("train-2", now - 100,
                750, 10, 500, 850, 0, false, false, false);
        VehicleTelemetryApi.receiveRemote(newer);
        VehicleTelemetryApi.receiveRemote(older);

        var current = VehicleTelemetryApi.getLatest("train-2").orElseThrow();
        assertEquals(1500, current.contactLineVoltageV());
        assertEquals(120, current.motorCurrentA());
        assertTrue(current.sivAvailable());
        VehicleTelemetryApi.remove("train-2");
    }

    @Test void rejectsNegativeTelemetry() {
        assertThrows(IllegalArgumentException.class, () ->
                new VehicleTelemetryApi.Snapshot("train-1", 100,
                        -1, 0, 0, 0, 0, false, false, false));
    }
}
