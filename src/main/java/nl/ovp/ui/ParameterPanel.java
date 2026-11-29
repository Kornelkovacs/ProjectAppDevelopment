package nl.ovp.ui;

import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ObjDoubleConsumer;
import java.util.function.ToDoubleFunction;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.Scrollable;
import javax.swing.SpinnerNumberModel;

import nl.ovp.model.ModelParameters;
import nl.ovp.model.ModelRegistry;
import nl.ovp.model.ParameterGroup;
import nl.ovp.model.PopulationModel;
import nl.ovp.model.Species;
import nl.ovp.solver.EulerSolver;
import nl.ovp.solver.OdeSolver;
import nl.ovp.solver.RungeKutta4Solver;

/**
 * Left-hand input panel. The settings needed for the research questions are always
 * open: model, solver, years, initial cattle / horses / deer, wolves released,
 * temperature rise, grazing area and the carrying capacities K. Every other value
 * in {@link ModelParameters} sits in a collapsible section (wolf predation, growth
 * rates, competition, climate, seasonal grazing, time and numerics, observed data).
 * <p>
 * Settings the selected model does not read ({@link PopulationModel#parameterGroups()})
 * are greyed out, so a change that has no effect cannot be made by accident. Values
 * fixed by the project brief (deer → cattle and deer → horses competition 0.3, grass
 * optimum 20 °C, peak growth 60 kg/ha/month, area 5600 ha) are shown but cannot be
 * changed. {@link #buildParameters()} turns the current values into a fresh
 * {@link ModelParameters}.
 */
final class ParameterPanel extends JPanel implements Scrollable {

    private static final double POLICY_CATTLE = 300.0;
    private static final double POLICY_HORSES = 300.0;
    private static final double POLICY_DEER = 500.0;

    private static final double K_MIN = 0.0;
    private static final double K_MAX = 10000.0;
    private static final double K_STEP = 10.0;
    private static final double ALPHA_MIN = 0.0;
    private static final double ALPHA_MAX = 2.0;
    private static final double ALPHA_STEP = 0.01;

    /** A GUI control bound to one value of {@link ModelParameters}. */
    private interface Binding {
        void apply(ModelParameters p);

        void reset(ModelParameters defaults);
    }

    final JComboBox<PopulationModel> modelCombo;
    final JComboBox<OdeSolver> solverCombo;
    final JSpinner yearsSpinner;
    final JSpinner cattleSpinner;
    final JSpinner horsesSpinner;
    final JSpinner deerSpinner;
    final JSpinner wolvesSpinner;
    final JSpinner deltaTSpinner;
    final JSpinner grazingAreaSpinner;
    final JSpinner startYearSpinner;
    final JCheckBox showObservedCheckBox;
    final JButton presetAButton = new JButton("A · 1,100 stable?");
    final JButton presetBButton = new JButton("B · Release wolves");
    final JButton presetCButton = new JButton("C · Warming");

    /** Carrying capacity K per species, indexed by {@link Species#ordinal()}. */
    final ValueSlider[] carryingCapacitySliders = new ValueSlider[Species.values().length];
    /**
     * Competition coefficients alpha[i][j] (effect of species j on species i),
     * indexed by {@link Species#ordinal()}. Null where there is no slider: the
     * diagonal (alpha_ii = 1 by definition) and the two entries fixed by the brief
     * (deer → cattle and deer → horses, 0.3).
     */
    final ValueSlider[][] competitionSliders = new ValueSlider[Species.values().length][Species.values().length];

    private final List<Binding> allBindings = new ArrayList<>();
    private final Map<ParameterGroup, List<JComponent>> groupComponents = new EnumMap<>(ParameterGroup.class);
    private final Map<ParameterGroup, CollapsibleSection> groupSections = new EnumMap<>(ParameterGroup.class);
    private final List<Runnable> changeListeners = new ArrayList<>();
    private final List<CollapsibleSection> collapsibleSections = new ArrayList<>();

    ParameterPanel() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setBackground(Theme.GREEN_BACKGROUND);
        ModelParameters d = new ModelParameters();

