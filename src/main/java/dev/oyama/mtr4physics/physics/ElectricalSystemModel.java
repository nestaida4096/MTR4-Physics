package dev.oyama.mtr4physics.physics;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Reduced-order shared DC-link/overhead-supply model for one electrical section. */
public final class ElectricalSystemModel {
    public enum SupplyType { DC, AC }

    public record VehicleCompatibility(
            SupplyType supplyType,
            double minimumVoltageV,
            double maximumVoltageV,
            double minimumAcFrequencyHz,
            double maximumAcFrequencyHz,
            double sivMinimumVoltageV,
            double tractionMinimumVoltageV,
            double regenerationCutoutVoltageV
    ) {
        public VehicleCompatibility {
            Objects.requireNonNull(supplyType, "supplyType");
            if (!positive(minimumVoltageV) || !positive(maximumVoltageV)
                    || minimumVoltageV > maximumVoltageV
                    || !nonNegative(minimumAcFrequencyHz) || !nonNegative(maximumAcFrequencyHz)
                    || minimumAcFrequencyHz > maximumAcFrequencyHz
                    || !positive(sivMinimumVoltageV) || !positive(tractionMinimumVoltageV)
                    || !positive(regenerationCutoutVoltageV)) {
                throw new IllegalArgumentException("Invalid vehicle electrical compatibility range");
            }
        }
    }

    /**
     * Combines the electrical limits of all powered vehicle definitions in a consist.
     * The resulting profile is the intersection of their permitted ranges; the most
     * restrictive auxiliary, traction and regeneration thresholds are retained.
     */
    public static Optional<VehicleCompatibility> combineVehicleCompatibility(
            List<VehicleCompatibility> profiles) {
        if (profiles == null || profiles.isEmpty() || profiles.stream().anyMatch(Objects::isNull)) {
            return Optional.empty();
        }

        SupplyType type = profiles.get(0).supplyType();
        double minimumVoltage = 0;
        double maximumVoltage = Double.POSITIVE_INFINITY;
        double minimumFrequency = 0;
        double maximumFrequency = Double.POSITIVE_INFINITY;
        double sivMinimum = 0;
        double tractionMinimum = 0;
        double regenerationCutout = Double.POSITIVE_INFINITY;

        for (VehicleCompatibility profile : profiles) {
            if (profile.supplyType() != type) return Optional.empty();
            minimumVoltage = Math.max(minimumVoltage, profile.minimumVoltageV());
            maximumVoltage = Math.min(maximumVoltage, profile.maximumVoltageV());
            minimumFrequency = Math.max(minimumFrequency, profile.minimumAcFrequencyHz());
            maximumFrequency = Math.min(maximumFrequency, profile.maximumAcFrequencyHz());
            sivMinimum = Math.max(sivMinimum, profile.sivMinimumVoltageV());
            tractionMinimum = Math.max(tractionMinimum, profile.tractionMinimumVoltageV());
            regenerationCutout = Math.min(regenerationCutout, profile.regenerationCutoutVoltageV());
        }

        if (minimumVoltage > maximumVoltage || minimumFrequency > maximumFrequency) {
            return Optional.empty();
        }
        return Optional.of(new VehicleCompatibility(type, minimumVoltage, maximumVoltage,
                minimumFrequency, maximumFrequency, sivMinimum, tractionMinimum, regenerationCutout));
    }

