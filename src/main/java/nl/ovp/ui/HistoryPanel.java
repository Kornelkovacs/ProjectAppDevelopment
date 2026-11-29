package nl.ovp.ui;

import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;

import nl.ovp.data.ClimateObservation;
import nl.ovp.data.CsvDataLoader;
import nl.ovp.data.GrassHeightObservation;
import nl.ovp.data.HerbivoreCount;
import nl.ovp.data.HerbivoreDynamics;
import nl.ovp.data.HistoryReplay;
import nl.ovp.data.WinterMortality;
import nl.ovp.model.ManagementEvent;
import nl.ovp.model.ModelParameters;
import nl.ovp.model.PopulationModel;
import nl.ovp.model.Species;
import nl.ovp.solver.OdeSolver;
import nl.ovp.solver.SimulationResult;
import nl.ovp.solver.Simulator;

/**
 * The "History" tab: what has already happened in the Oostvaardersplassen,
 * from the cleaned datasets in {@code data/clean/} (herd counts, births and deaths,
 * NOS winter deaths, KNMI temperature and water balance, grass height). Known
 * management events are shaded and doubtful counts ({@code reliable = False}) are
 * drawn hollow. Nothing is interpolated: a missing value is a gap.
 * <p>
 * "Replay a model" runs the model chosen on the left from the 1983 counts with the
 * known culls, relocations and die-off ({@link HistoryReplay}) and draws it over the
 * observed counts, as a check of the model against history.
 */
final class HistoryPanel extends JPanel {

    enum Dataset {
        COUNTS("Herd counts (1 January)"),
        BIRTHS("Births per year"),
        DEATHS("Deaths per year"),
        WINTER_DEATHS("Winter deaths, all species (NOS)"),
        TEMPERATURE("Annual mean temperature (KNMI)"),
        WATER_BALANCE("Rain minus evaporation (KNMI)"),
        GRASS_HEIGHT("Grass height on 1 August");

        private final String label;

