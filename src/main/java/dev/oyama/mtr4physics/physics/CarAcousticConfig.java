package dev.oyama.mtr4physics.physics;

import java.util.List;

/**
 * Per-car acoustic geometry and component parameters. Values are provisional
 * engineering inputs until calibrated against a measured vehicle.
 */
public record CarAcousticConfig(
        List<Double> axlePositionsM,
        List<Double> bogieCentersM,
        double bogieFrameMassKg,
        double primarySpringNPerM,
        double primaryDamperNsPerM,
        double secondarySpringNPerM,
        double secondaryDamperNsPerM,
        double brakeValveAreaM2,
        double brakeValveDischargeCoefficient,
        double compressorRatedRpm,
        double compressorLoad
) {
    public CarAcousticConfig {
        axlePositionsM = axlePositionsM == null ? List.of(-7.5, -5.0, 5.0, 7.5) : List.copyOf(axlePositionsM);
        bogieCentersM = bogieCentersM == null ? List.of(-6.25, 6.25) : List.copyOf(bogieCentersM);
        if (axlePositionsM.isEmpty() || axlePositionsM.size() > 16 || bogieCentersM.isEmpty()
                || bogieCentersM.size() > 8) throw new IllegalArgumentException("Invalid axle/bogie geometry");
        for (double x : axlePositionsM) if (!Double.isFinite(x) || Math.abs(x) > 30)
            throw new IllegalArgumentException("Axle position must be finite and within +/-30m");
        for (double x : bogieCentersM) if (!Double.isFinite(x) || Math.abs(x) > 30)
            throw new IllegalArgumentException("Bogie centre must be finite and within +/-30m");
        positive(bogieFrameMassKg, "bogieFrameMassKg");
        positive(primarySpringNPerM, "primarySpringNPerM");
        positive(primaryDamperNsPerM, "primaryDamperNsPerM");
        positive(secondarySpringNPerM, "secondarySpringNPerM");
        positive(secondaryDamperNsPerM, "secondaryDamperNsPerM");
        positive(brakeValveAreaM2, "brakeValveAreaM2");
        if (!Double.isFinite(brakeValveDischargeCoefficient) || brakeValveDischargeCoefficient <= 0
                || brakeValveDischargeCoefficient > 1) throw new IllegalArgumentException("Invalid valve discharge coefficient");
        positive(compressorRatedRpm, "compressorRatedRpm");
        if (!Double.isFinite(compressorLoad) || compressorLoad < 0 || compressorLoad > 1)
            throw new IllegalArgumentException("compressorLoad must be in [0,1]");
    }

    public static CarAcousticConfig defaults() {
        return new CarAcousticConfig(List.of(-7.5, -5.0, 5.0, 7.5), List.of(-6.25, 6.25),
                2500, 1_200_000, 18_000, 650_000, 28_000,
                1.8e-4, .72, 1450, .65);
    }

    private static void positive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException(name + " must be positive");
    }
}
