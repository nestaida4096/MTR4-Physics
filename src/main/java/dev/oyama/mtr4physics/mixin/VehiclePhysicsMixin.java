package dev.oyama.mtr4physics.mixin;

import dev.oyama.mtr4physics.physics.VehiclePhysicsRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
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

    // Normalize the stopped position before MTR computes currentIndex in simulate().
    // Doing this in simulateStopped() is too late: the caller has already selected
    // the previous PathData, so the station dwell equality check uses a stale index.
    @Inject(method = "simulate", at = @At("HEAD"), remap = false)
    private void mtr4physics$normalizeStationStopBoundaryBeforePathIndex(
            long millisElapsed, @Coerce Object vehiclePositions,
            @Coerce Object vehicleTimesAlongRoute, CallbackInfo ci) {
        VehiclePhysicsRuntime.normalizeStationStopPosition(this);
    }

    @Inject(method = "startUp", at = @At("RETURN"), remap = false)
    private void mtr4physics$resetAutomaticStateAfterMtrStartUp(
            long newDepartureIndex, long newSidingDepartureTime, CallbackInfo ci) {
        VehiclePhysicsRuntime.resetAutomaticStateAfterMtrStartUp(this);
    }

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
        VehiclePhysicsRuntime.clearStaleAutomaticStopReservation(this);
    }

    @Inject(method = "getPathStoppingPoint", at = @At("RETURN"), cancellable = true, remap = false)
    private void mtr4physics$reconcileAutomaticPathStoppingPoint(CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(VehiclePhysicsRuntime.reconcileAutomaticPathStoppingPoint(
                this, cir.getReturnValue()));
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
        if (!mtr4physics$physicsAppliedBeforeProgress) {
            VehiclePhysicsRuntime.apply(this, mtr4physics$speedAtStart,
                    mtr4physics$railProgressAtStart, millisElapsed);
        }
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
    private void mtr4physics$applyAutomaticPhysicsAtProgressWrite(
            @Coerce Object vehicle, double mtrRailProgress) {
        if (!mtr4physics$physicsAppliedBeforeProgress && !VehiclePhysicsRuntime.isManual(vehicle)) {
            boolean progressHandled = VehiclePhysicsRuntime.applyBeforeProgress(vehicle,
                    mtr4physics$speedAtStart, mtr4physics$railProgressAtStart,
                    mtr4physics$elapsedMillis);
            mtr4physics$physicsAppliedBeforeProgress = true;
            if (progressHandled) {
                // applyBeforeProgress wrote the trapezoid-integrated coordinate.
                // Cancel MTR PUTFIELD so its stale pre-hook value cannot overwrite it.
                return;
            }
        }
        try {
            findField(vehicle.getClass(), "railProgress").setDouble(vehicle, mtrRailProgress);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not write MTR railProgress", exception);
        }
    }

    @Inject(method = "simulateStopped", at = @At("HEAD"), cancellable = true, remap = false)
    private void mtr4physics$captureStoppedMovement(long millisElapsed, @Coerce Object vehiclePositions,
                                                    int currentIndex, CallbackInfo ci) {
        try {
            mtr4physics$speedAtStart = findField(getClass(), "speed").getDouble(this);
            mtr4physics$railProgressAtStart = findField(getClass(), "railProgress").getDouble(this);
        } catch (ReflectiveOperationException ignored) {
            mtr4physics$speedAtStart = 0;
            mtr4physics$railProgressAtStart = 0;
        }

        // The Mod owns automatic station dwell, door commands and departure.
        // MTR's native signal/vehicle occupancy calculation is still called from
        // the stopped-state controller before it grants dispatch.
        int automaticStopResult = VehiclePhysicsRuntime.handleAutomaticStopped(
                this, millisElapsed, vehiclePositions, currentIndex);
        if (automaticStopResult > 0) {
            // Result 1 is an ordinary dwell/signal-wait tick: keep stopped-state
            // telemetry and pneumatic simulation updated. Result 2 is the dispatch
            // tick itself; leave lastObservedSpeed at zero so the next moving tick
            // detects the departure transition on both logical sides.
            if (automaticStopResult == 1) {
                VehiclePhysicsRuntime.apply(this, mtr4physics$speedAtStart,
                        mtr4physics$railProgressAtStart, millisElapsed);
            }
            ci.cancel();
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
