package dev.oyama.mtr4physics.physics;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client-side mirror of server-approved per-siding vehicle physics settings. */
public final class ClientPhysicsSettingsCache {
    private static final Map<Long, List<CarPhysicsConfig>> CARS = new ConcurrentHashMap<>();

    private ClientPhysicsSettingsCache() {
    }

    public static void put(long sidingId, List<CarPhysicsConfig> cars) {
        CARS.put(sidingId, List.copyOf(cars));
    }

    public static List<CarPhysicsConfig> get(long sidingId) {
        return CARS.getOrDefault(sidingId, List.of());
    }

    public static void clear(long sidingId) {
        CARS.remove(sidingId);
    }

    public static void clearAll() {
        CARS.clear();
    }
}