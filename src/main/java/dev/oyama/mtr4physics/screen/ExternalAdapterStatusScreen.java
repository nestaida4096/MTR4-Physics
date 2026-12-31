package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mod.screen.MTRScreenBase;

/** Read-only view of server-reported external energy adapter availability. */
public final class ExternalAdapterStatusScreen extends MTRScreenBase {
    private final ScreenExtension previous;

    public ExternalAdapterStatusScreen(ScreenExtension previous) {
        super(previous);
        this.previous = previous;
    }

    @Override
    protected void init2() {
        super.init2();
        MTR4PhysicsClient.requestAdapterStatuses();
        addChild(new ClickableWidget(new ButtonWidgetExtension(12, height - 30, 100, 20, ignored ->
                MTR4PhysicsClient.requestAdapterStatuses()) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Refresh").data));
        }}));
        addChild(new ClickableWidget(new ButtonWidgetExtension(width - 112, height - 30, 100, 20, ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(previous))) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Back").data));
        }}));
    }

    @Override
    public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
        super.render(graphicsHolder, mouseX, mouseY, delta);
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "External energy adapters (server status)"),
                12, 12, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        var statuses = MTR4PhysicsClient.adapterStatuses();
        if (statuses.isEmpty()) {
            graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                    "No external adapters are registered on the server."),
                    12, 45, 0xFFCCCCCC, false, GraphicsHolder.getDefaultLight());
            return;
        }
        int y = 42;
        for (var status : statuses) {
            String line = status.displayName() + " [" + status.id() + "] - "
                    + status.status() + " - active sections: " + status.activeSections();
            graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(line),
                    12, y, status.status().startsWith("Error:") ? 0xFFFF6666 : 0xFFFFFFFF,
                    false, GraphicsHolder.getDefaultLight());
            y += 18;
            if (y > height - 45) break;
        }
    }
}
