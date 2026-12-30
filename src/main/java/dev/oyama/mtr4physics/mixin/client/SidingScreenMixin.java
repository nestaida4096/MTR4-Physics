package dev.oyama.mtr4physics.mixin.client;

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

/** Adds the per-car physics editor entry point to the existing MTR Siding screen. */
@Mixin(targets = "org.mtr.mod.screen.SidingScreen", remap = false)
public abstract class SidingScreenMixin {
    @Inject(method = "init2", at = @At("TAIL"), remap = false)
    private void mtr4physics$addEditorButton(CallbackInfo ci) {
        try {
            Object value = mtr4physics$getField(getClass(), "savedRailBase").get(this);
            if (!(value instanceof Siding siding)) {
                return;
            }

            ScreenExtension screen = (ScreenExtension) (Object) this;
            int screenWidth = mtr4physics$getField(getClass(), "width").getInt(this);
            ButtonWidgetExtension button = new ButtonWidgetExtension(
                    Math.max(8, screenWidth - 124), 12, 112, 20,
                    ignored -> MinecraftClient.getInstance().openScreen(
                            new Screen(new SidingPhysicsScreen(siding, screen, 0)))
            );
            button.setMessage2(new Text(TextHelper.translatable("mtr4physics.gui.open").data));

            Object clickable = new ClickableWidget(button);
            Method addChild = mtr4physics$findAddChild(screen.getClass(), clickable.getClass());
            addChild.invoke(screen, clickable);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // The MTR UI remains usable if its internal screen layout changes.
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

    @Unique
    private static Method mtr4physics$findAddChild(Class<?> type, Class<?> argumentType) throws NoSuchMethodException {
        Class<?> current = type;
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.getName().equals("addChild") && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isAssignableFrom(argumentType)) {
                    method.setAccessible(true);
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException("addChild");
    }
}
