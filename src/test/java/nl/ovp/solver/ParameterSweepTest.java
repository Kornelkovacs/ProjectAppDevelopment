package nl.ovp.solver;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import nl.ovp.model.ModelParameters;
import nl.ovp.model.PredatorPreyModel;

class ParameterSweepTest {

    @Test
    void eachEntryEqualsASingleRunWithThatValue() {
        ModelParameters base = new ModelParameters();
        base.horizonYears = 10;
        PredatorPreyModel model = new PredatorPreyModel();
        RungeKutta4Solver solver = new RungeKutta4Solver();

        SimulationResult sweep = ParameterSweep.run(model, solver, base, new double[] {0, 8},
            (p, v) -> p.initialWolves = v);

        assertArrayEquals(new double[] {0, 8}, sweep.times());
        ModelParameters eight = base.copy();
        eight.initialWolves = 8;
        assertArrayEquals(new Simulator().run(model, solver, eight).finalState(), sweep.states()[1], 1e-9);
        assertEquals(0.0, sweep.states()[0][3], 1e-12); // no wolves released, none appear
        assertEquals(0.0, base.initialWolves); // base is not changed
    }

    @Test
    void rangeIncludesBothEnds() {
        assertArrayEquals(new double[] {0, 0.5, 1.0, 1.5, 2.0}, ParameterSweep.range(0, 2, 0.5), 1e-12);
        assertArrayEquals(new double[] {3}, ParameterSweep.range(3, 3, 1), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> ParameterSweep.range(0, 1, 0));
    }
}