        // --- Research-question presets ---
        CollapsibleSection presets = section("Research questions", true, true);
        JPanel presetRow = new JPanel(new GridLayout(1, 3, 6, 0));
        presetRow.setOpaque(false);
        presetAButton.setToolTipText("<html>Policy target (300 cattle, 300 horses, 500 deer), no wolves,<br>"
            + "today's climate, 50 years, stacked total against the 1,100 line</html>");
        presetBButton.setToolTipText("<html>Predator-prey model, policy target, 10 wolves released, 30 years.<br>"
            + "Use the Scenario sweep tab to vary the number of wolves.</html>");
        presetCButton.setToolTipText("<html>Policy target, no wolves, +2 °C, 30 years.<br>"
            + "Use the Scenario sweep tab to vary the temperature rise.</html>");
        presetRow.add(presetAButton);
        presetRow.add(presetBButton);
        presetRow.add(presetCButton);
        presets.addFull(presetRow);

        // --- Main settings, always open ---
        CollapsibleSection main = section("Main settings", false, true);
        modelCombo = new JComboBox<>(ModelRegistry.all().toArray(new PopulationModel[0]));
        modelCombo.setRenderer(nameRenderer(PopulationModel::name));
        modelCombo.setSelectedIndex(ModelRegistry.all().size() - 1); // most general model by default
        solverCombo = new JComboBox<>(new OdeSolver[] {new RungeKutta4Solver(), new EulerSolver()});
        solverCombo.setRenderer(nameRenderer(OdeSolver::name));
        main.addRow("Model", modelCombo);
        main.addRow("Solver", solverCombo);
        List<Binding> mainBindings = new ArrayList<>();
        yearsSpinner = number(main, mainBindings, null, "Years", 1, 200, 1, "0",
            p -> p.horizonYears, (p, v) -> p.horizonYears = v, "Length of the simulation, in years");
        cattleSpinner = number(main, mainBindings, null, "Initial cattle", 0, 100_000, 10, "0",
            p -> p.initialCattle, (p, v) -> p.initialCattle = v, "Cattle at the start (policy target 300)");
        horsesSpinner = number(main, mainBindings, null, "Initial horses", 0, 100_000, 10, "0",
            p -> p.initialHorses, (p, v) -> p.initialHorses = v, "Horses at the start (policy target 300)");
        deerSpinner = number(main, mainBindings, null, "Initial deer", 0, 100_000, 10, "0",
            p -> p.initialDeer, (p, v) -> p.initialDeer = v, "Red deer at the start (policy target 500)");
        wolvesSpinner = number(main, mainBindings, ParameterGroup.WOLVES, "Wolves released", 0, 500, 1, "0",
            p -> p.initialWolves, (p, v) -> p.initialWolves = v, "Grey wolves released at t = 0 (research question B)");
        deltaTSpinner = number(main, mainBindings, ParameterGroup.CLIMATE, "Temperature rise (°C)", -2, 6, 0.5, "0.0",
            p -> p.deltaT, (p, v) -> p.deltaT = v, "Uniform warming relative to 1983-2017 (research question C)");
        grazingAreaSpinner = number(main, mainBindings, ParameterGroup.GRAZING, "Grazing area (ha)", 10, 10_000, 10, "0",
            p -> p.grazingAreaHa, (p, v) -> p.grazingAreaHa = v,
            "<html>Grassland the animals graze on (seasonal grazing model only).<br>"
                + "1,080 ha today; 1,880 ha up to 2018 (Van Geel Committee, 2018)</html>");
        main.addSubheading("Carrying capacity K (animals, each species alone)");
        for (Species s : Species.values()) {
            int i = s.ordinal();
            ValueSlider slider = new ValueSlider(K_MIN, K_MAX, K_STEP, d.carryingCapacity[i], "%.0f");
            slider.setToolTipText("Maximum number of " + plural(s)
                + " the grass can sustain in today's climate (K, fitted 1983-2015)");
            carryingCapacitySliders[i] = slider;
            JLabel label = main.addRow("K – " + plural(s), slider);
            register(ParameterGroup.CARRYING_CAPACITY, slider, label);
            watch(slider);
            Binding b = new Binding() {
                public void apply(ModelParameters p) {
                    p.carryingCapacity[i] = slider.getValue();
                }

                public void reset(ModelParameters defaults) {
                    slider.setValue(defaults.carryingCapacity[i]);
                }
            };
            mainBindings.add(b);
            allBindings.add(b);
        }
        resetLink(main, mainBindings);

