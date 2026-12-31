package dev.oyama.mtr4physics.physics;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Public integration point for external energy mods.
 *
 * Adapters must return a non-blocking snapshot from already available data.
 * They must not force-load chunks or perform world scans from this API.
 */
public final class ExternalEnergyAdapterApi {
    public record SupplySnapshot(
            ElectricalSystemModel.SupplyType supplyType,
            double nominalVoltageV,
            double frequencyHz,
            double internalResistanceOhms,
            double currentLimitA,
            double regenerativeAbsorptionKw,
            double maximumVoltageMultiplier
    ) {
        public SupplySnapshot {
            if (supplyType == null || !positive(nominalVoltageV)
                    || !nonNegative(frequencyHz) || !nonNegative(internalResistanceOhms)
                    || !positive(currentLimitA) || !nonNegative(regenerativeAbsorptionKw)
                    || !Double.isFinite(maximumVoltageMultiplier) || maximumVoltageMultiplier < 1
                    || (supplyType == ElectricalSystemModel.SupplyType.AC && frequencyHz <= 0)) {
                throw new IllegalArgumentException("Invalid external electrical supply snapshot");
            }
        }

        ElectricalSystemModel.Substation asSubstation(String sectionId) {
            return new ElectricalSystemModel.Substation(sectionId, supplyType, nominalVoltageV,
                    supplyType == ElectricalSystemModel.SupplyType.AC ? frequencyHz : 0,
                    internalResistanceOhms, currentLimitA, regenerativeAbsorptionKw,
                    maximumVoltageMultiplier);
        }
    }

    public interface Adapter {
        /** Stable lowercase identifier, for example "energy_mod". */
        String id();
        String displayName();
        /** Called on the server simulation thread. Must be fast and non-blocking. */
        Optional<SupplySnapshot> supplyForSection(String sectionId);
    }

    public record AdapterStatus(String id, String displayName, boolean registered,
                                int activeSections, String status) {}

    private static final Map<String, Adapter> ADAPTERS = new ConcurrentHashMap<>();
    private static final Map<String, String> LAST_STATUS = new ConcurrentHashMap<>();
    private static final Map<String, java.util.Set<String>> ACTIVE_SECTIONS = new ConcurrentHashMap<>();

    private ExternalEnergyAdapterApi() {}

    public static void register(Adapter adapter) {
        if (adapter == null || adapter.id() == null || adapter.id().isBlank()
                || adapter.displayName() == null || adapter.displayName().isBlank()) {
            throw new IllegalArgumentException("Adapter identity is invalid");
        }
        ADAPTERS.put(adapter.id(), adapter);
        LAST_STATUS.put(adapter.id(), "Registered; waiting for supply data");
        ACTIVE_SECTIONS.put(adapter.id(), ConcurrentHashMap.newKeySet());
    }

    public static void unregister(String id) {
        if (id == null) return;
        ADAPTERS.remove(id);
        LAST_STATUS.remove(id);
        ACTIVE_SECTIONS.remove(id);
    }

    public static List<AdapterStatus> getStatuses() {
        return ADAPTERS.values().stream().map(adapter -> new AdapterStatus(adapter.id(),
                adapter.displayName(), true,
                ACTIVE_SECTIONS.getOrDefault(adapter.id(), java.util.Set.of()).size(),
                LAST_STATUS.getOrDefault(adapter.id(), "Registered"))).sorted(
                java.util.Comparator.comparing(AdapterStatus::id)).toList();
    }

    /** Returns whether a registered adapter currently supplies the named section. */
    public static boolean providesSection(String sectionId) {
        return sectionId != null && !sectionId.isBlank() && resolve(sectionId).isPresent();
    }

    static Optional<ElectricalSystemModel.Substation> resolve(String sectionId) {
        for (Adapter adapter : ADAPTERS.values().stream()
                .sorted(java.util.Comparator.comparing(Adapter::id)).toList()) {
            try {
                Optional<SupplySnapshot> snapshot = adapter.supplyForSection(sectionId);
                if (snapshot != null && snapshot.isPresent()) {
                    ACTIVE_SECTIONS.computeIfAbsent(adapter.id(), ignored -> ConcurrentHashMap.newKeySet())
                            .add(sectionId);
                    LAST_STATUS.put(adapter.id(), "Active");
                    return Optional.of(snapshot.get().asSubstation(sectionId));
                }
            } catch (RuntimeException exception) {
                LAST_STATUS.put(adapter.id(), "Error: " + exception.getClass().getSimpleName());
            }
        }
        ACTIVE_SECTIONS.values().forEach(sections -> sections.remove(sectionId));
        return Optional.empty();
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private static boolean nonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }
}
