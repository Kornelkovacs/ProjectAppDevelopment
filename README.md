# Oostvaardersplassen Population Model

A modular Java application simulating the herbivore (and wolf) population dynamics
of the Oostvaardersplassen nature reserve, built for Staatsbosbeheer's policy
question: is 1,100 animals (500 deer, 600 cattle + horses) a stable target, what
happens if grey wolves are released, and how does a temperature rise change the
answer?

## Structure

Maven project, base package `nl.ovp`, split into layers so new models, solvers or
GUI elements can be added without touching the rest:

```
src/main/java/nl/ovp/
  model/   the mathematical models (logistic, competition, predator-prey, grass)
  solver/  numerical integration (Euler, RK4) + simulation runner/result
  data/    CSV readers for the cleaned data in data/clean/
  ui/      Swing GUI (parameter panel + custom Java2D chart)
  app/     Main entry point (GUI by default, --cli for headless runs)

src/test/java/nl/ovp/   JUnit 5 tests, mirroring the main package layout

data/
  raw/     original course spreadsheets (.xlsx), unmodified
  raw/knmi/  KNMI monthly + daily climate files (Lelystad, De Bilt)
  clean/   CSVs produced by scripts/clean_*.py; the only thing Java reads
  README.md   full log of every correction made to the raw data

scripts/
  clean_data.py   one-off pandas script: data/raw/*.xlsx -> data/clean/*.csv
                  (also herbivore_events.csv, winter_mortality_nos.csv, wolf_rates.csv)
  clean_climate.py   data/raw/knmi -> data/clean/climate_monthly.csv (checked against daily KNMI data)
  fit_temperature_profile.py   fits meanAnnualTemperature / seasonalAmplitude to the climate data
  fit_parameters.py   fits growthRate / carryingCapacity / competitionAlpha to the counts (docs/CALIBRATION.md)
  plot_validation.py   docs/figures/validation.png, model (via the jar) vs observed counts
  build_model_equations_pdf.py   rebuilds docs/MODEL_EQUATIONS.pdf from the current code (needs reportlab, a JDK)
  build_application_guide_pdf.py   rebuilds docs/APPLICATION_GUIDE.pdf (the application, its history and the
                  decisions behind it) and, first, MODEL_EQUATIONS.pdf, so its page references match
```

### Model layer

- `PopulationModel` — interface every model implements: `name()`, `stateNames()`,
  `initialState(ModelParameters)`, `derivatives(t, y, ModelParameters)`, and
  optionally `maxStepYears()` (largest solver step the model tolerates).
- `ModelRegistry` — lists every model so the GUI's dropdown and the CLI's
  `--model` index pick up new models automatically.
- `Species` — enum `{CATTLE, HORSES, DEER}`; its ordinal is the index into every
  per-species array in `ModelParameters`, and matches the state-vector order
  (cattle, horses, deer, then optionally wolves or grass) used throughout.
- `ModelParameters` — every tunable number, in one place, with a deep `copy()`.
  Defaults match the policy target (300 cattle, 300 horses, 500 deer, 0 wolves);
  everything else is a placeholder marked `// TODO: fit/look up`, to be
  calibrated against `data/clean/herbivores_counts.csv` and `grass_height.csv`.
- `LogisticModel` → `CompetitionModel` → `PredatorPreyModel` are the three
  iterations from the project brief (independent logistic growth; Lotka-Volterra
  competition for grass, climate-adjusted; the same plus wolves via a multi-prey
  Holling type II response). Each class's Javadoc gives the equation and the
  relevant chapter of Gotelli, *A Primer of Ecology*.
- `SeasonalGrazingModel` (iteration 4, adapted from the AgriculturalRiskFactors
  `GrazerModel`): grass is a state variable (tonnes dry matter on
  `grazingAreaHa`, default 1,080 ha) that the three species eat with a Holling
  type II feeding level. Grass growth and die-back follow the brief's
  temperature-driven growth potential; births (summer) and starvation (winter)
  follow a calendar season. Winter die-offs come out of the model instead of
  being an input. All its parameters are provisional (`// TODO: fit/look up`).
- `GrassModel` implements the grass growth-potential formula from Appendix 3 of
  the project brief. It feeds `CompetitionModel`'s climate scaling and drives the
  seasons of `SeasonalGrazingModel`.

### Solver layer

- `OdeSolver` — interface with a single `step(model, t, y, dt, p)`.
- `EulerSolver` / `RungeKutta4Solver` (default) — kept both so the report can
  compare their accuracy.
