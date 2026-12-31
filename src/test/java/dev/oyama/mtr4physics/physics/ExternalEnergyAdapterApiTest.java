package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ExternalEnergyAdapterApiTest {
    @AfterEach
    void cleanup() {
        ExternalEnergyAdapterApi.unregister("test_energy");
    }

    @Test
    void resolvesExternalSupplyIntoElectricalSection() {
        ExternalEnergyAdapterApi.register(new ExternalEnergyAdapterApi.Adapter() {
            @Override public String id() { return "test_energy"; }
            @Override public String displayName() { return "Test Energy"; }
            @Override public Optional<ExternalEnergyAdapterApi.SupplySnapshot> supplyForSection(String sectionId) {
                return "test-section".equals(sectionId)
                        ? Optional.of(new ExternalEnergyAdapterApi.SupplySnapshot(
                                ElectricalSystemModel.SupplyType.DC, 1500, 0,
                                0.05, 2500, 300, 1.2))
                        : Optional.empty();
            }
        });

        ElectricalSystemModel.Substation supply =
                ExternalEnergyAdapterApi.resolve("test-section").orElseThrow();

        assertEquals("test-section", supply.sectionId());
        assertEquals(1500, supply.nominalVoltageV());
        assertEquals(ElectricalSystemModel.SupplyType.DC, supply.supplyType());
        assertEquals(1, ExternalEnergyAdapterApi.getStatuses().get(0).activeSections());
        assertEquals("Active", ExternalEnergyAdapterApi.getStatuses().get(0).status());
    }

    @Test
    void adapterFailureIsIsolatedFromOtherAdapters() {
        ExternalEnergyAdapterApi.register(new ExternalEnergyAdapterApi.Adapter() {
            @Override public String id() { return "test_energy"; }
            @Override public String displayName() { return "Broken adapter"; }
            @Override public Optional<ExternalEnergyAdapterApi.SupplySnapshot> supplyForSection(String sectionId) {
                throw new IllegalStateException("offline");
            }
        });

        assertTrue(ExternalEnergyAdapterApi.resolve("missing").isEmpty());
        assertTrue(ExternalEnergyAdapterApi.getStatuses().get(0).status().startsWith("Error:"));
    }
}