        // --- Wolves ---
        CollapsibleSection wolves = section("Wolves – predation", true, false);
        groupSections.put(ParameterGroup.WOLVES, wolves);
        List<Binding> wolfBindings = new ArrayList<>();
        wolves.addSubheading("Prey preference w (0 = never hunted, 1 = full)");
        for (Species s : Species.values()) {
            int i = s.ordinal();
            number(wolves, wolfBindings, ParameterGroup.WOLVES, "w – " + plural(s), 0, 1, 0.05, "0.00",
                p -> p.preyPreference[i], (p, v) -> p.preyPreference[i] = v, "Wolf prey preference for " + plural(s));
        }
        wolves.addSubheading("Attack rate a (per wolf per year)");
        for (Species s : Species.values()) {
            int i = s.ordinal();
            number(wolves, wolfBindings, ParameterGroup.WOLVES, "a – " + plural(s), 0, 1, 0.0005, "0.0000",
                p -> p.attackRate[i], (p, v) -> p.attackRate[i] = v, "Holling type II attack rate on " + plural(s));
        }
        wolves.addSubheading("Conversion efficiency e (wolves per prey killed)");
        for (Species s : Species.values()) {
            int i = s.ordinal();
            number(wolves, wolfBindings, ParameterGroup.WOLVES, "e – " + plural(s), 0, 1, 0.001, "0.000",
                p -> p.conversionEfficiency[i], (p, v) -> p.conversionEfficiency[i] = v,
                "New wolves per " + singular(s) + " killed");
        }
        wolves.addSubheading("Wolf population");
        number(wolves, wolfBindings, ParameterGroup.WOLVES, "Handling time h (years)", 0, 1, 0.005, "0.000",
            p -> p.handlingTime, (p, v) -> p.handlingTime = v, "Time a wolf spends per kill (Holling type II)");
        number(wolves, wolfBindings, ParameterGroup.WOLVES, "Mortality m (per year)", 0, 2, 0.01, "0.00",
            p -> p.wolfMortality, (p, v) -> p.wolfMortality = v,
            "<html>Wolf deaths + losses per wolf per year; 0.23 from data/clean/wolf_rates.csv<br>"
                + "(reference area, an indication only)</html>");
        resetLink(wolves, wolfBindings);

        // --- Growth rates ---
        CollapsibleSection growth = section("Growth rates r", true, false);
        groupSections.put(ParameterGroup.GROWTH_RATE, growth);
        List<Binding> growthBindings = new ArrayList<>();
        for (Species s : Species.values()) {
            int i = s.ordinal();
            number(growth, growthBindings, ParameterGroup.GROWTH_RATE, "r – " + plural(s), 0, 2, 0.01, "0.00",
                p -> p.growthRate[i], (p, v) -> p.growthRate[i] = v,
                "Intrinsic growth rate of " + plural(s) + " per year (fitted 1983-2015)");
        }
        resetLink(growth, growthBindings);

        // --- Competition ---
        CollapsibleSection competition = section("Competition α (effect of one animal of → on ↓)", true, false);
        groupSections.put(ParameterGroup.COMPETITION, competition);
        List<Binding> competitionBindings = new ArrayList<>();
        for (Species s : Species.values()) {
            for (Species other : Species.values()) {
                if (s == other) {
                    continue;
                }
                int i = s.ordinal();
                int j = other.ordinal();
                String label = capitalize(plural(other)) + " → " + plural(s);
                if (isFixedByBrief(i, j)) {
                    fixed(competition, ParameterGroup.COMPETITION, label, String.format(Locale.ROOT, "%.2f", d.competitionAlpha[i][j]));
                    continue;
                }
                ValueSlider slider = new ValueSlider(ALPHA_MIN, ALPHA_MAX, ALPHA_STEP, d.competitionAlpha[i][j], "%.2f");
                slider.setToolTipText("<html>How much food one " + singular(other)
                    + " takes from " + plural(s) + ",<br>counted in " + plural(s) + " (α)</html>");
                competitionSliders[i][j] = slider;
                register(ParameterGroup.COMPETITION, slider, competition.addRow(label, slider));
                watch(slider);
                Binding b = new Binding() {
                    public void apply(ModelParameters p) {
                        p.competitionAlpha[i][j] = slider.getValue();
                    }

                    public void reset(ModelParameters defaults) {
                        slider.setValue(defaults.competitionAlpha[i][j]);
                    }
                };
                competitionBindings.add(b);
                allBindings.add(b);
            }
        }
        resetLink(competition, competitionBindings);

