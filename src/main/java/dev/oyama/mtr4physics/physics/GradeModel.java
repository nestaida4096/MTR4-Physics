package dev.oyama.mtr4physics.physics;

/** Converts route elevation gradient into acceleration along the direction of travel. */
public final class GradeModel {
    private static final double GRAVITY_MPS2 = 9.80665;

    private GradeModel() {
    }

    /**
     * @param riseOverRun signed elevation change / horizontal route distance;
     *                    positive means the vehicle is travelling uphill
     * @return gravity component along the track in m/s^2 (negative uphill)
     */
    public static double accelerationAlongTrackMps2(double riseOverRun) {
        if (!Double.isFinite(riseOverRun)) {
            throw new IllegalArgumentException("Grade must be finite");
        }
        double angle = Math.atan(riseOverRun);
        return -GRAVITY_MPS2 * Math.sin(angle);
    }

    public static double gradePercent(double riseOverRun) {
        if (!Double.isFinite(riseOverRun)) {
            throw new IllegalArgumentException("Grade must be finite");
        }
        return riseOverRun * 100.0;
    }
}
