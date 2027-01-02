package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
import dev.oyama.mtr4physics.physics.CarPhysicsConfig;
import dev.oyama.mtr4physics.physics.CarAcousticConfig;
import dev.oyama.mtr4physics.physics.MotorType;
import org.mtr.core.data.Siding;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.screen.MTRScreenBase;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Per-car editor. The working copy is shared between selector changes and only
 * sent to the server on Save, so changing the selected car never discards edits.
 */
public final class SidingPhysicsScreen extends MTRScreenBase {
    private static final int SELECTOR_BUTTON_WIDTH = 24;
    private static final int SELECTOR_GAP = 3;

    private final Siding siding;
    private final ScreenExtension previousScreen;
    private final int carIndex;
    private final List<CarPhysicsConfig> workingCars;

    private TextFieldWidgetExtension mass;
    private TextFieldWidgetExtension power;
    private TextFieldWidgetExtension motorsPerBogie;
    private TextFieldWidgetExtension bogies;
    private TextFieldWidgetExtension brakePressure;
    private ButtonWidgetExtension motorizedButton;
    private ButtonWidgetExtension motorTypeButton;
    private boolean motorized;
    private boolean compressorInstalled;
    private ButtonWidgetExtension compressorButton;
    private MotorType motorType;
    private boolean loadedSnapshot;

    public SidingPhysicsScreen(Siding siding, ScreenExtension previousScreen, int carIndex) {
        this(siding, previousScreen, carIndex, null);
    }

    SidingPhysicsScreen(Siding siding, ScreenExtension previousScreen, int carIndex,
                                List<CarPhysicsConfig> existingCars) {
        super(previousScreen);
        this.siding = siding;
        this.previousScreen = previousScreen;
        int carCount = siding.getVehicleCars().size();
        this.carIndex = carCount == 0 ? 0 : Math.max(0, Math.min(carIndex, carCount - 1));
        workingCars = new ArrayList<>();
        if (existingCars != null && existingCars.size() == carCount) {
            workingCars.addAll(existingCars);
            loadedSnapshot = true;
        } else {
            MTR4PhysicsClient.request(siding.getId());
            List<CarPhysicsConfig> cached = MTR4PhysicsClient.getCars(siding.getId());
            if (cached.size() == carCount) {
                workingCars.addAll(cached);
                loadedSnapshot = true;
            } else {
                for (int i = 0; i < carCount; i++) workingCars.add(defaultConfig());
            }
        }
    }