    public record Substation(
            String sectionId,
            SupplyType supplyType,
            double nominalVoltageV,
            double acFrequencyHz,
            double internalResistanceOhms,
            double currentLimitA,
            double regenerativeAbsorptionKw, double maximumVoltageMultiplier,
            String dimension, int blockX, int blockY, int blockZ,
            boolean internalSourceEnabled
    ) {
        public Substation(String sectionId, SupplyType supplyType, double nominalVoltageV,
                double acFrequencyHz, double internalResistanceOhms, double currentLimitA,
                double regenerativeAbsorptionKw, double maximumVoltageMultiplier) {
            this(sectionId, supplyType, nominalVoltageV, acFrequencyHz, internalResistanceOhms,
                    currentLimitA, regenerativeAbsorptionKw, maximumVoltageMultiplier,
                    "minecraft:overworld", 0, 0, 0, true);
        }
        public Substation(String sectionId, SupplyType supplyType, double nominalVoltageV,
                double acFrequencyHz, double internalResistanceOhms, double currentLimitA,
                double regenerativeAbsorptionKw, double maximumVoltageMultiplier,
                String dimension, int blockX, int blockY, int blockZ) {
            this(sectionId, supplyType, nominalVoltageV, acFrequencyHz, internalResistanceOhms,
                    currentLimitA, regenerativeAbsorptionKw, maximumVoltageMultiplier,
                    dimension, blockX, blockY, blockZ, true);
        }
        public Substation {
            if (sectionId == null || sectionId.isBlank()) {
                throw new IllegalArgumentException("Electrical section id must not be blank");
            }
            Objects.requireNonNull(supplyType, "supplyType");
            if (dimension == null || dimension.isBlank()) dimension = "minecraft:overworld";
            if (!positive(nominalVoltageV) || !nonNegative(acFrequencyHz)
                    || !nonNegative(internalResistanceOhms) || !positive(currentLimitA)
                    || !nonNegative(regenerativeAbsorptionKw)
                    || !Double.isFinite(maximumVoltageMultiplier) || maximumVoltageMultiplier < 1.0) {
                throw new IllegalArgumentException("Invalid substation electrical parameters");
            }
            if (supplyType == SupplyType.AC && acFrequencyHz <= 0) {
                throw new IllegalArgumentException("AC substations require a positive frequency");
            }
        }
    }

    /** Positive traction power draws energy; positive regenerative power returns it. */
    public record VehicleDemand(String vehicleId, double tractionPowerKw, double regenerativePowerKw) {
        public VehicleDemand {
            if (vehicleId == null || vehicleId.isBlank()
                    || !nonNegative(tractionPowerKw) || !nonNegative(regenerativePowerKw)) {
                throw new IllegalArgumentException("Invalid vehicle electrical demand");
            }
        }
    }

    public record SectionState(String sectionId, double voltageV, double netCurrentA,
                               double tractionPowerKw, double regenerativePowerKw,
                               boolean currentLimited, boolean voltageLimited,
                               double unclampedVoltageV) {
        public SectionState(String sectionId, double voltageV, double netCurrentA,
                double tractionPowerKw, double regenerativePowerKw,
                boolean currentLimited, boolean voltageLimited) {
            this(sectionId, voltageV, netCurrentA, tractionPowerKw, regenerativePowerKw,
                    currentLimited, voltageLimited, voltageV);
        }
    }

    public record VehicleState(boolean supplyCompatible, boolean sivAvailable,
                               boolean tractionAvailable, boolean regenerativeBrakingAvailable,
                               double tractionPowerFactor) {
    }

    /**
     * Characteristic distance for continuous line-voltage attenuation.
     * At this distance the remaining voltage is 80% of nominal. It is not a
     * coverage radius: distance never causes an artificial hard supply cutoff.
     */
    public static final double VOLTAGE_ATTENUATION_DISTANCE_BLOCKS = 2_000.0;

    /**
     * Continuous distance-related line-voltage factor. One Minecraft block is
     * treated as one metre. The exponential curve is 1.0 at the substation and
     * 0.8 at the characteristic distance, then approaches zero asymptotically.
     * Vehicle compatibility thresholds determine when the remaining voltage
     * is no longer usable.
     */
    public static double proximityVoltageFactor(double distanceBlocks) {
        if (!Double.isFinite(distanceBlocks) || distanceBlocks < 0) return 0;
        return Math.pow(0.8, distanceBlocks / VOLTAGE_ATTENUATION_DISTANCE_BLOCKS);
    }

    /** Overvoltage trips regeneration until the vehicle has come to a complete stop. */
    public static boolean updateRegenerationLatch(boolean wasEnabled, boolean regenerationDemand,
            double lineVoltageV, double cutoutVoltageV, double vehicleSpeedMps) {
        if (!Double.isFinite(lineVoltageV) || !Double.isFinite(cutoutVoltageV)
                || !Double.isFinite(vehicleSpeedMps) || cutoutVoltageV <= 0 || vehicleSpeedMps < 0) {
            return false;
        }
        if (vehicleSpeedMps <= 0.05) return true;
        if (!wasEnabled) return false;
        return !(regenerationDemand && lineVoltageV >= cutoutVoltageV);
    }

    private ElectricalSystemModel() {
    }

