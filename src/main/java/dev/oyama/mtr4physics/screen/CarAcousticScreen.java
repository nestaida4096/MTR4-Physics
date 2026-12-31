package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.physics.CarAcousticConfig;
import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.screen.MTRScreenBase;

import java.util.ArrayList;
import java.util.List;

/** Per-car geometry, suspension, pneumatic valve and compressor acoustic editor. */
public final class CarAcousticScreen extends MTRScreenBase {
    private final org.mtr.core.data.Siding siding;
    private final ScreenExtension previousScreen;
    private final int carIndex;
    private final List<CarPhysicsConfig> workingCars;
    private final TextFieldWidgetExtension[] fields = new TextFieldWidgetExtension[11];
    private static final String[] KEYS = {
            "mtr4physics.gui.axle_positions", "mtr4physics.gui.bogie_centres",
            "mtr4physics.gui.bogie_mass", "mtr4physics.gui.primary_spring",
            "mtr4physics.gui.primary_damper", "mtr4physics.gui.secondary_spring",
            "mtr4physics.gui.secondary_damper", "mtr4physics.gui.brake_valve_area",
            "mtr4physics.gui.valve_discharge", "mtr4physics.gui.compressor_rpm",
            "mtr4physics.gui.compressor_load"
    };

    public CarAcousticScreen(org.mtr.core.data.Siding siding, ScreenExtension previousScreen,
                             int carIndex, List<CarPhysicsConfig> workingCars) {
        super(previousScreen);
        this.siding = siding;
        this.previousScreen = previousScreen;
        this.carIndex = carIndex;
        this.workingCars = new ArrayList<>(workingCars);
    }

    @Override
    protected void init2() {
        super.init2();
        CarAcousticConfig a = workingCars.get(carIndex).acoustics();
        String[] values = {
                join(a.axlePositionsM()), join(a.bogieCentersM()), Double.toString(a.bogieFrameMassKg()),
                Double.toString(a.primarySpringNPerM()), Double.toString(a.primaryDamperNsPerM()),
                Double.toString(a.secondarySpringNPerM()), Double.toString(a.secondaryDamperNsPerM()),
                Double.toString(a.brakeValveAreaM2()), Double.toString(a.brakeValveDischargeCoefficient()),
                Double.toString(a.compressorRatedRpm()), Double.toString(a.compressorLoad())
        };
        int left = Math.max(8, width / 2 - 170);
        int colWidth = 158;
        int gap = 12;
        int rowHeight = 42;
        int top = 42;
        for (int i = 0; i < fields.length; i++) {
            int col = i % 2, row = i / 2;
            int x = left + col * (colWidth + gap), y = top + row * rowHeight;
            String filter = i < 2 ? "[^0-9.,-]" : "[^0-9.eE-]";
            fields[i] = new TextFieldWidgetExtension(x, y + 16, colWidth, 19, 40,
                    TextCase.DEFAULT, filter, null);
            fields[i].setText2(values[i]);
            addChild(new ClickableWidget(fields[i]));
        }
        addChild(new ClickableWidget(button(12, height - 32, 78, 20,
                "mtr4physics.gui.cancel", ignored -> returnToParent())));
        addChild(new ClickableWidget(button(width / 2 - 55, height - 32, 110, 20,
                "mtr4physics.gui.save", ignored -> save())));
    }

    @Override
    public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
        super.render(graphicsHolder, mouseX, mouseY, delta);
        graphicsHolder.drawText(text("mtr4physics.gui.acoustic_title"), 12, 12,
                0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        for (int i = 0; i < fields.length; i++) {
            int col = i % 2, row = i / 2;
            int x = Math.max(8, width / 2 - 170) + col * 170;
            int y = 42 + row * 42;
            graphicsHolder.drawText(text(KEYS[i]), x, y, 0xFFFFFFFF,
                    false, GraphicsHolder.getDefaultLight());
        }
    }

    private void save() {
        try {
            List<Double> axles = parseList(fields[0].getText2());
            List<Double> bogies = parseList(fields[1].getText2());
            CarAcousticConfig a = new CarAcousticConfig(axles, bogies,
                    number(2), number(3), number(4), number(5), number(6),
                    number(7), number(8), number(9), number(10));
            CarPhysicsConfig old = workingCars.get(carIndex);
            workingCars.set(carIndex, new CarPhysicsConfig(old.motorized(), old.motorType(),
                    old.massKg(), old.motorPowerKwPerMotor(), old.motorsPerBogie(),
                    old.bogieCount(), old.brakeCylinderPressureKpa(), a, old.compressorInstalled()));
            returnToParent();
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn(
                    "Invalid per-car acoustic configuration; changes were not applied", exception);
        }
    }

    private double number(int index) {
        double value = Double.parseDouble(fields[index].getText2());
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite acoustic value");
        return value;
    }

    private static List<Double> parseList(String value) {
        List<Double> result = new ArrayList<>();
        for (String part : value.split(",")) {
            if (!part.isBlank()) result.add(Double.parseDouble(part.trim()));
        }
        return result;
    }

    private static String join(List<Double> values) {
        return values.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }

    private void returnToParent() {
        MinecraftClient.getInstance().openScreen(new Screen(
                new SidingPhysicsScreen(siding, previousScreen, carIndex, workingCars)));
    }

    private ButtonWidgetExtension button(int x, int y, int w, int h, String key,
                                         java.util.function.Consumer<Object> action) {
        ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, w, h, action::accept);
        button.setMessage2(new Text(text(key).data));
        return button;
    }

    private static MutableText text(String key) {
        return TextHelper.translatable(key);
    }
}
