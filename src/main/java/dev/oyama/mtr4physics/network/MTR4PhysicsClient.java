package dev.oyama.mtr4physics.network;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.ClientPhysicsSettingsCache;
import dev.oyama.mtr4physics.physics.ElectricalSystemModel;
import dev.oyama.mtr4physics.sound.MinecraftVehicleSoundEngine;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import dev.oyama.mtr4physics.screen.ElectricalSettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import dev.oyama.mtr4physics.hud.VehicleTelemetryHud;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.PacketByteBuf;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client cache; the server remains the source of truth. */
public final class MTR4PhysicsClient implements ClientModInitializer {
    private static int electricalReceiveDiagnostics;
    private static final Map<Long, List<CarPhysicsConfig>> SIDING_CACHE = new ConcurrentHashMap<>();
    private static final Map<Long, Boolean> SIV_AVAILABLE = new ConcurrentHashMap<>();
    private static volatile List<dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.AdapterStatus> ADAPTER_STATUSES = List.of();
    private static volatile Map<String, String> RAIL_BINDINGS = Map.of();
    private static volatile Map<String, ElectricalSystemModel.VehicleCompatibility> VEHICLE_PROFILES = Map.of();
    private static volatile Map<String, ElectricalSystemModel.Substation> SUBSTATIONS = Map.of();

