package dev.oyama.mtr4physics;

import dev.oyama.mtr4physics.network.PhysicsNetworking;
import dev.oyama.mtr4physics.block.SubstationBlocks;
import dev.oyama.mtr4physics.physics.WorldPhysicsSettingsManager;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MTR4Physics implements ModInitializer {
    public static final String MOD_ID = "mtr4physics";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        SubstationBlocks.register();
        WorldPhysicsSettingsManager.registerLifecycle();
        // Resolve queued train traction/regeneration demands before electrical
        // telemetry is broadcast at END_SERVER_TICK.
        dev.oyama.mtr4physics.physics.ElectricalRuntime.registerTickEnd();
        PhysicsNetworking.registerServer();
        LOGGER.info("MTR4 Physics initialized (Minecraft 1.20.1 / Fabric).");
    }
}
