package nl.ovp.ui;

import java.awt.BorderLayout;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.ObjDoubleConsumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

import nl.ovp.model.ModelParameters;
import nl.ovp.model.ParameterGroup;
import nl.ovp.model.PopulationModel;
import nl.ovp.solver.OdeSolver;
import nl.ovp.solver.ParameterSweep;
import nl.ovp.solver.SimulationResult;

/**
 * The "Scenario sweep" tab: one run per value of the number of wolves released
 * (research question B) or the temperature rise (research question C), all other
 * settings taken from the left panel. The chart shows each species at the end of
 * the run against the swept value, so a threshold (e.g. the warming at which a
 * species drops below its policy number) can be read off.
 */
final class SweepPanel extends JPanel {

    /** A parameter that can be swept. */
    enum Variable {
        WOLVES("Wolves released", "wolves released", ParameterGroup.WOLVES, 0, 30, 2, (p, v) -> p.initialWolves = v),
        WARMING("Temperature rise (°C)", "temperature rise (°C)", ParameterGroup.CLIMATE, 0, 4, 0.5, (p, v) -> p.deltaT = v);

        final String label;
        final String axisLabel;
        final ParameterGroup group;
        final double from;
        final double to;
        final double step;
        final ObjDoubleConsumer<ModelParameters> setter;

        Variable(String label, String axisLabel, ParameterGroup group, double from, double to, double step,
                 ObjDoubleConsumer<ModelParameters> setter) {
            this.label = label;
            this.axisLabel = axisLabel;
            this.group = group;
            this.from = from;
            this.to = to;
            this.step = step;
            this.setter = setter;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final int MAX_RUNS = 200;

    private final ChartPanel chart = new ChartPanel();
    private final ChartToolbar toolbar;
    private final JComboBox<Variable> variableCombo = new JComboBox<>(Variable.values());
    private final JSpinner fromSpinner = new JSpinner(new SpinnerNumberModel(0.0, -10.0, 1000.0, 1.0));
    private final JSpinner toSpinner = new JSpinner(new SpinnerNumberModel(30.0, -10.0, 1000.0, 1.0));
    private final JSpinner stepSpinner = new JSpinner(new SpinnerNumberModel(2.0, 0.01, 1000.0, 0.5));
    private final JButton runButton = new JButton("Run sweep");
    private final Supplier<PopulationModel> model;
    private final Supplier<OdeSolver> solver;
    private final Supplier<ModelParameters> parameters;
    private final Consumer<Exception> onError;
    private SimulationResult lastResult;

    SweepPanel(Supplier<PopulationModel> model, Supplier<OdeSolver> solver, Supplier<ModelParameters> parameters,
               Consumer<Exception> onError) {
        super(new BorderLayout());
        this.model = model;
        this.solver = solver;
        this.parameters = parameters;
        this.onError = onError;
        toolbar = new ChartToolbar(chart, ChartType.LINE, ChartType.BAR, ChartType.STACKED_AREA);
        toolbar.add(new JLabel("   Vary:"));
        toolbar.add(variableCombo);
        toolbar.add(new JLabel("from"));
        toolbar.add(fromSpinner);
        toolbar.add(new JLabel("to"));
        toolbar.add(toSpinner);
        toolbar.add(new JLabel("step"));
        toolbar.add(stepSpinner);
        toolbar.add(runButton);
        runButton.setBackground(Theme.GREEN_MID);
        variableCombo.addActionListener(e -> {
            Variable v = (Variable) variableCombo.getSelectedItem();
            fromSpinner.setValue(v.from);
            toSpinner.setValue(v.to);
            stepSpinner.setValue(v.step);
        });
        runButton.addActionListener(e -> run());

        JLabel caption = new JLabel("<html>Each point is one run with the settings on the left (model, years, initial numbers, "
            + "…), only the varied value changes. The chart shows the numbers at the end of the run.</html>");
        caption.setFont(Theme.SMALL_FONT);
        caption.setForeground(Theme.TEXT_MUTED);
        caption.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        chart.setEmptyMessage("Choose what to vary and press Run sweep.");
        add(toolbar, BorderLayout.NORTH);
        add(chart, BorderLayout.CENTER);
        add(caption, BorderLayout.SOUTH);
    }

    ChartPanel chart() {
        return chart;
    }

    SimulationResult lastResult() {
        return lastResult;
    }

    /** Selects the swept variable (used by the research-question presets). */
    void setVariable(Variable v) {
        variableCombo.setSelectedItem(v);
    }

    void run() {
        Variable variable = (Variable) variableCombo.getSelectedItem();
        PopulationModel m = model.get();
        if (!m.parameterGroups().contains(variable.group)) {
            JOptionPane.showMessageDialog(this, "The " + m.name() + " model does not use \"" + variable.label
                    + "\".\nChoose another model on the left (only the predator-prey model has wolves).",
                "Nothing to vary", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        double[] values;
        try {
            values = ParameterSweep.range(asDouble(fromSpinner), asDouble(toSpinner), asDouble(stepSpinner));
        } catch (IllegalArgumentException e) {
            onError.accept(new IllegalArgumentException("Check the range: 'to' must be at least 'from', step above 0."));
            return;
        }
        if (values.length > MAX_RUNS) {
            onError.accept(new IllegalArgumentException("That is " + values.length + " runs; use at most " + MAX_RUNS
                + " (a larger step)."));
            return;
        }
        ModelParameters base = parameters.get();
        OdeSolver s = solver.get();
        runButton.setEnabled(false);
        chart.setEmptyMessage("Running " + values.length + " simulations ...");
        new SimulationWorker<>(() -> ParameterSweep.run(m, s, base, values, variable.setter), result -> {
            lastResult = result;
            runButton.setEnabled(true);
            chart.setData(toChart(result, variable, m, base));
            toolbar.dataChanged();
        }, error -> {
            runButton.setEnabled(true);
            onError.accept(error);
        }).execute();
    }

    private static ChartData toChart(SimulationResult result, Variable variable, PopulationModel m, ModelParameters base) {
        String title = String.format(Locale.ROOT, "After %.0f years, by %s — %s", base.horizonYears,
            variable.axisLabel.replace(" (°C)", ""), m.name().replaceAll(" \\(.*\\)", ""));
        ChartData data = new ChartData(title, variable.axisLabel, "animals at end", false, result.times());
        String[] names = result.seriesNames();
        for (int s = 0; s < names.length; s++) {
            double[] values = ChartData.column(result.states(), s);
            if (ChartPanel.isPlotted(names[s])) {
                data.add(new ChartData.Series(names[s], names[s], values, null, ChartData.Mark.LINE_AND_POINTS,
                    ChartData.isHerbivore(names[s]), ""));
            } else {
                data.notes.add(names[s] + " is in another unit: not drawn, see the CSV export.");
            }
        }
        data.stackReference = RunSummary.POLICY_TOTAL;
        data.stackReferenceLabel = "policy total 1,100";
        return data;
    }

    private static double asDouble(JSpinner spinner) {
        return ((Number) spinner.getValue()).doubleValue();
    }
}
