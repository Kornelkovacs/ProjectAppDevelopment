package nl.ovp.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import nl.ovp.data.HerbivoreCount;
import nl.ovp.model.Species;
import nl.ovp.solver.SimulationResult;

/**
 * What a {@link ChartPanel} draws, independent of the chart type: one x value per
 * point (a calendar year, or the swept value of a scenario sweep) and any number of
 * named series on one shared y axis. {@code NaN} in a series is a gap (no value),
 * never zero. Shaded bands mark periods (die-off, culls); notes are shown under the
 * legend.
 */
final class ChartData {

    /** How a series is drawn in the line view. */
    enum Mark { LINE, POINTS, LINE_AND_POINTS }

    /**
     * One series.
     *
     * @param name        legend text
     * @param entity      what the series is about ("Cattle", ...), which picks its colour
     * @param values      one value per x, {@code NaN} for no value
     * @param doubtful    per x, true for a value the source marks as doubtful (drawn hollow); may be null
     * @param mark        line, points or both
     * @param stackable   true for herbivore head counts, which the stacked view adds up
     * @param legendValue short text after the name in the legend (e.g. the final value), may be empty
     */
    record Series(String name, String entity, double[] values, boolean[] doubtful, Mark mark,
                  boolean stackable, String legendValue) {

        boolean isDoubtful(int i) {
            return doubtful != null && doubtful[i];
        }
    }

    /** A shaded period on the x axis, e.g. the 2017-18 die-off. */
    record Band(double from, double to, String label) {
    }

    final String title;
    final String xLabel;
    final String yLabel;
    /** True if x is a calendar year (ticks without thousands separator). */
    final boolean xIsYear;
    final double[] x;
    final List<Series> series = new ArrayList<>();
    final List<Band> bands = new ArrayList<>();
    final List<String> notes = new ArrayList<>();
    /** Horizontal line in the stacked view (the 1,100 policy total), or {@code NaN} for none. */
    double stackReference = Double.NaN;
    String stackReferenceLabel = "";

    ChartData(String title, String xLabel, String yLabel, boolean xIsYear, double[] x) {
        this.title = title;
        this.xLabel = xLabel;
        this.yLabel = yLabel;
        this.xIsYear = xIsYear;
        this.x = x;
    }

    ChartData add(Series s) {
        if (s.values().length != x.length) {
            throw new IllegalArgumentException("Series " + s.name() + " has " + s.values().length
                + " values for " + x.length + " x values");
        }
        series.add(s);
        return this;
    }

    boolean isEmpty() {
        return x.length == 0 || series.isEmpty();
    }

    boolean hasStackableSeries() {
        return series.stream().anyMatch(Series::stackable);
    }

    /** The herbivore species names, in state-vector order. */
    static boolean isHerbivore(String name) {
        for (Species s : Species.values()) {
            if (seriesName(s).equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** "Cattle", "Horses", "Deer": the names the models use for their state. */
    static String seriesName(Species s) {
        String lower = ParameterPanel.plural(s);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    /**
     * A simulation run on a calendar-year axis ({@code startYear + t}). Series in
     * animals are drawn. Others (the seasonal model's grass, in tonnes) are left out
     * of the chart, because one axis carries one unit, and are listed in the notes
     * with their final value; the CSV export has the full series.
     */
    static ChartData fromSimulation(SimulationResult result, double startYear, String title) {
        double[] t = result.times();
        double[] years = new double[t.length];
        for (int i = 0; i < t.length; i++) {
            years[i] = startYear + t[i];
        }
        ChartData data = new ChartData(title, "year", "animals", true, years);
        double[][] states = result.states();
        String[] names = result.seriesNames();
        for (int s = 0; s < names.length; s++) {
            double[] values = column(states, s);
            double last = values[values.length - 1];
            if (ChartPanel.isPlotted(names[s])) {
                data.add(new Series(names[s], names[s], values, null, Mark.LINE, isHerbivore(names[s]),
                    String.format(Locale.ROOT, "%,.0f", last)));
            } else {
                data.notes.add(String.format(Locale.ROOT, "%s at end: %,.0f (other unit, not drawn; see CSV)", names[s], last));
            }
        }
        data.stackReference = 1100;
        data.stackReferenceLabel = "policy total 1,100";
        return data;
    }

    /**
     * Adds observed counts at their calendar year as point series, on this chart's x
     * values: a count (1 January) goes to the nearest x, if one lies within half a step.
     */
    void addObservedCounts(List<HerbivoreCount> counts) {
        for (Species sp : Species.values()) {
            double[] values = new double[x.length];
            boolean[] doubtful = new boolean[x.length];
            java.util.Arrays.fill(values, Double.NaN);
            boolean any = false;
            for (HerbivoreCount c : counts) {
                Double v = sp == Species.CATTLE ? c.cattle() : sp == Species.HORSES ? c.horses() : c.deer();
                int i = indexOf(c.year());
                if (v != null && i >= 0) {
                    values[i] = v;
                    doubtful[i] = !c.reliable();
                    any = true;
                }
            }
            if (any) {
                String name = seriesName(sp);
                add(new Series(name + " (observed)", name, values, doubtful, Mark.POINTS, false, ""));
            }
        }
    }

    /** Index of the x nearest to {@code value}, if it lies within half a step of it; else -1. */
    private int indexOf(double value) {
        if (x.length == 0) {
            return -1;
        }
        double halfStep = x.length > 1 ? Math.abs(x[1] - x[0]) / 2.0 : 0.5;
        int best = -1;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < x.length; i++) {
            double distance = Math.abs(x[i] - value);
            if (distance < bestDistance) {
                best = i;
                bestDistance = distance;
            }
        }
        return bestDistance <= halfStep + 1e-9 ? best : -1;
    }

    static double[] column(double[][] states, int s) {
        double[] values = new double[states.length];
        for (int i = 0; i < states.length; i++) {
            values[i] = states[i][s];
        }
        return values;
    }

    /** The chart's data as CSV: x, then one column per series; empty cell for no value. */
    String toCsv() {
        StringBuilder sb = new StringBuilder(xLabel.replace(',', ' '));
        for (Series s : series) {
            sb.append(',').append(s.name().replace(',', ' '));
        }
        sb.append('\n');
        for (int i = 0; i < x.length; i++) {
            sb.append(x[i]);
            for (Series s : series) {
                sb.append(',');
                if (!Double.isNaN(s.values()[i])) {
                    sb.append(s.values()[i]);
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
