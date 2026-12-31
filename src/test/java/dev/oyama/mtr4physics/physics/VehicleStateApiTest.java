package dev.oyama.mtr4physics.physics;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class VehicleStateApiTest {
    @Test void exposesVoltagePerCarCurrentAndPneumaticPressures() {
        VehicleStateApi.publish("train-42", 1500, List.of(12.5, -8.0, 0.0),
                480, 820, 210);
        var first = VehicleStateApi.getState("train-42", 0).orElseThrow();
        assertEquals(1500, first.contactLineVoltageV());
        assertEquals(12.5, first.motorCurrentA());
        assertEquals(480, first.brakePipePressureKpa());
        assertEquals(820, first.mainReservoirPressureKpa());
        assertEquals(210, first.brakeCylinderPressureKpa());
        assertEquals(-8.0, VehicleStateApi.getMotorCurrentA("train-42", 1).orElseThrow());
        assertTrue(VehicleStateApi.getState("train-42", 3).isEmpty());
        VehicleStateApi.remove("train-42");
    }
}
