package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
import dev.oyama.mtr4physics.physics.ElectricalSystemModel;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.screen.MTRScreenBase;

/** Per-siding electrical supply and vehicle compatibility editor. */
public final class ElectricalSettingsScreen extends MTRScreenBase {
    private final ScreenExtension previous;
    private final Long sidingId;
    private final String defaultSectionId;
    private final TextFieldWidgetExtension[] fields = new TextFieldWidgetExtension[14];
    private ButtonWidgetExtension supplyButton;
    private boolean ac;

    public ElectricalSettingsScreen(ScreenExtension previous, long sidingId) {
        super(previous);
        this.previous = previous;
        this.sidingId = sidingId;
        this.defaultSectionId = "traction-" + sidingId;
    }

    /** Constructor used by a placed substation block. */
    public ElectricalSettingsScreen(ScreenExtension previous, String sectionId) {
        super(previous);
        this.previous = previous;
        this.sidingId = null;
        this.defaultSectionId = sectionId;
    }

    @Override
    protected void init2() {
        super.init2();
        if (sidingId == null) MTR4PhysicsClient.requestSubstations();
        String[] defaults = {
                defaultSectionId, "1500", "50", "0.08", "3000", "500",
                "1.15", "1000", "2000", "45", "65", "900", "1350", "1620"
        };
        String[] labels = {
                "Electrical section ID", "Nominal voltage (V)", "AC frequency (Hz)",
                "Internal resistance (ohm)", "Current limit (A)", "Regen absorption (kW)",
                "Maximum voltage multiplier", "Vehicle minimum voltage (V)",
                "Vehicle maximum voltage (V)", "Vehicle minimum AC frequency (Hz)",
                "Vehicle maximum AC frequency (Hz)", "SIV minimum voltage (V)",
                "Traction minimum voltage (V)", "Regen cutout voltage (V)"
        };
        int left = Math.max(12, width / 2 - 205);
        int top = 55;
        int colWidth = 190;
        addChild(new ClickableWidget(new ButtonWidgetExtension(left, 30, 190, 20, ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(new ExternalAdapterStatusScreen(previous)))) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("External adapters").data));
        }}));
        addChild(new ClickableWidget(new ButtonWidgetExtension(left, 7, 190, 20, ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(new VehicleCompatibilityScreen(previous)))) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Per-vehicle profiles").data));
        }}));
        if (sidingId == null) {
            addChild(new ClickableWidget(new ButtonWidgetExtension(left + 205, 7, 190, 20, ignored -> loadSavedSubstation()) {{
                setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Load saved values").data));
            }}));
        }
        addChild(new ClickableWidget(new ButtonWidgetExtension(left + 205, 30, 190, 20, ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(new RailSectionMappingScreen(previous)))) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Manage rail section mappings").data));
        }}));

        for (int i = 0; i < fields.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int x = left + col * 205;
            int y = top + row * 39;
            fields[i] = new TextFieldWidgetExtension(x, y + 15, colWidth, 20, 48,
                    TextCase.DEFAULT, i == 0 ? null : "[^0-9.]", null);
            fields[i].setText2(defaults[i]);
            addChild(new ClickableWidget(fields[i]));
        }
        supplyButton = new ButtonWidgetExtension(left, top + 7 * 39 + 15,
                190, 20, ignored -> {
                    ac = !ac;
                    supplyMessage();
                });
        supplyMessage();
        addChild(new ClickableWidget(supplyButton));
        addChild(new ClickableWidget(new ButtonWidgetExtension(left + 205, top + 7 * 39 + 15,
                190, 20, ignored -> saveAndClose()) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Save").data));
        }}));
        addChild(new ClickableWidget(new ButtonWidgetExtension(12, height - 30, 90, 20,
                ignored -> MinecraftClient.getInstance().openScreen(new Screen(previous))) {{
            setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal("Cancel").data));
        }}));
    }

    private void loadSavedSubstation() {
        ElectricalSystemModel.Substation value = MTR4PhysicsClient.substations().get(defaultSectionId);
        if (value == null) return;
        fields[0].setText2(value.sectionId());
        fields[1].setText2(Double.toString(value.nominalVoltageV()));
        fields[2].setText2(Double.toString(value.acFrequencyHz()));
        fields[3].setText2(Double.toString(value.internalResistanceOhms()));
        fields[4].setText2(Double.toString(value.currentLimitA()));
        fields[5].setText2(Double.toString(value.regenerativeAbsorptionKw()));
        fields[6].setText2(Double.toString(value.maximumVoltageMultiplier()));
        ac = value.supplyType() == ElectricalSystemModel.SupplyType.AC;
        supplyMessage();
    }

    private void supplyMessage() {
        if (supplyButton != null) supplyButton.setMessage2(new Text(
                org.mtr.mapping.mapper.TextHelper.literal(ac ? "Supply: AC" : "Supply: DC").data));
    }

    private void saveAndClose() {
        try {
            String section = fields[0].getText2().trim();
            if (section.isEmpty()) throw new IllegalArgumentException("Section ID is empty");
            double voltage = number(1), frequency = number(2), resistance = number(3);
            double currentLimit = number(4), absorption = number(5), maxMultiplier = number(6);
            double minVoltage = number(7), maxVoltage = number(8);
            double minFrequency = number(9), maxFrequency = number(10);
            double sivMinimum = number(11), tractionMinimum = number(12);
            double regenCutout = number(13);
            ElectricalSystemModel.Substation substation = new ElectricalSystemModel.Substation(
                    section, ac ? ElectricalSystemModel.SupplyType.AC : ElectricalSystemModel.SupplyType.DC,
                    voltage, ac ? frequency : 0, resistance, currentLimit, absorption, maxMultiplier);
            ElectricalSystemModel.VehicleCompatibility compatibility =
                    new ElectricalSystemModel.VehicleCompatibility(substation.supplyType(),
                            minVoltage, maxVoltage, ac ? minFrequency : 0,
                            ac ? maxFrequency : 0, sivMinimum, tractionMinimum, regenCutout);
            if (sidingId == null) {
                MTR4PhysicsClient.updateSubstation(substation);
            } else {
                MTR4PhysicsClient.updateElectrical(sidingId, substation, compatibility);
            }
            MinecraftClient.getInstance().openScreen(new Screen(previous));
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn(
                    "Invalid electrical settings for " + (sidingId == null ? defaultSectionId : "siding " + sidingId), exception);
        }
    }

    private double number(int index) {
        return Double.parseDouble(fields[index].getText2());
    }

    @Override
    public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
        super.render(graphicsHolder, mouseX, mouseY, delta);
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "Electrical supply / vehicle compatibility - " + (sidingId == null ? defaultSectionId : "siding " + sidingId)),
                12, 12, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        String[] labels = {"Section ID", "Nominal V", "AC Hz", "Internal R", "Current A",
                "Regen absorption kW", "Max V multiplier", "Vehicle min V", "Vehicle max V",
                "Vehicle min Hz", "Vehicle max Hz", "SIV min V", "Traction min V", "Regen cutout V"};
        int left = Math.max(12, width / 2 - 205), top = 55;
        for (int i = 0; i < labels.length; i++) {
            graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(labels[i]),
                    left + (i % 2) * 205, top + (i / 2) * 39, 0xFFFFFFFF,
                    false, GraphicsHolder.getDefaultLight());
        }
    }
}
