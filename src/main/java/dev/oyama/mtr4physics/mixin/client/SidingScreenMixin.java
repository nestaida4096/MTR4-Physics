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
import java.lang.reflect.Method;

/** Adds the per-car physics editor entry point to the pinned MTR 4.0.5 Siding screen. */
@Mixin(targets = "org.mtr.mod.screen.SidingScreen", remap = false)
public abstract class SidingScreenMixin {
    @Inject(method = "init2", at = @At("TAIL"), remap = false)
    private void mtr4physics$addEditorButton(CallbackInfo ci) {
        try {
            Object value = mtr4physics$getField(getClass(), "savedRailBase").get(this);
            if (!(value instanceof Siding siding)) {
                MTR4Physics.LOGGER.warn("Siding physics button not added: savedRailBase is not an MTR Siding");
                return;
            }

            // MTR 4.0.5's mapped Screen wrapper does not expose Minecraft's width/height
            // as fields on SidingScreen. Read dimensions from its mapping API instead.
            int screenWidth = mtr4physics$getDimension(this, "getWidth", "getScreenWidth", 854);
            int screenHeight = mtr4physics$getDimension(this, "getHeight", "getScreenHeight", 480);
            int x = Math.max(8, (screenWidth - 210) / 2);
            int y = Math.max(8, screenHeight - 54);

            ScreenExtension screen = (ScreenExtension) (Object) this;
            ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, 210, 20,
                    ignored -> MinecraftClient.getInstance().openScreen(
                            new Screen(new SidingPhysicsScreen(siding, screen, 0))));
            button.setMessage2(new Text(TextHelper.literal("車両別物理設定").data));
            screen.addChild(new ClickableWidget(button));
            MTR4Physics.LOGGER.info("Added per-car physics button to MTR Siding {} at {},{} ({}x{})",
                    siding.getId(), x, y, screenWidth, screenHeight);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            MTR4Physics.LOGGER.error("Failed to add per-car physics button to MTR Siding screen", exception);
        }
    }

    @Unique
    private static int mtr4physics$getDimension(Object target, String primary, String secondary, int fallback) {
        for (String name : new String[]{primary, secondary}) {
            Class<?> current = target.getClass();
            while (current != null) {
                try {
                    Method method = current.getDeclaredMethod(name);
                    method.setAccessible(true);
                    Object result = method.invoke(target);
                    if (result instanceof Number number && number.intValue() > 0) return number.intValue();
                } catch (ReflectiveOperationException ignored) {
                    // Try the next class/name.
                }
                current = current.getSuperclass();
            }
            for (Class<?> type : target.getClass().getInterfaces()) {
                try {
                    Method method = type.getMethod(name);
                    Object result = method.invoke(target);
                    if (result instanceof Number number && number.intValue() > 0) return number.intValue();
                } catch (ReflectiveOperationException ignored) {
                    // Continue searching.
                }
            }
        }
        MTR4Physics.LOGGER.warn("Could not resolve MTR screen dimension; using fallback {}", fallback);
        return fallback;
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
