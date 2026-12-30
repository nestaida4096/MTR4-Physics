package dev.oyama.mtr4physics;

import net.fabricmc.api.ModInitializer;
import dev.oyama.mtr4physics.physics.WorldPhysicsSettingsManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MTR4Physics implements ModInitializer {
    public static final String MOD_ID = "mtr4physics";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        WorldPhysicsSettingsManager.registerLifecycle();
        LOGGER.info("MTR4 Physics initialized (Minecraft 1.20.1 / Fabric).");
    }
}
