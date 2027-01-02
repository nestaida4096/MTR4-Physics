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
        assertEquals(2_500, AutomaticStationControl.doorCloseTimeMillis(5_000));
        assertFalse(AutomaticStationControl.shouldOpenDoors(1_000, 5_000));
        assertTrue(AutomaticStationControl.shouldCloseDoors(2_500, 5_000));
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
}
