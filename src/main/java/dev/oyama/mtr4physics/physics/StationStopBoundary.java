package dev.oyama.mtr4physics.physics;

import java.util.List;

/**
 * Tolerant bridge between continuous physics positions and MTR's exact
 * PathData-boundary station-stop comparison.
 *
 * <p>The physics integrator is not required to produce a bit-identical
 * floating-point coordinate. A stopped vehicle may be advanced to a nearby
 * PathData start boundary when both its position and MTR's requested stop
 * point are close. It is never moved backwards.</p>
 */
final class StationStopBoundary {
    static final double DEFAULT_TOLERANCE_METERS = 0.75;

    private StationStopBoundary() {
    }

    static double normalize(double currentProgress, double stoppingPoint,
            List<Double> pathStartBoundaries, double toleranceMeters) {
        if (!Double.isFinite(currentProgress) || !Double.isFinite(stoppingPoint)
                || pathStartBoundaries == null
                || !Double.isFinite(toleranceMeters) || toleranceMeters < 0) {
            return currentProgress;
        }

        double selected = currentProgress;
        double nearestDistance = toleranceMeters + Math.ulp(Math.max(1.0, Math.abs(currentProgress)));
        for (Double boundaryValue : pathStartBoundaries) {
            if (boundaryValue == null || !Double.isFinite(boundaryValue)) continue;
            double boundary = boundaryValue;
            double positionDistance = Math.abs(currentProgress - boundary);
            double targetDistance = Math.abs(stoppingPoint - boundary);
            if (boundary >= currentProgress
                    && positionDistance <= toleranceMeters
                    && targetDistance <= toleranceMeters
                    && positionDistance < nearestDistance) {
                selected = boundary;
                nearestDistance = positionDistance;
            }
        }
        return selected;
    }
}
