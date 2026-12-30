package dev.oyama.mtr4physics.network;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.MotorType;
import dev.oyama.mtr4physics.physics.WorldPhysicsSettingsManager;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Server-authoritative request/update/snapshot channel for siding car settings. */
public final class PhysicsNetworking {
    public static final Identifier REQUEST = new Identifier(MTR4Physics.MOD_ID, "physics_request");
    public static final Identifier UPDATE = new Identifier(MTR4Physics.MOD_ID, "physics_update");
    public static final Identifier SYNC = new Identifier(MTR4Physics.MOD_ID, "physics_sync");
    private static final int MAX_CARS = 64;

    private PhysicsNetworking() {
    }

    public static void registerServer() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> sendAllSnapshots(handler.player)));
        ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buf, responseSender) -> {
            long sidingId = buf.readLong();
            server.execute(() -> sendSnapshot(player, sidingId));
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
            cars.add(new CarPhysicsConfig(motorized, MotorType.values()[motorType], mass, power, motors, bogies, brake));
        }
        return List.copyOf(cars);
    }
}
