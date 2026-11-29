package nl.ovp.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.Timer;

import nl.ovp.data.CsvDataLoader;
import nl.ovp.data.HerbivoreCount;
import nl.ovp.model.ModelParameters;
import nl.ovp.model.PopulationModel;
import nl.ovp.solver.OdeSolver;
import nl.ovp.solver.SimulationResult;

/**
 * Main application window. Left: the {@link ParameterPanel} with the run and export
 * buttons pinned below it. Right: three tabs that share those settings —
 * <ul>
 *   <li><b>Simulation</b>: one run, in a chart type of choice, with a summary line;</li>
 *   <li><b>Scenario sweep</b>: one run per number of wolves or temperature rise
 *       ({@link SweepPanel});</li>
 *   <li><b>History</b>: the observed data, optionally with a model replayed from 1983
 *       ({@link HistoryPanel}).</li>
 * </ul>
 * Under the tabs, a collapsible {@link EquationsPanel} shows the equations, with the
 * model in use highlighted. Every simulation runs off the Event Dispatch Thread through
 * {@link SimulationWorker}; errors are shown in a dialog.
 */
public final class MainWindow extends JFrame {

    /** Minimum width (px) of the parameter panel on the left. */
    private static final int MIN_PARAM_WIDTH = 470;
    /** Delay (ms) after the last change before a live update runs. */
    private static final int LIVE_DELAY_MS = 300;

    private final ParameterPanel parameterPanel = new ParameterPanel();
    private final ChartPanel chartPanel = new ChartPanel();
    private final ChartToolbar chartToolbar = new ChartToolbar(chartPanel,
        ChartType.LINE, ChartType.STACKED_AREA, ChartType.BAR, ChartType.SCATTER);
    private final JLabel summaryLabel = new JLabel(" ");
    private final JCheckBox liveUpdateBox = new JCheckBox("Live update", true);
    private final EquationsPanel equationsPanel = new EquationsPanel();
    private final CollapsibleSection equationsSection = new CollapsibleSection("Model equations", true, false);
    private final JTabbedPane tabs = new JTabbedPane();
    private final SweepPanel sweepPanel;
    private final HistoryPanel historyPanel;
    private final JButton runButton = new JButton("Run simulation");
    private final JButton exportCsvButton = new JButton("Export CSV…");
    private final JButton exportPngButton = new JButton("Export PNG…");
    private final Timer liveTimer = new Timer(LIVE_DELAY_MS, e -> runSimulation());

    private SimulationResult lastResult;
    private List<HerbivoreCount> observedCache;
    private boolean running;
    private boolean rerunRequested;

