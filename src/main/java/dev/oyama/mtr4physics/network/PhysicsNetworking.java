package dev.oyama.mtr4physics.network;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.CarAcousticConfig;
import dev.oyama.mtr4physics.physics.MotorType;
import dev.oyama.mtr4physics.physics.WorldPhysicsSettingsManager;
import dev.oyama.mtr4physics.physics.ElectricalSystemModel;
import dev.oyama.mtr4physics.physics.ElectricalRuntime;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Server-authoritative request/update/snapshot channel for siding car settings. */
public final class PhysicsNetworking {
    public static final Identifier REQUEST = new Identifier(MTR4Physics.MOD_ID, "physics_request");
    public static final Identifier UPDATE = new Identifier(MTR4Physics.MOD_ID, "physics_update");
    public static final Identifier SYNC = new Identifier(MTR4Physics.MOD_ID, "physics_sync");
    public static final Identifier ELECTRICAL_UPDATE = new Identifier(MTR4Physics.MOD_ID, "electrical_update");
    public static final Identifier ELECTRICAL_SYNC = new Identifier(MTR4Physics.MOD_ID, "electrical_sync");
    public static final Identifier VEHICLE_STATE_SYNC = new Identifier(MTR4Physics.MOD_ID, "vehicle_state_sync");
    public static final Identifier RAIL_BINDING_UPDATE = new Identifier(MTR4Physics.MOD_ID, "rail_binding_update");
    public static final Identifier RAIL_BINDING_REQUEST = new Identifier(MTR4Physics.MOD_ID, "rail_binding_request");
    public static final Identifier RAIL_BINDING_SYNC = new Identifier(MTR4Physics.MOD_ID, "rail_binding_sync");
    public static final Identifier ADAPTER_STATUS_REQUEST = new Identifier(MTR4Physics.MOD_ID, "adapter_status_request");
    public static final Identifier ADAPTER_STATUS_SYNC = new Identifier(MTR4Physics.MOD_ID, "adapter_status_sync");
    public static final Identifier SUBSTATION_OPEN = new Identifier(MTR4Physics.MOD_ID, "substation_open");
    public static final Identifier SUBSTATION_UPDATE = new Identifier(MTR4Physics.MOD_ID, "substation_update");
    public static final Identifier SUBSTATION_REQUEST = new Identifier(MTR4Physics.MOD_ID, "substation_request");
    public static final Identifier SUBSTATION_SYNC = new Identifier(MTR4Physics.MOD_ID, "substation_sync");
    public static final Identifier VEHICLE_COMPATIBILITY_UPDATE = new Identifier(MTR4Physics.MOD_ID, "vehicle_compatibility_update");
    public static final Identifier VEHICLE_COMPATIBILITY_REQUEST = new Identifier(MTR4Physics.MOD_ID, "vehicle_compatibility_request");
    public static final Identifier VEHICLE_COMPATIBILITY_SYNC = new Identifier(MTR4Physics.MOD_ID, "vehicle_compatibility_sync");
    public static final Identifier VEHICLE_COMPATIBILITY_DELETE = new Identifier(MTR4Physics.MOD_ID, "vehicle_compatibility_delete");
    private static final int MAX_CARS = 64;
    private static int electricalSyncTick;
    private static int electricalDiagnosticsTick;

    private PhysicsNetworking() {
    }

