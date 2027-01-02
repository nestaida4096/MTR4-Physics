package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ElectricalSystemModelTest {
    private static ElectricalSystemModel.Substation dc(double absorptionKw) {
        return new ElectricalSystemModel.Substation("section-a",
                ElectricalSystemModel.SupplyType.DC, 1500, 0,
                0.02, 1200, absorptionKw, 1.15);
    }

    @Test
    void substationVoltageFallsContinuouslyWithoutDistanceCutoff() {
        assertEquals(1.0, ElectricalSystemModel.proximityVoltageFactor(0), 1.0e-9);
        assertEquals(Math.sqrt(0.8), ElectricalSystemModel.proximityVoltageFactor(1_000), 1.0e-9);
        assertEquals(0.8, ElectricalSystemModel.proximityVoltageFactor(2_000), 1.0e-9);
        assertTrue(ElectricalSystemModel.proximityVoltageFactor(2_000.01) > 0);
        assertTrue(ElectricalSystemModel.proximityVoltageFactor(10_000) > 0);
        assertTrue(ElectricalSystemModel.proximityVoltageFactor(2_000)
                > ElectricalSystemModel.proximityVoltageFactor(4_000));
        assertEquals(0.0, ElectricalSystemModel.proximityVoltageFactor(Double.NaN), 1.0e-9);
    }

    @Test void tractionLoadCausesVoltageDrop() {
        var state = ElectricalSystemModel.solve(dc(0),
                List.of(new ElectricalSystemModel.VehicleDemand("train-a", 500, 0)));
        assertTrue(state.voltageV() < 1500);
        assertTrue(state.netCurrentA() > 0);
    }

    @Test void regenerationCanSupplyAnotherTrain() {
        var state = ElectricalSystemModel.solve(dc(0), List.of(
                new ElectricalSystemModel.VehicleDemand("train-a", 0, 300),
                new ElectricalSystemModel.VehicleDemand("train-b", 250, 0)));
        assertTrue(state.voltageV() >= 1500);
        assertTrue(state.netCurrentA() <= 0);
    }

    @Test void substationAbsorbsRegenerationBeforeVoltageRises() {
        var state = ElectricalSystemModel.solve(dc(500),
                List.of(new ElectricalSystemModel.VehicleDemand("train-a", 0, 300)));
        assertEquals(1500, state.voltageV(), 1.0e-9);
        assertEquals(0, state.netCurrentA(), 1.0e-9);
    }

    @Test
    void fiveVoltSupplyCannotPowerA1500VoltVehicle() {
        var supply = new ElectricalSystemModel.Substation("low-voltage",
                ElectricalSystemModel.SupplyType.DC, 5, 0,
                0, 3000, 0, 1.15);
        var section = ElectricalSystemModel.solve(supply, List.of());
        var ratedVehicle = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1125, 1875,
                0, 0, 1200, 1275, 1800);
        var state = ElectricalSystemModel.evaluate(supply, section, ratedVehicle);

        assertFalse(state.supplyCompatible());
        assertFalse(state.sivAvailable());
        assertFalse(state.tractionAvailable());
        assertFalse(state.regenerativeBrakingAvailable());
        assertEquals(0, state.tractionPowerFactor(), 1.0e-9);
    }

    @Test
    void threeThousandVoltSupplyCannotPowerA1500VoltVehicle() {
        var supply = new ElectricalSystemModel.Substation("over-voltage",
                ElectricalSystemModel.SupplyType.DC, 3000, 0,
                0, 3000, 0, 1.15);
        var section = ElectricalSystemModel.solve(supply, List.of());
        var ratedVehicle = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1125, 1875,
                0, 0, 1200, 1275, 1800);
        var state = ElectricalSystemModel.evaluate(supply, section, ratedVehicle);

        assertFalse(state.supplyCompatible());
        assertFalse(state.tractionAvailable());
        assertFalse(state.regenerativeBrakingAvailable());
    }

    @Test
    void attenuated3000VoltSourceStillCannotFeed1500VoltVehicle() {
        var source = new ElectricalSystemModel.Substation("3000v-source",
                ElectricalSystemModel.SupplyType.DC, 3000, 0,
                0.02, 3000, 0, 1.15);
        var localVoltage = new ElectricalSystemModel.Substation("3000v-source",
                ElectricalSystemModel.SupplyType.DC, 1500, 0,
                0.02, 3000, 0, 1.15);
        var ratedVehicle = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1125, 1875,
                0, 0, 1200, 1275, 1800);

        // Even if distance attenuation makes the voltage at the train look like
        // 1500 V, the upstream 3000 V source is outside this vehicle's rating.
        assertFalse(ElectricalSystemModel.isNominalSupplyCompatible(source, ratedVehicle));
        assertTrue(ElectricalSystemModel.isNominalSupplyCompatible(localVoltage, ratedVehicle));
    }

    @Test
    void regenerationCutsOutAtVehicleRatedThresholdBeforeMaximumSupplyVoltage() {
        var supply = new ElectricalSystemModel.Substation("regen-cutout",
                ElectricalSystemModel.SupplyType.DC, 1800, 0,
                0, 3000, 0, 1.15);
        var section = ElectricalSystemModel.solve(supply, List.of());
        var ratedVehicle = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1125, 1875,
                0, 0, 1200, 1275, 1800);
        var state = ElectricalSystemModel.evaluate(supply, section, ratedVehicle);

        assertTrue(state.supplyCompatible());
        assertTrue(state.tractionAvailable());
        assertFalse(state.regenerativeBrakingAvailable());
    }

    @Test
    void combinedConsistCompatibilityUsesIntersectionAndStrictestThresholds() {
        var lead = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1000, 1800,
                0, 0, 850, 900, 1750);
        var poweredIntermediate = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1100, 1700,
                0, 0, 900, 950, 1650);

        var combined = ElectricalSystemModel.combineVehicleCompatibility(
                List.of(lead, poweredIntermediate)).orElseThrow();

        assertEquals(1100, combined.minimumVoltageV(), 1.0e-9);
        assertEquals(1700, combined.maximumVoltageV(), 1.0e-9);
        assertEquals(900, combined.sivMinimumVoltageV(), 1.0e-9);
        assertEquals(950, combined.tractionMinimumVoltageV(), 1.0e-9);
        assertEquals(1650, combined.regenerationCutoutVoltageV(), 1.0e-9);
    }

    @Test
    void combinedConsistCompatibilityRejectsMixedSupplyTypes() {
        var dc = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 900, 1800,
                0, 0, 800, 850, 1750);
        var ac = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.AC, 20000, 27000,
                49, 51, 18000, 19000, 26000);

        assertTrue(ElectricalSystemModel.combineVehicleCompatibility(List.of(dc, ac)).isEmpty());
    }

    @Test
    void combinedConsistCompatibilityRejectsNonOverlappingVoltageRanges() {
        var lowVoltage = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 600, 900,
                0, 0, 500, 550, 850);
        var highVoltage = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 1100, 1800,
                0, 0, 900, 950, 1750);

        assertTrue(ElectricalSystemModel.combineVehicleCompatibility(
                List.of(lowVoltage, highVoltage)).isEmpty());
    }

    @Test void acFrequencyMustMatchVehicle() {
        var substation = new ElectricalSystemModel.Substation("ac",
                ElectricalSystemModel.SupplyType.AC, 25000, 50,
                0.01, 1000, 0, 1.2);
        var section = ElectricalSystemModel.solve(substation, List.of());
        var compatibility = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.AC, 20000, 27000,
                49, 51, 18000, 19000, 26000);
        assertTrue(ElectricalSystemModel.evaluate(substation, section, compatibility).supplyCompatible());
    }

    @Test void regenerationIsCutOutAboveThresholdWithoutSivFailure() {
        var substation = dc(0);
        var section = ElectricalSystemModel.solve(substation,
                List.of(new ElectricalSystemModel.VehicleDemand("train-a", 0, 500)));
        var compatibility = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 900, 1800,
                0, 0, 800, 850, 1500);
        var state = ElectricalSystemModel.evaluate(substation, section, compatibility);
        assertTrue(state.sivAvailable());
        assertFalse(state.regenerativeBrakingAvailable());
    }
    @Test
    void regenerativeCutoutTriggersWhenSectionSolverClampsVoltageAtRatedThreshold() {
        var substation = new ElectricalSystemModel.Substation("section-a",
                ElectricalSystemModel.SupplyType.DC, 1500, 0,
                1.0, 10_000, 0, 1.20);
        var section = ElectricalSystemModel.solve(substation,
                List.of(new ElectricalSystemModel.VehicleDemand("train-a", 0, 1000)));
        assertEquals(1800, section.voltageV(), 1.0e-9);
        assertTrue(section.voltageLimited());
        var compatibility = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 900, 1900,
                0, 0, 800, 850, 1800);
        assertFalse(ElectricalSystemModel.evaluate(substation, section, compatibility)
                .regenerativeBrakingAvailable());
        assertFalse(ElectricalSystemModel.updateRegenerationLatch(true, true, 1800, 1800, 12));
    }

    @Test
    void regenerativeOvervoltageCutoutRemainsLatchedUntilStopped() {
        assertFalse(ElectricalSystemModel.updateRegenerationLatch(true, true, 2_100, 1_800, 12));
        assertFalse(ElectricalSystemModel.updateRegenerationLatch(false, false, 1_500, 1_800, 8));
        assertFalse(ElectricalSystemModel.updateRegenerationLatch(false, true, 1_500, 1_800, 0.1));
        assertTrue(ElectricalSystemModel.updateRegenerationLatch(false, false, 1_500, 1_800, 0));
        assertTrue(ElectricalSystemModel.updateRegenerationLatch(true, false, 2_100, 1_800, 12));
    }

    @Test
    void regenerativeCutoutUsesPreLimiterVoltageForProtection() {
        var substation = new ElectricalSystemModel.Substation("section-a",
                ElectricalSystemModel.SupplyType.DC, 1500, 0,
                1.0, 10_000, 0, 1.15);
        var section = ElectricalSystemModel.solve(substation,
                List.of(new ElectricalSystemModel.VehicleDemand("train-a", 0, 1000)));
        assertEquals(1725, section.voltageV(), 1.0e-9);
        assertTrue(section.unclampedVoltageV() > 1800);
        var compatibility = new ElectricalSystemModel.VehicleCompatibility(
                ElectricalSystemModel.SupplyType.DC, 900, 1900,
                0, 0, 800, 850, 1800);
        // The displayed line voltage is clamped below 1800 V, but the source-side
        // voltage would exceed the protection threshold without the limiter.
        assertTrue(ElectricalSystemModel.evaluate(substation, section, compatibility)
                .regenerativeBrakingAvailable());
        assertFalse(ElectricalSystemModel.updateRegenerationLatch(
                true, true, section.unclampedVoltageV(), 1800, 12));
    }
}
