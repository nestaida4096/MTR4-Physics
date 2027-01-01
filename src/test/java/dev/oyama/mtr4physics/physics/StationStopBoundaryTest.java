package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StationStopBoundaryTest {
    @Test
    void normalizesSmallFloatingPointPositionErrorAtRequestedStationBoundary() {
        double normalized = StationStopBoundary.normalize(
                120.42, 120.0, List.of(80.0, 120.0, 160.0), 0.75);
        assertEquals(120.0, normalized, 1.0e-9);
    }

    @Test
    void doesNotSnapWhenVehicleIsOutsideTolerance() {
        double normalized = StationStopBoundary.normalize(
                121.0, 120.0, List.of(120.0), 0.75);
        assertEquals(121.0, normalized, 1.0e-9);
    }

    @Test
    void doesNotSnapWhenMtrStopTargetIsNotAPathBoundary() {
        double normalized = StationStopBoundary.normalize(
                120.1, 120.1, List.of(120.0), 0.75);
        assertEquals(120.1, normalized, 1.0e-9);
    }

    @Test
    void choosesNearestBoundaryThatMatchesBothPositionAndTarget() {
        double normalized = StationStopBoundary.normalize(
                120.2, 120.1, List.of(119.8, 120.0, 121.0), 0.75);
        assertEquals(120.0, normalized, 1.0e-9);
    }
}