        Dataset(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** First year of the counts, and of the replay. */
    static final int FIRST_YEAR = 1983;

    private final CsvDataLoader loader = new CsvDataLoader();
    private final ChartPanel chart = new ChartPanel();
    private final ChartToolbar toolbar;
    private final JComboBox<Dataset> datasetCombo = new JComboBox<>(Dataset.values());
    private final JButton replayButton = new JButton("Replay a model from 1983");
    private final JButton clearReplayButton = new JButton("Hide replay");
    private final JLabel caption = new JLabel();
    private final Supplier<PopulationModel> model;
    private final Supplier<OdeSolver> solver;
    private final Supplier<ModelParameters> parameters;
    private final Consumer<Exception> onError;
    private SimulationResult replay;
    private String replayModelName;

    HistoryPanel(Supplier<PopulationModel> model, Supplier<OdeSolver> solver, Supplier<ModelParameters> parameters,
                 Consumer<Exception> onError) {
        super(new BorderLayout());
        this.model = model;
        this.solver = solver;
        this.parameters = parameters;
        this.onError = onError;
        toolbar = new ChartToolbar(chart, ChartType.LINE, ChartType.BAR, ChartType.STACKED_AREA, ChartType.SCATTER);
        toolbar.add(new JLabel("   Data:"));
        toolbar.add(datasetCombo);
        replayButton.setToolTipText("<html>Runs the model chosen on the left from the 1983 counts, with the known<br>"
            + "introductions, culls, relocations and the 2017-18 die-off, and draws it over the counts.<br>"
            + "Uses the other settings on the left; for the seasonal model, 1,880 ha was the grazing area until 2018.</html>");
        toolbar.add(replayButton);
        toolbar.add(clearReplayButton);
        clearReplayButton.setVisible(false);
        caption.setFont(Theme.SMALL_FONT);
        caption.setForeground(Theme.TEXT_MUTED);
        caption.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        caption.setText("<html>Source: data/clean/*.csv (Staatsbosbeheer counts, NOS, KNMI). Natural dynamics 1983-2017; "
            + "from winter 2017-18 die-off, culling and relocation. Course data: for education purposes only, do not distribute.</html>");
        add(toolbar, BorderLayout.NORTH);
        add(chart, BorderLayout.CENTER);
        add(caption, BorderLayout.SOUTH);

        datasetCombo.addActionListener(e -> {
            replayButton.setEnabled(datasetCombo.getSelectedItem() == Dataset.COUNTS);
            refresh();
        });
        replayButton.addActionListener(e -> runReplay());
        clearReplayButton.addActionListener(e -> {
            replay = null;
            clearReplayButton.setVisible(false);
            refresh();
        });
        chart.setEmptyMessage("Loading data ...");
    }

    ChartPanel chart() {
        return chart;
    }

    ChartToolbar toolbar() {
        return toolbar;
    }

    /** Loads the selected dataset and redraws. Errors (a missing CSV) go to the error callback. */
    void refresh() {
        try {
            chart.setData(build((Dataset) datasetCombo.getSelectedItem()));
            toolbar.dataChanged();
        } catch (RuntimeException e) {
            chart.setData(null);
            chart.setEmptyMessage("Could not load the data: " + e.getMessage());
            onError.accept(e);
        }
    }

    private void runReplay() {
        PopulationModel m = model.get();
        OdeSolver s = solver.get();
        ModelParameters p = parameters.get();
        replayButton.setEnabled(false);
        new SimulationWorker<>(() -> {
            List<HerbivoreCount> counts = loader.loadHerbivores();
            int lastYear = counts.get(counts.size() - 1).year();
            HistoryReplay.apply(p, FIRST_YEAR, loader);
            p.horizonYears = lastYear - FIRST_YEAR;
            p.dtYears = 1.0 / 12.0;
            return new Simulator().run(m, s, p);
        }, result -> {
            replay = result;
            replayModelName = m.name().replaceAll(" \\(.*\\)", "");
            replayButton.setEnabled(true);
            clearReplayButton.setVisible(true);
            datasetCombo.setSelectedItem(Dataset.COUNTS);
            refresh();
        }, error -> {
            replayButton.setEnabled(true);
            onError.accept(error);
        }).execute();
    }

    private ChartData build(Dataset dataset) {
        switch (dataset) {
            case BIRTHS:
                return dynamics("Births per year (herbivores_dynamics.csv)", "births", true);
            case DEATHS:
                return dynamics("Deaths per year (herbivores_dynamics.csv)", "deaths", false);
            case WINTER_DEATHS:
                return winterDeaths();
            case TEMPERATURE:
                return climate(true);
            case WATER_BALANCE:
                return climate(false);
            case GRASS_HEIGHT:
                return grassHeight();
            default:
                return counts();
        }
    }

    private ChartData counts() {
        List<HerbivoreCount> counts = loader.loadHerbivores();
        List<ManagementEvent> events = loader.loadEvents();
        ChartData data;
        if (replay != null) {
            data = ChartData.fromSimulation(replay, FIRST_YEAR, "Replay of " + replayModelName + " from 1983 against the counts");
            List<ChartData.Series> modelSeries = new ArrayList<>(data.series);
            data.series.clear();
            for (ChartData.Series s : modelSeries) {
                data.add(new ChartData.Series(s.name() + " (model)", s.entity(), s.values(), null,
                    ChartData.Mark.LINE, s.stackable(), s.legendValue()));
            }
            data.addObservedCounts(counts);
            data.notes.add("Lines: model. Dots: observed counts. Settings from the left panel; "
                + "only the start counts and the known events come from the data.");
        } else {
            double[] years = new double[counts.size()];
            for (int i = 0; i < years.length; i++) {
                years[i] = counts.get(i).year();
            }
            data = new ChartData("Large herbivores in the Oostvaardersplassen, counted on 1 January", "year",
                "animals", true, years);
            for (Species sp : Species.values()) {
                double[] values = new double[years.length];
                boolean[] doubtful = new boolean[years.length];
                for (int i = 0; i < years.length; i++) {
                    HerbivoreCount c = counts.get(i);
                    Double v = sp == Species.CATTLE ? c.cattle() : sp == Species.HORSES ? c.horses() : c.deer();
                    values[i] = v == null ? Double.NaN : v;
                    doubtful[i] = !c.reliable();
                }
                String name = ChartData.seriesName(sp);
                data.add(new ChartData.Series(name, name, values, doubtful, ChartData.Mark.LINE_AND_POINTS, true,
                    lastValue(values)));
            }
            data.stackReference = RunSummary.POLICY_TOTAL;
            data.stackReferenceLabel = "policy target 1,100";
            data.notes.add("Horses introduced 1984, deer 1992 (counted from 1992).");
        }
        for (ManagementEvent e : events) {
            data.bands.add(new ChartData.Band(e.startYear(), e.endYear(), eventLabel(e)));
        }
        return data;
    }

    static String eventLabel(ManagementEvent e) {
        String who = e.species() == null ? "all" : ParameterPanel.plural(e.species());
        return String.format(Locale.ROOT, "%s %+,.0f", who, e.change());
    }

    private ChartData dynamics(String title, String what, boolean births) {
        List<HerbivoreDynamics> rows = loader.loadDynamics();
        TreeMap<Integer, Map<Species, HerbivoreDynamics>> byYear = new TreeMap<>();
        for (HerbivoreDynamics r : rows) {
            byYear.computeIfAbsent(r.year(), y -> new java.util.EnumMap<>(Species.class)).put(r.species(), r);
        }
        double[] years = byYear.keySet().stream().mapToDouble(Integer::doubleValue).toArray();
        ChartData data = new ChartData(title, "year", what, true, years);
        for (Species sp : Species.values()) {
            double[] values = new double[years.length];
            boolean[] doubtful = new boolean[years.length];
            int i = 0;
            for (Map<Species, HerbivoreDynamics> m : byYear.values()) {
                HerbivoreDynamics r = m.get(sp);
                Double v = r == null ? null : (births ? r.births() : r.deaths());
                values[i] = v == null ? Double.NaN : v;
                doubtful[i] = r != null && !r.reliable();
                i++;
            }
            String name = ChartData.seriesName(sp);
            data.add(new ChartData.Series(name, name, values, doubtful, ChartData.Mark.LINE_AND_POINTS, true, ""));
        }
        data.stackReference = Double.NaN;
        data.notes.add("Empty cells in the source are gaps, not zero.");
        return data;
    }

    private ChartData winterDeaths() {
        List<WinterMortality> rows = loader.loadWinterMortality();
        double[] x = new double[rows.size()];
        double[] v = new double[rows.size()];
        for (int i = 0; i < x.length; i++) {
            x[i] = rows.get(i).startYear() + 1;
            v[i] = rows.get(i).deaths() == null ? Double.NaN : rows.get(i).deaths();
        }
        ChartData data = new ChartData("Large herbivores that died in winter (NOS, all species)", "year", "animals",
            true, x);
        data.add(new ChartData.Series("Winter deaths", "Winter deaths", v, null, ChartData.Mark.LINE_AND_POINTS, false,
            lastValue(v)));
        data.notes.add("Plotted at the year the winter ends (2017-18 at 2018). 89 % of the 2017-18 deaths were shot "
            + "(reactive culling).");
        return data;
    }

    private ChartData climate(boolean temperature) {
        List<ClimateObservation> rows = loader.loadClimate();
        TreeMap<Integer, List<ClimateObservation>> byYear = new TreeMap<>();
        for (ClimateObservation c : rows) {
            byYear.computeIfAbsent(c.year(), y -> new ArrayList<>()).add(c);
        }
        byYear.values().removeIf(months -> months.size() != 12); // complete years only
        double[] x = byYear.keySet().stream().mapToDouble(Integer::doubleValue).toArray();
        double[] v = new double[x.length];
        int i = 0;
        for (List<ClimateObservation> months : byYear.values()) {
            v[i++] = temperature
                ? months.stream().mapToDouble(ClimateObservation::meanTempC).average().orElse(Double.NaN)
                : months.stream().mapToDouble(ClimateObservation::waterBalanceMm).sum();
        }
        ChartData data = temperature
            ? new ChartData("Annual mean temperature, Lelystad (KNMI)", "year", "°C", true, x)
            : new ChartData("Rain minus reference evaporation per year, Lelystad (KNMI)", "year", "mm", true, x);
        String name = temperature ? "Mean temperature" : "Rain − evaporation";
        data.add(new ChartData.Series(name, name, v, null, ChartData.Mark.LINE_AND_POINTS, false,
            String.format(Locale.ROOT, "%.1f", v[v.length - 1])));
        if (temperature) {
            double[] fitWindow = new double[x.length];
            int n = 0;
            for (int k = 0; k < x.length; k++) {
                if (x[k] >= FIRST_YEAR && x[k] <= 2017) {
                    fitWindow[n++] = v[k];
                }
            }
            double mean = Arrays.stream(fitWindow, 0, n).average().orElse(Double.NaN);
            data.notes.add(String.format(Locale.ROOT, "Mean 1983-2017: %.2f °C, the model's ΔT = 0.", mean));
            data.notes.add("De Bilt, adjusted to Lelystad, before 1990.");
        } else {
            data.notes.add("Not used by the models yet (rain and evaporation deferred).");
        }
        return data;
    }

    private ChartData grassHeight() {
        List<GrassHeightObservation> rows = loader.loadGrassHeight();
        double[] x = new double[rows.size()];
        double[] v = new double[rows.size()];
        for (int i = 0; i < x.length; i++) {
            x[i] = rows.get(i).year();
            v[i] = rows.get(i).heightCm() == null ? Double.NaN : rows.get(i).heightCm();
        }
        ChartData data = new ChartData("Measured grass height on 1 August", "year", "cm", true, x);
        data.add(new ChartData.Series("Grass height", "Grass height", v, null, ChartData.Mark.LINE_AND_POINTS, false, ""));
        return data;
    }

    private static String lastValue(double[] values) {
        for (int i = values.length - 1; i >= 0; i--) {
            if (!Double.isNaN(values[i])) {
                return String.format(Locale.ROOT, "%,.0f", values[i]);
            }
        }
        return "";
    }
}
