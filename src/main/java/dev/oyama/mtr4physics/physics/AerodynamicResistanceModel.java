package dev.oyama.mtr4physics.physics;

/** Consist-level aerodynamic drag using the current vehicle speed. */
public final class AerodynamicResistanceModel {
    private static final double AIR_DENSITY_KG_PER_M3 = 1.225;
    private static final double LEADING_CAR_DRAG_AREA_M2 = 2.5;
    private static final double FOLLOWING_CAR_DRAG_AREA_M2 = 0.25;

    private AerodynamicResistanceModel() {
    }

    /**
     * Calculates aerodynamic deceleration in m/s^2. The leading car contributes
     * the frontal drag area; each following car adds a small inter-car/skin term.
     */
    public static double decelerationMps2(double speedMps, double totalMassKg, int carCount) {
        if (!Double.isFinite(speedMps) || speedMps < 0
                || !Double.isFinite(totalMassKg) || totalMassKg <= 0 || carCount <= 0) {
            throw new IllegalArgumentException("Invalid aerodynamic resistance input");
        }
        double dragArea = LEADING_CAR_DRAG_AREA_M2
                + Math.max(0, carCount - 1) * FOLLOWING_CAR_DRAG_AREA_M2;
        double dragForceN = 0.5 * AIR_DENSITY_KG_PER_M3 * dragArea * speedMps * speedMps;
        return dragForceN / totalMassKg;
    }
}
