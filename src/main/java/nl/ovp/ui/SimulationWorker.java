package nl.ovp.ui;

import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.SwingWorker;

import nl.ovp.model.ModelParameters;
import nl.ovp.model.PopulationModel;
import nl.ovp.solver.OdeSolver;
import nl.ovp.solver.SimulationResult;
import nl.ovp.solver.Simulator;

/**
 * Runs simulation work off the Event Dispatch Thread, so a long or pathological
 * run (e.g. a very small step size over a long horizon, or a large sweep) never
 * freezes the GUI. Results (or failures) are delivered back on the EDT via the
 * given callbacks. {@link #single} is one {@link Simulator} run; the general
 * constructor takes any job (a scenario sweep, a history replay).
 */
final class SimulationWorker<T> extends SwingWorker<T, Void> {

    private final Supplier<T> job;
    private final Consumer<T> onSuccess;
    private final Consumer<Exception> onError;

    SimulationWorker(Supplier<T> job, Consumer<T> onSuccess, Consumer<Exception> onError) {
        this.job = job;
        this.onSuccess = onSuccess;
        this.onError = onError;
    }

    /** One simulation run of {@code model} with {@code parameters}. */
    static SimulationWorker<SimulationResult> single(PopulationModel model, OdeSolver solver, ModelParameters parameters,
                                                     Consumer<SimulationResult> onSuccess, Consumer<Exception> onError) {
        return new SimulationWorker<>(() -> new Simulator().run(model, solver, parameters), onSuccess, onError);
    }

    @Override
    protected T doInBackground() {
        return job.get();
    }

    @Override
    protected void done() {
        try {
            onSuccess.accept(get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            onError.accept(e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            onError.accept(cause instanceof Exception ? (Exception) cause : e);
        }
    }
}
