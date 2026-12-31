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
    private boolean ac;\n    private ButtonWidgetExtension supplyButton;\n    private java.util.List<java.util.Map.Entry<String, ElectricalSystemModel.VehicleCompatibility>> existing = java.util.List.of();\n    private int selectedIndex = -1;

    public VehicleCompatibilityScreen(ScreenExtension previous) {
        super(previous);
        this.previous = previous;
    }

    @Override
    protected void init2() {
        super.init2();\n        MTR4PhysicsClient.requestVehicleProfiles();
        String[] defaults = {"", "900", "2000", "45", "65", "900", "1350", "1620"};
        int left = Math.max(12, width / 2 - 160);
        int top = Math.max(55, height / 2 - 120);
        for (int i = 0; i < fields.length; i++) {
            fields[i] = new TextFieldWidgetExtension(left, top + i * 42 + 16, 320, 20, 128,
                    TextCase.DEFAULT, i == 0 ? null : "[^0-9.]", null);
            fields[i].setText2(defaults[i]);
            addChild(new ClickableWidget(fields[i]));
        }
        final ButtonWidgetExtension[] typeButton = new ButtonWidgetExtension[1];
        typeButton[0] = new ButtonWidgetExtension(left, top + 8 * 42, 150, 20, ignored -> {
            ac = !ac;
            typeMessage(typeButton[0]);
        });
        typeMessage(typeButton[0]);
        addChild(new ClickableWidget(typeButton[0]));
        ButtonWidgetExtension load = new ButtonWidgetExtension(left, top + 7 * 42, 150, 20, ignored -> loadNext());
        load.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Load next saved").data));
        addChild(new ClickableWidget(load));
        ButtonWidgetExtension delete = new ButtonWidgetExtension(left + 220, top + 7 * 42, 100, 20, ignored -> {
            String id = fields[0].getText2().trim();
            if (!id.isEmpty()) MTR4PhysicsClient.deleteVehicleCompatibility(id);
        });
        delete.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Delete profile").data));
        addChild(new ClickableWidget(delete));
        ButtonWidgetExtension save = new ButtonWidgetExtension(left + 170, top + 8 * 42, 150, 20, ignored -> save());
        save.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Save profile").data));
        addChild(new ClickableWidget(save));
        ButtonWidgetExtension back = new ButtonWidgetExtension(12, height - 30, 90, 20, ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(previous)));
        back.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Back").data));
        addChild(new ClickableWidget(back));
    }

    private void useDetectedId() {
        java.util.List<String> ids = MTR4PhysicsClient.detectedVehicleIds();
        if (ids.isEmpty()) return;
        String current = fields[0].getText2().trim();
        int index = ids.indexOf(current);
        fields[0].setText2(ids.get((index + 1) % ids.size()));
    }

    private void loadNext() {
        existing = MTR4PhysicsClient.vehicleProfiles().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey()).toList();
        if (existing.isEmpty()) { selectedIndex = -1; return; }
        selectedIndex = (selectedIndex + 1) % existing.size();
        var entry = existing.get(selectedIndex);
        var value = entry.getValue();
        fields[0].setText2(entry.getKey());
        fields[1].setText2(Double.toString(value.minimumVoltageV()));
        fields[2].setText2(Double.toString(value.maximumVoltageV()));
        fields[3].setText2(Double.toString(value.minimumAcFrequencyHz()));
        fields[4].setText2(Double.toString(value.maximumAcFrequencyHz()));
        fields[5].setText2(Double.toString(value.sivMinimumVoltageV()));
        fields[6].setText2(Double.toString(value.tractionMinimumVoltageV()));
        fields[7].setText2(Double.toString(value.regenerationCutoutVoltageV()));
        ac = value.supplyType() == ElectricalSystemModel.SupplyType.AC;\n        typeMessage(supplyButton);
    }

    private void typeMessage(ButtonWidgetExtension button) {
        button.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(ac ? "Supply: AC" : "Supply: DC").data));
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
