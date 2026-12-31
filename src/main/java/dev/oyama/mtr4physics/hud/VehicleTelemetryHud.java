package dev.oyama.mtr4physics.hud;

import dev.oyama.mtr4physics.physics.VehicleTelemetryApi;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

/** Client-only vehicle telemetry HUD. Visibility preferences are local to each client. */
public final class VehicleTelemetryHud {
    private static boolean enabled = true;
    private static boolean voltageEnabled = true;
    private static boolean currentEnabled = true;
    private static boolean pneumaticEnabled = true;
    private static KeyBinding toggleHud;
    private static KeyBinding toggleVoltage;
    private static KeyBinding toggleCurrent;
    private static KeyBinding togglePneumatic;
    private static Path configPath;

    private VehicleTelemetryHud() {}

    public static void initialize() {
        configPath = MinecraftClient.getInstance().runDirectory.toPath()
                .resolve("config").resolve("mtr4physics-hud.properties");
        load();
        toggleHud = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mtr4physics.hud.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8,
                "category.mtr4physics.hud"));
        toggleVoltage = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mtr4physics.hud.voltage", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F9,
                "category.mtr4physics.hud"));
        toggleCurrent = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mtr4physics.hud.current", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F10,
                "category.mtr4physics.hud"));
        togglePneumatic = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mtr4physics.hud.pneumatic", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F11,
                "category.mtr4physics.hud"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean changed = false;
            while (toggleHud.wasPressed()) { enabled = !enabled; changed = true; }
            while (toggleVoltage.wasPressed()) { voltageEnabled = !voltageEnabled; changed = true; }
            while (toggleCurrent.wasPressed()) { currentEnabled = !currentEnabled; changed = true; }
            while (togglePneumatic.wasPressed()) { pneumaticEnabled = !pneumaticEnabled; changed = true; }
            if (changed) save();
        });
        HudRenderCallback.EVENT.register(VehicleTelemetryHud::render);
        dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                "Vehicle telemetry HUD initialized (F8 toggle, F9 voltage, F10 current, F11 pneumatic)");
    }

    private static void render(DrawContext context, float tickDelta) {
        if (!enabled) return;
        List<VehicleTelemetryApi.Snapshot> snapshots = VehicleTelemetryApi.getAllLatest().stream()
                .sorted(Comparator.comparingLong(VehicleTelemetryApi.Snapshot::sampleTimeMillis).reversed())
                .limit(5).toList();

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden) return;
        int x = 8, y = 8, lineHeight = 11;
        int width = 280;
        int rows = snapshots.isEmpty() ? 2 : 1;
        for (VehicleTelemetryApi.Snapshot s : snapshots) {
            rows += 2;
            if (voltageEnabled || currentEnabled) rows++;
            if (pneumaticEnabled) rows++;
        }
        int height = 8 + rows * lineHeight;
        context.fill(x - 4, y - 4, x + width, y + height, 0xA9000000);
        context.drawTextWithShadow(client.textRenderer, "MTR4 Physics - Vehicle telemetry", x, y, 0xFFFFFFFF);
        y += lineHeight;
        if (snapshots.isEmpty()) {
            context.drawTextWithShadow(client.textRenderer,
                    "サーバー車両状態の受信待機中", x + 6, y, 0xFFFFD080);
            return;
        }
        for (VehicleTelemetryApi.Snapshot s : snapshots) {
            context.drawTextWithShadow(client.textRenderer, "Vehicle " + s.vehicleId(), x, y, 0xFF80D8FF);
            y += lineHeight;
            String tractionStatus = s.electricalDataAvailable() && s.tractionAvailable()
                    ? "力行可能  出力係数 " + format(s.tractionPowerFactor() * 100.0, "%")
                    : "力行不可";
            context.drawTextWithShadow(client.textRenderer, tractionStatus, x + 6, y,
                    s.electricalDataAvailable() && s.tractionAvailable() ? 0xFF80FF80 : 0xFFFF8080);
            y += lineHeight;
            if (voltageEnabled || currentEnabled) {
                StringBuilder electrical = new StringBuilder();
                if (voltageEnabled) electrical.append("架線電圧 ").append(s.electricalDataAvailable()
                        ? format(s.contactLineVoltageV(), " V") : "測定不可");
                if (voltageEnabled && currentEnabled) electrical.append("  ");
                if (currentEnabled) electrical.append("モーター電流 ").append(s.electricalDataAvailable()
                        ? format(s.motorCurrentA(), " A") : "測定不可");
                if (s.electricalDataAvailable() && !s.sivAvailable() && !s.tractionAvailable())
                    electrical.append("  [給電なし]");
                context.drawTextWithShadow(client.textRenderer, electrical.toString(), x + 6, y, 0xFFE6E6E6);
                y += lineHeight;
            }
            if (pneumaticEnabled) {
                String pressure = s.pneumaticDataAvailable()
                        ? "BP " + format(s.brakePipePressureKpa(), " kPa")
                            + "  MR " + format(s.mainReservoirPressureKpa(), " kPa")
                            + "  BC " + format(s.brakeCylinderPressureKpa(), " kPa")
                        : "空気圧 BP / MR / BC: 取得不可";
                context.drawTextWithShadow(client.textRenderer, pressure, x + 6, y, 0xFFE6E6E6);
                y += lineHeight;
            }
        }
    }

    private static String format(double value, String unit) {
        return String.format(java.util.Locale.ROOT, "%.1f%s", value, unit);
    }

    private static void load() {
        try {
            Files.createDirectories(configPath.getParent());
            if (!Files.exists(configPath)) { save(); return; }
            Properties p = new Properties();
            try (var in = Files.newInputStream(configPath)) { p.load(in); }
            enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
            voltageEnabled = Boolean.parseBoolean(p.getProperty("voltage", "true"));
            currentEnabled = Boolean.parseBoolean(p.getProperty("current", "true"));
            pneumaticEnabled = Boolean.parseBoolean(p.getProperty("pneumatic", "true"));
        } catch (IOException ignored) {
            // Defaults remain usable if the local config cannot be read.
        }
    }

    private static void save() {
        try {
            Files.createDirectories(configPath.getParent());
            Properties p = new Properties();
            p.setProperty("enabled", Boolean.toString(enabled));
            p.setProperty("voltage", Boolean.toString(voltageEnabled));
            p.setProperty("current", Boolean.toString(currentEnabled));
            p.setProperty("pneumatic", Boolean.toString(pneumaticEnabled));
            try (var out = Files.newOutputStream(configPath)) {
                p.store(out, "MTR4 Physics vehicle telemetry HUD");
            }
        } catch (IOException ignored) {
            // HUD remains functional for the current session.
        }
    }
}