    public MainWindow() {
        super("Oostvaardersplassen Population Model");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        sweepPanel = new SweepPanel(parameterPanel::getSelectedModel, parameterPanel::getSelectedSolver,
            parameterPanel::buildParameters, e -> showError("Sweep failed", e));
        historyPanel = new HistoryPanel(parameterPanel::getSelectedModel, parameterPanel::getSelectedSolver,
            parameterPanel::buildParameters, e -> showError("History", e));

        // --- left: settings with the buttons pinned below ---
        JScrollPane paramScroll = new JScrollPane(parameterPanel,
            JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        paramScroll.getVerticalScrollBar().setUnitIncrement(16);
        paramScroll.setBorder(BorderFactory.createEmptyBorder());
        int scrollbarWidth = paramScroll.getVerticalScrollBar().getPreferredSize().width;
        int paramWidth = Math.max(MIN_PARAM_WIDTH, parameterPanel.getPreferredSize().width + scrollbarWidth + 8);
        paramScroll.setPreferredSize(new Dimension(paramWidth, 600));
        paramScroll.setMinimumSize(new Dimension(MIN_PARAM_WIDTH, 200));

        JPanel buttonBar = new JPanel(new GridLayout(1, 3, 6, 0));
        buttonBar.setBackground(Theme.GREEN_TINT);
        buttonBar.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        runButton.setBackground(Theme.GREEN_MID);
        runButton.setToolTipText("Run the simulation with the settings above (Enter)");
        exportCsvButton.setToolTipText("Save the data of the open tab as CSV");
        exportPngButton.setToolTipText("Save the chart of the open tab as a PNG image (for the report)");
        exportCsvButton.setEnabled(false);
        buttonBar.add(runButton);
        buttonBar.add(exportCsvButton);
        buttonBar.add(exportPngButton);
        getRootPane().setDefaultButton(runButton);

        JPanel leftSide = new JPanel(new BorderLayout());
        leftSide.add(paramScroll, BorderLayout.CENTER);
        leftSide.add(buttonBar, BorderLayout.SOUTH);
        leftSide.setMinimumSize(new Dimension(MIN_PARAM_WIDTH, 200));

        // --- right: tabs + equations ---
        JPanel simulationTab = new JPanel(new BorderLayout());
        liveUpdateBox.setOpaque(false);
        liveUpdateBox.setToolTipText("Re-run the simulation automatically after every change");
        chartToolbar.add(liveUpdateBox);
        summaryLabel.setFont(Theme.LABEL_FONT);
        summaryLabel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.GREEN_TINT),
            BorderFactory.createEmptyBorder(6, 10, 8, 10)));
        simulationTab.add(chartToolbar, BorderLayout.NORTH);
        simulationTab.add(chartPanel, BorderLayout.CENTER);
        simulationTab.add(summaryLabel, BorderLayout.SOUTH);
        tabs.addTab("Simulation", simulationTab);
        tabs.addTab("Scenario sweep", sweepPanel);
        tabs.addTab("History (data)", historyPanel);
        tabs.setToolTipTextAt(0, "One run with the settings on the left");
        tabs.setToolTipTextAt(1, "Many runs: vary the number of wolves (B) or the temperature rise (C)");
        tabs.setToolTipTextAt(2, "What has already happened, from the project's datasets");

        JScrollPane equationsScroll = new JScrollPane(equationsPanel);
        equationsScroll.setPreferredSize(new Dimension(600, 250));
        equationsScroll.getVerticalScrollBar().setUnitIncrement(16);
        equationsSection.addFull(equationsScroll);
        equationsSection.setExpanded(false);

        JPanel rightSide = new JPanel(new BorderLayout());
        rightSide.add(tabs, BorderLayout.CENTER);
        rightSide.add(equationsSection, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftSide, rightSide);
        split.setResizeWeight(0.0); // extra window width goes to the chart
        split.setContinuousLayout(true);
        add(split, BorderLayout.CENTER);

        setPreferredSize(new Dimension(paramWidth + 900, 800));
        pack();
        setLocationRelativeTo(null);

        // --- wiring ---
        liveTimer.setRepeats(false);
        runButton.addActionListener(e -> {
            tabs.setSelectedIndex(0);
            runSimulation();
        });
        exportCsvButton.addActionListener(e -> exportCsv());
        exportPngButton.addActionListener(e -> exportPng());
        tabs.addChangeListener(e -> updateExportButtons());
        for (ChartPanel chart : new ChartPanel[] {chartPanel, sweepPanel.chart(), historyPanel.chart()}) {
            chart.addPropertyChangeListener("data", e -> updateExportButtons());
        }
        parameterPanel.onAnyChange(this::settingsChanged);
        parameterPanel.presetAButton.addActionListener(e -> {
            parameterPanel.applyPresetA();
            chartToolbar.setChartType(ChartType.STACKED_AREA);
            tabs.setSelectedIndex(0);
            runSimulation();
        });
        parameterPanel.presetBButton.addActionListener(e -> {
            parameterPanel.applyPresetB();
            sweepPanel.setVariable(SweepPanel.Variable.WOLVES);
            chartToolbar.setChartType(ChartType.LINE);
            tabs.setSelectedIndex(0);
            runSimulation();
        });
        parameterPanel.presetCButton.addActionListener(e -> {
            parameterPanel.applyPresetC();
            sweepPanel.setVariable(SweepPanel.Variable.WARMING);
            chartToolbar.setChartType(ChartType.LINE);
            tabs.setSelectedIndex(0);
            runSimulation();
        });

        updateEquations();
        historyPanel.refresh();
        runSimulation(); // the chart is never empty at start
    }

    /** Installs the colour theme and shows the window. Call on the Event Dispatch Thread. */
    public static void launch() {
        Theme.install();
        new MainWindow().setVisible(true);
    }

    private void settingsChanged() {
        updateEquations();
        if (liveUpdateBox.isSelected()) {
            liveTimer.restart();
        }
    }

    private void updateEquations() {
        PopulationModel model = parameterPanel.getSelectedModel();
        equationsPanel.update(model, parameterPanel.buildParameters());
        equationsSection.setStatus("in use: " + model.name());
    }

    private void runSimulation() {
        if (running) {
            rerunRequested = true; // run again with the newest settings when this one is done
            return;
        }
        PopulationModel model = parameterPanel.getSelectedModel();
        OdeSolver solver = parameterPanel.getSelectedSolver();
        ModelParameters params = parameterPanel.buildParameters();
        String title = String.format(Locale.ROOT, "%s — %s (wolves=%d, ΔT=%+.1f °C)",
            model.name(), solver.name(), (int) params.initialWolves, params.deltaT);

        running = true;
        runButton.setEnabled(false);
        SimulationWorker.single(model, solver, params,
            result -> {
                lastResult = result;
                ChartData data = ChartData.fromSimulation(result, params.startYear, title);
                if (parameterPanel.isShowObserved()) {
                    addObserved(data);
                }
                chartPanel.setData(data);
                chartToolbar.dataChanged();
                summaryLabel.setText(RunSummary.of(result, params.startYear).toHtml());
                finishRun();
            },
            error -> {
                finishRun();
                showError("Simulation failed", error);
            }
        ).execute();
    }

    private void finishRun() {
        running = false;
        runButton.setEnabled(true);
        updateExportButtons();
        if (rerunRequested) {
            rerunRequested = false;
            runSimulation();
        }
    }

    private void addObserved(ChartData data) {
        try {
            if (observedCache == null) {
                observedCache = new CsvDataLoader().loadHerbivores();
            }
            data.addObservedCounts(observedCache);
        } catch (RuntimeException e) {
            parameterPanel.showObservedCheckBox.setSelected(false);
            showError("Could not load observed data (data/clean/herbivores_counts.csv)", e);
        }
    }

    private ChartPanel currentChart() {
        switch (tabs.getSelectedIndex()) {
            case 1:
                return sweepPanel.chart();
            case 2:
                return historyPanel.chart();
            default:
                return chartPanel;
        }
    }

    private void updateExportButtons() {
        ChartData data = currentChart().getData();
        boolean hasData = data != null && !data.isEmpty();
        exportCsvButton.setEnabled(hasData);
        exportPngButton.setEnabled(hasData);
    }

    private void exportCsv() {
        String csv;
        String name;
        if (tabs.getSelectedIndex() == 0 && lastResult != null) {
            csv = lastResult.toCsv(); // full state, including series in other units (grass)
            name = "simulation.csv";
        } else if (tabs.getSelectedIndex() == 1 && sweepPanel.lastResult() != null) {
            csv = currentChart().getData().toCsv();
            name = "sweep.csv";
        } else if (currentChart().getData() != null) {
            csv = currentChart().getData().toCsv();
            name = "history.csv";
        } else {
            return;
        }
        File file = chooseFile(name);
        if (file == null) {
            return;
        }
        try {
            Files.writeString(file.toPath(), csv);
        } catch (IOException e) {
            showError("Could not export CSV", e);
        }
    }

    private void exportPng() {
        File file = chooseFile("chart.png");
        if (file == null) {
            return;
        }
        try {
            ImageIO.write(currentChart().toImage(), "png", file);
        } catch (IOException e) {
            showError("Could not export PNG", e);
        }
    }

    private File chooseFile(String suggestedName) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(suggestedName));
        return chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() : null;
    }

    private void showError(String title, Exception e) {
        String message = e.getMessage() != null ? e.getMessage() : e.toString();
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
    }
}
