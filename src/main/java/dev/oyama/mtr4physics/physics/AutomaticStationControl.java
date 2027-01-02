package dev.oyama.mtr4physics.physics;

/** Pure timing rules for the Mod-owned automatic station door/departure sequence. */
final class AutomaticStationControl {
    static final long DOOR_OPEN_DELAY_MILLIS = 1_000;
    static final long DOOR_MOVE_TIME_MILLIS = 3_200;
    static final long DOOR_CLOSE_SETTLE_MILLIS =
            DOOR_OPEN_DELAY_MILLIS + DOOR_MOVE_TIME_MILLIS;
    static final double INITIAL_DEPARTURE_SPEED_MPS = 0.03;
    static final double STOP_POSITION_EPSILON_METERS = 0.05;

    private AutomaticStationControl() {
    }

    static long doorCloseTimeMillis(long totalDwellMillis) {
        if (totalDwellMillis <= 0) return 0;
        return Math.max(totalDwellMillis / 2,
                totalDwellMillis - DOOR_CLOSE_SETTLE_MILLIS);
    }

    static boolean shouldOpenDoors(long elapsedDwellMillis, long totalDwellMillis) {
        return totalDwellMillis > 0
                && elapsedDwellMillis >= DOOR_OPEN_DELAY_MILLIS
                && elapsedDwellMillis < doorCloseTimeMillis(totalDwellMillis);
    }

    static boolean shouldCloseDoors(long elapsedDwellMillis, long totalDwellMillis) {
        return totalDwellMillis <= 0
                || elapsedDwellMillis >= doorCloseTimeMillis(totalDwellMillis);
    }

    static long advanceDoorCloseTimer(long remainingMillis, long elapsedMillis,
            boolean justClosedThisTick) {
        if (remainingMillis <= 0 || justClosedThisTick) return Math.max(0, remainingMillis);
        return Math.max(0, remainingMillis - Math.max(0, elapsedMillis));
    }

    static boolean canDepart(boolean stationStop, long elapsedDwellMillis,
            long totalDwellMillis, long doorCloseRemainingMillis,
            boolean doorsOpen, boolean trackClear) {
        return trackClear && !doorsOpen && doorCloseRemainingMillis <= 0
                && (!stationStop || elapsedDwellMillis >= doorCloseTimeMillis(totalDwellMillis));
    }
}
