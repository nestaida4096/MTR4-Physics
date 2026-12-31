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
    private ButtonWidgetExtension supplyButton;
    private boolean ac;
    private int selectedIndex = -1;

    public VehicleCompatibilityScreen(ScreenExtension previous) {
        super(previous);
        this.previous = previous;
    }

    @Override
    protected void init2() {
        super.init2();
        MTR4PhysicsClient.requestVehicleProfiles();
        String[] defaults = {"", "900", "2000", "45", "65", "900", "1350", "1620"};
        int left = Math.max(12, width / 2 - 160);
        int top = Math.max(48, height / 2 - 150);
        for (int i = 0; i < fields.length; i++) {
            fields[i] = new TextFieldWidgetExtension(left, top + i * 34 + 14, 320, 20, 128,
                    TextCase.DEFAULT, i == 0 ? null : "[^0-9.]", null);
            fields[i].setText2(defaults[i]);
            addChild(new ClickableWidget(fields[i]));
        }

        ButtonWidgetExtension load = button(left, top + 8 * 34 + 8, 100, "Load saved", ignored -> loadNext());
        ButtonWidgetExtension detected = button(left + 110, top + 8 * 34 + 8, 100, "Detected ID", ignored -> useDetectedId());
        ButtonWidgetExtension delete = button(left + 220, top + 8 * 34 + 8, 100, "Delete profile", ignored -> {
            String id = fields[0].getText2().trim();
            if (!id.isEmpty()) MTR4PhysicsClient.deleteVehicleCompatibility(id);
        });
        addChild(new ClickableWidget(load));
        addChild(new ClickableWidget(detected));
        addChild(new ClickableWidget(delete));

        supplyButton = button(left, top + 8 * 34 + 38, 150, "Supply: DC", ignored -> {
            ac = !ac;
            typeMessage();
        });
        addChild(new ClickableWidget(supplyButton));
        addChild(new ClickableWidget(button(left + 170, top + 8 * 34 + 38, 150, "Save profile", ignored -> save())));
        addChild(new ClickableWidget(button(12, height - 30, 90, "Back", ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(previous)))));
    }

    private ButtonWidgetExtension button(int x, int y, int w, String label,
                                         java.util.function.Consumer<Object> action) {
        ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, w, 20, action::accept);
        button.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(label).data));
        return button;
    }

    private void typeMessage() {
        supplyButton.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(
                ac ? "Supply: AC" : "Supply: DC").data));
    }

    private void useDetectedId() {
        java.util.List<String> ids = MTR4PhysicsClient.detectedVehicleIds();
        if (ids.isEmpty()) return;
        String current = fields[0].getText2().trim();
        int index = ids.indexOf(current);
        fields[0].setText2(ids.get((index + 1) % ids.size()));
    }

    private void loadNext() {
        var profiles = MTR4PhysicsClient.vehicleProfiles().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey()).toList();
        if (profiles.isEmpty()) { selectedIndex = -1; return; }
        selectedIndex = (selectedIndex + 1) % profiles.size();
        var entry = profiles.get(selectedIndex);
        var value = entry.getValue();
        fields[0].setText2(entry.getKey());
        fields[1].setText2(Double.toString(value.minimumVoltageV()));
        fields[2].setText2(Double.toString(value.maximumVoltageV()));
        fields[3].setText2(Double.toString(value.minimumAcFrequencyHz()));
        fields[4].setText2(Double.toString(value.maximumAcFrequencyHz()));
        fields[5].setText2(Double.toString(value.sivMinimumVoltageV()));
        fields[6].setText2(Double.toString(value.tractionMinimumVoltageV()));
        fields[7].setText2(Double.toString(value.regenerationCutoutVoltageV()));
        ac = value.supplyType() == ElectricalSystemModel.SupplyType.AC;
        typeMessage();
    }

    private void save() {
        try {
            String id = fields[0].getText2().trim();
            if (id.isEmpty()) throw new IllegalArgumentException("MTR vehicle ID is required");
            ElectricalSystemModel.VehicleCompatibility compatibility = new ElectricalSystemModel.VehicleCompatibility(
                    ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC,
                    number(1), number(2), ac ? number(3) : 0, ac ? number(4) : 0,
                    number(5), number(6), number(7));
            MTR4PhysicsClient.updateVehicleCompatibility(id, compatibility);
            MinecraftClient.getInstance().openScreen(new Screen(previous));
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn(
                    "Invalid per-vehicle electrical compatibility profile", exception);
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
        int top = Math.max(48, height / 2 - 150);
        graphics.drawText(org.mtr.mapping.mapper.TextHelper.literal("Per-vehicle electrical compatibility"),
                left, top - 25, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        for (int i = 0; i < labels.length; i++) {
            graphics.drawText(org.mtr.mapping.mapper.TextHelper.literal(labels[i]),
                    left, top + i * 34, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        }
    }
}