    public static void registerServer() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> {
                    sendAllSnapshots(handler.player);
                    sendVehicleStateSnapshots(handler.player);
                }));
        // Electrical traction permission and voltage factor are physics inputs,
        // so synchronize them every server tick. Nearby vehicle-state/UI telemetry
        // remains at 4 Hz to avoid unnecessary packet traffic.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            broadcastElectricalStates(server);
            if (++electricalSyncTick >= 5) {
                electricalSyncTick = 0;
                broadcastVehicleStates(server);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(SUBSTATION_REQUEST, (server, player, handler, buf, responseSender) ->
                server.execute(() -> sendSubstations(player)));
        ServerPlayNetworking.registerGlobalReceiver(SUBSTATION_UPDATE, (server, player, handler, buf, responseSender) -> {
            String sectionId = buf.readString(128);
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
            server.execute(() -> {
                if (!server.getPlayerManager().isOperator(player.getGameProfile())) return;
                try {
                    ElectricalSystemModel.Substation substation = new ElectricalSystemModel.Substation(
                            sectionId, ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC,
                            voltage, ac ? frequency : 0, resistance, currentLimit, absorption, maxMultiplier,
                            dimension, blockX, blockY, blockZ, internalSourceEnabled);
                    WorldPhysicsSettingsManager.putSubstation(substation);
                    MTR4Physics.LOGGER.info(
                            "Saved placed substation configuration: id={} dimension={} pos=({}, {}, {}) sourceEnabled={} type={} voltage={}V frequency={}Hz resistance={}ohm currentLimit={}A regenAbsorption={}kW maxVoltageMultiplier={} totalSubstations={}",
                            sectionId, substation.dimension(), substation.blockX(), substation.blockY(), substation.blockZ(),
                            substation.internalSourceEnabled(), substation.supplyType(), substation.nominalVoltageV(),
                            substation.acFrequencyHz(), substation.internalResistanceOhms(), substation.currentLimitA(),
                            substation.regenerativeAbsorptionKw(), substation.maximumVoltageMultiplier(),
                            WorldPhysicsSettingsManager.getSubstations().size());
                } catch (IOException | RuntimeException exception) {
                    MTR4Physics.LOGGER.error("Could not save placed substation " + sectionId, exception);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(ADAPTER_STATUS_REQUEST,
                (server, player, handler, buf, responseSender) -> server.execute(() -> sendAdapterStatuses(player)));
        ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buf, responseSender) -> {
            long sidingId = buf.readLong();
            server.execute(() -> sendSnapshot(player, sidingId));
        });
        ServerPlayNetworking.registerGlobalReceiver(RAIL_BINDING_REQUEST, (server, player, handler, buf, responseSender) ->
                server.execute(() -> sendRailBindings(player)));
        ServerPlayNetworking.registerGlobalReceiver(RAIL_BINDING_UPDATE, (server, player, handler, buf, responseSender) -> {
            String railHexId = buf.readString(128);
            String sectionId = buf.readString(128);
            server.execute(() -> {
                if (!server.getPlayerManager().isOperator(player.getGameProfile())) return;
                try {
                    String railKey = "rail:" + railHexId;
                    if (sectionId.isBlank()) {
                        WorldPhysicsSettingsManager.unbindRailSection(railKey);
                    } else {
                        boolean configuredSubstation = WorldPhysicsSettingsManager.getSubstations().containsKey(sectionId);
                        boolean externalSupply = !configuredSubstation
                                && dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.providesSection(sectionId);
                        if (!configuredSubstation && !externalSupply) {
                            MTR4Physics.LOGGER.warn("Rejected rail binding to unknown electrical section {}", sectionId);
                            return;
                        }
                        WorldPhysicsSettingsManager.bindRailSection(railKey, sectionId);
                    }
                    MTR4Physics.LOGGER.info("Updated rail electrical binding {} -> {}", railKey, sectionId);
                } catch (IOException | RuntimeException exception) {
                    MTR4Physics.LOGGER.error("Could not update rail electrical binding " + railHexId, exception);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(VEHICLE_COMPATIBILITY_DELETE, (server, player, handler, buf, responseSender) -> {
            String vehicleId = buf.readString(128);
            server.execute(() -> {
                if (!server.getPlayerManager().isOperator(player.getGameProfile())) return;
                try {
                    WorldPhysicsSettingsManager.removeVehicleCompatibility(vehicleId);
                    MTR4Physics.LOGGER.info("Deleted vehicle electrical compatibility profile {}", vehicleId);
                } catch (IOException | RuntimeException exception) {
                    MTR4Physics.LOGGER.error("Could not delete vehicle compatibility profile " + vehicleId, exception);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(VEHICLE_COMPATIBILITY_REQUEST, (server, player, handler, buf, responseSender) ->
                server.execute(() -> sendVehicleCompatibility(player)));
        ServerPlayNetworking.registerGlobalReceiver(VEHICLE_COMPATIBILITY_UPDATE, (server, player, handler, buf, responseSender) -> {
            String vehicleId = buf.readString(128);
            boolean ac = buf.readBoolean();
            double minVoltage = buf.readDouble();
            double maxVoltage = buf.readDouble();
            double minFrequency = buf.readDouble();
            double maxFrequency = buf.readDouble();
            double sivMinimum = buf.readDouble();
            double tractionMinimum = buf.readDouble();
            double regenCutout = buf.readDouble();
            server.execute(() -> {
                if (!server.getPlayerManager().isOperator(player.getGameProfile())) return;
                try {
                    var type = ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC;
                    var compatibility = new ElectricalSystemModel.VehicleCompatibility(type,
                            minVoltage, maxVoltage, ac ? minFrequency : 0, ac ? maxFrequency : 0,
                            sivMinimum, tractionMinimum, regenCutout);
                    WorldPhysicsSettingsManager.setVehicleCompatibility(vehicleId, compatibility);
                    MTR4Physics.LOGGER.info("Saved vehicle electrical compatibility profile {}", vehicleId);
                } catch (IOException | RuntimeException exception) {
                    MTR4Physics.LOGGER.error("Could not save vehicle compatibility profile " + vehicleId, exception);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(ELECTRICAL_UPDATE, (server, player, handler, buf, responseSender) -> {
            long sidingId = buf.readLong();
            String sectionId = buf.readString(128);
            boolean ac = buf.readBoolean();
            double voltage = buf.readDouble();
            double frequency = buf.readDouble();
            double resistance = buf.readDouble();
            double currentLimit = buf.readDouble();
            double absorption = buf.readDouble();
            double maxMultiplier = buf.readDouble();
            double minVoltage = buf.readDouble();
            double maxVoltage = buf.readDouble();
            double minFrequency = buf.readDouble();
            double maxFrequency = buf.readDouble();
            double sivMinimum = buf.readDouble();
            double tractionMinimum = buf.readDouble();
            double regenCutout = buf.readDouble();
            server.execute(() -> {
                if (!server.getPlayerManager().isOperator(player.getGameProfile())) return;
                try {
                    ElectricalSystemModel.SupplyType type = ac
                            ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC;
                    ElectricalSystemModel.Substation substation = new ElectricalSystemModel.Substation(
                            sectionId, type, voltage, ac ? frequency : 0, resistance,
                            currentLimit, absorption, maxMultiplier);
                    ElectricalSystemModel.VehicleCompatibility compatibility =
                            new ElectricalSystemModel.VehicleCompatibility(type, minVoltage, maxVoltage,
                                    ac ? minFrequency : 0, ac ? maxFrequency : 0,
                                    sivMinimum, tractionMinimum, regenCutout);
                    WorldPhysicsSettingsManager.putSubstation(substation);
                    WorldPhysicsSettingsManager.bindRailSection("siding:" + sidingId, sectionId);
                    WorldPhysicsSettingsManager.setVehicleCompatibility(Long.toString(sidingId), compatibility);
                    MTR4Physics.LOGGER.info("Saved electrical settings for siding {} in section {}",
                            sidingId, sectionId);
                } catch (IOException | RuntimeException exception) {
                    MTR4Physics.LOGGER.error("Could not save electrical settings for siding " + sidingId, exception);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(UPDATE, (server, player, handler, buf, responseSender) -> {
            long sidingId = buf.readLong();
            List<CarPhysicsConfig> cars;
            try {
                cars = readCars(buf);
            } catch (RuntimeException invalidPacket) {
                MTR4Physics.LOGGER.warn("Rejected malformed physics settings packet from {}", player.getGameProfile().getName());
                return;
            }
            server.execute(() -> {
                if (!server.getPlayerManager().isOperator(player.getGameProfile())) {
                    MTR4Physics.LOGGER.warn("Rejected physics settings update from {} without operator permission", player.getGameProfile().getName());
                    return;
                }
                try {
                    WorldPhysicsSettingsManager.setCars(Long.toString(sidingId), cars);
                    for (ServerPlayerEntity target : server.getPlayerManager().getPlayerList()) {
                        sendSnapshot(target, sidingId);
                    }
                    MTR4Physics.LOGGER.info("Updated physics settings for siding {} ({} cars)", sidingId, cars.size());
                } catch (IOException | RuntimeException exception) {
                    MTR4Physics.LOGGER.error("Could not update physics settings for siding " + sidingId, exception);
                    sendSnapshot(player, sidingId);
                }
            });
        });
    }

    private static void sendSubstations(ServerPlayerEntity player) {
        Map<String, ElectricalSystemModel.Substation> substations = WorldPhysicsSettingsManager.getSubstations();
        PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        out.writeVarInt(Math.min(4096, substations.size()));
        substations.entrySet().stream().limit(4096).forEach(entry -> {
            var value = entry.getValue();
            out.writeString(entry.getKey(), 128);
            out.writeBoolean(value.supplyType() == ElectricalSystemModel.SupplyType.AC);
            out.writeDouble(value.nominalVoltageV());
            out.writeDouble(value.acFrequencyHz());
            out.writeDouble(value.internalResistanceOhms());
            out.writeDouble(value.currentLimitA());
            out.writeDouble(value.regenerativeAbsorptionKw());
            out.writeDouble(value.maximumVoltageMultiplier());
            out.writeBoolean(value.internalSourceEnabled());
            out.writeString(value.dimension(), 128);
            out.writeInt(value.blockX()); out.writeInt(value.blockY()); out.writeInt(value.blockZ());
        });
        ServerPlayNetworking.send(player, SUBSTATION_SYNC, out);
    }

    private static void sendVehicleCompatibility(ServerPlayerEntity player) {
        Map<String, ElectricalSystemModel.VehicleCompatibility> profiles = WorldPhysicsSettingsManager.getVehicleCompatibility();
        PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        out.writeVarInt(Math.min(4096, profiles.size()));
        profiles.entrySet().stream().limit(4096).forEach(entry -> {
            var value = entry.getValue();
            out.writeString(entry.getKey(), 128);
            out.writeBoolean(value.supplyType() == ElectricalSystemModel.SupplyType.AC);
            out.writeDouble(value.minimumVoltageV());
            out.writeDouble(value.maximumVoltageV());
            out.writeDouble(value.minimumAcFrequencyHz());
            out.writeDouble(value.maximumAcFrequencyHz());
            out.writeDouble(value.sivMinimumVoltageV());
            out.writeDouble(value.tractionMinimumVoltageV());
            out.writeDouble(value.regenerationCutoutVoltageV());
        });
        ServerPlayNetworking.send(player, VEHICLE_COMPATIBILITY_SYNC, out);
    }

    private static void sendRailBindings(ServerPlayerEntity player) {
        Map<String, String> bindings = WorldPhysicsSettingsManager.getRailSectionBindings();
        PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        out.writeVarInt(Math.min(4096, bindings.size()));
        bindings.entrySet().stream().limit(4096).forEach(entry -> {
            out.writeString(entry.getKey(), 128);
            out.writeString(entry.getValue(), 128);
        });
        ServerPlayNetworking.send(player, RAIL_BINDING_SYNC, out);
    }

    private static void sendAdapterStatuses(ServerPlayerEntity player) {
        var statuses = dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.getStatuses();
        PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        out.writeVarInt(statuses.size());
        for (var status : statuses) {
            out.writeString(status.id(), 128);
            out.writeString(status.displayName(), 128);
            out.writeVarInt(status.activeSections());
            out.writeString(status.status(), 256);
        }
        ServerPlayNetworking.send(player, ADAPTER_STATUS_SYNC, out);
    }

    private static void broadcastElectricalStates(net.minecraft.server.MinecraftServer server) {
        var snapshots = dev.oyama.mtr4physics.physics.VehicleTelemetryApi.getAllLatest().stream()
                .filter(snapshot -> {
                    try { Long.parseLong(snapshot.vehicleId()); return true; }
                    catch (NumberFormatException ignored) { return false; }
                }).toList();
        if (++electricalDiagnosticsTick >= 20) {
            electricalDiagnosticsTick = 0;
            var substations = WorldPhysicsSettingsManager.getSubstations();
            var bindings = WorldPhysicsSettingsManager.getRailSectionBindings();
            MTR4Physics.LOGGER.info(
                    "Electrical system diagnostics: telemetrySnapshots={} players={} configuredSubstations={} railBindings={} liveDemandSections={} liveDemands={} solvedElectricalSections={} vehicleStates={} externalAdapters={}",
                    snapshots.size(), server.getPlayerManager().getPlayerList().size(),
                    substations.size(), bindings.size(), ElectricalRuntime.liveSectionCount(),
                    ElectricalRuntime.liveDemandCount(), ElectricalRuntime.sectionSnapshots().size(),
                    ElectricalRuntime.vehicleSnapshots().size(),
                    dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.getStatuses().size());
            substations.forEach((id, substation) ->
                    MTR4Physics.LOGGER.info(
                            "Electrical substation status: id={} dimension={} pos=({}, {}, {}) sourceEnabled={} supply={} voltage={}V frequency={}Hz currentLimit={}A",
                            id, substation.dimension(), substation.blockX(), substation.blockY(), substation.blockZ(),
                            substation.internalSourceEnabled(), substation.supplyType(), substation.nominalVoltageV(),
                            substation.acFrequencyHz(), substation.currentLimitA()));
            bindings.forEach((rail, section) ->
                    MTR4Physics.LOGGER.info("Electrical binding status: {} -> {} configured={}",
                            rail, section, substations.containsKey(section)
                                    || dev.oyama.mtr4physics.physics.ExternalEnergyAdapterApi.providesSection(section)));
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            String playerDimension = player.getWorld().getRegistryKey().getValue().toString();
            var nearbySnapshots = snapshots.stream().filter(snapshot -> {
                try {
                    return dev.oyama.mtr4physics.physics.VehicleStateApi.isNearby(
                            Long.parseLong(snapshot.vehicleId()), playerDimension,
                            player.getX(), player.getY(), player.getZ(), 256.0);
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }).toList();
            PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            out.writeVarInt(nearbySnapshots.size());
            for (var snapshot : nearbySnapshots) {
                out.writeLong(Long.parseLong(snapshot.vehicleId()));
                out.writeBoolean(snapshot.sivAvailable());
                out.writeBoolean(snapshot.tractionAvailable());
                out.writeBoolean(snapshot.regenerativeBrakingAvailable());
                out.writeDouble(snapshot.contactLineVoltageV());
                out.writeDouble(snapshot.motorCurrentA());
                out.writeDouble(snapshot.brakePipePressureKpa());
                out.writeDouble(snapshot.mainReservoirPressureKpa());
                out.writeDouble(snapshot.brakeCylinderPressureKpa());
                out.writeBoolean(snapshot.electricalDataAvailable());
                out.writeBoolean(snapshot.pneumaticDataAvailable());
                out.writeDouble(snapshot.tractionPowerFactor());
                out.writeLong(snapshot.sampleTimeMillis());
            }
            ServerPlayNetworking.send(player, ELECTRICAL_SYNC, out);
        }
    }

 
    private static void broadcastVehicleStates(net.minecraft.server.MinecraftServer server) {
        var snapshots = dev.oyama.mtr4physics.physics.VehicleStateApi.getAllSnapshots().stream()
                .limit(4096).toList();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            sendVehicleStateSnapshots(player, snapshots);
        }
    }

    private static void sendVehicleStateSnapshots(ServerPlayerEntity player) {
        sendVehicleStateSnapshots(player,
                dev.oyama.mtr4physics.physics.VehicleStateApi.getAllSnapshots().stream()
                        .limit(4096).toList());
    }

    private static void sendVehicleStateSnapshots(ServerPlayerEntity player,
            List<dev.oyama.mtr4physics.physics.VehicleStateApi.Snapshot> snapshots) {
        String playerDimension = player.getWorld().getRegistryKey().getValue().toString();
        var nearbySnapshots = snapshots.stream().filter(snapshot ->
                dev.oyama.mtr4physics.physics.VehicleStateApi.isNearby(
                        snapshot.vehicleId(), playerDimension,
                        player.getX(), player.getY(), player.getZ(), 256.0)).toList();
        PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        out.writeVarInt(nearbySnapshots.size());
        for (var snapshot : nearbySnapshots) {
            out.writeLong(snapshot.vehicleId());
            out.writeLong(snapshot.sampleTimeMillis());
            out.writeDouble(snapshot.contactLineVoltageV());
            out.writeDouble(snapshot.brakePipePressureKpa());
            out.writeDouble(snapshot.mainReservoirPressureKpa());
            out.writeDouble(snapshot.brakeCylinderPressureKpa());
            List<Double> currents = snapshot.motorCurrentByCarA();
            int carCount = Math.min(64, currents.size());
            out.writeVarInt(carCount);
            for (int i = 0; i < carCount; i++) out.writeDouble(currents.get(i));
        }
        ServerPlayNetworking.send(player, VEHICLE_STATE_SYNC, out);
    }

    private static void sendAllSnapshots(ServerPlayerEntity player) {
        WorldPhysicsSettingsManager.getAllCars().forEach((key, cars) -> {
            try {
                long sidingId = Long.parseLong(key);
                PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
                out.writeLong(sidingId);
                writeCars(out, cars);
                ServerPlayNetworking.send(player, SYNC, out);
            } catch (NumberFormatException exception) {
                MTR4Physics.LOGGER.warn("Skipping non-numeric siding id in physics settings: {}", key);
            }
        });
    }

    private static void sendSnapshot(ServerPlayerEntity player, long sidingId) {
        List<CarPhysicsConfig> cars = WorldPhysicsSettingsManager.getCars(Long.toString(sidingId));
        PacketByteBuf out = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        out.writeLong(sidingId);
        writeCars(out, cars);
        ServerPlayNetworking.send(player, SYNC, out);
    }

    public static void writeCars(PacketByteBuf buf, List<CarPhysicsConfig> cars) {
        int count = Math.min(MAX_CARS, cars.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            CarPhysicsConfig car = cars.get(i);
            buf.writeBoolean(car.motorized());
            buf.writeVarInt(car.motorType().ordinal());
            buf.writeDouble(car.massKg());
            buf.writeDouble(car.motorPowerKwPerMotor());
            buf.writeVarInt(car.motorsPerBogie());
            buf.writeVarInt(car.bogieCount());
            buf.writeDouble(car.brakeCylinderPressureKpa());
            CarAcousticConfig a = car.acoustics();
            buf.writeVarInt(a.axlePositionsM().size());
            a.axlePositionsM().forEach(buf::writeDouble);
            buf.writeVarInt(a.bogieCentersM().size());
            a.bogieCentersM().forEach(buf::writeDouble);
            buf.writeDouble(a.bogieFrameMassKg());
            buf.writeDouble(a.primarySpringNPerM());
            buf.writeDouble(a.primaryDamperNsPerM());
            buf.writeDouble(a.secondarySpringNPerM());
            buf.writeDouble(a.secondaryDamperNsPerM());
            buf.writeDouble(a.brakeValveAreaM2());
            buf.writeDouble(a.brakeValveDischargeCoefficient());
            buf.writeDouble(a.compressorRatedRpm());
            buf.writeDouble(a.compressorLoad());
            buf.writeBoolean(car.compressorInstalled());
        }
    }

    public static List<CarPhysicsConfig> readCars(PacketByteBuf buf) {
        int count = Math.max(0, Math.min(MAX_CARS, buf.readVarInt()));
        List<CarPhysicsConfig> cars = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            boolean motorized = buf.readBoolean();
            int motorType = Math.max(0, Math.min(MotorType.values().length - 1, buf.readVarInt()));
            double mass = buf.readDouble();
            double power = buf.readDouble();
            int motors = buf.readVarInt();
            int bogies = buf.readVarInt();
            double brake = buf.readDouble();
            int axleCount = Math.max(1, Math.min(16, buf.readVarInt()));
            List<Double> axles = new ArrayList<>(axleCount);
            for (int j=0;j<axleCount;j++) axles.add(buf.readDouble());
            int bogieCentreCount = Math.max(1, Math.min(8, buf.readVarInt()));
            List<Double> bogieCentres = new ArrayList<>(bogieCentreCount);
            for (int j=0;j<bogieCentreCount;j++) bogieCentres.add(buf.readDouble());
            CarAcousticConfig acoustic = new CarAcousticConfig(axles,bogieCentres,
                    buf.readDouble(),buf.readDouble(),buf.readDouble(),buf.readDouble(),buf.readDouble(),
                    buf.readDouble(),buf.readDouble(),buf.readDouble(),buf.readDouble());
            boolean compressorInstalled = buf.readBoolean();
            cars.add(new CarPhysicsConfig(motorized, MotorType.values()[motorType], mass, power, motors, bogies, brake, acoustic, compressorInstalled));
        }
        return List.copyOf(cars);
    }
}
