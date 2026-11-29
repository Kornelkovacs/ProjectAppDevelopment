package nl.ovp.solver;

import java.util.function.ObjDoubleConsumer;

import nl.ovp.model.ModelParameters;
import nl.ovp.model.PopulationModel;

/**
 * Runs one simulation per value of a single parameter (e.g. the number of wolves
 * released, research question B, or the temperature rise, research question C) and
 * collects the state at the end of each run. The result reuses
 * {@link SimulationResult}: its "times" are the swept values and its states are
 * the final states, so it can be exported and charted like a run.
 */
public final class ParameterSweep {

    private ParameterSweep() {
    }

    /**
     * @param base   parameters shared by every run; copied, never changed
     * @param values the values of the swept parameter, one run each
     * @param setter puts one value into a run's parameters
     */
    public static SimulationResult run(PopulationModel model, OdeSolver solver, ModelParameters base,
                                       double[] values, ObjDoubleConsumer<ModelParameters> setter) {
        Simulator simulator = new Simulator();
        double[][] finals = new double[values.length][];
        for (int i = 0; i < values.length; i++) {
            ModelParameters p = base.copy();
            setter.accept(p, values[i]);
            finals[i] = simulator.run(model, solver, p).finalState();
        }
        return new SimulationResult(values.clone(), finals, model.stateNames());
    }

    /** {@code from, from + step, ...} up to and including {@code to} (within rounding). */
    public static double[] range(double from, double to, double step) {
        if (!(step > 0) || to < from) {
            throw new IllegalArgumentException("Need step > 0 and to >= from, got " + from + ".." + to + " step " + step);
        }
        int n = (int) Math.floor((to - from) / step + 1e-9) + 1;
        double[] values = new double[n];
        for (int i = 0; i < n; i++) {
            values[i] = from + i * step;
        }
        return values;
    }
}