    /**
     * Solves a section-wide balance. Regeneration is shared with traction loads
     * before the substation is asked to absorb surplus energy. No world/chunk
     * access occurs in this calculation.
     */
    public static SectionState solve(Substation substation, List<VehicleDemand> demands) {
        Objects.requireNonNull(substation, "substation");
        Objects.requireNonNull(demands, "demands");
        double tractionKw = demands.stream().mapToDouble(VehicleDemand::tractionPowerKw).sum();
        double regenKw = demands.stream().mapToDouble(VehicleDemand::regenerativePowerKw).sum();
        double netKw = tractionKw - regenKw;
        double voltage;
        double unclampedVoltage;
        double current;
        boolean currentLimited = false;
        boolean voltageLimited = false;

        if (netKw >= 0) {
            double requestedCurrent = solveLoadCurrent(substation.nominalVoltageV(),
                    substation.internalResistanceOhms(), netKw * 1000.0);
            current = Math.min(requestedCurrent, substation.currentLimitA());
            currentLimited = requestedCurrent > substation.currentLimitA();
            unclampedVoltage = substation.nominalVoltageV()
                    - current * substation.internalResistanceOhms();
            voltage = Math.max(0, unclampedVoltage);
        } else {
            double surplusKw = -netKw;
            double absorbedKw = Math.min(surplusKw, substation.regenerativeAbsorptionKw());
            double unabsorbedKw = surplusKw - absorbedKw;
            current = -unabsorbedKw * 1000.0 / substation.nominalVoltageV();
            unclampedVoltage = substation.nominalVoltageV()
                    - current * substation.internalResistanceOhms();
            double maximumVoltage = substation.nominalVoltageV() * substation.maximumVoltageMultiplier();
            voltageLimited = unclampedVoltage > maximumVoltage;
            voltage = Math.min(unclampedVoltage, maximumVoltage);
        }

        return new SectionState(substation.sectionId(), voltage, current,
                tractionKw, regenKw, currentLimited, voltageLimited, unclampedVoltage);
    }

    /** Checks the source's rated supply independently from the voltage at the train. */
    public static boolean isNominalSupplyCompatible(Substation substation,
            VehicleCompatibility compatibility) {
        Objects.requireNonNull(substation, "substation");
        Objects.requireNonNull(compatibility, "compatibility");
        return substation.supplyType() == compatibility.supplyType()
                && inRange(substation.nominalVoltageV(),
                        compatibility.minimumVoltageV(), compatibility.maximumVoltageV())
                && (substation.supplyType() != SupplyType.AC
                || inRange(substation.acFrequencyHz(), compatibility.minimumAcFrequencyHz(),
                        compatibility.maximumAcFrequencyHz()));
    }

    public static VehicleState evaluate(Substation substation, SectionState section,
                                        VehicleCompatibility compatibility) {
        Objects.requireNonNull(substation, "substation");
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(compatibility, "compatibility");
        boolean supplyMatch = isNominalSupplyCompatible(substation, compatibility);
        boolean voltageCompatible = section.voltageV() >= compatibility.minimumVoltageV()
                && section.voltageV() <= compatibility.maximumVoltageV();
        boolean compatible = supplyMatch && voltageCompatible;
        boolean siv = compatible && section.voltageV() >= compatibility.sivMinimumVoltageV();
        boolean traction = siv && section.voltageV() >= compatibility.tractionMinimumVoltageV();
        // Match the same position-adjusted voltage exposed by telemetry/HUD.
        // The unclamped bus value can exceed the displayed line voltage after
        // the substation's overvoltage limiter has acted.
        boolean regen = traction
                && section.voltageV() < compatibility.regenerationCutoutVoltageV();
        double factor = traction
                ? Math.max(0, Math.min(1, section.voltageV() / substation.nominalVoltageV()))
                : 0;
        return new VehicleState(compatible, siv, traction, regen, factor);
    }

    private static double solveLoadCurrent(double voltage, double resistance, double powerW) {
        if (powerW <= 0) return 0;
        if (resistance <= 1.0e-12) return powerW / voltage;
        double discriminant = voltage * voltage - 4.0 * resistance * powerW;
        if (discriminant <= 0) return voltage / (2.0 * resistance);
        return (voltage - Math.sqrt(discriminant)) / (2.0 * resistance);
    }

    private static boolean inRange(double value, double minimum, double maximum) {
        return value >= minimum && value <= maximum;
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private static boolean nonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
