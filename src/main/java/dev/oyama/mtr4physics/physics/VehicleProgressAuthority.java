package dev.oyama.mtr4physics.physics;

/** Keeps client-side path prediction from competing with server rail progress. */
final class VehicleProgressAuthority {
    private VehicleProgressAuthority() {
    }

    static double resolveClientWrite(boolean clientside, double currentProgress, double requestedProgress) {
        if (clientside && Double.isFinite(currentProgress)) return currentProgress;
        return requestedProgress;
    }
}
