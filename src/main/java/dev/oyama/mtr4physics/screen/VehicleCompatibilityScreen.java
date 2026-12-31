package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
import dev.oyama.mtr4physics.physics.ElectricalSystemModel;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.screen.MTRScreenBase;

/** Operator editor for a compatibility profile keyed by the stable MTR vehicle ID. */
public final class VehicleCompatibilityScreen extends MTRScreenBase {
    private final ScreenExtension previous;
    private final TextFieldWidgetExtension[] fields = new TextFieldWidgetExtension[8];
    private boolean ac;

    public VehicleCompatibilityScreen(ScreenExtension previous) {
        super(previous);
        this.previous = previous;
    }

    @Override
    protected void init2() {
        super.init2();
        String[] labels = {"MTR vehicle ID", "Minimum voltage (V)", "Maximum voltage (V)",
                "Minimum AC frequency (Hz)", "Maximum AC frequency (Hz)", "SIV minimum voltage (V)",
                "Traction minimum voltage (V)", "Regeneration cutout voltage (V)"};
        String[] defaults = {"", "900", "2000", "45", "65", "900", "1350", "1620"};
        int left = Math.max(12, width / 2 - 160);
        int top = Math.max(55, height / 2 - 120);
        for (int i = 0; i < fields.length; i++) {
            int y = top + i * 42;
            fields[i] = new TextFieldWidgetExtension(left, y + 16, 320, 20, 128,
                    TextCase.DEFAULT, i == 0 ? null : "[^0-9.]", null);
            fields[i].setText2(defaults[i]);
            addChild(new ClickableWidget(fields[i]));
        }
        ButtonWidgetExtension type = new ButtonWidgetExtension(left, top + 8 * 42, 150, 20, ignored -> {
            ac = !ac;
            typeMessage((ButtonWidgetExtension) ignored);
        });
        typeMessage(type);
        addChild(new ClickableWidget(type));
        addChild(new ClickableWidget(new ButtonWidgetExtension(left + 170, top + 8 * 42, 150, 20, ignored -> save()) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Save profile").data));
        }}));
        addChild(new ClickableWidget(new ButtonWidgetExtension(12, height - 30, 90, 20, ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(previous))) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Back").data));
        }}));
    }

    private void typeMessage(ButtonWidgetExtension button) {
        button.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(ac ? "Supply: AC" : "Supply: DC").data));
    }

    private void save() {
        try {
            String id = fields[0].getText2().trim();
            if (id.isEmpty()) throw new IllegalArgumentException("MTR vehicle ID is required");
            ElectricalSystemModel.VehicleCompatibility compatibility =
                    new ElectricalSystemModel.VehicleCompatibility(
                            ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC,
                            number(1), number(2), ac ? number(3) : 0, ac ? number(4) : 0,
                            number(5), number(6), number(7));
            MTR4PhysicsClient.updateVehicleCompatibility(id, compatibility);
            MinecraftClient.getInstance().openScreen(new Screen(previous));
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn("Invalid per-vehicle electrical compatibility profile", exception);
        }
    }

    private double number(int index) { return Double.parseDouble(fields[index].getText2()); }

    @Override
    public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        String[] labels = {"Stable MTR vehicle ID", "Minimum voltage", "Maximum voltage",
                "Minimum AC frequency", "Maximum AC frequency", "SIV minimum voltage",
                "Traction minimum voltage", "Regeneration cutout"};
        int left = Math.max(12, width / 2 - 160);
        int top = Math.max(55, height / 2 - 120);
        graphics.drawText(org.mtr.mapping.mapper.TextHelper.literal("Per-vehicle electrical compatibility"),
                left, top - 25, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        for (int i = 0; i < labels.length; i++) {
            graphics.drawText(org.mtr.mapping.mapper.TextHelper.literal(labels[i]),
                    left, top + i * 42, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        }
    }
}
