package dev.oyama.mtr4physics.mixin.client;

import dev.oyama.mtr4physics.MTR4Physics;
import dev.oyama.mtr4physics.screen.SidingPhysicsScreen;
import org.mtr.core.data.Siding;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * Adds an explicitly visible entry to the pinned MTR 4.0.5 Siding screen.
 * The target's init2() is confirmed by javap in the pinned 4.0.5 artifact.
 */
@Mixin(targets = "org.mtr.mod.screen.SidingScreen", remap = false)
public abstract class SidingScreenMixin {
    @Inject(method = "init2", at = @At("TAIL"), remap = false)
    private void mtr4physics$addEditorButton(CallbackInfo ci) {
        try {
            Object value = mtr4physics$getField(getClass(), "savedRailBase").get(this);
            if (!(value instanceof Siding siding)) {
                MTR4Physics.LOGGER.warn("Siding physics button not added: savedRailBase was not an MTR Siding");
                return;
            }

            ScreenExtension screen = (ScreenExtension) (Object) this;
            int screenWidth = mtr4physics$getField(getClass(), "width").getInt(this);
            int screenHeight = mtr4physics$getField(getClass(), "height").getInt(this);

            // Keep the control inside the central Siding dialog, away from the minimap.
            int x = Math.max(12, screenWidth / 2 - 105);
            int y = Math.max(12, screenHeight - 68);
            ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, 210, 20,
                    ignored -> MinecraftClient.getInstance().openScreen(
                            new Screen(new SidingPhysicsScreen(siding, screen, 0))));
            button.setMessage2(new Text(TextHelper.literal("車両別物理設定").data));

            // This is the same mapping wrapper/API used by MTR's own screens.
            screen.addChild(new ClickableWidget(button));
            MTR4Physics.LOGGER.info("Added per-car physics button to MTR Siding {}", siding.getId());
        } catch (ReflectiveOperationException | RuntimeException exception) {
            MTR4Physics.LOGGER.error("Failed to add per-car physics button to MTR Siding screen", exception);
        }
    }

    @Unique
    private static Field mtr4physics$getField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }
}
