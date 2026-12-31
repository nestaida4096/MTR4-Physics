package dev.oyama.mtr4physics.screen;

import dev.oyama.mtr4physics.network.MTR4PhysicsClient;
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

/**
 * Explicit editor for physical MTR rail -> electrical section bindings.
 * The server validates that the target section exists and persists changes
 * in the current world's settings file.
 */
public final class RailSectionMappingScreen extends MTRScreenBase {
    private final ScreenExtension previous;
    private TextFieldWidgetExtension railHexId;
    private TextFieldWidgetExtension sectionId;\n    private java.util.List<java.util.Map.Entry<String, String>> existing = java.util.List.of();\n    private int selectedIndex = -1;

    public RailSectionMappingScreen(ScreenExtension previous) {
        super(previous);
        this.previous = previous;
    }

    @Override
    protected void init2() {
        super.init2();\n        MTR4PhysicsClient.requestRailBindings();
        int left = Math.max(12, width / 2 - 160);
        int top = Math.max(65, height / 2 - 70);
        railHexId = new TextFieldWidgetExtension(left, top + 20, 320, 20, 128,
                TextCase.DEFAULT, "[^0-9a-fA-F]", null);
        sectionId = new TextFieldWidgetExtension(left, top + 66, 320, 20, 128,
                TextCase.DEFAULT, null, null);
        addChild(new ClickableWidget(railHexId));
        addChild(new ClickableWidget(sectionId));

        addChild(new ClickableWidget(button(left, top + 102, 100, "Load next", ignored -> loadNext())));
        addChild(new ClickableWidget(button(left + 110, top + 102, 100, "Save / update", ignored -> save())));
        addChild(new ClickableWidget(button(left + 220, top + 102, 100, "Remove mapping", ignored -> remove())));
        addChild(new ClickableWidget(button(12, height - 30, 90, "Back", ignored ->
                MinecraftClient.getInstance().openScreen(new Screen(previous)))));
    }

    private ButtonWidgetExtension button(int x, int y, int w, String label,
                                         java.util.function.Consumer<Object> action) {
        ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, w, 20, action::accept);
        button.setMessage2(new Text(org.mtr.mapping.mapper.TextHelper.literal(label).data));
        return button;
    }

    private void loadNext() {
        existing = MTR4PhysicsClient.railBindings().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey()).toList();
        if (existing.isEmpty()) { selectedIndex = -1; return; }
        selectedIndex = (selectedIndex + 1) % existing.size();
        var entry = existing.get(selectedIndex);
        railHexId.setText2(entry.getKey().startsWith("rail:") ? entry.getKey().substring(5) : entry.getKey());
        sectionId.setText2(entry.getValue());
    }

    private void save() {
        String rail = railHexId.getText2().trim();
        String section = sectionId.getText2().trim();
        if (rail.isEmpty() || section.isEmpty()) return;
        MTR4PhysicsClient.updateRailBinding(rail, section);
    }

    private void remove() {
        String rail = railHexId.getText2().trim();
        if (rail.isEmpty()) return;
        MTR4PhysicsClient.updateRailBinding(rail, "");
    }

    @Override
    public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
        super.render(graphicsHolder, mouseX, mouseY, delta);
        int left = Math.max(12, width / 2 - 160);
        int top = Math.max(65, height / 2 - 70);
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "Rail section mapping"), left, top - 25, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "MTR PathData rail hex ID"), left, top + 4, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "Existing electrical section ID"), left, top + 50, 0xFFFFFFFF, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "Save binds rail:<hex ID> to the section. Remove restores siding fallback."),
                left, top + 132, 0xFFCCCCCC, false, GraphicsHolder.getDefaultLight());
        graphicsHolder.drawText(org.mtr.mapping.mapper.TextHelper.literal(
                "The section ID must already exist in a substation configuration."),
                left, top + 148, 0xFFCCCCCC, false, GraphicsHolder.getDefaultLight());
    }
}