        // --- Climate ---
        CollapsibleSection climate = section("Climate & temperature", true, false);
        groupSections.put(ParameterGroup.CLIMATE, climate);
        List<Binding> climateBindings = new ArrayList<>();
        climate.addSubheading("Climate sensitivity s (per °C; brief: cattle < 0, horses > 0)");
        number(climate, climateBindings, ParameterGroup.CLIMATE, "s – cattle", -0.5, -0.005, 0.005, "0.000",
            p -> p.climateSensitivity[0], (p, v) -> p.climateSensitivity[0] = v, "Must stay negative (project brief)");
        number(climate, climateBindings, ParameterGroup.CLIMATE, "s – horses", 0.005, 0.5, 0.005, "0.000",
            p -> p.climateSensitivity[1], (p, v) -> p.climateSensitivity[1] = v, "Must stay positive (project brief)");
        number(climate, climateBindings, ParameterGroup.CLIMATE, "s – deer", -0.5, 0.5, 0.005, "0.000",
            p -> p.climateSensitivity[2], (p, v) -> p.climateSensitivity[2] = v, "Placeholder, not yet looked up");
        climate.addSubheading("Temperature profile (KNMI fit 1983-2017)");
        number(climate, climateBindings, ParameterGroup.CLIMATE, "Mean annual temperature (°C)", 0, 25, 0.1, "0.0",
            p -> p.meanAnnualTemperature, (p, v) -> p.meanAnnualTemperature = v, "Fitted 9.96 °C, Lelystad");
        number(climate, climateBindings, ParameterGroup.CLIMATE, "Seasonal amplitude (°C)", 0, 20, 0.1, "0.0",
            p -> p.seasonalAmplitude, (p, v) -> p.seasonalAmplitude = v, "Half the summer-winter swing; fitted 7.39 °C");
        climate.addSubheading("Grass growth potential (brief, Appendix 3)");
        number(climate, climateBindings, ParameterGroup.CLIMATE, "Width var (°C)", 1, 30, 0.5, "0.0",
            p -> p.grassVar, (p, v) -> p.grassVar = v, "Spread of the growth-potential curve (not yet looked up)");
        fixed(climate, null, "Optimum t0", String.format(Locale.ROOT, "%.0f °C", d.grassOptimumTemperature));
        fixed(climate, null, "Peak growth", String.format(Locale.ROOT, "%.0f kg/ha/month", d.grassMaxGrowthKgPerHaPerMonth));
        fixed(climate, null, "Reserve area", String.format(Locale.ROOT, "%.0f ha", d.areaHa));
        resetLink(climate, climateBindings);