    @Override
    protected void init2() {
        super.init2();
        if (workingCars.isEmpty()) return;

        addCarSelector();

        CarPhysicsConfig config = workingCars.get(carIndex);
        motorized = config.motorized();
        compressorInstalled = config.compressorInstalled();
        motorType = config.motorType();

        int left = Math.max(12, width / 2 - 115);
        int top = 91;
        int fieldWidth = 230;
        mass = field(left, top, fieldWidth, 20, 16, decimalFilter(), Double.toString(config.massKg()));
        power = field(left, top + 30, fieldWidth, 20, 16, decimalFilter(), Double.toString(config.motorPowerKwPerMotor()));
        motorsPerBogie = field(left, top + 60, fieldWidth, 20, 8, integerFilter(), Integer.toString(config.motorsPerBogie()));
        bogies = field(left, top + 90, fieldWidth, 20, 8, integerFilter(), Integer.toString(config.bogieCount()));
        brakePressure = field(left, top + 120, fieldWidth, 20, 16, decimalFilter(), Double.toString(config.brakeCylinderPressureKpa()));

        addChild(new ClickableWidget(mass));
        addChild(new ClickableWidget(power));
        addChild(new ClickableWidget(motorsPerBogie));
        addChild(new ClickableWidget(bogies));
        addChild(new ClickableWidget(brakePressure));

        motorizedButton = button(left, top + 154, 110, 20, "mtr4physics.gui.motorized_on",
                ignored -> {
                    motorized = !motorized;
                    motorizedButton.setMessage2(text(motorized ? "mtr4physics.gui.motorized_on" : "mtr4physics.gui.motorized_off"));
                });
        motorizedButton.setMessage2(text(motorized ? "mtr4physics.gui.motorized_on" : "mtr4physics.gui.motorized_off"));
        motorTypeButton = button(left + 120, top + 154, 110, 20, "mtr4physics.gui.motor_ac",
                ignored -> {
                    motorType = motorType == MotorType.AC_VVVF ? MotorType.DC_SERIES : MotorType.AC_VVVF;
                    motorTypeButton.setMessage2(text(motorType == MotorType.AC_VVVF ? "mtr4physics.gui.motor_ac" : "mtr4physics.gui.motor_dc"));
                });
        motorTypeButton.setMessage2(text(motorType == MotorType.AC_VVVF ? "mtr4physics.gui.motor_ac" : "mtr4physics.gui.motor_dc"));
        addChild(new ClickableWidget(motorizedButton));
        addChild(new ClickableWidget(motorTypeButton));
        compressorButton = button(left, top + 184, fieldWidth, 20,
                compressorInstalled ? "mtr4physics.gui.compressor_installed" : "mtr4physics.gui.compressor_not_installed",
                ignored -> {
                    compressorInstalled = !compressorInstalled;
                    compressorButton.setMessage2(text(compressorInstalled ? "mtr4physics.gui.compressor_installed" : "mtr4physics.gui.compressor_not_installed"));
                });
        addChild(new ClickableWidget(compressorButton));
        addChild(new ClickableWidget(button(left, top + 214, fieldWidth, 20,
                "mtr4physics.gui.acoustic_parameters", ignored -> openAcousticEditor())));
        addChild(new ClickableWidget(button(left, top + 244, fieldWidth, 20,
                "mtr4physics.gui.vehicle_compatibility", ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(
                        new VehicleCompatibilityScreen(previousScreen,
                                siding.getVehicleCars().get(carIndex).getVehicleId()))))));

