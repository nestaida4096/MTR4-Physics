package dev.oyama.mtr4physics.mixin;

import dev.oyama.mtr4physics.physics.VehiclePhysicsRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Hooks the server-authoritative movement step in the pinned MTR core Vehicle. */
@Mixin(targets = "org.mtr.core.data.Vehicle", remap = false)
public abstract class VehiclePhysicsMixin {
    @Unique
    private double mtr4physics$speedAtStart;

    @Unique
    private double mtr4physics$railProgressAtStart;

    @Unique
    private long mtr4physics$elapsedMillis;

    @Unique
    private boolean mtr4physics$physicsAppliedBeforeProgress;

    @Unique
    private static int mtr4physics$simulateDiagnostics;

    @Unique
    private static int mtr4physics$headDiagnostics;

    @Unique
    private static int mtr4physics$tailDiagnostics;

    @Unique
    private static int mtr4physics$stoppedHeadDiagnostics;

    @Unique
    private static int mtr4physics$stoppedTailDiagnostics;

    @Inject(method = "simulateMoving", at = @At("HEAD"), remap = false)
    private void mtr4physics$captureMovement(long millisElapsed, @Coerce Object vehiclePositions,
                                             int currentIndex, CallbackInfo ci) {
        mtr4physics$elapsedMillis = millisElapsed;
        mtr4physics$physicsAppliedBeforeProgress = false;
        if (++mtr4physics$headDiagnostics >= 40) {
            mtr4physics$headDiagnostics = 0;
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                    "MTR Vehicle.simulateMoving HEAD reached: vehicleClass={} elapsedMs={} index={}",
                    getClass().getName(), millisElapsed, currentIndex);
        }
        try {
            mtr4physics$speedAtStart = findField(getClass(), "speed").getDouble(this);
            mtr4physics$railProgressAtStart = findField(getClass(), "railProgress").getDouble(this);
        } catch (ReflectiveOperationException ignored) {
            mtr4physics$speedAtStart = 0;
            mtr4physics$railProgressAtStart = 0;
        }
    }

    @Inject(method = "simulateMoving", at = @At("TAIL"), remap = false)
    private void mtr4physics$applyPhysics(long millisElapsed, @Coerce Object vehiclePositions,
                                          int currentIndex, CallbackInfo ci) {
        if (++mtr4physics$tailDiagnostics >= 40) {
            mtr4physics$tailDiagnostics = 0;
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                    "MTR Vehicle.simulateMoving TAIL reached: vehicleClass={} elapsedMs={} index={}",
                    getClass().getName(), millisElapsed, currentIndex);
        }
        if (++mtr4physics$simulateDiagnostics >= 200) {
            mtr4physics$simulateDiagnostics = 0;
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                    "MTR Vehicle.simulateMoving hook active: vehicleClass={}, elapsedMs={}",
                    getClass().getName(), millisElapsed);
        }
        if (!VehiclePhysicsRuntime.isClientside(this)
                && !mtr4physics$physicsAppliedBeforeProgress) {
            VehiclePhysicsRuntime.apply(this, mtr4physics$speedAtStart,
                    mtr4physics$railProgressAtStart, millisElapsed);
        }
    }

    @Redirect(
            method = "simulateMoving",
            at = @At(value = "FIELD",
                    target = "Lorg/mtr/core/data/Vehicle;speed:D",
                    opcode = Opcodes.GETFIELD,
                    ordinal = 14),
            remap = false,
            require = 0
    )
    private double mtr4physics$applyAutomaticPhysicsBeforeProgress(@Coerce Object vehicle) {
        double mtrSpeed;
        try {
            mtrSpeed = findField(vehicle.getClass(), "speed").getDouble(vehicle);
        } catch (ReflectiveOperationException exception) {
            return 0;
        }
        if (!mtr4physics$physicsAppliedBeforeProgress && !VehiclePhysicsRuntime.isManual(vehicle)) {
            VehiclePhysicsRuntime.applyBeforeProgress(vehicle, mtr4physics$speedAtStart,
                    mtr4physics$railProgressAtStart, mtr4physics$elapsedMillis);
            mtr4physics$physicsAppliedBeforeProgress = true;
            try {
                return findField(vehicle.getClass(), "speed").getDouble(vehicle);
            } catch (ReflectiveOperationException ignored) {
                return mtrSpeed;
            }
        }
        return mtrSpeed;
    }

    @Redirect(
            method = "simulateMoving",
            at = @At(value = "FIELD",
                    target = "Lorg/mtr/core/data/Vehicle;railProgress:D",
                    opcode = Opcodes.PUTFIELD,
                    ordinal = 0),
            remap = false,
            require = 1
    )
    private void mtr4physics$keepClientProgressServerAuthoritative(@Coerce Object vehicle,
                                                                   double requestedProgress) {
        double adjusted = VehiclePhysicsRuntime.resolveClientProgressWrite(vehicle, requestedProgress);
        try {
            findField(vehicle.getClass(), "railProgress").setDouble(vehicle, adjusted);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not preserve server-authoritative client progress", exception);
        }
    }

    @Redirect(
            method = "simulateMoving",
            at = @At(value = "FIELD",
                    target = "Lorg/mtr/core/data/Vehicle;railProgress:D",
                    opcode = Opcodes.PUTFIELD,
                    ordinal = 1),
            remap = false,
            require = 1
    )
    private void mtr4physics$preventAutomaticStopRollback(@Coerce Object vehicle,
                                                           double requestedStopPosition) {
        double adjusted = VehiclePhysicsRuntime.preserveAutomaticStopPosition(
                vehicle, requestedStopPosition);
        try {
            findField(vehicle.getClass(), "railProgress").setDouble(vehicle, adjusted);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not apply automatic stop-position reconciliation", exception);
        }
    }

    @Inject(method = "simulateStopped", at = @At("HEAD"), remap = false)
    private void mtr4physics$normalizeStationStopBoundary(long millisElapsed,
            @Coerce Object vehiclePositions, int currentIndex, CallbackInfo ci) {
        VehiclePhysicsRuntime.normalizeStationStopPosition(this);
    }

    @Inject(method = "simulateStopped", at = @At("HEAD"), remap = false)
    private void mtr4physics$captureStoppedMovement(long millisElapsed, @Coerce Object vehiclePositions,
                                                    int currentIndex, CallbackInfo ci) {
        try {
            mtr4physics$speedAtStart = findField(getClass(), "speed").getDouble(this);
            mtr4physics$railProgressAtStart = findField(getClass(), "railProgress").getDouble(this);
        } catch (ReflectiveOperationException ignored) {
            mtr4physics$speedAtStart = 0;
            mtr4physics$railProgressAtStart = 0;
        }
    }

    @Inject(method = "simulateStopped", at = @At("TAIL"), remap = false)
    private void mtr4physics$applyStoppedPhysics(long millisElapsed, @Coerce Object vehiclePositions,
                                                 int currentIndex, CallbackInfo ci) {
        VehiclePhysicsRuntime.apply(this, mtr4physics$speedAtStart, mtr4physics$railProgressAtStart, millisElapsed);
    }

    @Inject(method = "simulateStopped", at = @At("HEAD"), remap = false)
    private void mtr4physics$diagnoseStoppedHead(long millisElapsed, @Coerce Object vehiclePositions,
                                                 int currentIndex, CallbackInfo ci) {
        if (++mtr4physics$stoppedHeadDiagnostics >= 20) {
            mtr4physics$stoppedHeadDiagnostics = 0;
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                    "MTR Vehicle.simulateStopped HEAD reached: elapsedMs={} index={} {}",
                    millisElapsed, currentIndex, VehiclePhysicsRuntime.describeVehicleState(this));
        }
    }

    @Inject(method = "simulateStopped", at = @At("TAIL"), remap = false)
    private void mtr4physics$diagnoseStoppedTail(long millisElapsed, @Coerce Object vehiclePositions,
                                                 int currentIndex, CallbackInfo ci) {
        if (++mtr4physics$stoppedTailDiagnostics >= 20) {
            mtr4physics$stoppedTailDiagnostics = 0;
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                    "MTR Vehicle.simulateStopped TAIL reached: elapsedMs={} index={} {}",
                    millisElapsed, currentIndex, VehiclePhysicsRuntime.describeVehicleState(this));
        }
    }

    @Inject(method = "startUp", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mtr4physics$guardStartup(CallbackInfo ci) {
        boolean supplied = VehiclePhysicsRuntime.hasTractionSupply(this);
        dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                "MTR Vehicle.startUp electrical gate: supplied={} {}",
                supplied, VehiclePhysicsRuntime.describeVehicleState(this));
        if (!supplied) ci.cancel();
    }

    @Inject(method = "startUp", at = @At("TAIL"), remap = false, require = 0)
    private void mtr4physics$diagnoseStartupTail(CallbackInfo ci) {
        try {
            long doorCooldown = findField(getClass(), "doorCooldown").getLong(this);
            double speed = findField(getClass(), "speed").getDouble(this);
            double progress = findField(getClass(), "railProgress").getDouble(this);
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                    "MTR Vehicle.startUp result: vehicle={} speedMPerMs={} railProgress={} doorCooldown={} {}",
                    findField(getClass(), "id").get(this), speed, progress, doorCooldown,
                    VehiclePhysicsRuntime.describeVehicleState(this));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            dev.oyama.mtr4physics.MTR4Physics.LOGGER.warn(
                    "Could not inspect MTR Vehicle.startUp result: {}", exception.toString());
        }
    }

    @Inject(method = "tryStartUp", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mtr4physics$guardTryStartup(CallbackInfo ci) {
        boolean supplied = VehiclePhysicsRuntime.hasTractionSupply(this);
        dev.oyama.mtr4physics.MTR4Physics.LOGGER.info(
                "MTR Vehicle.tryStartUp electrical gate: supplied={} {}",
                supplied, VehiclePhysicsRuntime.describeVehicleState(this));
        if (!supplied) ci.cancel();
    }

    @Unique
    private static java.lang.reflect.Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                java.lang.reflect.Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