        // --- Seasonal grazing ---
        CollapsibleSection grazing = section("Seasonal grazing – grass & animals", true, false);
        groupSections.put(ParameterGroup.GRAZING, grazing);
        List<Binding> grazingBindings = new ArrayList<>();
        grazing.addSubheading("Grass (provisional ARF estimates)");
        number(grazing, grazingBindings, ParameterGroup.GRAZING, "Capacity (t DM/ha)", 0.1, 20, 0.1, "0.0",
            p -> p.grassCapacityTPerHa, (p, v) -> p.grassCapacityTPerHa = v, "Maximum standing grass");
        number(grazing, grazingBindings, ParameterGroup.GRAZING, "Growth rate r (per year)", 0, 50, 0.5, "0.0",
            p -> p.grassGrowthRate, (p, v) -> p.grassGrowthRate = v, "Grass growth rate at GP = 1");
        number(grazing, grazingBindings, ParameterGroup.GRAZING, "Half-saturation G_h (t DM/ha)", 0.01, 5, 0.05, "0.00",
            p -> p.grassHalfSaturationTPerHa, (p, v) -> p.grassHalfSaturationTPerHa = v, "Grass at which intake is half of maximum");
        number(grazing, grazingBindings, ParameterGroup.GRAZING, "Winter die-back d (per year)", 0, 20, 0.1, "0.0",
            p -> p.grassWinterDecay, (p, v) -> p.grassWinterDecay = v, "Loss of standing grass outside the growing season");
        number(grazing, grazingBindings, ParameterGroup.GRAZING, "Initial grass (fraction of K)", 0, 1, 0.05, "0.00",
            p -> p.initialGrassFraction, (p, v) -> p.initialGrassFraction = v, "Standing grass on 1 January of the start year");
        speciesNumbers(grazing, grazingBindings, "Intake q (t DM per animal per year)", "q", 0, 10, 0.1, "0.0",
            p -> p.intake, "Maximum grass intake per ");
        speciesNumbers(grazing, grazingBindings, "Maximum birth rate b (per year)", "b", 0, 2, 0.01, "0.00",
            p -> p.maxBirthRate, "Births per animal per year with ample food: ");
        speciesNumbers(grazing, grazingBindings, "Background mortality m (per year)", "m", 0, 2, 0.01, "0.00",
            p -> p.backgroundMortality, "Deaths per animal per year, any season: ");
        speciesNumbers(grazing, grazingBindings, "Winter starvation w (per year at zero food)", "w", 0, 5, 0.05, "0.00",
            p -> p.winterStarvationMortality, "Extra winter deaths per animal at zero food: ");
        resetLink(grazing, grazingBindings);

        // --- Time & numerics ---
        CollapsibleSection time = section("Time & numerics", true, false);
        List<Binding> timeBindings = new ArrayList<>();
        startYearSpinner = number(time, timeBindings, null, "Start year (t = 0)", 1900, 2100, 1, "0",
            p -> p.startYear, (p, v) -> p.startYear = v,
            "<html>Calendar year at t = 0, shown on the time axis.<br>"
                + "The seasonal model starts on 1 January of this year.</html>");
        number(time, timeBindings, null, "Output step (months)", 0.1, 12, 0.5, "0.0",
            p -> p.dtYears * 12.0, (p, v) -> p.dtYears = v / 12.0,
            "<html>Step between output points. The seasonal grazing model always<br>"
                + "integrates internally with steps of at most one day.</html>");
        resetLink(time, timeBindings);

        // --- Observed data ---
        CollapsibleSection observed = section("Observed data", true, false);
        showObservedCheckBox = new JCheckBox("Show observed counts on the simulation chart");
        showObservedCheckBox.setOpaque(false);
        showObservedCheckBox.setToolTipText("<html>Counts from data/clean/herbivores_counts.csv, at their calendar year.<br>"
            + "Set the start year to 1983 to compare with history, or use the History tab.</html>");
        watch(showObservedCheckBox);
        observed.addFull(showObservedCheckBox);