        addChild(new ClickableWidget(button(12, height - 34, 72, 20, "mtr4physics.gui.cancel", ignored -> onClose2())));
        addChild(new ClickableWidget(button(width / 2 - 50, height - 34, 100, 20, "mtr4physics.gui.save", ignored -> saveAndClose())));
    }

    private void addCarSelector() {
        int count = workingCars.size();
        int maxVisible = Math.max(1, (width - 24) / (SELECTOR_BUTTON_WIDTH + SELECTOR_GAP));
        int first = Math.max(0, Math.min(carIndex - maxVisible / 2, count - maxVisible));
        int visible = Math.min(count, maxVisible);
        int totalWidth = visible * SELECTOR_BUTTON_WIDTH + Math.max(0, visible - 1) * SELECTOR_GAP;
        int x = Math.max(12, (width - totalWidth) / 2);
        int y = 49;

        for (int offset = 0; offset < visible; offset++) {
            final int selectedIndex = first + offset;
            String label = selectedIndex == carIndex ? "[" + (selectedIndex + 1) + "]" : Integer.toString(selectedIndex + 1);
            ButtonWidgetExtension selector = new ButtonWidgetExtension(
                    x + offset * (SELECTOR_BUTTON_WIDTH + SELECTOR_GAP), y,
                    SELECTOR_BUTTON_WIDTH, 24,
                    ignored -> selectCar(selectedIndex));
            selector.setMessage2(new Text(TextHelper.literal(label).data));
            addChild(new ClickableWidget(selector));
        }
        graphicsHint(count, first, visible);
    }

    private void graphicsHint(int count, int first, int visible) {
        // Selection and total count are also rendered as text for narrow windows.
    }

    private void selectCar(int nextIndex) {
        if (nextIndex < 0 || nextIndex >= workingCars.size() || nextIndex == carIndex) return;
        try {
            captureCurrent();
            MinecraftClient.getInstance().openScreen(
                    new Screen(new SidingPhysicsScreen(siding, previousScreen, nextIndex, workingCars)));
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn(
                    "Could not switch selected car because current input is invalid", exception);
        }
    }

    @Override
    public void tick2() {
        super.tick2();
        if (!loadedSnapshot) {
            List<CarPhysicsConfig> snapshot = MTR4PhysicsClient.getCars(siding.getId());
            if (snapshot.size() == siding.getVehicleCars().size()) {
                // The server snapshot is only adopted before the user has edited anything.
                workingCars.clear();
                workingCars.addAll(snapshot);
                loadedSnapshot = true;
                MinecraftClient.getInstance().openScreen(
                        new Screen(new SidingPhysicsScreen(siding, previousScreen, carIndex, workingCars)));
            }
        }
        if (mass != null) {
            mass.tick2();
            power.tick2();
            motorsPerBogie.tick2();
            bogies.tick2();
            brakePressure.tick2();
        }
    }

    @Override
    public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
        super.render(graphicsHolder, mouseX, mouseY, delta);
        if (workingCars.isEmpty()) {
            graphicsHolder.drawText(mutableText("mtr4physics.gui.no_cars"), 12, 20, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
            return;
        }
        String vehicleId = siding.getVehicleCars().get(carIndex).getVehicleId();
        graphicsHolder.drawText(mutableText("mtr4physics.gui.title"), 12, 12, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(TextHelper.literal("Car " + (carIndex + 1) + " / " + workingCars.size() + ": " + vehicleId), 12, 77, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(mutableText("mtr4physics.gui.mass"), 12, 97, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(mutableText("mtr4physics.gui.power"), 12, 127, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(mutableText("mtr4physics.gui.motors"), 12, 157, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(mutableText("mtr4physics.gui.bogies"), 12, 187, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(mutableText("mtr4physics.gui.brake"), 12, 217, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
    }

    private void openAcousticEditor() {
        try {
            captureCurrent();
            MinecraftClient.getInstance().openScreen(new Screen(
                    new CarAcousticScreen(siding, previousScreen, carIndex, workingCars)));
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn("Could not open acoustic settings", exception);
        }
    }

    private void saveAndClose() {
        try {
            captureCurrent();
            MTR4PhysicsClient.update(siding.getId(), List.copyOf(workingCars));
            super.onClose2();
        } catch (RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn(
                    "Could not save car settings because an input is invalid", exception);
        }
    }

    private void captureCurrent() {
        if (mass == null || carIndex >= workingCars.size()) return;
        double massKg = Double.parseDouble(mass.getText2());
        double powerKw = Double.parseDouble(power.getText2());
        int motors = Integer.parseInt(motorsPerBogie.getText2());
        int bogieCount = Integer.parseInt(bogies.getText2());
        double brakeKpa = Double.parseDouble(brakePressure.getText2());
        CarAcousticConfig acoustics = workingCars.get(carIndex).acoustics();
        workingCars.set(carIndex, new CarPhysicsConfig(motorized, motorType, massKg, powerKw,
                motorized ? motors : 0, bogieCount, brakeKpa, acoustics, compressorInstalled));
    }

    private TextFieldWidgetExtension field(int x, int y, int fieldWidth, int fieldHeight,
                                           int maxLength, String filter, String initial) {
        TextFieldWidgetExtension field = new TextFieldWidgetExtension(x, y, fieldWidth, fieldHeight,
                maxLength, TextCase.DEFAULT, filter, null);
        field.setText2(initial);
        return field;
    }

    private ButtonWidgetExtension button(int x, int y, int buttonWidth, int buttonHeight,
                                         String key, Consumer<Object> action) {
        ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, buttonWidth, buttonHeight, action::accept);
        button.setMessage2(text(key));
        return button;
    }

    private static Text text(String key) {
        return new Text(mutableText(key).data);
    }

    private static MutableText mutableText(String key) {
        return TextHelper.translatable(key);
    }

    private static String decimalFilter() { return "[^0-9.]"; }
    private static String integerFilter() { return "\\D"; }

    private static CarPhysicsConfig defaultConfig() {
        return new CarPhysicsConfig(false, MotorType.AC_VVVF, 40_000, 150, 0, 2, 250);
    }
}
