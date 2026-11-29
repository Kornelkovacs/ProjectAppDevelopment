package nl.ovp.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import nl.ovp.solver.SimulationResult;

/**
 * Headline numbers of one simulation run, shown under the chart: total herbivores
 * at the end against the 1,100 policy target, each species' end value and its
 * change over the last year of the run, extinctions, and whether the run has
 * settled.
 * <p>
 * "Settled" is a plain, checkable rule, not a stability analysis: every animal
 * series changed by less than {@value #SETTLED_PERCENT_PER_YEAR} % over the last
 * year of the run (or is below one animal). Comparing with the value one year
 * earlier, not one step earlier, keeps the seasonal model's within-year cycle out
 * of it. A species is extinct from the first time it drops below one animal.
 */
record RunSummary(double totalHerbivores, List<String> names, double[] endValues,
                  double[] changePercentPerYear, boolean settled, List<String> extinctions) {

    static final double SETTLED_PERCENT_PER_YEAR = 1.0;
    static final double POLICY_TOTAL = 1100.0;

    static RunSummary of(SimulationResult result, double startYear) {
        double[] t = result.times();
        double[][] y = result.states();
        String[] series = result.seriesNames();
        int last = t.length - 1;
        int yearBefore = last;
        while (yearBefore > 0 && t[last] - t[yearBefore] < 1.0 - 1e-9) {
            yearBefore--;
        }
        double span = t[last] - t[yearBefore];

        List<String> names = new ArrayList<>();
        List<Double> ends = new ArrayList<>();
        List<Double> changes = new ArrayList<>();
        List<String> extinctions = new ArrayList<>();
        double total = 0;
        boolean settled = span > 0;
        for (int s = 0; s < series.length; s++) {
            if (!ChartPanel.isPlotted(series[s])) {
                continue; // grass: another unit
            }
            double end = y[last][s];
            double before = y[yearBefore][s];
            double change = span > 0 ? (end - before) / Math.max(before, 1.0) * 100.0 / span : 0.0;
            names.add(series[s]);
            ends.add(end);
            changes.add(change);
            if (ChartData.isHerbivore(series[s])) {
                total += end;
            }
            if (Math.abs(change) >= SETTLED_PERCENT_PER_YEAR && Math.max(end, before) >= 1.0) {
                settled = false;
            }
            if (y[0][s] >= 1.0) {
                for (int i = 0; i < t.length; i++) {
                    if (y[i][s] < 1.0) {
                        extinctions.add(String.format(Locale.ROOT, "%s in %.1f", series[s], startYear + t[i]));
                        break;
                    }
                }
            }
        }
        return new RunSummary(total, names, ends.stream().mapToDouble(Double::doubleValue).toArray(),
            changes.stream().mapToDouble(Double::doubleValue).toArray(), settled, extinctions);
    }

    /** HTML for a JLabel: one line of headline facts. */
    String toHtml() {
        StringBuilder sb = new StringBuilder("<html><body style='padding:2px'>");
        sb.append(String.format(Locale.ROOT, "<b>Herbivores at end: %,.0f</b> (target %,.0f, %+.0f %%) &nbsp;·&nbsp; ",
            totalHerbivores, POLICY_TOTAL, (totalHerbivores - POLICY_TOTAL) / POLICY_TOTAL * 100));
        for (int i = 0; i < names.size(); i++) {
            sb.append(String.format(Locale.ROOT, "%s %,.0f (%+.1f %%/yr) &nbsp; ", names.get(i), endValues[i],
                changePercentPerYear[i]));
        }
        sb.append("<br>");
        sb.append(settled
            ? "<span style='color:#1F5C3A'><b>✔ Settled</b></span>"
            : "<span style='color:#4B2E83'><b>↻ Still changing</b></span>");
        sb.append(String.format(Locale.ROOT, " (rule: every series changes &lt; %.0f %% in the last year of the run)",
            SETTLED_PERCENT_PER_YEAR));
        if (!extinctions.isEmpty()) {
            sb.append(" &nbsp;·&nbsp; <b>Extinct:</b> ").append(String.join(", ", extinctions));
        }
        return sb.append("</body></html>").toString();
    }
}