    @Override
    public void onInitializeClient() {
        VehicleTelemetryHud.initialize();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            SIDING_CACHE.clear();
            SIV_AVAILABLE.clear();
            ADAPTER_STATUSES = List.of();
            RAIL_BINDINGS = Map.of();
            dev.oyama.mtr4physics.physics.VehicleTelemetryApi.clearRemote();
            dev.oyama.mtr4physics.physics.VehicleStateApi.clearRemote();
            ClientPhysicsSettingsCache.clearAll();
            client.execute(MinecraftVehicleSoundEngine::clear);
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.SUBSTATION_OPEN, (client, handler, buf, responseSender) -> {
            String dimension = buf.readString(128);
            net.minecraft.util.math.BlockPos pos = buf.readBlockPos();
            String sectionId = "substation_" + dimension.replace(':', '_').replace('/', '_')
                    + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
            client.execute(() -> MinecraftClient.getInstance().openScreen(
                    new Screen(new ElectricalSettingsScreen(null, sectionId))));
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.SUBSTATION_SYNC, (client, handler, buf, responseSender) -> {
            int count = Math.max(0, Math.min(4096, buf.readVarInt()));
            java.util.Map<String, ElectricalSystemModel.Substation> substations = new java.util.LinkedHashMap<>();
            for (int i = 0; i < count; i++) {
                String id = buf.readString(128);
                boolean ac = buf.readBoolean();
                double voltage = buf.readDouble();
                double frequency = buf.readDouble();
                double resistance = buf.readDouble();
                double currentLimit = buf.readDouble();
                double absorption = buf.readDouble();
                double maxMultiplier = buf.readDouble();
                boolean internalSourceEnabled = buf.readBoolean();
                String dimension = buf.readString(128);
                int blockX = buf.readInt(), blockY = buf.readInt(), blockZ = buf.readInt();
                substations.put(id, new ElectricalSystemModel.Substation(id,
                        ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC,
                        voltage, frequency, resistance, currentLimit, absorption, maxMultiplier,
                        dimension, blockX, blockY, blockZ, internalSourceEnabled));
            }
            client.execute(() -> SUBSTATIONS = Map.copyOf(substations));
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.VEHICLE_COMPATIBILITY_SYNC, (client, handler, buf, responseSender) -> {
            int count = Math.max(0, Math.min(4096, buf.readVarInt()));
            java.util.Map<String, ElectricalSystemModel.VehicleCompatibility> profiles = new java.util.LinkedHashMap<>();
            for (int i = 0; i < count; i++) {
                String id = buf.readString(128);
                boolean ac = buf.readBoolean();
                profiles.put(id, new ElectricalSystemModel.VehicleCompatibility(
                        ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC,
                        buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readDouble(), buf.readDouble()));
            }
            client.execute(() -> VEHICLE_PROFILES = Map.copyOf(profiles));
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.RAIL_BINDING_SYNC, (client, handler, buf, responseSender) -> {
            int count = Math.max(0, Math.min(4096, buf.readVarInt()));
            java.util.Map<String, String> bindings = new java.util.LinkedHashMap<>();
            for (int i = 0; i < count; i++) bindings.put(buf.readString(128), buf.readString(128));
            client.execute(() -> RAIL_BINDINGS = Map.copyOf(bindings));
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.ADAPTER_STATUS_SYNC, (client, handler, buf, responseSender) -> {
            int count = Math.max(0, Math.min(128, buf.readVarInt()));
            java.util.ArrayList<dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.AdapterStatus> statuses = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                String id = buf.readString(128);
                String name = buf.readString(128);
                int active = Math.max(0, Math.min(4096, buf.readVarInt()));
                String status = buf.readString(256);
                statuses.add(new dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.AdapterStatus(
                        id, name, true, active, status));
            }
            client.execute(() -> ADAPTER_STATUSES = List.copyOf(statuses));
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.SYNC, (client, handler, buf, responseSender) -> {
            long sidingId = buf.readLong();
            List<CarPhysicsConfig> cars = PhysicsNetworking.readCars(buf);
            client.execute(() -> {
                SIDING_CACHE.put(sidingId, cars);
                ClientPhysicsSettingsCache.put(sidingId, cars);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.VEHICLE_STATE_SYNC, (client, handler, buf, responseSender) -> {
            int count = Math.max(0, Math.min(4096, buf.readVarInt()));
            java.util.ArrayList<dev.oyama.mtr4physics.physics.VehicleStateApi.Snapshot> snapshots = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                long vehicleId = buf.readLong();
                long sampledAt = buf.readLong();
                double voltage = buf.readDouble();
                double brakePipe = buf.readDouble();
                double reservoir = buf.readDouble();
                double cylinder = buf.readDouble();
                int carCount = Math.max(0, Math.min(64, buf.readVarInt()));
                java.util.ArrayList<Double> currents = new java.util.ArrayList<>(carCount);
                for (int car = 0; car < carCount; car++) currents.add(buf.readDouble());
                try {
                    snapshots.add(new dev.oyama.mtr4physics.physics.VehicleStateApi.Snapshot(
                            vehicleId, sampledAt, voltage, currents, brakePipe, reservoir, cylinder));
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed snapshots without interrupting packet processing.
                }
            }
            client.execute(() -> {
                dev.oyama.mtr4physics.physics.VehicleStateApi.clearRemote();
                snapshots.forEach(dev.oyama.mtr4physics.physics.VehicleStateApi::receiveRemote);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.ELECTRICAL_SYNC, (client, handler, buf, responseSender) -> {
            int count = Math.max(0, Math.min(4096, buf.readVarInt()));
            java.util.ArrayList<dev.oyama.mtr4physics.physics.VehicleTelemetryApi.Snapshot> snapshots = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                long id = buf.readLong();
                boolean siv = buf.readBoolean();
                boolean traction = buf.readBoolean();
                boolean regen = buf.readBoolean();
                double voltage = buf.readDouble();
                double current = buf.readDouble();
                double brakePipe = buf.readDouble();
                double reservoir = buf.readDouble();
                double cylinder = buf.readDouble();
                boolean electricalData = buf.readBoolean();
                boolean pneumaticData = buf.readBoolean();
                double tractionPowerFactor = buf.readDouble();
                long sampledAt = buf.readLong();
                snapshots.add(new dev.oyama.mtr4physics.physics.VehicleTelemetryApi.Snapshot(
                        Long.toString(id), sampledAt, voltage, current, brakePipe, reservoir,
                        cylinder, siv, traction, regen, electricalData, pneumaticData, tractionPowerFactor));
            }
            client.execute(() -> {
                if (++electricalReceiveDiagnostics >= 20) {
                    electricalReceiveDiagnostics = 0;
                    MTR4Physics.LOGGER.info(
                            "Electrical telemetry packet received: snapshots={}", snapshots.size());
                }
                SIV_AVAILABLE.clear();
                dev.oyama.mtr4physics.physics.VehicleTelemetryApi.clearRemote();
                for (var snapshot : snapshots) {
                    long id = Long.parseLong(snapshot.vehicleId());
                    SIV_AVAILABLE.put(id, snapshot.sivAvailable());
                    dev.oyama.mtr4physics.physics.VehicleTelemetryApi.receiveRemote(snapshot);
                }
            });
        });
    }

    public static Map<String, String> railBindings() { return RAIL_BINDINGS; }
    public static Map<String, ElectricalSystemModel.Substation> substations() { return SUBSTATIONS; }
    public static void requestSubstations() {
        if (ClientPlayNetworking.canSend(PhysicsNetworking.SUBSTATION_REQUEST))
            ClientPlayNetworking.send(PhysicsNetworking.SUBSTATION_REQUEST, PacketByteBufs.create());
    }
    public static Map<String, ElectricalSystemModel.VehicleCompatibility> vehicleProfiles() { return VEHICLE_PROFILES; }
    public static List<String> detectedVehicleIds() {
        return dev.oyama.mtr4physics.physics.VehicleTelemetryApi.getAllLatest().stream()
                .map(dev.oyama.mtr4physics.physics.VehicleTelemetryApi.Snapshot::vehicleId)
                .distinct().sorted().toList();
    }
    public static void requestVehicleProfiles() {
        if (ClientPlayNetworking.canSend(PhysicsNetworking.VEHICLE_COMPATIBILITY_REQUEST))
            ClientPlayNetworking.send(PhysicsNetworking.VEHICLE_COMPATIBILITY_REQUEST, PacketByteBufs.create());
    }

    public static void requestRailBindings() {
        if (ClientPlayNetworking.canSend(PhysicsNetworking.RAIL_BINDING_REQUEST)) {
            ClientPlayNetworking.send(PhysicsNetworking.RAIL_BINDING_REQUEST, PacketByteBufs.create());
        }
    }

    public static List<dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.AdapterStatus> adapterStatuses() {
        return ADAPTER_STATUSES;
    }

    public static void requestAdapterStatuses() {
        if (ClientPlayNetworking.canSend(PhysicsNetworking.ADAPTER_STATUS_REQUEST)) {
            ClientPlayNetworking.send(PhysicsNetworking.ADAPTER_STATUS_REQUEST, PacketByteBufs.create());
        }
    }

    /** Unknown electrical state preserves native MTR lighting until a server snapshot arrives. */
    public static boolean isSivAvailable(long vehicleId) {
        return SIV_AVAILABLE.getOrDefault(vehicleId, true);
    }

    public static List<CarPhysicsConfig> getCars(long sidingId) {
        return SIDING_CACHE.getOrDefault(sidingId, List.of());
    }

    public static void request(long sidingId) {
        SIDING_CACHE.remove(sidingId);
        ClientPhysicsSettingsCache.clear(sidingId);
        if (ClientPlayNetworking.canSend(PhysicsNetworking.REQUEST)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeLong(sidingId);
            ClientPlayNetworking.send(PhysicsNetworking.REQUEST, buf);
        }
    }

    public static void updateRailBinding(String railHexId, String sectionId) {
        if (!ClientPlayNetworking.canSend(PhysicsNetworking.RAIL_BINDING_UPDATE)) {
            MTR4Physics.LOGGER.warn("Server does not support rail electrical mapping updates");
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(railHexId, 128);
        buf.writeString(sectionId, 128);
        ClientPlayNetworking.send(PhysicsNetworking.RAIL_BINDING_UPDATE, buf);
        requestRailBindings();
    }

    public static void updateSubstation(ElectricalSystemModel.Substation substation) {
        if (!ClientPlayNetworking.canSend(PhysicsNetworking.SUBSTATION_UPDATE)) {
            MTR4Physics.LOGGER.warn("Server does not support substation configuration updates");
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(substation.sectionId(), 128);
        buf.writeBoolean(substation.supplyType() == ElectricalSystemModel.SupplyType.AC);
        buf.writeDouble(substation.nominalVoltageV());
        buf.writeDouble(substation.acFrequencyHz());
        buf.writeDouble(substation.internalResistanceOhms());
        buf.writeDouble(substation.currentLimitA());
        buf.writeDouble(substation.regenerativeAbsorptionKw());
        buf.writeDouble(substation.maximumVoltageMultiplier());
        buf.writeBoolean(substation.internalSourceEnabled());
        buf.writeString(substation.dimension(), 128);
        buf.writeInt(substation.blockX()); buf.writeInt(substation.blockY()); buf.writeInt(substation.blockZ());
        ClientPlayNetworking.send(PhysicsNetworking.SUBSTATION_UPDATE, buf);
        requestSubstations();
    }

    public static void deleteVehicleCompatibility(String vehicleId) {
        if (!ClientPlayNetworking.canSend(PhysicsNetworking.VEHICLE_COMPATIBILITY_DELETE)) return;
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(vehicleId, 128);
        ClientPlayNetworking.send(PhysicsNetworking.VEHICLE_COMPATIBILITY_DELETE, buf);
        requestVehicleProfiles();
    }

    public static void updateVehicleCompatibility(String vehicleId,
            ElectricalSystemModel.VehicleCompatibility compatibility) {
        if (!ClientPlayNetworking.canSend(PhysicsNetworking.VEHICLE_COMPATIBILITY_UPDATE)) {
            MTR4Physics.LOGGER.warn("Server does not support vehicle compatibility updates");
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(vehicleId, 128);
        buf.writeBoolean(compatibility.supplyType() == ElectricalSystemModel.SupplyType.AC);
        buf.writeDouble(compatibility.minimumVoltageV());
        buf.writeDouble(compatibility.maximumVoltageV());
        buf.writeDouble(compatibility.minimumAcFrequencyHz());
        buf.writeDouble(compatibility.maximumAcFrequencyHz());
        buf.writeDouble(compatibility.sivMinimumVoltageV());
        buf.writeDouble(compatibility.tractionMinimumVoltageV());
        buf.writeDouble(compatibility.regenerationCutoutVoltageV());
        ClientPlayNetworking.send(PhysicsNetworking.VEHICLE_COMPATIBILITY_UPDATE, buf);
        requestVehicleProfiles();
    }

    public static void updateElectrical(long sidingId,
            ElectricalSystemModel.Substation substation,
            ElectricalSystemModel.VehicleCompatibility compatibility) {
        if (!ClientPlayNetworking.canSend(PhysicsNetworking.ELECTRICAL_UPDATE)) {
            MTR4Physics.LOGGER.warn("Server does not support electrical settings synchronization");
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeLong(sidingId);
        buf.writeString(substation.sectionId(), 128);
        buf.writeBoolean(substation.supplyType() == ElectricalSystemModel.SupplyType.AC);
        buf.writeDouble(substation.nominalVoltageV());
        buf.writeDouble(substation.acFrequencyHz());
        buf.writeDouble(substation.internalResistanceOhms());
        buf.writeDouble(substation.currentLimitA());
        buf.writeDouble(substation.regenerativeAbsorptionKw());
        buf.writeDouble(substation.maximumVoltageMultiplier());
        buf.writeDouble(compatibility.minimumVoltageV());
        buf.writeDouble(compatibility.maximumVoltageV());
        buf.writeDouble(compatibility.minimumAcFrequencyHz());
        buf.writeDouble(compatibility.maximumAcFrequencyHz());
        buf.writeDouble(compatibility.sivMinimumVoltageV());
        buf.writeDouble(compatibility.tractionMinimumVoltageV());
        buf.writeDouble(compatibility.regenerationCutoutVoltageV());
        ClientPlayNetworking.send(PhysicsNetworking.ELECTRICAL_UPDATE, buf);
    }

    public static void update(long sidingId, List<CarPhysicsConfig> cars) {
        if (ClientPlayNetworking.canSend(PhysicsNetworking.UPDATE)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeLong(sidingId);
            PhysicsNetworking.writeCars(buf, cars);
            ClientPlayNetworking.send(PhysicsNetworking.UPDATE, buf);
        } else {
            MTR4Physics.LOGGER.warn("Server does not support MTR4 Physics settings synchronization");
        }
    }
}
