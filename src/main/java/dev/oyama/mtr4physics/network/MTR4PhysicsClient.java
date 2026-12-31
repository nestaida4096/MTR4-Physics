package dev.oyama.mtr4physics.network;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.ClientPhysicsSettingsCache;
import dev.oyama.mtr4physics.physics.ElectricalSystemModel;
import dev.oyama.mtr4physics.sound.ClientPcmAudioEngine;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.PacketByteBuf;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client cache; the server remains the source of truth. */
public final class MTR4PhysicsClient implements ClientModInitializer {
    private static final Map<Long, List<CarPhysicsConfig>> SIDING_CACHE = new ConcurrentHashMap<>();

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            SIDING_CACHE.clear();
            ClientPhysicsSettingsCache.clearAll();
            client.execute(ClientPcmAudioEngine::stopAll);
        });
        ClientPlayNetworking.registerGlobalReceiver(PhysicsNetworking.SYNC, (client, handler, buf, responseSender) -> {
            long sidingId = buf.readLong();
            List<CarPhysicsConfig> cars = PhysicsNetworking.readCars(buf);
            client.execute(() -> {
                SIDING_CACHE.put(sidingId, cars);
                ClientPhysicsSettingsCache.put(sidingId, cars);
            });
        });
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