        JButton resetAll = new JButton("Reset all settings to defaults");
        resetAll.addActionListener(e -> resetAllToDefaults());
        JPanel resetRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 6));
        resetRow.setOpaque(false);
        resetRow.add(resetAll);
        resetRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(resetRow);
        add(Box.createVerticalGlue());

        watch(modelCombo);
        watch(solverCombo);
        modelCombo.addActionListener(e -> updateForModel());
        updateForModel();
    }

    // ------------------------------------------------------------------ building blocks

    private CollapsibleSection section(String title, boolean collapsible, boolean expanded) {
        CollapsibleSection s = new CollapsibleSection(title, collapsible, expanded);
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(s);
        add(Box.createVerticalStrut(6));
        if (collapsible) {
            collapsibleSections.add(s);
        }
        return s;
    }

    /** A spinner bound to one value; registered under {@code group} (null: always used). */
    private JSpinner number(CollapsibleSection section, List<Binding> sectionBindings, ParameterGroup group,
                            String label, double min, double max, double step, String pattern,
                            ToDoubleFunction<ModelParameters> getter, ObjDoubleConsumer<ModelParameters> setter,
                            String tooltip) {
        ModelParameters defaults = new ModelParameters();
        double initial = Math.max(min, Math.min(max, getter.applyAsDouble(defaults)));
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(initial, min, max, step));
        spinner.setEditor(new JSpinner.NumberEditor(spinner, pattern)); // e.g. 1983, not 1,983
        spinner.setToolTipText(tooltip);
        JLabel jLabel = section.addRow(label, spinner);
        register(group, spinner, jLabel);
        watch(spinner);
        Binding b = new Binding() {
            public void apply(ModelParameters p) {
                setter.accept(p, asDouble(spinner));
            }

            public void reset(ModelParameters d) {
                spinner.setValue(Math.max(min, Math.min(max, getter.applyAsDouble(d))));
            }
        };
        sectionBindings.add(b);
        allBindings.add(b);
        return spinner;
    }

    /** Three spinners, one per species, for a per-species array of the grazing model. */
    private void speciesNumbers(CollapsibleSection section, List<Binding> sectionBindings, String heading, String symbol,
                                double min, double max, double step, String pattern,
                                java.util.function.Function<ModelParameters, double[]> array, String tooltip) {
        section.addSubheading(heading);
        for (Species s : Species.values()) {
            int i = s.ordinal();
            number(section, sectionBindings, ParameterGroup.GRAZING, symbol + " – " + plural(s), min, max, step, pattern,
                p -> array.apply(p)[i], (p, v) -> array.apply(p)[i] = v, tooltip + singular(s));
        }
    }

    /** A value fixed by the brief: shown, not editable, not part of {@link #buildParameters()}. */
    private void fixed(CollapsibleSection section, ParameterGroup group, String label, String value) {
        JLabel valueLabel = new JLabel(value + "   (fixed by the brief)");
        valueLabel.setForeground(Theme.TEXT_MUTED);
        valueLabel.setToolTipText("Fixed by the project brief, not a tunable parameter");
        JLabel jLabel = section.addRow(label, valueLabel);
        register(group, valueLabel, jLabel);
    }

    private void resetLink(CollapsibleSection section, List<Binding> bindings) {
        JButton reset = new JButton("reset");
        reset.setFont(Theme.SMALL_FONT);
        reset.setToolTipText("Put the values of this section back to the model defaults");
        reset.setMargin(new java.awt.Insets(0, 6, 0, 6));
        reset.addActionListener(e -> {
            ModelParameters defaults = new ModelParameters();
            for (Binding b : bindings) {
                b.reset(defaults);
            }
        });
        section.setHeaderAction(reset);
    }

    private void register(ParameterGroup group, JComponent field, JLabel label) {
        if (group == null) {
            return;
        }
        List<JComponent> list = groupComponents.computeIfAbsent(group, g -> new ArrayList<>());
        list.add(field);
        list.add(label);
    }

    private void watch(JSpinner spinner) {
        spinner.addChangeListener(e -> fireChanged());
    }

    private void watch(ValueSlider slider) {
        slider.onChange(this::fireChanged);
    }

    private void watch(JComboBox<?> combo) {
        combo.addActionListener(e -> fireChanged());
    }

    private void watch(JCheckBox box) {
        box.addActionListener(e -> fireChanged());
    }

    private void fireChanged() {
        for (Runnable r : changeListeners) {
            r.run();
        }
    }

    /** Called after any setting changes (model, solver, any value, the overlay box). */
    void onAnyChange(Runnable listener) {
        changeListeners.add(listener);
    }

    /** Greys out the settings the selected model does not read. */
    private void updateForModel() {
        PopulationModel model = getSelectedModel();
        Set<ParameterGroup> used = model.parameterGroups();
        String shortName = model.name().replaceAll(" \\(.*\\)", "");
        for (Map.Entry<ParameterGroup, List<JComponent>> e : groupComponents.entrySet()) {
            boolean enabled = used.contains(e.getKey());
            for (JComponent c : e.getValue()) {
                c.setEnabled(enabled);
            }
        }
        for (Map.Entry<ParameterGroup, CollapsibleSection> e : groupSections.entrySet()) {
            e.getValue().setStatus(used.contains(e.getKey()) ? "" : "not used by " + shortName);
        }
    }

    /** True if the selected model reads the given group of settings. */
    boolean uses(ParameterGroup group) {
        return getSelectedModel().parameterGroups().contains(group);
    }

    private static boolean isFixedByBrief(int i, int j) {
        int deer = Species.DEER.ordinal();
        return j == deer && (i == Species.CATTLE.ordinal() || i == Species.HORSES.ordinal());
    }

    // ------------------------------------------------------------------ presets and resets

    void resetToPolicyTarget() {
        cattleSpinner.setValue(POLICY_CATTLE);
        horsesSpinner.setValue(POLICY_HORSES);
        deerSpinner.setValue(POLICY_DEER);
    }

    /** Research question A: is the policy target of 1,100 animals stable? */
    void applyPresetA() {
        resetToPolicyTarget();
        wolvesSpinner.setValue(0.0);
        deltaTSpinner.setValue(0.0);
        yearsSpinner.setValue(50.0);
    }

    /** Research question B: release wolves (predator-prey model, the only model with wolves). */
    void applyPresetB() {
        selectModelWith(ParameterGroup.WOLVES);
        resetToPolicyTarget();
        wolvesSpinner.setValue(10.0);
        deltaTSpinner.setValue(0.0);
        yearsSpinner.setValue(30.0);
    }

    /** Research question C: a temperature rise of 2 °C. */
    void applyPresetC() {
        if (!uses(ParameterGroup.CLIMATE)) {
            selectModelWith(ParameterGroup.CLIMATE);
        }
        resetToPolicyTarget();
        wolvesSpinner.setValue(0.0);
        deltaTSpinner.setValue(2.0);
        yearsSpinner.setValue(30.0);
    }

    /** Selects the last (most general) registered model that reads {@code group}. */
    void selectModelWith(ParameterGroup group) {
        for (int i = modelCombo.getItemCount() - 1; i >= 0; i--) {
            if (modelCombo.getItemAt(i).parameterGroups().contains(group)) {
                modelCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    /** Puts every K and α slider back to the value in {@link ModelParameters}. */
    void resetCompetitionToDefaults() {
        ModelParameters defaults = new ModelParameters();
        for (int i = 0; i < carryingCapacitySliders.length; i++) {
            carryingCapacitySliders[i].setValue(defaults.carryingCapacity[i]);
            for (int j = 0; j < carryingCapacitySliders.length; j++) {
                if (competitionSliders[i][j] != null) {
                    competitionSliders[i][j].setValue(defaults.competitionAlpha[i][j]);
                }
            }
        }
    }

    /** Puts every setting back to the value in {@link ModelParameters}. */
    void resetAllToDefaults() {
        ModelParameters defaults = new ModelParameters();
        for (Binding b : allBindings) {
            b.reset(defaults);
        }
    }

    // ------------------------------------------------------------------ reading values

    PopulationModel getSelectedModel() {
        return (PopulationModel) modelCombo.getSelectedItem();
    }

    OdeSolver getSelectedSolver() {
        return (OdeSolver) solverCombo.getSelectedItem();
    }

    boolean isShowObserved() {
        return showObservedCheckBox.isSelected();
    }

    int getStartYear() {
        return (int) Math.round(asDouble(startYearSpinner));
    }

    /** Builds a fresh {@link ModelParameters} with defaults overridden by the current UI values. */
    ModelParameters buildParameters() {
        ModelParameters p = new ModelParameters();
        for (Binding b : allBindings) {
            b.apply(p);
        }
        return p;
    }

    // ------------------------------------------------------------------ Scrollable: fit the width, scroll the height

    @Override
    public java.awt.Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
        return 16;
    }

    @Override
    public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
        return visible.height - 32;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true; // never wider than the visible area, so no field is cut off on the right
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    // ------------------------------------------------------------------ text helpers

    static String plural(Species s) {
        return s == Species.DEER ? "deer" : s.name().toLowerCase(Locale.ROOT);
    }

    static String singular(Species s) {
        switch (s) {
            case CATTLE: return "cow";
            case HORSES: return "horse";
            default: return "deer";
        }
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static <T> DefaultListCellRenderer nameRenderer(java.util.function.Function<T, String> namer) {
        return new DefaultListCellRenderer() {
            @Override
            @SuppressWarnings("unchecked")
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                            boolean isSelected, boolean cellHasFocus) {
                String text = value == null ? "" : namer.apply((T) value);
                return super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
            }
        };
    }

    private static double asDouble(JSpinner spinner) {
        return ((Number) spinner.getValue()).doubleValue();
    }
}