- `Simulator` — runs a model over `ModelParameters.horizonYears` at
  `ModelParameters.dtYears`, clamping any negative/NaN population to zero
  (extinction), and returns a `SimulationResult` (times, states, series names,
  `finalState()`, `maxValue()`, `toCsv()`). If a model's `maxStepYears()` is
  smaller than `dtYears`, each output step is split into equal internal steps
  (`SeasonalGrazingModel`: about daily), while the result still has one row per `dtYears`.

### Data layer

`CsvDataLoader` reads `data/clean/herbivores_counts.csv` and
`data/clean/grass_height.csv` by column name (so extra columns like `reliable`
or `note` are ignored) into `HerbivoreCount` / `GrassHeightObservation` records
with nullable fields, and `data/clean/climate_monthly.csv` (monthly KNMI
temperature, rain and reference evaporation) into `ClimateObservation` records.
Java never touches the raw `.xlsx` files — only
`scripts/clean_data.py` does, and every correction it makes is logged in
`data/clean/corrections.csv` and summarised in `data/README.md`.

### UI layer

`MainWindow` lays out `ParameterPanel` (left) and three tabs on the right:
**Simulation** (one run), **Scenario sweep** (`SweepPanel`: one run per number of
wolves or temperature rise, via `solver.ParameterSweep`) and **History (data)**
(`HistoryPanel`: the cleaned datasets, plus a model replayed from 1983 with the
known events via `data.HistoryReplay`). A collapsible `EquationsPanel` under the
tabs shows every model's `equations()`, with the model in use highlighted.

`ParameterPanel` keeps the research-question settings always open (model, solver,
years, initial herds, wolves, temperature rise, grazing area, K) and puts every
other `ModelParameters` value in a `CollapsibleSection`. Settings that the selected
model does not read (`PopulationModel.parameterGroups()`) are greyed out; values
fixed by the brief are shown but locked. Presets A/B/C set up the three research
questions.

`ChartPanel` is a dependency-free Java2D chart that draws a `ChartData` as a line
chart, stacked area (total against the 1,100 policy line), grouped bars, or a
scatter / phase plot, with a hover readout and PNG export. One y axis only:
series in another unit (the seasonal model's grass) are listed, not drawn.
Simulations run on a background `SimulationWorker` (a `SwingWorker`), never on
the Event Dispatch Thread, and failures surface as a dialog. `Theme` holds the
green / purple / blue scheme (Nimbus, built into the JDK) and the colour-blind
checked series colours.

## Build, run, test

Requires JDK 17+ (tested on 17 and 21) and Maven.

```
mvn test               # compile + run all JUnit 5 tests
mvn package             # build target/app.jar (runnable, Main-Class set)

java -jar target/app.jar                                  # launch the GUI
java -jar target/app.jar --cli --years 20 --wolves 10      # headless, prints CSV to stdout
```

CLI flags: `--model N` (index into `ModelRegistry.all()`: 0 logistic,
1 competition, 2 seasonal grazing, 3 predator-prey; defaults to the most
general model, predator-prey, so `--wolves` always takes effect), `--wolves N`, `--dt X`
(years), `--years N`, `--replay YEAR` (start from the counts observed on 1 January
of YEAR and apply the known culls, relocations and die-off from
`data/clean/herbivore_events.csv`; `t = 0` is that date). The replay is built for
the competition model. With the seasonal grazing model it is misleading: the
2017-18 die-off is then counted twice (as an event and as modelled starvation),
the area stays at today's 1,080 ha, and the Moodle counts are autumn counts, not
1 January counts (see `docs/ARF_MERGE_OVERVIEW.md`).

To regenerate the cleaned CSVs from the raw spreadsheets:

```
pip install pandas openpyxl
python scripts/clean_data.py data/raw data/clean
python scripts/clean_climate.py data/raw/knmi data/clean
```

## Adding a new model

1. Implement `PopulationModel` in `nl.ovp.model` (see `LogisticModel` for the
   smallest example). Document the equation and its source in the class Javadoc,
   return the same equations from `equations()` (shown in the GUI), and declare
   the settings it reads in `parameterGroups()` (the GUI greys out the rest;
   `PopulationModelParameterGroupsTest` checks the declaration).
2. Add any new parameters it needs to `ModelParameters`, defaulted and marked
   `// TODO: fit/look up` until calibrated, and include them in `copy()`.
3. Register an instance in `ModelRegistry.ALL` — the GUI dropdown and the CLI's
   `--model` index pick it up automatically, no other changes needed.
4. Add a JUnit test under `src/test/java/nl/ovp/model/`, ideally checking a
   known limiting case (e.g. a parameter that reduces the model to a simpler,
   already-tested one — see `PredatorPreyModelTest.withZeroWolvesReducesToCompetitionModel`).
