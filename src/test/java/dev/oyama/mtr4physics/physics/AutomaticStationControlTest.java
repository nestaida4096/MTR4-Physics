package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutomaticStationControlTest {
    @Test
    void matchesNativeStationDwellDoorOpenWindow() {
        assertEquals(45_800, AutomaticStationControl.doorCloseTimeMillis(50_000));
        assertFalse(AutomaticStationControl.shouldOpenDoors(999, 50_000));
        assertTrue(AutomaticStationControl.shouldOpenDoors(1_000, 50_000));
        assertTrue(AutomaticStationControl.shouldOpenDoors(45_799, 50_000));
        assertFalse(AutomaticStationControl.shouldOpenDoors(45_800, 50_000));
    }

    @Test
    void shortDwellDoesNotRequestDoorsBeforeTheCloseWindow() {
        assertEquals(750, AutomaticStationControl.doorCloseTimeMillis(1_500));
        assertFalse(AutomaticStationControl.shouldOpenDoors(1_000, 1_500));
        assertTrue(AutomaticStationControl.shouldCloseDoors(750, 1_500));
    }

    @Test
    void doorCloseSettleTimeIsNotConsumedOnTheClosingTick() {
        long closeTime = AutomaticStationControl.DOOR_MOVE_TIME_MILLIS
                + AutomaticStationControl.DOOR_OPEN_DELAY_MILLIS;
        assertEquals(closeTime, AutomaticStationControl.advanceDoorCloseTimer(
                closeTime, 100, true));
        assertEquals(closeTime - 100, AutomaticStationControl.advanceDoorCloseTimer(
                closeTime, 100, false));
        assertEquals(0, AutomaticStationControl.advanceDoorCloseTimer(
                50, 100, false));
    }

    @Test
    void departureRequiresDwellCompletionDoorClosureSettleAndClearTrack() {
        assertFalse(AutomaticStationControl.canDepart(
                true, 40_000, 50_000, 0, false, true));
        assertFalse(AutomaticStationControl.canDepart(
                true, 50_000, 50_000, 1, false, true));
        assertFalse(AutomaticStationControl.canDepart(
                true, 50_000, 50_000, 0, true, true));
        assertFalse(AutomaticStationControl.canDepart(
                true, 50_000, 50_000, 0, false, false));
        assertTrue(AutomaticStationControl.canDepart(
                true, 50_000, 50_000, 0, false, true));
    }

    @Test
    void signalStopCanDepartOnceTrackAndDoorsAreClearWithoutPlatformDwell() {
        assertTrue(AutomaticStationControl.canDepart(
                false, 0, 0, 0, false, true));
        assertFalse(AutomaticStationControl.canDepart(
                false, 0, 0, 0, false, false));
    }

    @Test
    void departureSeedExceedsAutomaticStartingTransitionThreshold() {
        assertTrue(AutomaticStationControl.INITIAL_DEPARTURE_SPEED_MPS > 0.02);
    }

    @Test
    void depotDispatchKeepsProgressStrictlyBeyondDepotBoundary() {
        double defaultPosition = 128.5;
        double dispatchProgress = AutomaticStationControl.ensurePastDepotBoundary(
                defaultPosition, defaultPosition);
        assertTrue(dispatchProgress > defaultPosition);
        assertEquals(AutomaticStationControl.DEPOT_ENTRY_OFFSET_METERS,
                dispatchProgress - defaultPosition, 1.0E-12);
    }

    @Test
    void stationDispatchDoesNotApplyDepotOffset() {
        double defaultPosition = 100.0;
        double stationProgress = 250.0;
        assertEquals(stationProgress,
                AutomaticStationControl.ensurePastDepotBoundary(stationProgress, defaultPosition));
    }
}
